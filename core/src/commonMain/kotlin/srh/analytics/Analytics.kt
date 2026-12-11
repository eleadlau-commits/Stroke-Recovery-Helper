package srh.analytics

import srh.core.*
import srh.games.Game
import srh.games.GameLog

/** What the metrics need to know about the app: names, categories, which words are probes, and the carer's clock. */
class AnalyticsEnv(
    val nowMs: Long, val tzOffsetMs: Long = 0L,
    val category: (String) -> String = { "other" },
    val word: (String, Lang) -> String = { id, _ -> id },
    val probeIds: Set<String> = emptySet(),
    /** Words currently practisable, to count how many have never been tried. */
    val practiceIds: List<String> = emptyList(),
    /** Time zone offset in force at a given moment (daylight saving changes it); null: [tzOffsetMs] everywhere. */
    val tzAt: ((Long) -> Long)? = null,
) {
    /** Offset to use for the timestamp [at]: per timestamp when [tzAt] is given, so a day or week never shifts by an hour across a clock change. */
    fun tz(at: Long): Long = tzAt?.invoke(at) ?: tzOffsetMs
}

/** One naming attempt as the carer's corrections leave it (an override line replaces the classifier's label). */
class Att(
    val session: String, val id: Int, val concept: String, val lang: Lang, val at: Long, val stage: String, val mode: String, val source: String,
    val cls: ErrorClass, val credit: Credit, val cues: Int, val latencyMs: Long, val overridden: Boolean,
    /** Check-ins: the word-list version logged with the attempt ([CheckSets.version]); null in older logs and for practice. */
    val set: String? = null,
    /** [Attempt.hint]: "SOUND_ALIKE" when a sound-alike first-sound cue (杯: 好似「背」, another tone) was heard on this try. */
    val hint: String? = null,
) {
    val full get() = credit == Credit.FULL
    /**
     * A tone slip straight after a sound-alike cue: the cue is the same syllable in another tone, so the slip may be the cue's tone copied
     * rather than a tone deficit. Counted on its own ([ErrorProfile.toneAfterSoundAlike]), never in the tone share or a word's top error.
     */
    val toneAfterSoundAlike get() = cls == ErrorClass.TONE_ERROR && hint == HINT_SOUND_ALIKE
    /** The carer-facing error group of this try, or null when it is right or a tone slip after a sound-alike cue. */
    val bucket: ErrorBucket? get() = if (toneAfterSoundAlike) null else ErrorBucket.of(cls)
    val isPractice get() = mode == "TRAIN" && stage != "ERRORLESS"
    val isCheck get() = mode == "BASELINE" || mode == "PROBE"
}

object AttemptLog {
    private fun field(l: String, k: String): String? = Regex("\"$k\":(\"((?:[^\"\\\\]|\\\\.)*)\"|[-0-9.a-z]+)").find(l)?.let { it.groupValues[2].ifEmpty { it.groupValues[1] }.takeIf { v -> v != "null" } }

    /** Reads attempt lines and applies later override lines. Tolerant: unreadable lines are skipped. */
    fun parse(lines: List<String>): List<Att> {
        val out = ArrayList<Att>(); val index = HashMap<String, Int>()
        for (l in lines) runCatching {
            when (field(l, "type")) {
                "attempt" -> {
                    val a = Att(field(l, "session") ?: "", field(l, "id")?.toInt() ?: -1, field(l, "concept") ?: return@runCatching, Lang.valueOf(field(l, "lang") ?: return@runCatching),
                        field(l, "at")?.toLong() ?: 0L, field(l, "stage") ?: "", field(l, "mode") ?: "TRAIN", field(l, "source") ?: "",
                        runCatching { ErrorClass.valueOf(field(l, "class") ?: "") }.getOrDefault(ErrorClass.UNRESOLVED),
                        runCatching { Credit.valueOf(field(l, "credit") ?: "") }.getOrDefault(Credit.NONE),
                        field(l, "cues")?.toIntOrNull() ?: 0, field(l, "latencyMs")?.toLongOrNull() ?: 0L, field(l, "carerOverrode") == "true", field(l, "set"), field(l, "hint"))
                    index[a.session + "#" + a.id] = out.size; out += a
                }
                "override" -> {
                    val key = (field(l, "session") ?: "") + "#" + (field(l, "id") ?: return@runCatching)
                    val i = index[key] ?: return@runCatching; val o = out[i]
                    out[i] = Att(o.session, o.id, o.concept, o.lang, o.at, o.stage, o.mode, o.source,
                        runCatching { ErrorClass.valueOf(field(l, "class") ?: "") }.getOrDefault(o.cls), runCatching { Credit.valueOf(field(l, "credit") ?: "") }.getOrDefault(o.credit),
                        o.cues, o.latencyMs, true, o.set, o.hint)
                }
            }
        }
        return out.sortedBy { it.at }
    }
}

