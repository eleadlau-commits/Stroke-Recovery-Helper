package srh.core

/** One word's record across the log: best-guess practice state and a plain "needs more practice" flag. */
class WordStat(val conceptId: String, val lang: Lang, val attempts: Int, val full: Int, val near: Int, val lastAt: Long, val recentFull: Int, val recent: Int) {
    val needsPractice get() = recent >= 2 && recentFull * 2 < recent
}

/** A check-in (baseline or probe) result: how many of n words were named, and whether a change counts as real. */
class CheckIn(val mode: String, val lang: Lang, val at: Long, val n: Int, val full: Int, val near: Int)

/** Reads the append-only JSON lines log. Tolerant: skips lines it cannot read. */
object Progress {
    private fun field(l: String, k: String): String? = Regex("\"$k\":(\"((?:[^\"\\\\]|\\\\.)*)\"|[-0-9.a-z]+)").find(l)?.let { it.groupValues[2].ifEmpty { it.groupValues[1] }.takeIf { v -> v != "null" } }
    private class Row(val kind: String, val session: String, val concept: String, val lang: Lang, val at: Long, val stage: String, val mode: String, val credit: String, val correct: Boolean?)

    private fun rows(lines: List<String>): List<Row> = lines.mapNotNull { l ->
        runCatching {
            val kind = field(l, "type") ?: return@runCatching null
            if (kind == "override") return@runCatching null
            Row(kind, field(l, "session") ?: "", field(l, "concept") ?: return@runCatching null, Lang.valueOf(field(l, "lang") ?: return@runCatching null),
                field(l, "at")?.toLong() ?: 0L, field(l, "stage") ?: "", field(l, "mode") ?: "TRAIN", field(l, "credit") ?: "", field(l, "correct")?.toBooleanStrictOrNull())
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
        .groupBy { Triple(it.session, it.mode, it.lang) }.map { (k, v) -> CheckIn(k.second, k.third, v.minOf { it.at }, v.size, v.count { it.credit == "FULL" }, v.count { it.credit == "NEAR" }) }.sortedBy { it.at }

    /** Words needed to count a change as more than chance: about 30% of a short list, 22.5% of a long one, at least 6. */
    fun changeNeeded(n: Int): Int = maxOf(6, if (n <= 20) kotlin.math.ceil(0.3 * n).toInt() else kotlin.math.ceil(0.225 * n).toInt())

    /** Plain-language change between two check-ins of the same kind and language. */
    fun change(a: CheckIn, b: CheckIn): String {
        val d = b.full - a.full; val need = changeNeeded(minOf(a.n, b.n))
        return when { d >= need -> "More words named than last time"; d <= -need -> "Fewer words named than last time (a bad day can do this)"; else -> "About the same as last time" }
    }

    /** Choice and tile activity per concept and language: right-rate for the picture-match exercise. */
    fun matching(lines: List<String>): Pair<Int, Int> {
        val r = rows(lines).filter { it.kind == "choice" }
        return r.count { it.correct == true } to r.size
    }

    /** Distinct days (by 24-hour bucket of the timestamp) with any practice, for a streak view. */
    fun practiceDays(lines: List<String>, dayMs: Long = 86_400_000L): List<Long> = rows(lines).map { it.at / dayMs }.distinct().sorted()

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
}
