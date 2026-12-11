package srh.speech

import srh.core.*

/** Something to read aloud: a word, phrase or short sentence in Traditional Chinese (Cantonese) or English. [jyutping] is optional and used for the expected tones. */
class ReadItem(val id: String, val lang: Lang, val text: String, val jyutping: String? = null, val spoken: ReadItem? = null)
// [spoken]: when [text] is Standard Written Chinese (書面語), the same words as spoken Cantonese. Reading either aloud counts (看 or 睇).

/** OK = read as written. SLIP = tone slip (Cantonese, same sound other tone) or a near spelling/sound (English). SUB = another word. OMITTED = not heard. */
enum class UnitStatus { OK, SLIP, SUB, OMITTED }

class ReadUnit(val text: String, val status: UnitStatus, val heard: String?)

class ReadScore(val units: List<ReadUnit>, val insertions: Int, val heardUnits: Int) {
    val n get() = units.size
    val ok get() = units.count { it.status == UnitStatus.OK }
    val slip get() = units.count { it.status == UnitStatus.SLIP }
    val sub get() = units.count { it.status == UnitStatus.SUB }
    val omitted get() = units.count { it.status == UnitStatus.OMITTED }
    /** 0..1: right words count 1, slips 0.5. Insertions do not lower it (extra words are not penalised in practice). */
    val accuracy get() = if (n == 0) 0.0 else (ok + 0.5 * slip) / n
}

/** Aligns what was heard with what was written, unit by unit: a Chinese character (a syllable) or an English word. */
object ReadAligner {
    private class U(val text: String, val syl: Syl?)

    fun targetUnits(item: ReadItem, pron: CharPron): List<String> = split(item.text, item.lang)

    private fun split(text: String, lang: Lang): List<String> =
        if (lang == Lang.YUE) text.filter { isHan(it) }.map { it.toString() }
        else Regex("[A-Za-z]+(?:'[A-Za-z]+)?").findAll(text.lowercase()).map { it.value.replace("'", "") }.toList()

    /**
     * Like [align], but when the item also has a spoken Cantonese form, the reading that fits better wins. A spoken-form win is laid onto the
     * written units in order, so the shading still follows the text on screen.
     */
    fun alignEither(item: ReadItem, heard: String, pron: CharPron): ReadScore {
        val written = align(item, heard, pron)
        val sp = item.spoken ?: return written
        val said = align(sp, heard, pron)
        if (said.accuracy <= written.accuracy || said.n == 0) return written
        val n = written.n
        val units = written.units.mapIndexed { i, u -> said.units[minOf(said.n - 1, i * said.n / maxOf(1, n))].let { s -> ReadUnit(u.text, s.status, s.heard) } }
        return ReadScore(units, said.insertions, said.heardUnits)
    }

    fun align(item: ReadItem, heard: String, pron: CharPron): ReadScore {
        val tgtText = split(item.text, item.lang)
        val given = item.jyutping?.let { Jyutping.parse(it) }?.takeIf { item.lang == Lang.YUE && it.size == tgtText.size }
        val tgt = tgtText.mapIndexed { i, t -> U(t, if (item.lang == Lang.YUE) given?.get(i) ?: pron.pronounce(t)?.firstOrNull() else null) }
        val hrd = split(heard, item.lang).map { t -> U(t, if (item.lang == Lang.YUE) pron.pronounce(t)?.firstOrNull() else null) }
        val n = tgt.size; val m = hrd.size
        fun cost(a: U, b: U): Pair<Double, UnitStatus> = when {
            a.text == b.text -> 0.0 to UnitStatus.OK
            item.lang == Lang.YUE -> when {
                a.syl != null && b.syl != null && a.syl == b.syl -> 0.0 to UnitStatus.OK
                a.syl != null && b.syl != null && a.syl.sound == b.syl.sound -> 0.4 to UnitStatus.SLIP
                else -> 1.0 to UnitStatus.SUB
            }
            else -> if (a.text.length > 2 && seqSim(a.text.toList(), b.text.toList()) { x, y -> if (x == y) 0.0 else 1.0 } >= 0.75) 0.4 to UnitStatus.SLIP else 1.0 to UnitStatus.SUB
        }
        val d = Array(n + 1) { DoubleArray(m + 1) }
        for (i in 1..n) d[i][0] = i.toDouble()
        for (j in 1..m) d[0][j] = j.toDouble()
        for (i in 1..n) for (j in 1..m) d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost(tgt[i - 1], hrd[j - 1]).first)
        val out = ArrayList<ReadUnit>(); var ins = 0
        var i = n; var j = m
        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + cost(tgt[i - 1], hrd[j - 1]).first) {
                val (_, st) = cost(tgt[i - 1], hrd[j - 1]); out += ReadUnit(tgt[i - 1].text, st, hrd[j - 1].text); i--; j--
            } else if (i > 0 && d[i][j] == d[i - 1][j] + 1) { out += ReadUnit(tgt[i - 1].text, UnitStatus.OMITTED, null); i-- }
            else { ins++; j-- }
        }
        return ReadScore(out.reversed(), ins, m)
    }
}

