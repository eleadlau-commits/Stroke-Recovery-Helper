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
    /** Steps of the self-cueing card the person used on this word (their own strategy, not an app cue). */
    val selfCues: Int = 0,
    /** Which questions of the self-cueing card they used (CueKind names, a CLUE with its key: "CLUE:order"), in order. */
    val selfCueKinds: List<String> = emptyList(),
    /**
     * A marker for help that the cue level alone does not show. [HINT_SOUND_ALIKE]: the person heard a sound-alike first-sound cue on this
     * try (杯: 好似「背」, the same syllable in another tone). A tone slip after it may be the cue's tone copied, not a tone deficit, so the
     * error profiles and maps count those apart.
     */
    val hint: String? = null,
)

/** [Attempt.hint] value (logged as "hint":"SOUND_ALIKE"). */
const val HINT_SOUND_ALIKE = "SOUND_ALIKE"

/** What the patient sees. Lines only; the UI decides the layout. Never contains a "wrong" message. */
/** [choices]: words to pick from when the cue is CHOICE (the target among close words). */
class Prompt(val conceptId: String, val picture: String, val stage: SupportStage, val title: String, val lines: List<String>, val cue: Cue, val modelOnly: Boolean = false, val choices: List<String> = emptyList())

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
    /** Feature and choice cue content per word (from the feature set); null leaves those steps out unless the word has its own features. */
    private val cueContent: (String) -> CueContent? = { null },
    /** Where each word starts on its ladder: one step below the strongest cue it needed last time, so help fades over sessions. */
    private val startCue: Map<String, Int> = emptyMap(),
    /** Spaced retrieval: a new word named right is asked again after this many other items, then after the next gap (expanding). Empty turns it off. */
    private val spacing: List<Int> = listOf(3, 6),
    /** Cross-language cue: the word in the other language as one step of the ladder (carer switch, for a person with a stronger language). */
    private val crossLanguage: Boolean = false,
    /** Check-ins: which word list and which version of it ([CheckSets.version]); logged on every attempt as "set". */
    private val checkSet: String? = null,
) {
    private val spaced = HashMap<String, Int>()
    private class Entry(val conceptId: String, val stage: SupportStage)
    private val queue = ArrayDeque<Entry>()
    private val log = mutableListOf<Attempt>()
    private var shownAt = clock()
    private val startedAt = clock()
    private var cues = 0
    private var selfCues = 0
    private val selfCueKinds = mutableListOf<String>()
    /** The person used a step of their self-cueing card (what group, what for, where, first sound). Not an app cue: no effect on the ladder. */
    fun selfCue(kind: String? = null) { if (queue.isNotEmpty()) { selfCues++; kind?.let { selfCueKinds += it } } }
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
    /** Items still to come (re-asks included), for progress dots: done = attempts.size, total = done + remaining. */
    val remaining: Int get() = if (finished) 0 else queue.size
    /** False at the last step of the cue ladder (or in measurement modes): the Hint button is then disabled. */
    fun canCue(): Boolean {
        if (mode == SessionMode.BASELINE || mode == SessionMode.PROBE || modelFor != null) return false
        val e = queue.firstOrNull() ?: return false
        return e.stage != SupportStage.ERRORLESS && idx(e.conceptId) < ladderFor(e.conceptId).lastIndex
    }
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
        val content = contentFor(e.conceptId)
        val cue = ladderFor(e.conceptId).let { it[minOf(idx(e.conceptId), it.lastIndex)] }
        val cat = lex.concept(e.conceptId).category
        val lines = when (cue) {
            Cue.NONE -> emptyList()
            Cue.SEMANTIC -> listOf(content?.group ?: TextBank.category(cat, cl))
            Cue.FEATURE_USE -> listOfNotNull(content?.use)
            Cue.FEATURE_PLACE -> listOfNotNull(content?.use, content?.place)
            Cue.FEATURE_CLUE -> listOfNotNull(content?.clue)
            Cue.CHOICE -> emptyList()
            Cue.OTHER_LANGUAGE -> listOfNotNull(content?.otherLanguage)
            Cue.CARRIER_PHRASE -> listOf(content?.carrier ?: TextBank.ui(if (cat == "food") "cue.carrier.food" else "cue.carrier.other", cl))
            Cue.FIRST_SYLLABLE, Cue.FIRST_SOUND -> listOf(ItemCues.firstSound(word, settings.targetLang, jp, carerPresent))
            Cue.WRITTEN_FORM -> listOf(word)
            Cue.TONE -> listOfNotNull(jp)
            Cue.MODEL -> listOfNotNull(word, jp)
        }
        return Prompt(e.conceptId, TextBank.picture(e.conceptId), e.stage, TextBank.ui("prompt.name", settings.uiLang), lines, cue,
            choices = if (cue == Cue.CHOICE) content?.choices ?: emptyList() else emptyList())
    }

    /**
     * Cue content for a word. Pack words: the checked item cues ([ItemCues]), with the word choices from [cueContent]; a cue with no
     * answer for the word stays null and its step is skipped. Other words (carer-added): the feature set, else the word's own features.
     */
    private fun contentFor(id: String): CueContent? {
        val other = if (crossLanguage) lex.lexemeFor(id, if (settings.targetLang == Lang.YUE) Lang.EN else Lang.YUE)?.canonical else null
        val base = baseContent(id) ?: if (other != null) CueContent(null, null, emptyList()) else null
        return if (other == null || base == null) base else CueContent(base.use, base.place, base.choices, other, base.group, base.clue, base.carrier, base.checked)
    }
    private val contentCache = HashMap<String, CueContent?>()
    private fun baseContent(id: String): CueContent? = contentCache.getOrPut(id) { computeContent(id) }
    private fun computeContent(id: String): CueContent? {
        val fromSet = cueContent(id)
        if (ItemCues.known(id)) {
            val cl = settings.cueLang
            fun c(k: CueKind) = ItemCues.get(id, k)?.of(cl)
            return CueContent(c(CueKind.USE), c(CueKind.PLACE), fromSet?.choices ?: emptyList(), group = c(CueKind.GROUP), clue = c(CueKind.CLUE), carrier = c(CueKind.CARRIER), checked = true)
        }
        if (fromSet != null) return fromSet
        val fs = runCatching { lex.concept(id).features }.getOrDefault(emptyList())
        fun f(k: FeatureKind) = fs.firstOrNull { it.kind == k }?.cues?.get(settings.cueLang)?.firstOrNull()
        return CueContent(f(FeatureKind.USE), f(FeatureKind.LOCATION), emptyList())
    }
    private fun ladderFor(id: String) = Policy.ladderFor(settings.targetLang, contentFor(id))
    /** No cues at all in measurement modes; otherwise the item's own start step plus the hints asked for now. */
    private fun idx(id: String) = if (mode == SessionMode.BASELINE || mode == SessionMode.PROBE) 0 else (startCue[id] ?: 0) + cues

    /**
     * True when this try showed the first-sound step as a sound-alike (杯: 好似「背」): the steps shown run from the word's start step to the
     * current one, and the first-sound step among them was a sound-alike (a one-character Cantonese word, no carer at the screen).
     */
    private fun heardSoundAlike(id: String): Boolean {
        if (mode == SessionMode.BASELINE || mode == SessionMode.PROBE || settings.targetLang != Lang.YUE) return false
        val ladder = ladderFor(id)
        val at = ladder.indexOfFirst { it == Cue.FIRST_SYLLABLE || it == Cue.FIRST_SOUND }
        if (at < 0 || at < (startCue[id] ?: 0) || at > idx(id)) return false
        val t = lex.lexemeFor(id, settings.targetLang) ?: return false
        return ItemCues.isSoundAlikeCue(ItemCues.firstSound(t.canonical, settings.targetLang, t.forms.firstNotNullOfOrNull { it.jyutping }, carerPresent))
    }

    /** Patient or carer asks for a hint: next step of the cue ladder. */
    fun giveCue() {
        if (mode == SessionMode.BASELINE || mode == SessionMode.PROBE) return
        val e = queue.firstOrNull() ?: return
        if (idx(e.conceptId) < ladderFor(e.conceptId).lastIndex) cues++
    }

    /** Reading route: the person chose to see the written word (jumps the ladder to WRITTEN_FORM). An app cue, logged as such. */
    fun readCue() {
        if (mode == SessionMode.BASELINE || mode == SessionMode.PROBE) return
        val e = queue.firstOrNull() ?: return
        val at = ladderFor(e.conceptId).indexOf(Cue.WRITTEN_FORM)
        if (at > idx(e.conceptId)) cues += at - idx(e.conceptId)
    }

    /**
     * "Show me": the answer is shown and heard. The attempt that follows (said after the model, by the microphone or a self-rating) is logged
     * as cued by the model (cue MODEL, assist MODELLED), never as unaided naming.
     */
    fun reveal() { if (mode != SessionMode.BASELINE && mode != SessionMode.PROBE && queue.isNotEmpty()) revealed = true }
    private var revealed = false

    /** CHOICE cue: the person picked a word. Right counts as recognition (logged with cue CHOICE), wrong goes to the model. */
    fun choose(word: String): String {
        val e = queue.firstOrNull() ?: return "together"
        val t = lex.lexemeFor(e.conceptId, settings.targetLang)?.canonical
        return record(if (word == t) Verdict.RIGHT else Verdict.NOT_YET, text = word, source = InputSource.CANDIDATE)
    }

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
        // A late answer after the session ended (a double tap, a slow recogniser) is dropped instead of crashing.
        val e = queue.removeFirstOrNull() ?: return "together"
        val (cls, credit) = when (verdict) {
            Verdict.RIGHT -> ErrorClass.CORRECT to Credit.FULL
            Verdict.CLOSE -> (suggestion?.primary?.takeIf { it != ErrorClass.CORRECT && it != ErrorClass.NO_RESPONSE } ?: ErrorClass.UNRESOLVED) to Credit.NEAR
            Verdict.NOT_YET -> (suggestion?.primary?.takeIf { it != ErrorClass.CORRECT && it != ErrorClass.NO_RESPONSE } ?: ErrorClass.UNRESOLVED) to Credit.NONE
            Verdict.NO_ANSWER -> ErrorClass.NO_RESPONSE to Credit.NONE
        }
        val latency = clock() - shownAt
        val ladder = ladderFor(e.conceptId)
        val cueLevel = if (e.stage == SupportStage.ERRORLESS || revealed) Cue.MODEL else ladder[minOf(idx(e.conceptId), ladder.lastIndex)]
        val assist = when {
            cueLevel == Cue.MODEL -> Assist.MODELLED
            cueLevel != Cue.NONE -> Assist.PROMPTED
            carerPresent || source == InputSource.CARER -> Assist.CARER_PRESENT
            else -> Assist.NONE
        }
        val hint = if (e.stage != SupportStage.ERRORLESS && heardSoundAlike(e.conceptId)) HINT_SOUND_ALIKE else null
        val res = Result(cls, credit, 1.0, needsConfirmation = false)
        val rating = if (e.stage == SupportStage.ERRORLESS || mode != SessionMode.TRAIN) null else Policy.rating(res, if (revealed) maxOf(3, idx(e.conceptId)) else idx(e.conceptId), latency, e.stage)   // said after the model: AGAIN
        log += Attempt(nextId++, e.conceptId, settings.targetLang, clock(), e.stage, source, text, jyutping, verdict, cls, credit, idx(e.conceptId), latency, rating,
            suggestion?.primary, carerOverrode = suggestion != null && suggestion.credit != credit, mode = mode,
            cueLevel = cueLevel, assist = assist, carerPresent = carerPresent || source == InputSource.CARER, selfCues = selfCues,
            matched = suggestion?.matchedConceptId?.takeIf { it != e.conceptId }, realWord = suggestion?.flags?.realWord, selfCueKinds = selfCueKinds.toList(), hint = hint)
        events += attemptLine(log.last())
        if (e.stage != SupportStage.ERRORLESS && mode == SessionMode.TRAIN) {
            if (credit == Credit.NONE) {
                missesInRow++
                modelFor = e.conceptId
                // A missed word is asked at most once more per session; three misses in a row end the session.
                if (rating == Rating.AGAIN && reasked.add(e.conceptId)) queue.add(minOf(3, queue.size), Entry(e.conceptId, SupportStage.CUED))
                if (missesInRow == 2) log.lastOrNull { it.stage == SupportStage.CUED && it.credit == Credit.FULL && it.conceptId != e.conceptId }?.let { queue.addFirst(Entry(it.conceptId, SupportStage.CUED)) } // finish on an easy win
                if (missesInRow >= 3) ended = true
            } else {
                missesInRow = 0
                // expanding re-asks for words still being learnt (not for words already secure), one per gap, never after the session ended
                val n = spaced[e.conceptId] ?: 0
                if (credit == Credit.FULL && e.conceptId !in skipErrorless && n < spacing.size && !ended) {
                    spaced[e.conceptId] = n + 1
                    queue.add(minOf(spacing[n], queue.size), Entry(e.conceptId, SupportStage.CUED))
                }
            }
        }
        cues = 0; selfCues = 0; selfCueKinds.clear(); shownAt = clock(); revealed = false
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
        if (modelFor != null) { modelFor = null; cues = 0; revealed = false; shownAt = clock(); return }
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

    companion object {
        /**
         * Start step per word for a language, from the log: one step below the cue the word needed at its last cued naming attempt
         * (training only; baseline and probe attempts never count). Help fades over sessions; a word that needed nothing starts clean.
         */
        /** Words named right with the self-cueing card and no app cue: drives the card's fading (full card, then icons, then hidden). */
        fun selfCuedWins(lines: List<String>, lang: Lang): Int = lines.count { l ->
            l.contains("\"type\":\"attempt\"") && l.contains("\"lang\":\"${lang.name}\"") && l.contains("\"credit\":\"FULL\"") && l.contains("\"cues\":0,") &&
                Regex("\"selfCues\":(\\d+)").find(l)?.groupValues?.get(1)?.toIntOrNull()?.let { it > 0 } == true
        }
        /** 0 full card (icons and words), 1 icons only, 2 hidden behind a small button. */
        fun selfCueStage(wins: Int) = when { wins < 5 -> 0; wins < 15 -> 1; else -> 2 }

        fun startCues(lines: List<String>, lang: Lang): Map<String, Int> {
            fun f(l: String, k: String) = Regex("\"$k\":\"?([^\",}]*)").find(l)?.groupValues?.get(1)
            val out = HashMap<String, Int>()
            for (l in lines) {
                if (!l.contains("\"type\":\"attempt\"") || f(l, "lang") != lang.name || f(l, "stage") != "CUED" || f(l, "mode") != "TRAIN") continue
                val c = f(l, "concept") ?: continue; val n = f(l, "cues")?.toIntOrNull() ?: continue
                out[c] = (n - 1).coerceAtLeast(0)
            }
            return out
        }
    }

    private fun attemptLine(a: Attempt): String {
        fun q(s: String?) = if (s == null) "null" else "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        return "{\"type\":\"attempt\",\"session\":${q(sessionId)},\"id\":${a.id},\"concept\":${q(a.conceptId)},\"lang\":\"${a.lang}\",\"at\":${a.at},\"stage\":\"${a.stage}\",\"mode\":\"${a.mode}\",\"source\":\"${a.source}\"," +
            "\"text\":${q(a.text)},\"jyutping\":${q(a.jyutping)},\"verdict\":${q(a.verdict?.name)},\"class\":\"${a.errorClass}\",\"credit\":\"${a.credit}\"," +
            "\"cues\":${a.cuesUsed},\"selfCues\":${a.selfCues},${a.hint?.let { "\"hint\":${q(it)}," } ?: ""}${if (a.selfCueKinds.isEmpty()) "" else "\"selfCueKinds\":[" + a.selfCueKinds.joinToString(",") { q(it) } + "],"}\"intrusion\":${a.errorClass == ErrorClass.TRANSLATION_EQUIVALENT || a.classifierSuggested == ErrorClass.TRANSLATION_EQUIVALENT},\"latencyMs\":${a.latencyMs},\"rating\":${q(a.rating?.name)},\"classifierSuggested\":${q(a.classifierSuggested?.name)},\"carerOverrode\":${a.carerOverrode}," + TrialLog.common(a.cueLevel.name, a.assist, a.carerPresent) +
            (a.matched?.let { ",\"matched\":${q(it)}" } ?: "") + (a.realWord?.let { ",\"realWord\":$it" } ?: "") + (checkSet?.let { ",\"set\":${q(it)}" } ?: "") + "}"
    }

    /** This session's attempts as JSON lines with their current labels, for sharing with the SLT. */
    fun exportJsonLines(): String = log.joinToString("\n") { attemptLine(it) }
}
