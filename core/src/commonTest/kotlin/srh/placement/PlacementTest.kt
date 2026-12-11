package srh.placement

import srh.core.*
import kotlin.test.*

class PlacementTest {
    private val bank = Bank.default(); private val lex = bank.lexicon()
    private fun engine(seed: Int = 1, langs: List<Lang> = listOf(Lang.YUE)) = PlacementEngine(bank, lex, langs, { true }, seed)

    /** Drives the assessment with a simulated person: pNaming etc. are chances of success per part. */
    private fun run(e: PlacementEngine, naming: Double, comp: Double, rep: Double, read: Double, write: Double, yn: Double, spanMax: Int): PlacementResult {
        val r = kotlin.random.Random(3); var g = 0
        while (!e.finished && g++ < 400) {
            val s = e.current() ?: break
            fun ok(p: Double) = r.nextDouble() < p
            when (s.kind) {
                StepKind.JUDGED -> e.judge(if (ok(when (s.domain) { Domain.NAMING -> naming; Domain.REPETITION -> rep; Domain.READING -> read; else -> write })) Verdict.RIGHT else Verdict.NOT_YET)
                StepKind.PICK -> e.pick(if (ok(comp)) s.concept else s.options.first { it != s.concept })
                StepKind.YESNO -> e.yesNo(if (ok(yn)) s.expectedYes else !s.expectedYes)
                StepKind.SPAN -> e.span(if (s.sequence.size <= spanMax) s.sequence else s.sequence.reversed().let { if (it == s.sequence) it.drop(1) else it })
            }
        }
        return e.result()
    }

    @Test fun severeGetsBoardNoSpeechAndTwoPictures() {
        val e = engine(); val r = run(e, 0.0, 0.2, 0.0, 0.0, 0.0, 0.9, 2)
        assertEquals("board", r.homeFocus); assertTrue(r.noSpeech); assertEquals(2, r.matchMax); assertTrue(r.gentle); assertTrue(r.startWithCopy)
        assertTrue(r.summary.any { it.contains("not a diagnosis") })
    }
    @Test fun mildGetsStoriesAndFullChoices() {
        val e = engine(); val r = run(e, 0.95, 0.98, 0.95, 0.95, 0.9, 1.0, 5)
        assertEquals("stories", r.homeFocus); assertFalse(r.noSpeech); assertEquals(4, r.matchMax); assertFalse(r.gentle); assertFalse(r.startWithCopy)
    }
    @Test fun middleGetsWordPractice() {
        val e = engine(); val r = run(e, 0.75, 0.85, 0.7, 0.6, 0.5, 0.9, 3)
        assertEquals("words", r.homeFocus); assertFalse(r.noSpeech)
    }
    @Test fun stopsEarlyAfterThreeMissesInARow() {
        val e = engine()
        var g = 0
        // naming: three misses end the naming part after 3 items
        var seen = 0
        while (e.currentDomain == Domain.NAMING && g++ < 50) { val s = e.current()!!; assertEquals(Domain.NAMING, s.domain); e.judge(Verdict.NOT_YET); seen++ }
        assertEquals(3, seen)
        assertEquals(Domain.COMPREHENSION, e.currentDomain)
    }
    @Test fun namingStaircaseMovesWithAnswers() {
        val items = (1..9).map { BankItem("w$it", "food", "w$it", "字$it", "zi6", emoji = String(Character.toChars(0x1F34E + it)), difficulty = (it - 1) % 3 + 1) }
        val b = Bank(items).also { it.registerPictures() }; val l = b.lexicon()
        val e = PlacementEngine(b, l, listOf(Lang.YUE), { true }, 1, include = listOf(Domain.NAMING))
        val first = e.current()!!; assertEquals(2, b.item(first.concept).difficulty); e.judge(Verdict.RIGHT)
        val second = e.current()!!; assertEquals(3, b.item(second.concept).difficulty); e.judge(Verdict.NOT_YET)
        val third = e.current()!!; assertEquals(2, b.item(third.concept).difficulty)
    }
    @Test fun skipPartIsNotAFailure() {
        val e = PlacementEngine(bank, lex, listOf(Lang.YUE), { true }, 1, include = listOf(Domain.WRITING, Domain.NAMING))
        assertEquals(Domain.WRITING, e.currentDomain); e.skipPart()
        assertEquals(Domain.NAMING, e.currentDomain)
        repeat(10) { if (!e.finished) { e.current(); e.judge(Verdict.RIGHT) } }
        val r = e.result()
        assertTrue(r.scores.first { it.domain == Domain.WRITING }.skipped)
        assertNull(r.level(Domain.WRITING)); assertTrue(r.summary.any { it.contains("Writing words: not done") })
    }
    @Test fun optionsAreDistinctPicturesAndIncludeTarget() {
        val e = engine(); var g = 0
        while (!e.finished && g++ < 100) {
            val s = e.current()!!
            if (s.kind == StepKind.PICK) { assertTrue(s.options.size >= 3); assertTrue(s.concept in s.options); assertEquals(s.options.size, s.options.map { TextBank.picture(it) }.toSet().size); e.pick(s.concept) }
            else if (s.kind == StepKind.JUDGED) e.judge(Verdict.RIGHT) else if (s.kind == StepKind.YESNO) e.yesNo(s.expectedYes) else e.span(s.sequence)
        }
    }
    @Test fun spanStopsAfterTwoFailsAtALength() {
        val e = PlacementEngine(bank, lex, listOf(Lang.YUE), { true }, 1, include = listOf(Domain.SPAN))
        val s1 = e.current()!!; assertEquals(2, s1.sequence.size); assertTrue(e.span(s1.sequence))
        val s2 = e.current()!!; assertEquals(3, s2.sequence.size); assertFalse(e.span(emptyList()))
        val s3 = e.current()!!; assertEquals(3, s3.sequence.size); assertFalse(e.span(emptyList()))
        assertTrue(e.finished); assertEquals(1, e.result().level(Domain.SPAN))
    }
    @Test fun logsItemsAndOneResultLine() {
        val e = engine(); run(e, 0.5, 0.5, 0.5, 0.5, 0.5, 0.8, 3)
        val lines = e.drainLog(); assertTrue(lines.isNotEmpty() && lines.all { it.contains("\"type\":\"placement\"") })
        val r = e.resultLine(); assertTrue(r.contains("\"type\":\"placementresult\"") && r.contains("NAMING_YUE") && r.contains("\"focus\""))
        assertTrue(e.drainLog().isEmpty())
    }
    @Test fun twoLanguagesGiveTwoNamingParts() {
        val e = engine(langs = listOf(Lang.YUE, Lang.EN)); run(e, 0.8, 0.8, 0.8, 0.8, 0.8, 0.9, 3)
        assertEquals(2, e.result().scores.count { it.domain == Domain.NAMING })
    }
    @Test fun unreliableYesNoNeedsFourAnswersAndPassRate() {
        val e = PlacementEngine(bank, lex, listOf(Lang.YUE), { true }, 1, include = listOf(Domain.YESNO))
        repeat(8) { e.current(); e.yesNo(e.current()!!.expectedYes.not()) }
        val yn = e.result().scores.single(); assertFalse(yn.reliable)
    }