/** How the reading sounded: speed and pauses, from the audio alone (valid even when the words could not be judged). */
class Fluency(val onsetMs: Long, val spanMs: Long, val pausesMs: List<Long>) {
    val pauses get() = pausesMs.size
    val pausedMs get() = pausesMs.sum()
    val longestPauseMs get() = pausesMs.maxOrNull() ?: 0L
    /** Units (characters or words) per minute over the whole reading, pauses included. Null if nothing to measure. */
    fun unitsPerMin(units: Int): Double? = if (spanMs < 300 || units == 0) null else units * 60000.0 / spanMs
    /** Speed while actually speaking (pauses taken out). */
    fun articulationPerMin(units: Int): Double? = (spanMs - pausedMs).let { if (it < 300 || units == 0) null else units * 60000.0 / it }

    companion object {
        /** A silence this long inside the reading counts as a hesitation. */
        const val PAUSE_MS = 400
        fun measure(a: Audio, lim: AudioLimits = AudioLimits()): Fluency {
            val (sp, _) = AudioAnalyzer.speechFrames(AudioAnalyzer.frameDb(a, lim.frameMs), lim)
            val first = sp.indexOfFirst { it }; val last = sp.indexOfLast { it }
            if (first < 0) return Fluency(0, 0, emptyList())
            val gaps = ArrayList<Long>(); var run = 0
            for (k in first..last) { if (sp[k]) { if (run * lim.frameMs >= PAUSE_MS) gaps += run.toLong() * lim.frameMs; run = 0 } else run++ }
            return Fluency(first.toLong() * lim.frameMs, (last - first + 1).toLong() * lim.frameMs, gaps)
        }
    }
}

enum class ReadRoute {
    /** Words were judged automatically with enough confidence. */
    SCORED,
    /** Could not tell: play the model, let the person (or the carer) say how it went. Fluency is still measured. */
    SELF_RATE,
    RETRY, NO_SPEECH,
}

class ReadPolicy(val scoredMin: Double = 0.6, val agreeFactor: Double = 1.0, val singleFactor: Double = 0.85, val disagreeFactor: Double = 0.5,
                 /** Two passes agree when their accuracies differ by at most this much. */
                 val agreeWithin: Double = 0.15)

class ReadOutcome(
    val route: ReadRoute, val transcript: String, val score: ReadScore?, val fluency: Fluency, val confidence: Double,
    val audio: AudioReport, val agreement: Agreement = Agreement.SINGLE, val reason: String = "",
) {
    /** Units per minute counting what was actually read (heard), pauses included; null when words were not judged. */
    val unitsPerMin: Double? get() = score?.let { fluency.unitsPerMin(it.heardUnits) }
}