/** Carer-facing groups of the classifier's error classes. */
enum class ErrorBucket(val label: String) {
    SEMANTIC("Semantic (related word)"), SOUND("Sound or word-form"), TONE("Tone"), OTHER_LANGUAGE("Other language"),
    STUCK("Stuck on previous word"), UNRELATED("Unrelated or invented"), NO_RESPONSE("No response"), UNCONFIRMED("Not yet confirmed"), MIXED("Mixed");
    companion object {
        /** Null for a correct response. */
        fun of(c: ErrorClass): ErrorBucket? = when (c) {
            ErrorClass.CORRECT, ErrorClass.ACCEPTED_VARIANT -> null
            ErrorClass.TRANSLATION_EQUIVALENT -> OTHER_LANGUAGE
            ErrorClass.SEMANTIC, ErrorClass.SHARED_MORPHEME, ErrorClass.CIRCUMLOCUTION, ErrorClass.VISUAL -> SEMANTIC
            ErrorClass.PHONOLOGICAL, ErrorClass.PARTIAL_WORD, ErrorClass.HOMOPHONE_CHARACTER, ErrorClass.ORTHOGRAPHIC -> SOUND
            ErrorClass.TONE_ERROR -> TONE
            ErrorClass.PERSEVERATION -> STUCK
            ErrorClass.NEOLOGISM, ErrorClass.UNRELATED -> UNRELATED
            ErrorClass.NO_RESPONSE -> NO_RESPONSE
            ErrorClass.UNRESOLVED -> UNCONFIRMED
            ErrorClass.MIXED -> MIXED
        }
    }
}

class WeekPoint(val week: Long, val n: Int, val full: Int, val near: Int, val meanCues: Double?, val medianLatencyMs: Long?, val independent: Int) {
    val rate get() = Rate(full, n)
    val startDay get() = Stats.weekStartDay(week)
}
class LangStat(val lang: Lang, val all: Rate, val recent: Rate, val meanCues: Double?, val medianLatencyMs: Long?, val topError: ErrorBucket?, val trend: Trend, val cueTrend: Trend)
class CatStat(val category: String, val yue: Rate, val en: Rate) { val total get() = yue.n + en.n }
class ErrorRow(val bucket: ErrorBucket, val count: Int, val share: Double, val earlyShare: Double?, val lateShare: Double?)
/** [toneAfterSoundAlike]: tone slips straight after a sound-alike cue, kept out of [errors] and [rows] (the cue's tone may have been copied). */
class ErrorProfile(val lang: Lang, val attempts: Int, val errors: Int, val rows: List<ErrorRow>, val toneAfterSoundAlike: Int = 0)
/**
 * One check-in session. [listNo] numbers the distinct word lists (1, 2, ...) within a mode and language; only check-ins on the same list are
 * compared, and then only on the words both used ([vs]): a list may change between versions ([set], [CheckSets]).
 */
class Check(val mode: String, val lang: Lang, val at: Long, val setKey: String, val listNo: Int, val n: Int, val full: Int, val near: Int,
            val set: String? = null, val items: Set<String> = emptySet(), val named: Set<String> = emptySet()) {
    /** This check-in against an earlier one on the same list, on the words both used. */
    fun vs(earlier: Check): CheckSets.Shared = CheckSets.shared(earlier.items, earlier.named, items, named)
}
class Generalisation(val lang: Lang, val practised: List<Check>, val probe: List<Check>, val verdict: String)
class Volume(val sessionsByWeek: Map<Long, Int>, val eventsByWeek: Map<Long, Int>, val daysByWeek: Map<Long, Int>, val perDay: Map<Long, Int>, val activeDays: Int, val currentStreak: Int, val longestStreak: Int, val lastDay: Long?,
    /** Time on task in ms, from start/end marks: each activity capped at 30 minutes, activities under 30 seconds ignored. */
    val timeByDay: Map<Long, Long> = emptyMap(), val timeByWeek: Map<Long, Long> = emptyMap(), val timeByModule: Map<String, Long> = emptyMap(),
    val timedActivities: Int = 0, /** Started with no end recorded (app closed or crashed): time unknown, not counted. */ val unfinishedStarts: Int = 0,
) { val totalTimeMs get() = timeByDay.values.sum() }
fun fmtMinutes(ms: Long): String = (ms / 60_000).let { m -> if (m < 1) "<1 min" else if (m < 60) "$m min" else "${m / 60} h ${m % 60} min" }

