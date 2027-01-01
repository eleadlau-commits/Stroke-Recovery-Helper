package srh.desk

import srh.core.BankItem
import kotlin.test.*

class FindItemsTest {
    private val ids = "fork spoon chopsticks bowl plate cup bed chair sofa table wardrobe stool tv fridge fan aircon radio pen pencil ruler eraser towel soap comb".split(' ')
    private val pool = ids.map { BankItem(it, "household", it, it, "") }

    @Test fun boardsHaveTheThingsToFindOnce() {
        val rng = Rng(3)
        for (lv in 1..FindItems.MAX_LEVEL) repeat(100) {
            val b = FindItems.make(lv, pool, rng)
            val L = FindItems.level(lv)
            assertEquals(L.find, b.find.size)
            assertEquals(L.cols * L.rows, b.spots.size)
            assertEquals(b.spots.size, b.spots.map { it.item.id }.toSet().size)
            assertEquals(b.find.map { it.id }.toSet(), b.spots.filter { it.target }.map { it.item.id }.toSet())
            assertTrue(b.spots.any { it.target && it.x > 0.5f }, "lv $lv: one to find on the right")
            assertTrue(b.spots.all { it.x in 0f..1f && it.y in 0f..1f })
        }
        assertEquals(2, FindItems.nextLevel(1, 3, 0, 20_000)); assertEquals(1, FindItems.nextLevel(2, 0, 2, 50_000))
    }
}
