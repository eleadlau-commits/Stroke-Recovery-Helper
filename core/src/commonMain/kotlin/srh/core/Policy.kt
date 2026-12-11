package srh.core

/** Cue ladder, next-support choice and scheduler rating. Rules, not an LLM: predictable and safe for vulnerable users. */

/** New kinds go at the end so stored names and order of the older ones never change. CHOICE turns naming into recognition and is analysed that way. */
enum class Cue { NONE, SEMANTIC, CARRIER_PHRASE, FIRST_SOUND, FIRST_SYLLABLE, TONE, WRITTEN_FORM, MODEL, FEATURE_USE, FEATURE_PLACE, CHOICE, OTHER_LANGUAGE, FEATURE_CLUE }

/**
 * Content for the cues of one word, in the cue language. A null field means the word has no sensible answer for that cue, and the
 * ladder skips the step ([Policy.ladderFor]). [group]: its group in plain words ("a day of the week"); [clue]: one item-specific fact
 * ("the day after Wednesday"); [carrier]: a sentence to finish, with the gap ＿＿. From [ItemCues] for pack words.
 */
class CueContent(val use: String?, val place: String?, val choices: List<String>, val otherLanguage: String? = null,
                 val group: String? = null, val clue: String? = null, val carrier: String? = null, val checked: Boolean = false)
enum class Exercise { NAMING, FEATURE_ANALYSIS, CONTRAST_PAIR, SOUND_NAMING, REPEAT, SENTENCE, REREAD, CARER_CHECK, BREAK }
enum class SupportStage { ERRORLESS, VANISHING, CUED, EFFORTFUL }
enum class Rating { AGAIN, HARD, GOOD, EASY }

class Support(val cue: Cue, val exercise: Exercise, val messageKey: String)

object Policy {
    /**
     * Cue ladder per language, least to most: group, use, place, an item-specific clue, carrier phrase, first sound (English) or first syllable (Cantonese:
     * the whole first syllable, which also covers words with no initial consonant), the word in the other language (only when the carer
     * switches cross-language cues on; logged as its own cue kind), a choice of three, the written word, the model.
     * Steps with no content for a word are skipped ([ladderFor]), so the ladder moves straight on to the next step that has one.
     * First sound, the written word and the model always have content: the ladder never runs out of help.
     */
    fun ladder(lang: Lang): List<Cue> = when (lang) {
        Lang.YUE -> listOf(Cue.NONE, Cue.SEMANTIC, Cue.FEATURE_USE, Cue.FEATURE_PLACE, Cue.FEATURE_CLUE, Cue.CARRIER_PHRASE, Cue.FIRST_SYLLABLE, Cue.OTHER_LANGUAGE, Cue.CHOICE, Cue.WRITTEN_FORM, Cue.MODEL)
        Lang.EN -> listOf(Cue.NONE, Cue.SEMANTIC, Cue.FEATURE_USE, Cue.FEATURE_PLACE, Cue.FEATURE_CLUE, Cue.CARRIER_PHRASE, Cue.FIRST_SOUND, Cue.OTHER_LANGUAGE, Cue.CHOICE, Cue.WRITTEN_FORM, Cue.MODEL)
    }
    /**
     * The ladder for one word. With checked content ([CueContent.checked]) the group and sentence steps also need an answer;
     * without any content (a word the app knows nothing about) they fall back to the word's category and the plain "This is a ＿＿".
     */
    fun ladderFor(lang: Lang, content: CueContent?): List<Cue> = ladder(lang).filter {
        when (it) {
            Cue.SEMANTIC -> content == null || !content.checked || content.group != null
            Cue.CARRIER_PHRASE -> content == null || !content.checked || content.carrier != null
            Cue.FEATURE_USE -> content?.use != null; Cue.FEATURE_PLACE -> content?.place != null; Cue.FEATURE_CLUE -> content?.clue != null
            Cue.CHOICE -> (content?.choices?.size ?: 0) >= 2
            Cue.OTHER_LANGUAGE -> content?.otherLanguage != null; else -> true }
    }

    fun nextCue(lang: Lang, cuesUsed: Int): Cue = ladder(lang).let { it[minOf(cuesUsed + 1, it.lastIndex)] }