/** Judges a reading: audio gate, two recogniser passes, alignment with the written text, fluency. Fails safe to self-rating. */
class ReadAloudJudge(private val scorer: SpeechScorer, private val pron: CharPron, private val policy: ReadPolicy = ReadPolicy(), private val limits: AudioLimits = AudioLimits()) {
    fun judge(audio: Audio, item: ReadItem): ReadOutcome {
        val report = AudioAnalyzer.analyze(audio, limits)
        val fl = Fluency.measure(audio, limits)
        fun early(r: ReadRoute, why: String) = ReadOutcome(r, "", null, fl, 0.0, report, reason = why)
        when (report.issue) {
            AudioIssue.SILENT -> return early(ReadRoute.NO_SPEECH, "no speech")
            AudioIssue.NONE -> {}
            else -> return early(ReadRoute.RETRY, report.issue.name.lowercase())
        }
        val hyp = scorer.recognise(AudioAnalyzer.trim(audio, lim = limits).toPcm16(), item.lang, listOfNotNull(item.text, item.spoken?.text))
        val passes = hyp.nBest.ifEmpty { listOf(hyp.text) }
        val scores = passes.map { ReadAligner.alignEither(item, it, pron) }
        val first = scores.first()
        if (passes.first().isBlank() || first.heardUnits == 0) return ReadOutcome(ReadRoute.SELF_RATE, "", null, fl, 0.0, report, reason = "speech heard but nothing recognised")
        val agreement = when {
            scores.size < 2 -> Agreement.SINGLE
            scores.all { kotlin.math.abs(it.accuracy - first.accuracy) <= policy.agreeWithin } -> Agreement.AGREE
            else -> Agreement.DISAGREE
        }
        val factor = when (agreement) { Agreement.AGREE -> policy.agreeFactor; Agreement.SINGLE -> policy.singleFactor; Agreement.DISAGREE -> policy.disagreeFactor }
        val conf = (report.quality * factor * (hyp.confidence?.let { 0.5 + 0.5 * it } ?: 1.0)).coerceIn(0.0, 1.0)
        return if (conf >= policy.scoredMin) ReadOutcome(ReadRoute.SCORED, hyp.text, first, fl, conf, report, agreement, "scored")
        else ReadOutcome(ReadRoute.SELF_RATE, hyp.text, null, fl, conf, report, agreement, "confidence ${(conf * 100).toInt() / 100.0} too low to judge the words")
    }
}

enum class ReadRating { EASY, OK, HARD }

/**
 * A read-aloud session. Items are picked by length to match how it is going: two good readings in a row go one step longer, two weak ones one step shorter.
 * Logs one JSON line per item (type "read"): accuracy, fluency and how it was rated, for Progress.reading and the carer's charts.
 */