    @Test fun scanningAndPatternStepsAreWellFormed() {
        val e = PlacementEngine(bank, lex, listOf(Lang.YUE), { true }, 2, include = listOf(Domain.SCANNING, Domain.PATTERN))
        var scan = 0; var pat = 0; var g = 0
        while (!e.finished && g++ < 40) {
            val s = e.current() ?: break
            assertTrue(s.concept in s.options); assertEquals(s.options.size, s.options.map { TextBank.picture(it) }.distinct().size)
            if (s.domain == Domain.SCANNING) { scan++; assertTrue(s.options.size >= 6) } else { pat++; assertTrue(s.sequence.size >= 4); assertTrue(s.options.size >= 2) }
            e.pick(s.concept)
        }
        assertEquals(5, scan); assertEquals(5, pat)
        assertEquals(4, e.result().level(Domain.SCANNING)); assertEquals(4, e.result().level(Domain.PATTERN))
    }

    @Test fun gameLevelsFollowTheTestedAreas() {
        val severe = run(engine(), 0.0, 0.2, 0.0, 0.0, 0.0, 0.9, 2).gameLevels
        val mild = run(engine(), 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 5).gameLevels
        assertTrue(severe.isNotEmpty()); assertEquals(srh.games.Game.SCAN.maxLevel, mild[srh.games.Game.SCAN])
        for ((g, lv) in severe) { assertTrue(lv >= 1 && lv <= g.maxLevel); assertTrue(lv <= mild[g]!!) }
        assertTrue(severe[srh.games.Game.ANSWER]!! < mild[srh.games.Game.ANSWER]!!)
    }
}
