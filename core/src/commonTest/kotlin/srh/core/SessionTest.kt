package srh.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionTest {
    private val lex = Seed.lexicon()
    private val clf = Classifier(lex)
    private fun engine(items: List<String> = listOf("apple", "dog", "cat"), s: Settings = Settings(), clock: () -> Long = { 0L }) = SessionEngine(clf, lex, items, s, clock)

    @Test fun errorlessFirstThenNamingTwoItemsLater() {
        val e = engine()
        val order = mutableListOf<Pair<String, SupportStage>>()
        while (!e.finished) { val p = e.current()!!; order += p.conceptId to p.stage; e.record(Verdict.RIGHT) }
        assertEquals(listOf("apple" to SupportStage.ERRORLESS, "dog" to SupportStage.ERRORLESS, "apple" to SupportStage.CUED,
            "cat" to SupportStage.ERRORLESS, "dog" to SupportStage.CUED, "cat" to SupportStage.CUED), order)
    }

    @Test fun errorlessAttemptsNeverMoveTheScheduler() {
        val e = engine()
        e.record(Verdict.RIGHT)
        assertNull(e.attempts.first().rating)
    }

    @Test fun cueLadderAdvancesAndResetsPerItem() {
        val e = engine(listOf("kettle", "cup"))
        e.record(Verdict.RIGHT); e.record(Verdict.RIGHT) // kettle, cup errorless
        assertEquals(Cue.NONE, e.current()!!.cue)
        e.giveCue(); assertEquals(Cue.SEMANTIC, e.current()!!.cue)
        e.giveCue(); e.giveCue(); assertEquals(Cue.FIRST_SYLLABLE, e.current()!!.cue)
        assertEquals("水", e.current()!!.lines.first())
        e.record(Verdict.RIGHT)
        assertEquals(Cue.NONE, e.current()!!.cue) // next item starts clean
    }

    @Test fun missedWordsComeBackAndNoWrongMessageIsEverShown() {
        val e = engine(listOf("apple", "dog"))
        e.record(Verdict.RIGHT); e.record(Verdict.RIGHT)
        val key = e.record(Verdict.NOT_YET) // apple naming missed
        assertEquals("together", key)
        assertTrue(listOf("praise", "encourage", "together").all { TextBank.ui(it, Lang.EN) != it && !TextBank.ui(it, Lang.EN).contains("wrong", true) })
        assertEquals(Rating.AGAIN, e.attempts.last().rating)
        val remaining = generateSequence { if (e.finished) null else e.current()!!.conceptId.also { e.record(Verdict.RIGHT) } }.toList()
        assertTrue("apple" in remaining) // came back
    }

    @Test fun classifierSuggestionIsRecordedButCarerIsFinal() {
        val e = engine(listOf("cat"))
        e.record(Verdict.RIGHT)
        val s = e.suggest("dog", null)!!
        assertEquals(ErrorClass.SEMANTIC, s.primary)
        e.record(Verdict.RIGHT, s, "dog") // carer decides it was fine
        val a = e.attempts.last()
        assertEquals(Credit.FULL, a.credit); assertTrue(a.carerOverrode); assertEquals(ErrorClass.SEMANTIC, a.classifierSuggested)
    }

    @Test fun overrideChangesALabel() {
        val e = engine(listOf("cat")); e.record(Verdict.NOT_YET)
        e.override(1, ErrorClass.TONE_ERROR, Credit.NEAR)
        assertEquals(ErrorClass.TONE_ERROR, e.attempts[0].errorClass)
    }

    @Test fun tiredAndStopEndGentlyAndKeepProgress() {
        val e = engine(); e.record(Verdict.RIGHT); e.tired()
        assertTrue(e.finished); assertNull(e.current()); assertEquals(1, e.attempts.size); assertTrue(e.summary().tiredPressed)
        val f = engine(); f.record(Verdict.RIGHT); f.stop(); assertTrue(f.summary().stoppedEarly)
    }

    @Test fun sessionEndsOnTime() {
        var now = 0L
        val e = engine(clock = { now }, s = Settings(sessionMinutes = 10))
        e.record(Verdict.RIGHT); now += 11 * 60_000L
        assertTrue(e.finished)
    }

    @Test fun exportIsOneJsonObjectPerAttemptAndSurvivesQuotes() {
        val e = engine(listOf("dog")); e.record(Verdict.RIGHT, text = "a \"dog\"")
        val lines = e.exportJsonLines().lines()
        assertEquals(1, lines.size); assertTrue(lines[0].startsWith("{") && lines[0].contains("\\\"dog\\\""))
    }

    @Test fun englishCueLanguageUsesEnglishHints() {
        val e = engine(listOf("apple", "dog"), Settings(targetLang = Lang.EN, cueLang = Lang.EN, uiLang = Lang.EN))
        e.record(Verdict.RIGHT); e.record(Verdict.RIGHT)
        e.giveCue(); assertEquals("food", e.current()!!.lines.first())
        assertNotNull(TextBank.picture("apple"))
    }
}