class ReadEngine(
    pool: List<ReadItem>, val lang: Lang, startLevel: Int = 0, private val maxItems: Int = 8, seed: Int = 1,
    private val clock: () -> Long = { 0L }, val sessionId: String = "read",
    /** A carer is sitting with the person (Read together): logged on every line, whoever judged it (the phone or the carer). */
    private val carerPresent: Boolean = false,
) {
    private val rng = kotlin.random.Random(seed)
    private val pool = pool.filter { it.lang == lang }
    private val used = HashSet<String>()
    private val events = mutableListOf<String>()
    private var drained = 0; private var good = 0; private var weak = 0
    private var shownAt = clock()
    private var cur: ReadItem? = null
    var level = startLevel.coerceIn(0, 3); private set
    var done = 0; private set
    var stopped = false; private set
    val total get() = minOf(maxItems, this.pool.size)
    val finished get() = stopped || done >= total

    private fun size(i: ReadItem) = ReadAligner.targetUnits(i, CharPron.EMPTY).size
    private fun bucket(i: ReadItem) = when (size(i)) { in 0..2 -> 0; in 3..4 -> 1; in 5..7 -> 2; else -> 3 }

    fun current(): ReadItem? {
        if (finished) return null
        cur?.let { return it }
        val left = pool.filter { it.id !in used }
        val pick = left.filter { bucket(it) == level }.ifEmpty { left.sortedBy { kotlin.math.abs(bucket(it) - level) }.let { s -> s.filter { bucket(it) == bucket(s.first()) } } }
        return pick[rng.nextInt(pick.size)].also { cur = it; used += it.id; shownAt = clock() }
    }

    /** Record an automatically judged reading. */
    fun record(o: ReadOutcome, source: InputSource = InputSource.ASR) {
        val item = cur ?: return
        val s = o.score
        val acc = s?.accuracy
        log(item, o, acc, source, null, false)
        finish(acc)
    }

    /**
     * Record a reading that was rated by the person or the carer instead (route SELF_RATE, no speech model, or a carer-led session).
     * Logged with accuracy null: a rating is not a measurement and must never be averaged with measured accuracy. Only [rating] and [credit] are kept.
     */
    fun recordRated(o: ReadOutcome?, rating: ReadRating, source: InputSource = InputSource.SELF) {
        val item = cur ?: return
        log(item, o, null, source, rating, false)
        finish(when (rating) { ReadRating.EASY -> 0.95; ReadRating.OK -> 0.7; ReadRating.HARD -> 0.3 })
    }

    /** The person moved on after an unusable recording. Logged as skipped (no accuracy, no rating, no fluency) and does not change the level. */
    fun skip() {
        val item = cur ?: return
        log(item, null, null, InputSource.ASR, null, true)
        finish(null)
    }

    private fun finish(acc: Double?) {
        if (acc != null) { if (acc >= 0.8) { good++; weak = 0 } else if (acc < 0.5) { weak++; good = 0 } else { good = 0; weak = 0 } }
        if (good >= 2) { level = minOf(3, level + 1); good = 0 }
        if (weak >= 2) { level = maxOf(0, level - 1); weak = 0 }
        done++; cur = null
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
    private fun f(d: Double?) = d?.let { (kotlin.math.round(it * 100) / 100.0).toString() } ?: "null"
    private fun log(item: ReadItem, o: ReadOutcome?, acc: Double?, source: InputSource, rating: ReadRating?, skipped: Boolean) {
        val s = o?.score; val fl = o?.fluency
        val credit = when { rating != null -> when (rating) { ReadRating.EASY -> "FULL"; ReadRating.OK -> "NEAR"; ReadRating.HARD -> "NONE" }; acc == null -> ""; acc >= 0.9 -> "FULL"; acc >= 0.6 -> "NEAR"; else -> "NONE" }
        events += "{\"type\":\"read\",\"session\":\"$sessionId\",\"at\":${clock()},\"concept\":\"${esc(item.id)}\",\"lang\":\"$lang\",\"text\":\"${esc(item.text)}\"," +
            "\"units\":${s?.n ?: ReadAligner.targetUnits(item, CharPron.EMPTY).size},\"ok\":${s?.ok ?: "null"},\"slip\":${s?.slip ?: "null"},\"sub\":${s?.sub ?: "null"},\"omit\":${s?.omitted ?: "null"},\"ins\":${s?.insertions ?: "null"}," +
            "\"accuracy\":${f(acc)},\"credit\":\"$credit\",\"source\":\"$source\",\"rating\":${rating?.let { "\"$it\"" } ?: "null"},\"skipped\":$skipped,\"confidence\":${f(o?.confidence)}," +
            "\"unitsPerMin\":${f(o?.unitsPerMin)},\"pauses\":${fl?.pauses ?: "null"},\"pauseMs\":${fl?.pausedMs ?: "null"},\"longestPauseMs\":${fl?.longestPauseMs ?: "null"},\"onsetMs\":${fl?.onsetMs ?: "null"}," +
            "\"level\":$level,\"latencyMs\":${clock() - shownAt},\"carerPresent\":$carerPresent}"
    }

    fun stop() { stopped = true }
    fun drainLog(): List<String> = events.drop(drained).also { drained = events.size }
}
