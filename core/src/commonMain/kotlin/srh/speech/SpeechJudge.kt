package srh.speech

import srh.core.*

/** What the app should do with a spoken attempt. */
enum class Route {
    /** Clearly the target. Record as right, no carer needed. */
    ACCEPT,
    /** Clearly close to the target (a syllable or a sound off). Record as close; show and play the model. */
    CLOSE,
    /** Clearly something else. Record as not yet, show the picture and word, play the model. */
    MISS,
    /** Cannot tell. Play the model and let the person (or carer) say whether they got it. Never counted as wrong automatically. */
    SELF_RATE,
    /** The recording was unusable (too quiet, clipped, noisy). Ask again; does not count as an attempt. */
    RETRY,
    /** Nothing was said. */
    NO_SPEECH,
}

/** Provisional thresholds, in one place like [Rulings]. Tune on recordings from the patient's phone and room (see docs/speech.md). */
class SpeechPolicy(
    /** Minimum overall confidence to accept without anyone checking. */
    val acceptMin: Double = 0.7,
    /** Minimum overall confidence to call a miss without anyone checking. Higher: a wrong "not yet" discourages. */
    val missMin: Double = 0.8,
    val closeMin: Double = 0.6,
    /** A transcript this far from the target (similarity) and unlike every close word is a clear miss only if the engine passes agreed. */
    val clearMissBelow: Double = 0.35,
    /** Confidence multipliers for how the recogniser passes related. */
    val agreeFactor: Double = 1.0, val singleFactor: Double = 0.85, val disagreeFactor: Double = 0.55,
    /** Retry on a bad recording at most this often before falling back to self-rating (the UI counts). */
    val maxRetries: Int = 1,
)

class SpeechOutcome(
    val route: Route,
    val transcript: String,
    /** Jyutping of the transcript for Cantonese tasks (derived from the characters), else null. */
    val jyutping: String?,
    /** 0..1, how far the route can be trusted. Low means a person should decide. */
    val confidence: Double,
    /** 0..1 how close the transcript is to the target. */
    val targetSim: Double,
    /** The classifier's verdict on the transcript, for the carer's detail view. Null when there was no usable transcript. */
    val classifier: Result?,
    val audio: AudioReport,
    val syllables: List<SylCheck>? = null,
    /** Different word the transcript matched exactly, if any (concept id). */
    val heardConceptId: String? = null,
    val agreement: Agreement = Agreement.SINGLE,
    val reason: String = "",
) {
    /** The verdict to record with SessionEngine.record(..., source = InputSource.ASR), or null if a person must decide. */
    val verdict: Verdict? get() = when (route) {
        Route.ACCEPT -> Verdict.RIGHT
        Route.CLOSE -> Verdict.CLOSE
        Route.MISS -> Verdict.NOT_YET
        Route.NO_SPEECH -> Verdict.NO_ANSWER
        Route.SELF_RATE, Route.RETRY -> null
    }
}

enum class Agreement { AGREE, SINGLE, DISAGREE }

/**
 * Turns a recording into a decision. Order of checks: audio quality, then recogniser passes (do they agree?), then target verification
 * against the closed word set, then the existing [Classifier] for the error type. Fails safe: anything uncertain goes to [Route.SELF_RATE],
 * and a speech engine that "corrects" a slip into the right word cannot produce a false MISS, only (rarely) a false ACCEPT, which is why
 * ACCEPT needs a clean recording and every pass to agree.
 */
