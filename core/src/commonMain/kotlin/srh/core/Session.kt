package srh.core

/** Provisional settings. Hand defaults to EITHER: controls are full width at the bottom so they work with one hand on either side. */
enum class Hand { EITHER, LEFT, RIGHT }

class Settings(
    val targetLang: Lang = Lang.YUE,
    val cueLang: Lang = Lang.YUE,
    val uiLang: Lang = Lang.YUE,
    val hand: Hand = Hand.EITHER,
    val sessionMinutes: Int = 15,
    val strictLanguage: Boolean = false,
)

/** TRAIN: errorless then cued naming. REPEAT: listen and repeat only. BASELINE and PROBE: no cues, no model, no re-ask, never scheduled (a measurement, not practice). */
enum class SessionMode { TRAIN, REPEAT, BASELINE, PROBE }

/** Self-rating by the person after "Show me" (logged as SELF, never mixed up with carer verdicts). */
enum class SelfRating { GOT_IT, NEARLY, NOT_YET }

/** What the carer taps. The carer's word is final and is always recorded as carer-rated. */
enum class Verdict { RIGHT, CLOSE, NOT_YET, NO_ANSWER }

class Attempt(
    val id: Int, val conceptId: String, val lang: Lang, val at: Long, val stage: SupportStage,
    val source: InputSource, val text: String?, val jyutping: String?, val verdict: Verdict?,
    var errorClass: ErrorClass, var credit: Credit, val cuesUsed: Int, val latencyMs: Long, var rating: Rating?,
    val classifierSuggested: ErrorClass?, var carerOverrode: Boolean = false, val mode: SessionMode = SessionMode.TRAIN,
    /** The step of the cue ladder in force when answered, and the strongest help given (schema v2). */
    val cueLevel: Cue = Cue.NONE, val assist: Assist = Assist.NONE, val carerPresent: Boolean = false,
    /** What the classifier matched the response to (another concept for a substitution), and whether it was a real word. For the carer maps. */
    val matched: String? = null, val realWord: Boolean? = null,
)

/** What the patient sees. Lines only; the UI decides the layout. Never contains a "wrong" message. */
class Prompt(val conceptId: String, val picture: String, val stage: SupportStage, val title: String, val lines: List<String>, val cue: Cue, val modelOnly: Boolean = false)

class Summary(val total: Int, val full: Int, val near: Int, val practise: List<String>, val tiredPressed: Boolean, val stoppedEarly: Boolean)

/**
 * One practice session, pure Kotlin so it is tested on the JVM and reused by Android and iOS. Round structure:
 * each word is first shown errorless (say it with me), then asked later as naming with a cue ladder.
 * Missed words come back a few items later. Tired or Stop ends the session without losing anything.
 */
