package srh.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PolicyTest {
    private val clf = Classifier(Seed.lexicon())
    private fun res(text: String, task: String = "cat", lang: Lang = Lang.EN) =
        clf.classify(Task(task, lang), Response(text, source = InputSource.CARER, modality = Modality.SPEECH))

    @Test fun cantoneseLadderUsesSyllablesNotLetters() {
        assertEquals(Cue.FIRST_SYLLABLE, Policy.ladder(Lang.YUE)[6])
        assertEquals(Cue.FIRST_SOUND, Policy.ladder(Lang.EN)[6])
        // least to most: group, use, place, item clue, carrier, first sound, other language (when on), choice, written, model
        assertEquals(listOf(Cue.NONE, Cue.SEMANTIC, Cue.FEATURE_USE, Cue.FEATURE_PLACE, Cue.FEATURE_CLUE, Cue.CARRIER_PHRASE, Cue.FIRST_SOUND, Cue.OTHER_LANGUAGE, Cue.CHOICE, Cue.WRITTEN_FORM, Cue.MODEL), Policy.ladder(Lang.EN))
        // steps with nothing to show are skipped
        assertEquals(listOf(Cue.NONE, Cue.SEMANTIC, Cue.CARRIER_PHRASE, Cue.FIRST_SYLLABLE, Cue.WRITTEN_FORM, Cue.MODEL), Policy.ladderFor(Lang.YUE, null))
    }

    @Test fun toneErrorGetsToneCue() {
        val r = clf.classify(Task("horse", Lang.YUE), Response(jyutping = "maa1", source = InputSource.CARER, modality = Modality.SPEECH))
        assertEquals(Cue.TONE, Policy.support(r, Lang.YUE).cue)
    }

    @Test fun perseverationBreaksTheLoop() {
        val r = clf.classify(Task("cat", Lang.EN), Response("blorf", source = InputSource.CARER, modality = Modality.SPEECH), Context(previous = listOf(Prior("blorf", "dog"))))
        assertEquals(Exercise.BREAK, Policy.support(r, Lang.EN).exercise)
    }

    @Test fun ratings() {
        val ok = res("cat")
        assertEquals(Rating.EASY, Policy.rating(ok, 0, 2000, SupportStage.CUED))
        assertEquals(Rating.GOOD, Policy.rating(ok, 0, 12000, SupportStage.CUED))
        assertEquals(Rating.HARD, Policy.rating(ok, 2, 3000, SupportStage.CUED))
        assertEquals(Rating.AGAIN, Policy.rating(res("dog"), 0, 3000, SupportStage.CUED))
        assertNull(Policy.rating(ok, 0, 2000, SupportStage.ERRORLESS)) // errorless repeats are practice, not recall
    }

    @Test fun personalThresholdScalesWithTheirOwnSpeed() {
        assertNull(Policy.fastThresholdMs(listOf(3000, 4000)))
        assertEquals(6000L, Policy.fastThresholdMs(listOf(4000, 4000, 4000, 4000, 4000)))
        assertEquals(15000L, Policy.fastThresholdMs(List(10) { 10000L }))
    }
}
