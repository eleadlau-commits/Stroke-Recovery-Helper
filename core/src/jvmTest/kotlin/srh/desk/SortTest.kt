package srh.desk

import srh.core.Bank
import srh.core.WrittenJyutping
import java.io.File
import kotlin.test.*

class SortTest {
    private val root = File("../content")
    private val bank = run {
        WrittenJyutping.load(File(root, "pack/written_jyutping.tsv").readText())
        Bank.default(emptyList(), File(root, "pack/bank_ext.tsv").readText(), File(root, "phrases.tsv").readText(), ext = true)
    }
    private val pool = Sort.pool(bank) { File(root, "img/$it.jpg").exists() }

    @Test fun everyLevelHasOneClearAnswer() {
        assertTrue(pool.size >= 8, "groups with pictures: ${pool.keys}")
        val rng = Rng(11)
        for (lv in 1..Sort.MAX_LEVEL) repeat(200) {
            val t = Sort.make(lv, pool, rng)
            assertEquals(4, t.items.size); assertEquals(4, t.items.map { it.id }.toSet().size, "level $lv: repeated picture")
            val inGroup = t.items.count { it.category == t.category }
            if (lv == 1) assertEquals(1, inGroup) else { assertEquals(3, inGroup); assertNotEquals(t.category, t.items[t.answer].category) }
            if (lv == 1) assertEquals(t.category, t.items[t.answer].category)
            // the others never come from a close group below level 4 (a drink is not "not food" by accident)
            if (lv < 4) for (o in t.items.filter { it.category != t.category }) assertFalse(setOf(o.category, t.category) == setOf("food", "drink"), "level $lv")
        }
        assertEquals(2, Sort.nextLevel(1, 8, 8)); assertEquals(1, Sort.nextLevel(2, 4, 8)); assertEquals(2, Sort.nextLevel(2, 6, 8))
    }
}