class GameWeek(val week: Long, val n: Int, val correct: Int, val meanLevel: Double, val leftMs: Long?, val rightMs: Long?) { val rate get() = Rate(correct, n) }
class GameTrend(val game: Game, val weeks: List<GameWeek>, val firstLevel: Int?, val lastLevel: Int?, val maxLevel: Int?, val sessions: Int, val note: String, val sideGapNote: String?)
enum class WordStatus(val label: String) { MASTERED("Secure"), IMPROVING("Improving"), LEARNING("Learning"), STRUGGLING("Struggling") }
class WordRow(val concept: String, val lang: Lang, val attempts: Int, val full: Int, val recentFull: Int, val recent: Int, val lastAt: Long, val meanCues: Double, val topError: ErrorBucket?, val status: WordStatus, val stale: Boolean, val suggestion: String?)
class Words(val rows: List<WordRow>, val untried: Int) {
    val secure get() = rows.filter { it.status == WordStatus.MASTERED }
    val struggling get() = rows.filter { it.status == WordStatus.STRUGGLING }.sortedWith(compareBy({ it.recentFull.toDouble() / it.recent }, { -it.attempts }))
}
class SourceMix(val carer: Int, val self: Int, val auto: Int, val other: Int) {
    val total get() = carer + self + auto + other
    val caveat: String? get() = if (total >= 10 && self * 2 > total) "More than half of the attempts were self-rated, so accuracy here is likely to read high; carer-rated check-ins are the firmer measure." else null
}

class Report(
    val env: AnalyticsEnv, val attempts: List<Att>, val volume: Volume, val weekly: Map<Lang, List<WeekPoint>>, val langs: List<LangStat>,
    val generalisation: List<Generalisation>, val categories: List<CatStat>, val errors: List<ErrorProfile>, val games: List<GameTrend>,
    val words: Words, val sources: SourceMix, val checkIns: List<CheckIn>, val probeLeak: Int, val summary: List<String>,
) { val practice get() = attempts.filter { it.isPractice } }

object Analytics {
    fun build(lines: List<String>, env: AnalyticsEnv): Report {
        val atts = AttemptLog.parse(lines); val practice = atts.filter { it.isPractice }
        val checks = Progress.checkIns(lines)
        val vol = volume(lines, env); val weekly = Lang.values().associateWith { weekly(practice.filter { a -> a.lang == it }, env) }
        val words = words(practice, env)
        val games = games(lines, env)
        val gen = Lang.values().map { generalisation(it, atts) }
        val src = SourceMix(practice.count { it.source == "CARER" }, practice.count { it.source == "SELF" }, practice.count { it.source == "ASR" }, practice.count { it.source !in setOf("CARER", "SELF", "ASR") })
        val partial = Report(env, atts, vol, weekly, langStats(practice, env), gen, categories(practice, env), errorProfiles(practice), games, words, src, checks, practice.count { it.concept in env.probeIds }, emptyList())
        return Report(env, atts, vol, weekly, partial.langs, gen, partial.categories, partial.errors, games, words, src, checks, partial.probeLeak, Summary.weekly(partial))
    }

    private fun halves(xs: List<Att>) = xs.size.let { n -> xs.take(n / 2) to xs.drop(n / 2) }
    private fun rate(xs: List<Att>) = Rate(xs.count { it.full }, xs.size)