class SpeechJudge(
    private val lex: Lexicon,
    private val scorer: SpeechScorer,
    private val pron: CharPron,
    private val policy: SpeechPolicy = SpeechPolicy(),
    private val rulings: Rulings = Rulings.PROVISIONAL,
    private val limits: AudioLimits = AudioLimits(),
) {
    private val clf = Classifier(lex, rulings)
    private val verifier = TargetVerifier(lex, pron, clf)

    /** [scope]: concept ids in play this session (target's competitors). Null = every word in the lexicon. */
    fun judge(audio: Audio, task: Task, ctx: Context = Context(), scope: Set<String>? = null): SpeechOutcome {
        val report = AudioAnalyzer.analyze(audio, limits)
        fun early(route: Route, why: String) = SpeechOutcome(route, "", null, 0.0, 0.0, null, report, reason = why)
        when (report.issue) {
            AudioIssue.SILENT -> return early(Route.NO_SPEECH, "no speech in the recording")
            AudioIssue.TOO_SHORT -> return early(Route.RETRY, "too short")
            AudioIssue.TOO_QUIET, AudioIssue.CLIPPED, AudioIssue.NOISY -> return early(Route.RETRY, report.issue.name.lowercase())
            AudioIssue.NONE -> {}
        }
        val trimmed = AudioAnalyzer.trim(audio, lim = limits)
        val expected = (scope ?: setOf(task.conceptId)).mapNotNull { lex.lexemeFor(it, task.lang)?.canonical }
        val hyp = scorer.recognise(trimmed.toPcm16(), task.lang, expected)
        val transcript = hyp.text.trim()
        if (norm(transcript).isEmpty()) return SpeechOutcome(Route.SELF_RATE, "", null, 0.0, 0.0, null, report, reason = "speech heard but nothing recognised")

        val v = verifier.verify(transcript, task, scope)
        val jp = v.heard?.joinToString(" ") { it.sound + it.tone }
        val resp = Response(text = transcript, jyutping = jp.takeIf { task.lang == Lang.YUE }, source = InputSource.ASR, modality = Modality.SPEECH)
        val result = clf.classify(task, resp, ctx)

        // Do the decoding passes agree with each other?
        val passes = hyp.nBest.ifEmpty { listOf(transcript) }
        val keys = passes.map { key(verifier.verify(it, task, scope), it) }
        val agreement = when {
            passes.size < 2 -> Agreement.SINGLE
            keys.all { it == keys.first() } -> Agreement.AGREE
            else -> Agreement.DISAGREE
        }
        val factor = when (agreement) { Agreement.AGREE -> policy.agreeFactor; Agreement.SINGLE -> policy.singleFactor; Agreement.DISAGREE -> policy.disagreeFactor }
        val confidence = (report.quality * factor * (hyp.confidence?.let { 0.5 + 0.5 * it } ?: 1.0)).coerceIn(0.0, 1.0)

        val heardOther = v.bestOther?.takeIf { it.exact }?.conceptId
        fun out(route: Route, why: String) = SpeechOutcome(route, transcript, jp.takeIf { task.lang == Lang.YUE }, confidence, v.targetSim, result, report, v.syllables, heardOther, agreement, why)

        return when {
            v.exact && result.credit == Credit.FULL && !result.ambiguous && confidence >= policy.acceptMin -> out(Route.ACCEPT, "exact match, clean audio")
            v.exact && result.credit == Credit.FULL -> out(Route.SELF_RATE, "matches the target but confidence ${fmt(confidence)} is low")
            result.credit == Credit.NEAR && (v.targetSim >= rulings.phonologicalMin || result.primary == ErrorClass.PARTIAL_WORD) && agreement != Agreement.DISAGREE && confidence >= policy.closeMin ->
                out(Route.CLOSE, "close to the target (${result.primary})")
            heardOther != null && result.credit == Credit.NONE && !result.ambiguous && confidence >= policy.missMin ->
                out(Route.MISS, "clearly a different word")
            v.targetSim < policy.clearMissBelow && agreement == Agreement.AGREE && confidence >= policy.missMin && v.bestOther?.sim?.let { it < 0.8 } != false ->
                out(Route.MISS, "unlike the target")
            else -> out(Route.SELF_RATE, "not sure")
        }
    }

    private fun key(v: Verification, raw: String) = if (v.exact) "TARGET" else v.heard?.let { Jyutping.key(it) } ?: norm(raw)
    private fun fmt(d: Double) = ((d * 100).toInt() / 100.0).toString()
}
