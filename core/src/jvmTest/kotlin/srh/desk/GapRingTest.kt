package srh.desk

import kotlin.test.*

class GapRingTest {
    @Test fun trialsHaveOneMatchingRingAndMoveRight() {
        val rng = Rng(2)
        for (lv in 1..GapRing.MAX_LEVEL) repeat(200) {
            val t = GapRing.trial(lv, rng)
            assertEquals(GapRing.options(lv), t.options.size)
            assertEquals(1, t.options.count { it.gap == t.gap })
            assertEquals(t.options.size, t.options.map { it.gap }.toSet().size)
            assertTrue(t.endX >= t.startX); assertTrue(t.options.all { it.x in 0f..0.95f })
            if (lv < 5) assertTrue(t.gap % 2 == 0)
        }
        assertTrue(GapRing.trial(4, Rng(1)).options.maxOf { it.x } > 0.8f)
        assertEquals(2, GapRing.nextLevel(1, 10, 10, 3000)); assertEquals(1, GapRing.nextLevel(2, 5, 10, 3000))
    }
}