    fun weekly(xs: List<Att>, env: AnalyticsEnv): List<WeekPoint> = xs.groupBy { Stats.week(it.at, env.tz(it.at)) }.toSortedMap().map { (w, v) ->
        WeekPoint(w, v.size, v.count { it.full }, v.count { it.credit == Credit.NEAR }, v.map { it.cues.toDouble() }.average(),
            Stats.median(v.filter { it.full && it.latencyMs in 1..LATENCY_CAP }.map { it.latencyMs }), v.count { it.full && it.cues == 0 })
    }
    /** A latency over a minute is a carer or patient pause, not a response time. */
    const val LATENCY_CAP = 60_000L
    const val MIN_ACTIVITY_MS = 30_000L
    const val MAX_ACTIVITY_MS = 30 * 60_000L

    private fun langStats(practice: List<Att>, env: AnalyticsEnv): List<LangStat> = Lang.values().map { l ->
        val xs = practice.filter { it.lang == l }; val (a, b) = halves(xs)
        val recent = xs.filter { it.at >= env.nowMs - 14 * DAY_MS }
        LangStat(l, rate(xs), rate(recent), if (xs.isEmpty()) null else xs.map { it.cues.toDouble() }.average(),
            Stats.median(xs.filter { it.full && it.latencyMs in 1..LATENCY_CAP }.map { it.latencyMs }),
            xs.mapNotNull { it.bucket }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
            Stats.trend(rate(a), rate(b)), Stats.meanTrend(a.map { -it.cues.toDouble() }, b.map { -it.cues.toDouble() }, 0.25))
    }

    private fun categories(practice: List<Att>, env: AnalyticsEnv): List<CatStat> = practice.groupBy { env.category(it.concept) }.map { (c, v) ->
        CatStat(c, rate(v.filter { it.lang == Lang.YUE }), rate(v.filter { it.lang == Lang.EN }))
    }.sortedByDescending { it.total }

    private fun errorProfiles(practice: List<Att>): List<ErrorProfile> = Lang.values().map { l ->
        val xs = practice.filter { it.lang == l }; val errs = xs.filter { it.bucket != null }; val (a, b) = halves(errs)
        fun share(v: List<Att>, k: ErrorBucket) = if (v.size >= Stats.MIN_N) v.count { it.bucket == k }.toDouble() / v.size else null
        ErrorProfile(l, xs.size, errs.size, errs.groupBy { it.bucket!! }.map { (k, v) -> ErrorRow(k, v.size, v.size.toDouble() / errs.size, share(a, k), share(b, k)) }.sortedByDescending { it.count },
            xs.count { it.toneAfterSoundAlike })
    }

    /**
     * Check-in sessions of one mode and language, each tagged with which word list it used. A check-in joins the list of an earlier one when
     * both logged the same list ("BASELINE:1"), or (older logs without a version) when at least half their words are the same; otherwise it starts a new list.
     */
    fun checks(atts: List<Att>, l: Lang, mode: String): List<Check> {
        val sessions = atts.filter { it.isCheck && it.lang == l && it.mode == mode }.groupBy { it.session }.values.map { v -> v.sortedBy { it.at } }.sortedBy { it.first().at }
        val out = ArrayList<Check>(); var lists = 0
        for (v in sessions) {
            val items = v.map { it.concept }.toSet(); val set = v.firstNotNullOfOrNull { it.set }
            val prev = out.lastOrNull { CheckSets.sameList(it.set, it.items, set, items) }
            out += Check(mode, l, v.first().at, items.sorted().joinToString("|"), prev?.listNo ?: ++lists, v.size, v.count { it.full }, v.count { it.credit == Credit.NEAR },
                set, items, v.filter { it.full }.map { it.concept }.toSet())
        }
        return out
    }

