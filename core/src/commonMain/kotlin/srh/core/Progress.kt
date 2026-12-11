package srh.core

/** One word's record across the log: best-guess practice state and a plain "needs more practice" flag. */
class WordStat(val conceptId: String, val lang: Lang, val attempts: Int, val full: Int, val near: Int, val lastAt: Long, val recentFull: Int, val recent: Int) {
    val needsPractice get() = recent >= 2 && recentFull * 2 < recent
}

/**
 * A check-in (baseline or probe) result: how many of n words were named, and whether a change counts as real.
 * [set] is the word-list version logged with it ([CheckSets.version]; null in logs from before it was stored), [named] the words named in full.
 */
class CheckIn(val mode: String, val lang: Lang, val at: Long, val n: Int, val full: Int, val near: Int,
              val set: String? = null, val items: Set<String> = emptySet(), val named: Set<String> = emptySet())

/**
 * Versions of the check-in word lists. A list can change between app versions (content fixes swap a word: PR 48 replaced "son" with "teacher"),
 * so every check-in logs "MODE:list:hash" and two check-ins are compared only on the words both used ([CheckSets.shared]).
 */
object CheckSets {
    /** The version string for one check-in list: mode, list number (1 = Words 1-20, as on the carer's check-in page; 0 = not one of them) and a hash of its words in order. */
    fun version(mode: String, items: List<String>, all: List<String>, size: Int = 20): String {
        val no = all.chunked(size).indexOfFirst { it == items } + 1
        val h = items.joinToString("|").fold(1125899906842597L) { acc, ch -> 31 * acc + ch.code }
        return "$mode:$no:" + (h and 0xFFFFFFFFL).toString(16).padStart(8, '0')
    }
    /** "MODE:list" of a version string (null for an older log line without one, or a list that was not one of the standard ones). */
    fun list(v: String?): String? = v?.substringBeforeLast(':', "")?.takeIf { it.isNotEmpty() && !it.endsWith(":0") }
    /** True when two check-ins are on the same word list (possibly a different version of it): same logged list, or (older logs) at least half their words in common. */
    fun sameList(aSet: String?, aItems: Set<String>, bSet: String?, bItems: Set<String>): Boolean {
        val la = list(aSet); val lb = list(bSet)
        if (la != null && lb != null) return la == lb
        val m = minOf(aItems.size, bItems.size)
        return m > 0 && (aItems intersect bItems).size * 2 >= m
    }
    /** Two check-ins on the shared words only: how many shared words, and how many of them each named in full. */
    class Shared(val n: Int, val fullA: Int, val fullB: Int, val differs: Boolean) { val diff get() = fullB - fullA; val need get() = Progress.changeNeeded(n) }
    fun shared(aItems: Set<String>, aNamed: Set<String>, bItems: Set<String>, bNamed: Set<String>): Shared {
        val s = aItems intersect bItems
        return Shared(s.size, s.count { it in aNamed }, s.count { it in bNamed }, aItems != bItems)
    }
}

/** Reads the append-only JSON lines log. Tolerant: skips lines it cannot read. */
object Progress {
    private fun field(l: String, k: String): String? = Regex("\"$k\":(\"((?:[^\"\\\\]|\\\\.)*)\"|[-0-9.a-z]+)").find(l)?.let { it.groupValues[2].ifEmpty { it.groupValues[1] }.takeIf { v -> v != "null" } }
    private class Row(val kind: String, val session: String, val concept: String, val lang: Lang, val at: Long, val stage: String, val mode: String, val credit: String, val correct: Boolean?, val set: String? = null)

    private fun rows(lines: List<String>): List<Row> = lines.mapNotNull { l ->
        runCatching {
            val kind = field(l, "type") ?: return@runCatching null
            if (kind == "override") return@runCatching null
            Row(kind, field(l, "session") ?: "", field(l, "concept") ?: return@runCatching null, Lang.valueOf(field(l, "lang") ?: return@runCatching null),
                field(l, "at")?.toLong() ?: 0L, field(l, "stage") ?: "", field(l, "mode") ?: "TRAIN", field(l, "credit") ?: "", field(l, "correct")?.toBooleanStrictOrNull(), field(l, "set"))
        }.getOrNull()
    }

