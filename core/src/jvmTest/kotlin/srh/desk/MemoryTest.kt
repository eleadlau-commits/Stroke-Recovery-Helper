package srh.desk

import srh.core.Bank
import srh.core.WrittenJyutping
import java.io.File
import kotlin.test.*

class MemoryTest {
    private val root = File("../content")
    private val pool by lazy {
        WrittenJyutping.load(File(root, "pack/written_jyutping.tsv").readText())
        val bank = Bank.default(emptyList(), File(root, "pack/bank_ext.tsv").readText(), File(root, "phrases.tsv").readText(), ext = true)
        Sort.pool(bank) { File(root, "img/$it.jpg").exists() }
    }

    @Test fun recallRoundsHaveTheRightSizesAndDistinctPictures() {
        val rng = Rng(7)
        for (lv in 1..Memory.MAX_LEVEL) repeat(100) {
            val r = Memory.recall(lv, pool, rng)
            val (n, all) = Memory.recallSize(lv)
            assertEquals(n, r.targets.size); assertEquals(all, r.options.size, "level $lv")
            assertEquals(all, r.options.map { it.id }.toSet().size)
            assertEquals(n, r.options.count { r.isTarget(it) })
            assertEquals(n, r.targets.map { Sort.groupOf(it) }.toSet().size)   // targets from different groups
            if (lv < 4) assertTrue(r.options.filter { !r.isTarget(it) }.none { o -> r.targets.any { Sort.groupOf(it) == Sort.groupOf(o) } })
        }
    }

    @Test fun pairsBoardsHaveEachWordTwice() {
        val rng = Rng(3)
        for (lv in 1..Memory.MAX_LEVEL) repeat(50) {
            val p = Memory.pairs(lv, pool, rng)
            assertEquals(Memory.pairsCount(lv) * 2, p.cards.size)
            assertTrue(p.cards.groupBy { it.id }.values.all { it.size == 2 })
        }
        assertEquals(2, Memory.nextLevel(1, Memory.pairsScore(3, 6))); assertEquals(1, Memory.nextLevel(2, Memory.pairsScore(3, 14)))
    }
}

class MemoryNumbersTest {
    @Test fun numbersHaveThreeOrMoreDigits() {
        val rng = Rng(5)
        for (lv in 1..Memory.MAX_LEVEL) repeat(300) {
            val r = Memory.number(lv, rng)
            assertEquals(lv + 2, r.value.length); assertTrue(r.value[0] != '0'); assertTrue(r.value in r.shown)
        }
        assertEquals("二九一七", Memory.digits("2917"))
    }

    @Test fun saidQuestionsHaveDistinctOptionsAndTheAnswerInTheSentence() {
        for (s in Memory.said) for (a in s.asks) {
            assertEquals(4, a.options.toSet().size)
            assertTrue(a.options[0] in s.shown, "${a.options[0]} in ${s.shown}")
            assertTrue(a.options.drop(1).none { it in s.shown }, s.shown)
        }
        for (lv in 1..Memory.MAX_LEVEL) { val r = Memory.said(lv, Rng(lv.toLong())); assertTrue(r.asks.isNotEmpty()) }
    }
}

class TimingTest {
    @Test fun comparesWithEarlierBoardsOfTheSameLevel() {
        assertEquals("1 分 20 秒", Timing.say(80_000)); assertEquals("45 秒", Timing.say(45_000)); assertEquals("一分二十秒", Timing.spoken(80_000))
        assertTrue(Timing.compare(60_000, emptyList()).first.startsWith("這次用了 1 分 0 秒"))
        assertTrue("新紀錄" in Timing.compare(50_000, listOf(70_000, 60_000)).first)
        assertTrue("快了 10 秒" in Timing.compare(80_000, listOf(70_000, 90_000)).first)
        assertTrue("差不多" in Timing.compare(80_300, listOf(70_000, 80_000)).first)
        val recs = Tracker.parse(sequenceOf(
            """{"type":"desk_memory","game":"pairs","level":2,"right":true,"ms":40000,"pairs":4,"at":1}""",
            """{"type":"desk_memory","game":"pairs","level":3,"right":true,"ms":50000,"pairs":6,"at":2}""",
            """{"type":"desk_wordsearch","level":2,"right":true,"ms":30000,"words":3,"hinted":0,"at":3}"""))
        assertEquals(listOf(40_000L), Timing.earlier(recs, "desk_memory", "pairs", 2))
        assertEquals(listOf(30_000L), Timing.earlier(recs, "desk_wordsearch", "wordsearch", 2))
    }
}