    /** Practised check-ins against probe check-ins, first to latest on the SAME word list only. Different lists are never compared. */
    fun generalisation(l: Lang, atts: List<Att>): Generalisation {
        val pr = checks(atts, l, "BASELINE"); val pb = checks(atts, l, "PROBE")
        // first against latest on the same list, counting only the words both check-ins used
        fun moved(v: List<Check>): Int? {
            val g = v.groupBy { it.listNo }.values.filter { it.size >= 2 }.maxWithOrNull(compareBy({ it.size }, { it.last().at })) ?: return null
            val sh = g.last().vs(g.first()); if (sh.n == 0) return null
            return if (sh.diff >= sh.need) 1 else if (sh.diff <= -sh.need) -1 else 0
        }
        val a = moved(pr); val b = moved(pb)
        val verdict = when {
            pr.isEmpty() && pb.isEmpty() -> "No check-ins yet. Do a practised-word and a probe-word check-in to set the starting point."
            a == null && b == null -> if (pr.size > 1 || pb.size > 1) "The check-ins so far used different word lists, so they are not comparable. Repeat the same list (for example Words 1\u201320) to see a like-for-like change."
                else "One check-in so far: this is the starting point. Repeat the same word list in about two weeks."
            a == 1 && b == 1 -> "Both rose beyond chance on repeated lists: gains are reaching words that were never practised."
            a == 1 && (b == 0 || b == null) -> "Practised words rose; untrained probe words have not clearly changed (or have not been repeated yet). Gains may be specific to the practised words, which is common early on."
            a == 1 && b == -1 -> "Practised words rose but probe words fell. Repeat the probe check-in before reading much into it."
            (a == 0 || a == null) && b == 1 -> "Probe words rose without a clear change in practised words. Unusual; check the check-ins were done in similar conditions."
            a == -1 || b == -1 -> "A fall beyond chance on at least one list. A tired or unsettled day can do this; repeat before drawing conclusions."
            else -> "No change beyond chance between repeated check-ins yet."
        }
        return Generalisation(l, pr, pb, verdict)
    }

    private fun volume(lines: List<String>, env: AnalyticsEnv): Volume {
        class Ev(val session: String, val at: Long)
        val f = Regex("\"(session|at)\":(\"([^\"]*)\"|[0-9]+)")
        val evs = lines.mapNotNull { l ->
            if (!l.contains("\"type\":\"")) return@mapNotNull null
            if (l.contains("\"type\":\"override\"") || l.contains("\"type\":\"sessionmark\"")) return@mapNotNull null
            val m = f.findAll(l).associate { it.groupValues[1] to (it.groupValues[3].ifEmpty { it.groupValues[2] }) }
            val at = m["at"]?.toLongOrNull() ?: return@mapNotNull null
            Ev(m["session"] ?: "", at)
        }
        // Time on task: an end mark with a duration over 30 s is a real activity; a start with no end is unknown.
        class Mark(val id: String, val module: String, val at: Long, val ms: Long)
        val mf = Regex("\"(event|id|module)\":\"([^\"]*)\"|\"(at|durationMs)\":([0-9]+)")
        val starts = HashSet<String>(); val ends = ArrayList<Mark>(); val endIds = HashSet<String>()
        for (l in lines) {
            if (!l.contains("\"type\":\"sessionmark\"")) continue
            val m = HashMap<String, String>(); mf.findAll(l).forEach { g -> m[if (g.groupValues[1].isNotEmpty()) g.groupValues[1] else g.groupValues[3]] = if (g.groupValues[1].isNotEmpty()) g.groupValues[2] else g.groupValues[4] }
            val id = m["id"] ?: continue; val at = m["at"]?.toLongOrNull() ?: continue
            if (m["event"] == "start") starts += id
            else if (m["event"] == "end") { endIds += id; val d = m["durationMs"]?.toLongOrNull() ?: continue; if (d > MIN_ACTIVITY_MS) ends += Mark(id, m["module"] ?: "", at, minOf(d, MAX_ACTIVITY_MS)) }
        }
        val perDay = (evs.map { Stats.day(it.at, env.tz(it.at)) } + ends.map { Stats.day(it.at, env.tz(it.at)) }).groupingBy { it }.eachCount()
        val days = perDay.keys.sorted()
        var longest = 0; var run = 0; var prev = Long.MIN_VALUE
        for (d in days) { run = if (d == prev + 1) run + 1 else 1; longest = maxOf(longest, run); prev = d }
        val today = Stats.day(env.nowMs, env.tz(env.nowMs))
        var cur = 0; var d = if (today in perDay) today else today - 1
        while (d in perDay) { cur++; d-- }
        return Volume(
            evs.groupBy { Stats.week(it.at, env.tz(it.at)) }.mapValues { (_, v) -> v.map { it.session }.distinct().size }.toSortedMap(),
            evs.groupingBy { Stats.week(it.at, env.tz(it.at)) }.eachCount().toSortedMap(),
            days.groupingBy { Stats.week(it * DAY_MS, 0) }.eachCount().toSortedMap(), perDay, days.size, cur, longest, days.lastOrNull(),
            ends.groupBy { Stats.day(it.at, env.tz(it.at)) }.mapValues { (_, v) -> v.sumOf { it.ms } },
            ends.groupBy { Stats.week(it.at, env.tz(it.at)) }.mapValues { (_, v) -> v.sumOf { it.ms } }.toSortedMap(),
            ends.groupBy { it.module }.mapValues { (_, v) -> v.sumOf { it.ms } }, ends.size, (starts - endIds).size)
    }