    /** Per-word stats for naming attempts (cued/effortful stage, TRAIN mode), most recent 5 counted as "recent". */
    fun words(lines: List<String>): List<WordStat> = rows(lines).filter { it.kind == "attempt" && it.stage != "ERRORLESS" && it.mode == "TRAIN" }
        .groupBy { it.concept to it.lang }.map { (k, v) ->
            val s = v.sortedBy { it.at }; val r = s.takeLast(5)
            WordStat(k.first, k.second, s.size, s.count { it.credit == "FULL" }, s.count { it.credit == "NEAR" }, s.last().at, r.count { it.credit == "FULL" }, r.size)
        }.sortedBy { it.conceptId }

    /** Check-ins: each session of mode BASELINE or PROBE becomes one result. */
    fun checkIns(lines: List<String>): List<CheckIn> = rows(lines).filter { it.kind == "attempt" && (it.mode == "BASELINE" || it.mode == "PROBE") }
        .groupBy { Triple(it.session, it.mode, it.lang) }.map { (k, v) -> CheckIn(k.second, k.third, v.minOf { it.at }, v.size, v.count { it.credit == "FULL" }, v.count { it.credit == "NEAR" },
            v.firstNotNullOfOrNull { it.set }, v.map { it.concept }.toSet(), v.filter { it.credit == "FULL" }.map { it.concept }.toSet()) }.sortedBy { it.at }

    /** Words needed to count a change as more than chance: about 30% of a short list, 22.5% of a long one, at least 6. */
    fun changeNeeded(n: Int): Int = maxOf(6, if (n <= 20) kotlin.math.ceil(0.3 * n).toInt() else kotlin.math.ceil(0.225 * n).toInt())

    /** Plain-language change between two check-ins of the same kind and language: on the words both used when their word lists are known and differ. */
    fun change(a: CheckIn, b: CheckIn): String {
        val sh = if (a.items.isNotEmpty() && b.items.isNotEmpty()) CheckSets.shared(a.items, a.named, b.items, b.named) else null
        val d = sh?.diff ?: (b.full - a.full); val need = sh?.need ?: changeNeeded(minOf(a.n, b.n))
        return when { d >= need -> "More words named than last time"; d <= -need -> "Fewer words named than last time (a bad day can do this)"; else -> "About the same as last time" }
    }

    /** Choice and tile activity per concept and language: right-rate for the picture-match exercise. */
    fun matching(lines: List<String>): Pair<Int, Int> {
        val r = rows(lines).filter { it.kind == "choice" }
        return r.count { it.correct == true } to r.size
    }

    /** Distinct days (by 24-hour bucket of the timestamp) with any practice, for a streak view. */
    fun practiceDays(lines: List<String>, dayMs: Long = 86_400_000L): List<Long> = rows(lines).map { it.at / dayMs }.distinct().sorted()

    /** Distinct local days with any practice: [offsetAt] gives the time zone offset (ms) in force at each timestamp, so daylight saving is respected. */
    fun practiceDaysLocal(lines: List<String>, offsetAt: (Long) -> Long): List<Long> =
        rows(lines).map { (it.at + offsetAt(it.at)).floorDiv(86_400_000L) }.distinct().sorted()

    /**
     * One read-aloud session. [accuracy] is the mean over [measured] readings only (judged by the phone from speech); readings the person or
     * carer rated ([rated]) and skipped ones ([skipped]) are counted but never mixed into it. Speed and pauses come from the audio, so rated
     * readings with audio contribute to them; skipped ones do not.
     */
    class ReadStat(val session: String, val lang: Lang, val at: Long, val items: Int, val measured: Int, val rated: Int, val skipped: Int,
                   val accuracy: Double?, val unitsPerMin: Double?, val pausesPerItem: Double?)

    private class ReadRow(val session: String, val lang: Lang, val at: Long, val acc: Double?, val rated: Boolean, val skipped: Boolean, val speed: Double?, val pauses: Double?)

