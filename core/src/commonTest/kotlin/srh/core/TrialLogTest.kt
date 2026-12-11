package srh.core

import kotlin.test.*

class TrialLogTest {
    private val bank = Bank.default(); private val lex = bank.lexicon(); private val clf = Classifier(lex)
    private fun field(l: String, k: String) = Regex("\"$k\":(\"((?:[^\"\\\\]|\\\\.)*)\"|[-0-9.a-z]+)").find(l)?.let { it.groupValues[2].ifEmpty { it.groupValues[1] } }

    @Test fun closenessRanksSameCategoryAboveUnrelated() {
        val ids = bank.words.map { it.id }
        val t = ids.first(); val cat = lex.concept(t).category
        val same = ids.first { it != t && lex.concept(it).category == cat }
        val other = ids.first { lex.concept(it).category != cat }
        assertTrue(TrialLog.semantic(lex, same, t) >= 0.6)
        assertEquals(0.0, TrialLog.semantic(lex, other, t))
        assertEquals(1.0, TrialLog.semantic(lex, t, t))
    }

    @Test fun namingAttemptLogsCueLevelAndAssist() {
        val ids = bank.words.take(2).map { it.id }
        val e = SessionEngine(clf, lex, ids, Settings(), { 0L }, "s1", SessionMode.TRAIN, emptySet(), carerPresent = false)
        e.record(Verdict.RIGHT, source = InputSource.SELF)                    // errorless copy: modelled
        e.record(Verdict.RIGHT, source = InputSource.SELF)
        e.giveCue(); e.record(Verdict.CLOSE, source = InputSource.SELF)          // cued: prompted
        e.record(Verdict.RIGHT, source = InputSource.SELF)                       // clean naming, alone
        val lines = e.drainLog().filter { field(it, "type") == "attempt" }
        assertEquals(listOf("MODELLED", "MODELLED", "PROMPTED", "NONE"), lines.map { field(it, "assist") })
        assertEquals("SEMANTIC", field(lines[2], "cueLevel"))
        assertEquals("2", field(lines[0], "v")); assertEquals("false", field(lines[3], "carerPresent"))
    }

    @Test fun carerVerdictCountsAsCarerPresent() {
        val e = SessionEngine(clf, lex, bank.words.take(1).map { it.id }, Settings(), { 0L }, "s2", SessionMode.PROBE)
        e.record(Verdict.RIGHT)
        val l = e.drainLog().single(); assertEquals("CARER_PRESENT", field(l, "assist")); assertEquals("true", field(l, "carerPresent"))
    }

    @Test fun choiceTrialListsEveryFoilWithCloseness() {
        val items = bank.words.take(4).map { it.id }
        val e = ChoiceEngine(bank, lex, items, Lang.YUE, seed = 3, startSize = 3, carerPresent = true)
        val q = e.current()!!
        e.answer(q.target)
        val l = e.drainLog().single()
        assertEquals(q.options.size - 1, Regex("\"fc\":").findAll(l).count())
        assertTrue(!l.contains("\"fc\":\"${q.target}\""))
        assertEquals("CARER_PRESENT", field(l, "assist")); assertEquals("NONE", field(l, "cueLevel"))
        assertEquals(q.target, field(l, "concept"))      // foil keys never shadow the fields the progress reader uses
        assertEquals("true", field(l, "correct"))
    }

    @Test fun repeatAfterMissIsModelledWithFewerOptions() {
        val items = bank.words.take(5).map { it.id }
        val e = ChoiceEngine(bank, lex, items, Lang.YUE, seed = 3, startSize = 3)
        val q = e.current()!!; e.answer(q.options.first { it != q.target }); e.next()
        var again: String? = null
        var g = 0
        while (!e.finished && g++ < 20) { val c = e.current()!!; e.answer(c.target); e.next() }
        val lines = e.drainLog()
        again = lines.firstOrNull { field(it, "again") == "true" }
        assertNotNull(again); assertEquals("MODELLED", field(again, "assist")); assertEquals("FEWER_OPTIONS", field(again, "cueLevel"))
    }

    @Test fun tilesCountHints() {
        val e = TileEngine(lex, listOf(bank.words.first().id), Lang.EN, seed = 1)
        e.tiles(); e.hint()
        while (!e.complete) { val i = e.hint() ?: break; e.tap(i) }
        val l = e.drainLog().single(); assertEquals("PROMPTED", field(l, "assist")); assertTrue(field(l, "hints")!!.toInt() >= 1)
    }

    @Test fun oldLinesStillRead() {
        val old = "{\"type\":\"choice\",\"session\":\"x\",\"at\":1,\"concept\":\"dog\",\"lang\":\"YUE\",\"picked\":\"dog\",\"options\":3,\"correct\":true,\"class\":\"CORRECT\",\"latencyMs\":900,\"again\":false}"
        assertEquals("choice", field(old, "type")); assertNull(field(old, "assist"))
    }
}