class SessionEngine(
    private val clf: Classifier, private val lex: Lexicon, items: List<String>,
    val settings: Settings = Settings(), private val clock: () -> Long = { 0L }, val sessionId: String = "session",
    val mode: SessionMode = SessionMode.TRAIN,
    /** Words the person already names reliably: asked straight away (no errorless copy first). Level goes up word by word. */
    private val skipErrorless: Set<String> = emptySet(),
    /** A carer is at the screen (Together mode, or "Carer present" on). Logged on every attempt. */
    private val carerPresent: Boolean = false,
) {
    private class Entry(val conceptId: String, val stage: SupportStage)
    private val queue = ArrayDeque<Entry>()
    private val log = mutableListOf<Attempt>()
    private var shownAt = clock()
    private val startedAt = clock()
    private var cues = 0
    private var tired = false
    private var stopped = false
    private var nextId = 1
    private val reasked = mutableSetOf<String>()
    private var missesInRow = 0
    private var ended = false
    private var modelFor: String? = null
    private val events = mutableListOf<String>()
    private var drained = 0

    init {
        when (mode) {
            SessionMode.REPEAT -> items.forEach { queue.add(Entry(it, SupportStage.ERRORLESS)) }
            SessionMode.BASELINE, SessionMode.PROBE -> items.forEach { queue.add(Entry(it, SupportStage.CUED)) }
            SessionMode.TRAIN -> {
            // Secure words first, straight to naming; new or shaky words: E1 E2 N1 E3 N2 E4 N3 ... errorless first, then retrieval two items later.
            val known = items.filter { it in skipErrorless }; val fresh = items.filter { it !in skipErrorless }
            known.forEach { queue.add(Entry(it, SupportStage.CUED)) }
            fresh.forEachIndexed { i, id ->
                queue.add(Entry(id, SupportStage.ERRORLESS))
                if (i >= 1) queue.add(Entry(fresh[i - 1], SupportStage.CUED))
            }
            fresh.lastOrNull()?.let { queue.add(Entry(it, SupportStage.CUED)) }
            }
        }
    }

    val attempts: List<Attempt> get() = log
    val finished: Boolean get() = tired || stopped || (modelFor == null && (queue.isEmpty() || ended || overTime()))
    private fun overTime() = clock() - startedAt >= settings.sessionMinutes * 60_000L && log.isNotEmpty()

    fun current(): Prompt? {
        if (finished) return null
        modelFor?.let { id ->
            val t = lex.lexemeFor(id, settings.targetLang) ?: return null
            // After a miss the answer is shown with the picture, never left hanging (errorless principle).
            return Prompt(id, TextBank.picture(id), SupportStage.ERRORLESS, TextBank.ui("prompt.copy", settings.uiLang), listOfNotNull(t.canonical, t.forms.firstNotNullOfOrNull { it.jyutping }), Cue.MODEL, modelOnly = true)
        }
        val e = queue.first()
        val t = lex.lexemeFor(e.conceptId, settings.targetLang) ?: return null
        val cl = settings.cueLang
        val word = t.canonical
        val jp = t.forms.firstNotNullOfOrNull { it.jyutping }
        if (e.stage == SupportStage.ERRORLESS) {
            return Prompt(e.conceptId, TextBank.picture(e.conceptId), e.stage, TextBank.ui("prompt.copy", settings.uiLang), listOfNotNull(word, jp), Cue.MODEL)
        }
        val cue = Policy.ladder(settings.targetLang).let { it[minOf(cues, it.lastIndex)] }
        val cat = lex.concept(e.conceptId).category
        val lines = when (cue) {
            Cue.NONE -> emptyList()
            Cue.SEMANTIC -> listOf(TextBank.category(cat, cl))
            Cue.CARRIER_PHRASE -> listOf(TextBank.ui(if (cat == "food") "cue.carrier.food" else "cue.carrier.other", cl))
            Cue.FIRST_SYLLABLE, Cue.FIRST_SOUND -> listOf(if (settings.targetLang == Lang.YUE) word.take(1) else word.take(1).uppercase() + "…")
            Cue.WRITTEN_FORM -> listOf(word)
            Cue.TONE -> listOfNotNull(jp)
            Cue.MODEL -> listOfNotNull(word, jp)
        }
        return Prompt(e.conceptId, TextBank.picture(e.conceptId), e.stage, TextBank.ui("prompt.name", settings.uiLang), lines, cue)
    }

    /** Patient or carer asks for a hint: next step of the cue ladder. */
    fun giveCue() { if (mode == SessionMode.BASELINE || mode == SessionMode.PROBE) return; cues = minOf(cues + 1, Policy.ladder(settings.targetLang).lastIndex) }

    /** Classifier suggestion for a typed or recognised answer. Shown to the carer only, never to the patient. */
    fun suggest(text: String?, jyutping: String?, source: InputSource = InputSource.CARER): Result? {
        val e = queue.firstOrNull() ?: return null
        return clf.classify(
            Task(e.conceptId, settings.targetLang),
            Response(text, jyutping, source = source, modality = Modality.SPEECH),
            Context(previous = log.filter { it.text != null }.map { Prior(norm(it.text!!), it.conceptId) }, strictLanguage = settings.strictLanguage),
        )
    }

    /** Record the carer's verdict (final), optionally with the classifier suggestion that was shown. Returns the feedback key for the patient. */
    fun record(verdict: Verdict, suggestion: Result? = null, text: String? = null, jyutping: String? = null, source: InputSource = InputSource.CARER): String {
        val e = queue.removeFirst()
        val (cls, credit) = when (verdict) {
            Verdict.RIGHT -> ErrorClass.CORRECT to Credit.FULL
            Verdict.CLOSE -> (suggestion?.primary?.takeIf { it != ErrorClass.CORRECT && it != ErrorClass.NO_RESPONSE } ?: ErrorClass.UNRESOLVED) to Credit.NEAR
            Verdict.NOT_YET -> (suggestion?.primary?.takeIf { it != ErrorClass.CORRECT && it != ErrorClass.NO_RESPONSE } ?: ErrorClass.UNRESOLVED) to Credit.NONE
            Verdict.NO_ANSWER -> ErrorClass.NO_RESPONSE to Credit.NONE
        }
        val latency = clock() - shownAt
        val ladder = Policy.ladder(settings.targetLang)
        val cueLevel = if (e.stage == SupportStage.ERRORLESS) Cue.MODEL else ladder[minOf(cues, ladder.lastIndex)]
        val assist = when {
            cueLevel == Cue.MODEL -> Assist.MODELLED
            cueLevel != Cue.NONE -> Assist.PROMPTED
            carerPresent || source == InputSource.CARER -> Assist.CARER_PRESENT
            else -> Assist.NONE
        }
        val res = Result(cls, credit, 1.0, needsConfirmation = false)
        val rating = if (e.stage == SupportStage.ERRORLESS || mode != SessionMode.TRAIN) null else Policy.rating(res, cues, latency, e.stage)
        log += Attempt(nextId++, e.conceptId, settings.targetLang, clock(), e.stage, source, text, jyutping, verdict, cls, credit, cues, latency, rating,
            suggestion?.primary, carerOverrode = suggestion != null && suggestion.credit != credit, mode = mode,
            cueLevel = cueLevel, assist = assist, carerPresent = carerPresent || source == InputSource.CARER,
            matched = suggestion?.matchedConceptId?.takeIf { it != e.conceptId }, realWord = suggestion?.flags?.realWord)
        events += attemptLine(log.last())
        if (e.stage != SupportStage.ERRORLESS && mode == SessionMode.TRAIN) {
            if (credit == Credit.NONE) {
                missesInRow++
                modelFor = e.conceptId
                // A missed word is asked at most once more per session; three misses in a row end the session.
                if (rating == Rating.AGAIN && reasked.add(e.conceptId)) queue.add(minOf(3, queue.size), Entry(e.conceptId, SupportStage.CUED))
                if (missesInRow == 2) log.lastOrNull { it.stage == SupportStage.CUED && it.credit == Credit.FULL && it.conceptId != e.conceptId }?.let { queue.addFirst(Entry(it.conceptId, SupportStage.CUED)) } // finish on an easy win
                if (missesInRow >= 3) ended = true
            } else missesInRow = 0
        }
        cues = 0; shownAt = clock()
        return when {
            e.stage == SupportStage.ERRORLESS -> "praise"
            credit == Credit.FULL -> "praise"
            credit == Credit.NEAR -> "encourage"
            else -> "together"
        }
    }

    /** Person's own rating after "Show me" (naming without a carer). Logged as SELF so it is never confused with a carer verdict. */
    fun recordSelf(r: SelfRating): String = record(when (r) { SelfRating.GOT_IT -> Verdict.RIGHT; SelfRating.NEARLY -> Verdict.CLOSE; SelfRating.NOT_YET -> Verdict.NOT_YET }, source = InputSource.SELF)

    /** "Next": leave the model screen after a miss, or complete an errorless "say it with me" item. No praise is shown. */
    fun advance() {
        if (modelFor != null) { modelFor = null; cues = 0; shownAt = clock(); return }
        if (queue.isNotEmpty()) record(Verdict.RIGHT)
    }

    /** Carer corrects the label of an earlier attempt. */
    fun override(attemptId: Int, errorClass: ErrorClass, credit: Credit) {
        log.firstOrNull { it.id == attemptId }?.let {
            it.errorClass = errorClass; it.credit = credit; it.carerOverrode = true
            events += "{\"type\":\"override\",\"session\":\"$sessionId\",\"id\":${it.id},\"at\":${clock()},\"class\":\"${errorClass.name}\",\"credit\":\"${credit.name}\"}"
        }
    }

    /** Lines added since the last call. Append them to the on-device log file: history is never overwritten. */
    fun drainLog(): List<String> = events.drop(drained).also { drained = events.size }

    fun tired() { tired = true }
    fun stop() { stopped = true }

    fun summary(): Summary {
        val naming = log.filter { it.stage != SupportStage.ERRORLESS }
        return Summary(
            naming.size, naming.count { it.credit == Credit.FULL }, naming.count { it.credit == Credit.NEAR },
            naming.filter { it.credit == Credit.NONE }.map { it.conceptId }.distinct(), tired, stopped && !queue.isEmpty(),
        )
    }

    private fun attemptLine(a: Attempt): String {
        fun q(s: String?) = if (s == null) "null" else "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        return "{\"type\":\"attempt\",\"session\":${q(sessionId)},\"id\":${a.id},\"concept\":${q(a.conceptId)},\"lang\":\"${a.lang}\",\"at\":${a.at},\"stage\":\"${a.stage}\",\"mode\":\"${a.mode}\",\"source\":\"${a.source}\"," +
            "\"text\":${q(a.text)},\"jyutping\":${q(a.jyutping)},\"verdict\":${q(a.verdict?.name)},\"class\":\"${a.errorClass}\",\"credit\":\"${a.credit}\"," +
            "\"cues\":${a.cuesUsed},\"latencyMs\":${a.latencyMs},\"rating\":${q(a.rating?.name)},\"classifierSuggested\":${q(a.classifierSuggested?.name)},\"carerOverrode\":${a.carerOverrode}," + TrialLog.common(a.cueLevel.name, a.assist, a.carerPresent) +
            (a.matched?.let { ",\"matched\":${q(it)}" } ?: "") + (a.realWord?.let { ",\"realWord\":$it" } ?: "") + "}"
    }

    /** This session's attempts as JSON lines with their current labels, for sharing with the SLT. */
    fun exportJsonLines(): String = log.joinToString("\n") { attemptLine(it) }
}