    fun reading(lines: List<String>): List<ReadStat> = lines.filter { field(it, "type") == "read" }.mapNotNull { l ->
        runCatching {
            ReadRow(field(l, "session") ?: "", Lang.valueOf(field(l, "lang")!!), field(l, "at")!!.toLong(), field(l, "accuracy")?.toDoubleOrNull(),
                field(l, "rating") != null, field(l, "skipped") == "true", field(l, "unitsPerMin")?.toDoubleOrNull(), field(l, "pauses")?.toDoubleOrNull())
        }.getOrNull()
    }.groupBy { it.session to it.lang }.map { (k, v) ->
        val meas = v.filter { it.acc != null && !it.rated && !it.skipped }
        val speed = v.filter { !it.skipped }.mapNotNull { it.speed }.sorted(); val pz = v.filter { !it.skipped }.mapNotNull { it.pauses }
        ReadStat(k.first, k.second, v.minOf { it.at }, v.size, meas.size, v.count { it.rated && !it.skipped }, v.count { it.skipped },
            meas.takeIf { it.isNotEmpty() }?.map { it.acc!! }?.average(), speed.getOrNull(speed.size / 2), pz.takeIf { it.isNotEmpty() }?.average())
    }.sortedBy { it.at }

    /** Spaced-review state for one word in one language. `streak` = recent successes in a row; due when now >= dueAt. */
    class Sched(val conceptId: String, val lang: Lang, val streak: Int, val lastAt: Long, val dueAt: Long, val lastWasMiss: Boolean)

    /** Gaps between reviews, in days, by success streak: missed words come back at once, secure words rarely. */
    val intervalDays = listOf(0.0, 1.0, 3.0, 7.0, 14.0, 30.0)

    /**
     * Spaced review across every word activity. Naming attempts (practice stage, TRAIN mode), picture-matching answers and tile builds all count.
     * A miss resets the streak; each success lengthens the gap (0, 1, 3, 7, 14, 30 days). Check-ins and probe sessions never count: they are measurement, not practice.
     */
    fun schedule(lines: List<String>, dayMs: Long = 86_400_000L): List<Sched> {
        val ev = rows(lines).mapNotNull { r ->
            val ok: Boolean = when (r.kind) {
                "attempt" -> if (r.stage == "ERRORLESS" || r.mode != "TRAIN") return@mapNotNull null else r.credit == "FULL"
                "choice" -> r.correct ?: return@mapNotNull null
                "tiles" -> true
                else -> return@mapNotNull null
            }
            Triple(r, ok, r.at)
        }.sortedBy { it.third }
        return ev.groupBy { it.first.concept to it.first.lang }.map { (k, v) ->
            var streak = 0
            v.forEach { (_, ok, _) -> streak = if (ok) streak + 1 else 0 }
            // Picture matching and tile building are easier than naming: they may not stretch the gap past 3 days unless the last naming attempt was right.
            val lastNaming = v.lastOrNull { it.first.kind == "attempt" }
            if (lastNaming == null || !lastNaming.second) streak = minOf(streak, 2)
            val last = v.last()
            val gap = intervalDays[minOf(streak, intervalDays.lastIndex)]
            Sched(k.first, k.second, streak, last.third, last.third + (gap * dayMs).toLong(), !last.second)
        }
    }

    /** Order candidate words for a session: missed lately, then due for review, then never seen, then the rest (not yet due, longest-waiting first). */
    fun order(ids: List<String>, lang: Lang, lines: List<String>, now: Long, favourites: Set<String> = emptySet()): List<String> {
        val sch = schedule(lines).filter { it.lang == lang }.associateBy { it.conceptId }
        fun rank(id: String): Int { val s = sch[id] ?: return 2
            return when { s.lastWasMiss -> 0; now >= s.dueAt -> 1; else -> 3 } }
        return ids.sortedWith(compareBy({ rank(it) }, { if (it in favourites) 0 else 1 }, { sch[it]?.dueAt ?: 0L }))
    }

    /** Words that are secure enough to be asked without an errorless copy first: three successes in a row and the last naming attempt right. */
    fun secure(lines: List<String>, lang: Lang): Set<String> = schedule(lines).filter { it.lang == lang && it.streak >= 3 && !it.lastWasMiss }.map { it.conceptId }.toSet()
}
