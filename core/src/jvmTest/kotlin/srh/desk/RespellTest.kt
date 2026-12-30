package srh.desk

import kotlin.test.Test
import kotlin.test.assertEquals

class RespellTest {
    @Test fun longIsCoeng4() {
        assertEquals("量腸短", Respell.forVoice("量長短"))
        assertEquals("腸針指住三", Respell.forVoice("長針指住三"))
        assertEquals("好腸", Respell.forVoice("好長"))
    }
    @Test fun growAndHeadKeepZoeng2() {
        assertEquals("佢長大咗", Respell.forVoice("佢長大咗"))
        assertEquals("校長同家長", Respell.forVoice("校長同家長"))
        assertEquals("教會的長老", Respell.forVoice("教會的長老"))
    }
    @Test fun otherTextUnchanged() { assertEquals("我想飲茶", Respell.forVoice("我想飲茶")) }
}
