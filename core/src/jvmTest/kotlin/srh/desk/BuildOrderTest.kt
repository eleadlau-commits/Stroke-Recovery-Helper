package srh.desk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BuildOrderTest {
    private fun build(s: String): Build { val c = s.split('|'); return Build(c.joinToString(""), c, c.indices.reversed().toList(), Sentences.orders(c)) }

    @Test fun timeOrPersonFirstBothRight() {
        val b = build("我|今天|很|累。")
        assertTrue(b.accepts(emptyList(), 0)); assertTrue(b.accepts(emptyList(), 1))
        assertTrue(b.accepts(listOf(1), 0)); assertFalse(b.accepts(listOf(1), 2))
        assertEquals("今天我很累。", b.text(listOf(1, 0, 2, 3)))
        val c = build("晚上|我們|一起|看電視。")
        assertEquals("我們晚上一起看電視。", c.text(listOf(1, 0, 2, 3)))
        val d = build("今天下午兩點，|我|要|去|覆診。")
        assertEquals("我今天下午兩點要去覆診。", d.text(listOf(1, 0, 2, 3, 4)))
        assertEquals(2, d.next(listOf(1, 0)))
    }

    @Test fun otherSentencesOneOrder() {
        assertEquals(1, Sentences.orders("媽媽|在|煮飯。".split('|')).size)
        assertEquals(1, Sentences.orders("天氣冷，|要|穿|外套。".split('|')).size)
        assertEquals(2, Sentences.orders("我|每天|聽|一段|聖經。".split('|')).size)
    }
}
