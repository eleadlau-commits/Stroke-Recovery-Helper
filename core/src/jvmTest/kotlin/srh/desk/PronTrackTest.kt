package srh.desk

import srh.core.BankItem
import kotlin.test.*

class PronTrackTest {
    private val pron = srh.speech.CharPron.parse(java.io.File("../content/chars_jyutping.tsv").readText())

    @Test fun slipsAreOnePartChanged() {
        // 詩 si1 heard as 史 si2: a tone slip
        assertEquals(listOf(PronTrack.Slip("tone", "1", "2")), PronTrack.slips("詩", "史", pron))
        // 你 nei5 heard as 李 lei5: the everyday n/l, not a slip
        assertTrue(PronTrack.slips("你", "李", pron).isEmpty())
        // a different word altogether, and the same character: nothing
        assertTrue(PronTrack.slips("茶", "書", pron).isEmpty())
        assertTrue(PronTrack.slips("飲茶", "飲茶", pron).isEmpty())
        // lengths differ: not lined up
        assertTrue(PronTrack.slips("飲茶", "我飲茶", pron).isEmpty())
    }

    @Test fun weakNeedsTwoAndDrillFindsTheSound() {
        val w = PronTrack.weak(listOf("詩" to "史", "詩人" to "史人", "茶" to "茶"), pron)
        assertEquals(PronTrack.Slip("tone", "1", "2"), w.first().first)
        assertEquals(2, w.first().second)
        val words = listOf(BankItem("a", "x", "", "書", "syu1"), BankItem("b", "x", "", "茶", "caa4"), BankItem("c", "x", "", "雞", "gai1"))
        val d = PronTrack.drill(w.first().first, words, Rng(1))
        assertEquals(setOf("書", "雞"), d.toSet())
        assertTrue(PronTrack.describe(w.first().first).contains("第 1 聲"))
    }
}
