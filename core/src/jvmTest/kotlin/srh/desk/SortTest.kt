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
        for (lv in 1..4) repeat(200) {
            val t = Sort.make(lv, pool, rng)
            assertEquals(4, t.items.size); assertEquals(4, t.items.map { it.id }.toSet().size, "level $lv: repeated picture")
            val inGroup = t.items.count { Sort.groupOf(it) == t.category }
            if (lv == 1) assertEquals(1, inGroup) else { assertEquals(3, inGroup); assertNotEquals(t.category, Sort.groupOf(t.items[t.answer])) }
            if (lv == 1) assertEquals(t.category, Sort.groupOf(t.items[t.answer]))
            // below level 4 the others never come from a close group (a drink is not "not fruit" by accident), nor from one another's
            if (lv < 4) for (o in t.items.filter { Sort.groupOf(it) != t.category }) assertFalse(Sort.close(Sort.groupOf(o)!!, t.category), "level $lv ${o.id}")
            if (lv == 1) { val g = t.items.map { Sort.groupOf(it)!! }; for (i in g.indices) for (j in g.indices) if (i != j) assertFalse(Sort.close(g[i], g[j]), "$g") }
        }
        // every listed word exists, is in one group only, and the lift and escalator are in none
        val ids = bank.words.map { it.id }.toSet()
        Sort.members.values.flatten().forEach { assertTrue(it in ids, it) }
        assertEquals(Sort.members.values.flatten().size, Sort.members.values.flatten().toSet().size)
        assertTrue(listOf("lift", "escalator", "trafficlight").none { id -> Sort.members.values.any { id in it } })
        assertTrue(pool.size >= 12, "${pool.keys}")
        assertEquals(2, Sort.nextLevel(1, 8, 8)); assertEquals(1, Sort.nextLevel(2, 4, 8)); assertEquals(2, Sort.nextLevel(2, 6, 8))
    }

    @Test fun teachingCoversEveryGroup() {
        assertEquals(Sort.groups.keys, Sort.explain.keys)
        assertEquals(Sort.groups.keys, Sort.steps.flatMap { it.groups }.toSet())
        Sort.steps.forEach { st -> st.groups.forEach { assertTrue((pool[it]?.size ?: 0) >= 4, it) } }
        assertEquals(Sort.LESSON_STEPS, Sort.lesson(Sort.steps.size - 2).size)
    }

    @Test fun levelFiveAsksWhy() {
        val rng = Rng(5)
        repeat(100) {
            val t = Sort.make(5, pool, rng)
            assertTrue(t.why); assertTrue(t.whyShown.isNotBlank())
            if (t.same) { assertEquals(3, t.items.size); assertTrue(t.items.all { Sort.groupOf(it) == t.category }); assertEquals(listOf(t.category), t.reasonGroups) }
            else { assertEquals(4, t.items.size); assertEquals(2, t.reasonGroups.size) }
        }
        assertTrue(Sort.reasonHeard(listOf("fruit"), "因為佢哋都係生果"))
        assertTrue(Sort.reasonHeard(listOf("appliance"), "要插電㗎"))
        assertFalse(Sort.reasonHeard(listOf("fruit"), "唔知"))
    }
}
