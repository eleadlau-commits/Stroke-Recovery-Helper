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

/** What the carer taps. The carer's word is final and is always recorded as carer-rated. */
enum class Verdict { RIGHT, CLOSE, NOT_YET, NO_ANSWER }

class Attempt(
    val id: Int, val conceptId: String, val lang: Lang, val at: Long, val stage: SupportStage,
    val source: InputSource, val text: String?, val jyutping: String?, val verdict: Verdict?,
    var errorClass: ErrorClass, var credit: Credit, val cuesUsed: Int, val latencyMs: Long, var rating: Rating?,
    val classifierSuggested: ErrorClass?, var carerOverrode: Boolean = false,
)

/** What the patient sees. Lines only; the UI decides the layout. Never contains a "wrong" message. */
class Prompt(val conceptId: String, val picture: String, val stage: SupportStage, val title: String, val lines: List<String>, val cue: Cue)

class Summary(val total: Int, val full: Int, val near: Int, val practise: List<String>, val tiredPressed: Boolean, val stoppedEarly: Boolean)

/**
 * One practice session, pure Kotlin so it is tested on the JVM and reused by Android and iOS. Round structure:
 * each word is first shown errorless (say it with me), then asked later as naming with a cue ladder.
 * Missed words come back a few items later. Tired or Stop ends the session without losing anything.
 */
class SessionEngine(
    private val clf: Classifier, private val lex: Lexicon, items: List<String>,
    val settings: Settings = Settings(), private val clock: () -> Long = { 0L },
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

    init {
        // E1 E2 N1 E3 N2 E4 N3 ... : errorless first, then retrieval two items later.
        items.forEachIndexed { i, id ->
            queue.add(Entry(id, SupportStage.ERRORLESS))
            if (i >= 1) queue.add(Entry(items[i - 1], SupportStage.CUED))
        }
        items.lastOrNull()?.let { queue.add(Entry(it, SupportStage.CUED)) }
    }

    val attempts: List<Attempt> get() = log
    val finished: Boolean get() = queue.isEmpty() || tired || stopped || overTime()
    private fun overTime() = clock() - startedAt >= settings.sessionMinutes * 60_000L && log.isNotEmpty()

    fun current(): Prompt? {
        if (finished) return null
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
    fun giveCue() { cues = minOf(cues + 1, Policy.ladder(settings.targetLang).lastIndex) }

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
    fun record(verdict: Verdict, suggestion: Result? = null, text: String? = null, jyutping: String? = null): String {
        val e = queue.removeFirst()
        val (cls, credit) = when (verdict) {
            Verdict.RIGHT -> ErrorClass.CORRECT to Credit.FULL
            Verdict.CLOSE -> (suggestion?.primary?.takeIf { it != ErrorClass.CORRECT && it != ErrorClass.NO_RESPONSE } ?: ErrorClass.UNRESOLVED) to Credit.NEAR
            Verdict.NOT_YET -> (suggestion?.primary?.takeIf { it != ErrorClass.CORRECT && it != ErrorClass.NO_RESPONSE } ?: ErrorClass.UNRESOLVED) to Credit.NONE
            Verdict.NO_ANSWER -> ErrorClass.NO_RESPONSE to Credit.NONE
        }
        val latency = clock() - shownAt
        val res = Result(cls, credit, 1.0, needsConfirmation = false)
        val rating = if (e.stage == SupportStage.ERRORLESS) null else Policy.rating(res, cues, latency, e.stage)
        log += Attempt(nextId++, e.conceptId, settings.targetLang, clock(), e.stage, InputSource.CARER, text, jyutping, verdict, cls, credit, cues, latency, rating,
            suggestion?.primary, carerOverrode = suggestion != null && suggestion.credit != credit)
        if (rating == Rating.AGAIN) queue.add(minOf(3, queue.size), Entry(e.conceptId, SupportStage.CUED))
        cues = 0; shownAt = clock()
        return when {
            e.stage == SupportStage.ERRORLESS -> "praise"
            credit == Credit.FULL -> "praise"
            credit == Credit.NEAR -> "encourage"
            else -> "together"
        }
    }

    /** Carer corrects the label of an earlier attempt. */
    fun override(attemptId: Int, errorClass: ErrorClass, credit: Credit) {
        log.firstOrNull { it.id == attemptId }?.let { it.errorClass = errorClass; it.credit = credit; it.carerOverrode = true }
    }

    fun tired() { tired = true }
    fun stop() { stopped = true }

    fun summary(): Summary {
        val naming = log.filter { it.stage != SupportStage.ERRORLESS }
        return Summary(
            naming.size, naming.count { it.credit == Credit.FULL }, naming.count { it.credit == Credit.NEAR },
            naming.filter { it.credit == Credit.NONE }.map { it.conceptId }.distinct(), tired, stopped && !queue.isEmpty(),
        )
    }

    /** One JSON object per line: the append-only log the SLT can read. No libraries, so it works on every platform. */
    fun exportJsonLines(): String = log.joinToString("\n") { a ->
        fun q(s: String?) = if (s == null) "null" else "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        "{\"id\":${a.id},\"concept\":${q(a.conceptId)},\"lang\":\"${a.lang}\",\"at\":${a.at},\"stage\":\"${a.stage}\",\"source\":\"${a.source}\"," +
            "\"text\":${q(a.text)},\"jyutping\":${q(a.jyutping)},\"verdict\":${q(a.verdict?.name)},\"class\":\"${a.errorClass}\",\"credit\":\"${a.credit}\"," +
            "\"cues\":${a.cuesUsed},\"latencyMs\":${a.latencyMs},\"rating\":${q(a.rating?.name)},\"classifierSuggested\":${q(a.classifierSuggested?.name)},\"carerOverrode\":${a.carerOverrode}}"
    }
}
