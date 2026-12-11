package srh.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionTest {
    private val lex = Seed.lexicon()
    private val clf = Classifier(lex)
    private fun engine(items: List<String> = listOf("apple", "dog", "cat"), s: Settings = Settings(), clock: () -> Long = { 0L }, spacing: List<Int> = emptyList()) = SessionEngine(clf, lex, items, s, clock, spacing = spacing)

    @Test fun newWordsNamedRightComeBackAtExpandingGaps() {
        val e = engine(listOf("apple", "dog", "cat", "cup", "kettle"), spacing = listOf(3, 6))
        val order = mutableListOf<Pair<String, SupportStage>>()
        while (!e.finished && order.size < 40) { val p = e.current()!!; order += p.conceptId to p.stage; e.record(Verdict.RIGHT) }
        // apple: errorless, named, then asked twice more, later each time
        val idx = order.withIndex().filter { it.value == ("apple" to SupportStage.CUED) }.map { it.index }
        assertEquals(3, idx.size, "$order")
        assertTrue(idx[2] - idx[1] > idx[1] - idx[0], "$idx")
        // a word missed is not spaced (it gets the model and the usual one re-ask instead)
        val m = engine(listOf("apple"), spacing = listOf(3, 6)); m.advance(); m.record(Verdict.NOT_YET); m.advance()
        assertTrue(m.attempts.count { it.conceptId == "apple" && it.stage == SupportStage.CUED } <= 2)
    }

    @Test fun errorlessFirstThenNamingTwoItemsLater() {
        val e = engine()
        val order = mutableListOf<Pair<String, SupportStage>>()
        while (!e.finished) { val p = e.current()!!; order += p.conceptId to p.stage; e.record(Verdict.RIGHT) }
        assertEquals(listOf("apple" to SupportStage.ERRORLESS, "dog" to SupportStage.ERRORLESS, "apple" to SupportStage.CUED,
            "cat" to SupportStage.ERRORLESS, "dog" to SupportStage.CUED, "cat" to SupportStage.CUED), order)
    }

    @Test fun anAttemptAfterShowMeIsLoggedAsModelled() {
        // naming straight away (secure word), Show me, then said: cued by the model, never unaided naming
        val e = SessionEngine(clf, lex, listOf("apple", "dog"), Settings(), { 0L }, skipErrorless = setOf("apple", "dog"), spacing = emptyList())
        assertEquals(SupportStage.CUED, e.current()!!.stage)
        e.reveal(); e.record(Verdict.RIGHT, source = InputSource.ASR)
        val a = e.attempts.last()
        assertEquals(Cue.MODEL, a.cueLevel); assertEquals(Assist.MODELLED, a.assist); assertEquals(Rating.AGAIN, a.rating)
        // the next word starts clean
        e.record(Verdict.RIGHT, source = InputSource.ASR)
        assertEquals(Cue.NONE, e.attempts.last().cueLevel)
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
        e.giveCue(); assertEquals(Cue.FEATURE_USE, e.current()!!.cue)
        e.giveCue(); e.giveCue(); e.giveCue(); e.giveCue(); assertEquals(Cue.FIRST_SYLLABLE, e.current()!!.cue)   // place, clue, sentence, first syllable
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
        assertTrue(e.current()!!.modelOnly) // the answer is shown first
        e.advance()
        val remaining = generateSequence { if (e.finished) null else e.current()!!.conceptId.also { e.advance() } }.toList()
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
        e.giveCue(); assertEquals("a fruit", e.current()!!.lines.first())   // the item's own group in plain words, not the category key
        assertNotNull(TextBank.picture("apple"))
    }

    @Test fun aMissedWordIsAskedAtMostOnceMoreAndThreeMissesEndTheSession() {
        val e = engine(listOf("kettle", "cup", "dog", "cat", "apple", "fork"))
        var namingAsks = 0
        var guard = 0
        while (!e.finished && guard++ < 200) {
            val p = e.current()!!
            if (p.modelOnly) { e.advance(); continue }
            if (p.stage == SupportStage.ERRORLESS) { e.advance(); continue }
            namingAsks++; e.record(Verdict.NOT_YET)
        }
        assertTrue(namingAsks <= 3, "asked $namingAsks times") // three misses in a row end it
        assertTrue(e.finished)
    }

    @Test fun oneAlwaysMissedWordIsReaskedOnlyOnce() {
        val e = engine(listOf("kettle", "cup", "dog"))
        var kettle = 0
        var guard = 0
        while (!e.finished && guard++ < 200) {
            val p = e.current()!!
            if (p.modelOnly || p.stage == SupportStage.ERRORLESS) { e.advance(); continue }
            if (p.conceptId == "kettle") { kettle++; e.record(Verdict.NOT_YET) } else e.record(Verdict.RIGHT)
        }
        assertEquals(2, kettle)
    }

    @Test fun anEasyWinFollowsTwoMisses() {
        val e = engine(listOf("apple", "dog", "cat", "cup"))
        fun skipToNaming() { while (e.current()!!.let { it.modelOnly || it.stage == SupportStage.ERRORLESS }) e.advance() }
        skipToNaming(); assertEquals("apple", e.current()!!.conceptId); e.record(Verdict.RIGHT)
        skipToNaming(); e.record(Verdict.NOT_YET)   // first miss
        skipToNaming(); e.record(Verdict.NOT_YET)   // second miss
        e.advance()                                 // leave the model screen
        assertEquals("apple", e.current()!!.conceptId) // back to a word already named
        assertEquals(SupportStage.CUED, e.current()!!.stage)
    }

    @Test fun logIsAppendedWithSessionIdAndNeverRepeated() {
        val a = SessionEngine(clf, lex, listOf("dog"), Settings(), { 0L }, "s1")
        a.advance(); val first = a.drainLog()
        assertEquals(1, first.size); assertTrue(first[0].contains("\"session\":\"s1\""))
        assertEquals(0, a.drainLog().size)
        a.override(1, ErrorClass.TONE_ERROR, Credit.NEAR)
        assertTrue(a.drainLog().single().contains("override"))
        val b = SessionEngine(clf, lex, listOf("dog"), Settings(), { 0L }, "s2"); b.advance()
        assertTrue(b.drainLog()[0].contains("\"session\":\"s2\"") && b.drainLog().isEmpty())
    }

    @Test fun crossLanguageCueIsItsOwnStepAndReadingJumpsToTheWrittenWord() {
        val e = SessionEngine(clf, lex, listOf("apple"), Settings(Lang.YUE, Lang.YUE, Lang.YUE), crossLanguage = true, skipErrorless = setOf("apple"), spacing = emptyList())
        val seen = mutableListOf<Cue>()
        repeat(12) { seen += e.current()!!.cue; e.giveCue() }
        assertTrue(Cue.OTHER_LANGUAGE in seen, "$seen")
        assertTrue(seen.indexOf(Cue.OTHER_LANGUAGE) < seen.indexOf(Cue.WRITTEN_FORM))
        val off = SessionEngine(clf, lex, listOf("apple"), Settings(Lang.YUE, Lang.YUE, Lang.YUE), skipErrorless = setOf("apple"), spacing = emptyList())
        val seenOff = mutableListOf<Cue>(); repeat(12) { seenOff += off.current()!!.cue; off.giveCue() }
        assertFalse(Cue.OTHER_LANGUAGE in seenOff)
        val r = SessionEngine(clf, lex, listOf("apple"), Settings(Lang.YUE, Lang.YUE, Lang.YUE), skipErrorless = setOf("apple"), spacing = emptyList())
        r.readCue(); assertEquals(Cue.WRITTEN_FORM, r.current()!!.cue)
        r.record(Verdict.RIGHT); assertTrue(r.drainLog().any { it.contains("\"cueLevel\":\"WRITTEN_FORM\"") || it.contains("WRITTEN_FORM") })
    }
}
