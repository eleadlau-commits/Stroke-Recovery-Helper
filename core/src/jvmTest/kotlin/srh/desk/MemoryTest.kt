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