    /** What to do after an attempt. Message keys are looked up in the (SLT-approved) text bank, never generated. */
    fun support(r: Result, lang: Lang, cuesUsed: Int = 0): Support = when (r.primary) {
        ErrorClass.CORRECT, ErrorClass.ACCEPTED_VARIANT -> Support(Cue.NONE, Exercise.NAMING, "praise.specific")
        ErrorClass.TRANSLATION_EQUIVALENT -> Support(Cue.NONE, Exercise.NAMING, "praise.other_language")
        ErrorClass.TONE_ERROR -> Support(Cue.TONE, Exercise.SOUND_NAMING, "near.tone")
        ErrorClass.PHONOLOGICAL -> Support(if (lang == Lang.YUE) Cue.FIRST_SYLLABLE else Cue.FIRST_SOUND, Exercise.SOUND_NAMING, "near.sound")
        ErrorClass.MIXED -> Support(Cue.SEMANTIC, Exercise.CONTRAST_PAIR, "near.mixed")
        ErrorClass.SEMANTIC -> when (r.relation) {
            RelKind.COORDINATE, RelKind.SUBORDINATE -> Support(Cue.SEMANTIC, Exercise.CONTRAST_PAIR, "near.same_group")
            else -> Support(Cue.SEMANTIC, Exercise.FEATURE_ANALYSIS, "near.related")
        }
        ErrorClass.SHARED_MORPHEME -> Support(Cue.SEMANTIC, Exercise.CONTRAST_PAIR, "near.shared_part")
        ErrorClass.PARTIAL_WORD -> Support(Cue.CARRIER_PHRASE, Exercise.NAMING, "near.partial")
        ErrorClass.HOMOPHONE_CHARACTER -> Support(Cue.WRITTEN_FORM, Exercise.REREAD, "near.same_sound_character")
        ErrorClass.VISUAL -> Support(Cue.WRITTEN_FORM, Exercise.CONTRAST_PAIR, "near.look_alike")
        ErrorClass.ORTHOGRAPHIC -> Support(Cue.WRITTEN_FORM, Exercise.REREAD, "near.writing")
        ErrorClass.CIRCUMLOCUTION -> Support(Cue.CARRIER_PHRASE, Exercise.FEATURE_ANALYSIS, "credit.features")
        ErrorClass.PERSEVERATION -> Support(Cue.NONE, Exercise.BREAK, "pause.switch")
        ErrorClass.NEOLOGISM, ErrorClass.UNRELATED, ErrorClass.NO_RESPONSE -> Support(nextCue(lang, cuesUsed), Exercise.NAMING, "support.next_cue")
        ErrorClass.UNRESOLVED -> Support(Cue.NONE, Exercise.CARER_CHECK, "carer.confirm")
    }

    /** Default credit for a class when a carer relabels an attempt. */
    fun creditFor(c: ErrorClass): Credit = when (c) {
        ErrorClass.CORRECT, ErrorClass.TRANSLATION_EQUIVALENT, ErrorClass.ACCEPTED_VARIANT -> Credit.FULL
        ErrorClass.TONE_ERROR, ErrorClass.PARTIAL_WORD, ErrorClass.HOMOPHONE_CHARACTER, ErrorClass.ORTHOGRAPHIC, ErrorClass.CIRCUMLOCUTION -> Credit.NEAR
        else -> Credit.NONE
    }

    /** Fast threshold from the person's own recent correct, uncued answers; null until there is enough data. */
    fun fastThresholdMs(recentCorrectUncuedLatenciesMs: List<Long>): Long? =
        recentCorrectUncuedLatenciesMs.takeLast(20).takeIf { it.size >= 5 }?.sorted()?.let { s ->
            val med = if (s.size % 2 == 1) s[s.size / 2].toDouble() else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
            (Rulings.PROVISIONAL.fastMultiplier * med).toLong()
        }


    /**
     * Scheduler rating for FSRS. Returns null when the attempt must not move the review interval:
     * errorless-stage repeats are practice, not recall; unresolved attempts wait for a carer.
     */
    fun rating(r: Result, cuesUsed: Int, latencyMs: Long, stage: SupportStage, fastThresholdMs: Long? = null): Rating? {
        if (stage == SupportStage.ERRORLESS || r.needsConfirmation) return null
        // A translation equivalent shows the concept, not the target word (a shared loanword like bus/巴士 is the same word, so it is rated normally): never better than HARD for the target-language card.
        if (r.primary == ErrorClass.TRANSLATION_EQUIVALENT && !r.flags.loanword) return if (cuesUsed <= 2) Rating.HARD else Rating.AGAIN
        val fast = latencyMs <= (fastThresholdMs ?: Rulings.PROVISIONAL.defaultFastMs)
        return when {
            r.credit == Credit.FULL && cuesUsed == 0 -> if (fast) Rating.EASY else Rating.GOOD
            r.credit == Credit.FULL && cuesUsed <= 2 -> Rating.HARD
            r.credit == Credit.NEAR && cuesUsed <= 2 -> Rating.HARD
            else -> Rating.AGAIN
        }
    }
}