    private fun games(lines: List<String>, env: AnalyticsEnv): List<GameTrend> {
        val ev = GameLog.events(lines); val sums = GameLog.summary(lines).associateBy { it.game }
        return Game.values().map { g ->
            val q = ev.filter { it.game == g && it.type == "game" }.sortedBy { it.at }; val lv = ev.filter { it.game == g && it.type == "gamelevel" }.sortedBy { it.at }
            val weeks = q.groupBy { Stats.week(it.at, env.tz(it.at)) }.toSortedMap().map { (w, v) ->
                val sc = v.filter { it.left > 0 && it.right > 0 }
                GameWeek(w, v.size, v.count { it.correct == true }, v.map { it.level.toDouble() }.average(), Stats.median(sc.map { it.leftMs }), Stats.median(sc.map { it.rightMs }))
            }
            // Spatial neglect screen: a gap that persists across several rounds, not one slow round.
            val sc = q.filter { it.left > 0 && it.right > 0 }.takeLast(12)
            val gap = if (g == Game.SCAN && sc.size >= 6) {
                val l = Stats.median(sc.map { it.leftMs })!!; val r = Stats.median(sc.map { it.rightMs })!!
                when { l > r * 1.4 + 800 -> "Left side is slower: ${l / 1000}s against ${r / 1000}s on the right (last ${sc.size} rounds). Can also reflect which hand is used"; r > l * 1.4 + 800 -> "Right side is slower than the left (last ${sc.size} rounds). Can also reflect which hand is used"; else -> "Left and right sides are similar (last ${sc.size} rounds)" }
            } else null
            GameTrend(g, weeks, lv.firstOrNull()?.level, lv.lastOrNull()?.level, lv.maxOfOrNull { it.level }, lv.size, sums[g]?.note ?: "Not played yet", gap)
        }
    }

    /** Per word and language, from cued and effortful training attempts only. */
    fun words(practice: List<Att>, env: AnalyticsEnv): Words {
        val rows = practice.groupBy { it.concept to it.lang }.map { (k, v) ->
            val s = v.sortedBy { it.at }; val r = s.takeLast(5); val first = s.take(5)
            val last3 = s.takeLast(3)
            val rf = r.count { it.full }
            val topErr = s.mapNotNull { it.bucket }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            val status = when {
                s.size >= 4 && last3.all { it.full && it.cues == 0 } -> WordStatus.MASTERED
                s.size >= 3 && rf * 5 <= r.size * 2 -> WordStatus.STRUGGLING
                s.size >= 6 && rf.toDouble() / r.size >= first.count { it.full }.toDouble() / first.size + 0.4 -> WordStatus.IMPROVING
                else -> WordStatus.LEARNING
            }
            WordRow(k.first, k.second, s.size, s.count { it.full }, rf, r.size, s.last().at, s.map { it.cues.toDouble() }.average(), topErr, status,
                status == WordStatus.MASTERED && s.last().at < env.nowMs - 21 * DAY_MS, if (status == WordStatus.STRUGGLING) suggest(topErr, k.second) else null)
        }.sortedBy { it.concept }
        val tried = practice.map { it.concept }.toSet()
        return Words(rows, env.practiceIds.count { it !in tried })
    }

    fun suggest(e: ErrorBucket?, l: Lang): String = when (e) {
        ErrorBucket.SEMANTIC -> "Related words are coming out: try link and category games that separate it from its neighbours."
        ErrorBucket.SOUND -> "Sound slips: use the first-sound cue and say-it-after-me before naming."
        ErrorBucket.TONE -> if (l == Lang.YUE) "Tone slips: listen and repeat with the tone, then name." else "Sound slips: listen and repeat before naming."
        ErrorBucket.OTHER_LANGUAGE -> "Comes out in the other language: name it in both, this language second."
        ErrorBucket.NO_RESPONSE -> "Often no response: errorless hear-and-repeat first, then name."
        ErrorBucket.STUCK -> "Previous word is sticking: space it away from similar words."
        else -> "Short, spaced, cued practice, ideally with a real photo and your own voice."
    }
}
