package srh.desktop

import kotlin.test.*

class StoreTest {
    @Test fun settingsPersistAndPackLoads() {
        val dir = kotlin.io.path.createTempDirectory("srh").toFile()
        val s = Store(dir)
        s.contentWidth = 0.7f; s.voiceRate = -20; s.recentWords = (1..80).map { "w$it" }
        val t = Store(dir)
        assertEquals(0.7f, t.contentWidth); assertEquals(-20, t.voiceRate); assertEquals(60, t.recentWords.size)
        s.append(listOf("{\"a\":1}", "{\"a\":2}")); assertEquals(2, t.logLines())
        val bank = Pack.bank()
        assertTrue(bank.words.size > 500, "pack bank loaded: ${bank.words.size}")
        assertTrue(Pack.hasPicture("apple"))
        assertNotNull(picture("apple"))
    }
}
