package srh.desk

import kotlin.test.*

class ClearSpeechTest {
    @Test fun chainsGrowFromWordToSentence() {
        ClearSpeech.chains.forEach { c ->
            assertEquals(3, c.size)
            assertTrue(c[0].all { ch -> c[1].contains(ch) && c[2].contains(ch) }, "$c")   // the word is carried through
            assertTrue(ClearSpeech.beats(c[0]).size < ClearSpeech.beats(c[1]).size + 1 && ClearSpeech.beats(c[1]).size < ClearSpeech.beats(c[2]).size, "$c")
            assertTrue(ClearSpeech.beats(c[2]).size <= 12, "$c")
        }
        assertEquals(8, ClearSpeech.session(ClearSpeech.chains.size - 1).size)
        assertEquals(ClearSpeech.chains.size, ClearSpeech.asks.size)
        ClearSpeech.chains.zip(ClearSpeech.asks).forEach { (c, a) -> assertTrue(a.keys.any { c[2].contains(it) || c[0].contains(it) } || a.keys.isNotEmpty(), a.shown) }
        assertTrue(ClearSpeech.saidIt(ClearSpeech.asks[0], "我想飲奶茶"))
        assertEquals(listOf(0, 1, 2, 4, 5), ClearSpeech.beats("外面下，雨傘"))
    }

    @Test fun marksToneAndUnclear() {
        val pron = srh.speech.CharPron(mapOf('茶' to srh.core.Syl("c", "aa", "", 4), '查' to srh.core.Syl("c", "aa", "", 4), '叉' to srh.core.Syl("c", "aa", "", 1),
            '喝' to srh.core.Syl("h", "o", "t", 3), '我' to srh.core.Syl("ng", "o", "", 5)))
        assertEquals(listOf(ClearSpeech.Mark.UNCLEAR, ClearSpeech.Mark.TONE), ClearSpeech.marks("喝茶", "叉", pron))
        assertEquals(listOf(ClearSpeech.Mark.CLEAR, ClearSpeech.Mark.CLEAR), ClearSpeech.marks("喝茶", "喝查", pron))
    }
}

class ClearSpeechSaidTest {
    private val pron = srh.speech.CharPron.parse(java.io.File("../content/chars_jyutping.tsv").readText())
    @Test fun soundAndModelCount() {
        val ask = ClearSpeech.Ask("你想喝甚麼？", "你想飲乜嘢？", listOf("茶"))
        kotlin.test.assertTrue(ClearSpeech.saidIt(ask, "我想饮茶"))
        val tv = ClearSpeech.Ask("晚上你和太太做甚麼？", "夜晚你同太太做乜嘢？", listOf("電視"))
        kotlin.test.assertTrue(ClearSpeech.saidIt(tv, "我哋睇电视", pron))
        kotlin.test.assertFalse(ClearSpeech.saidIt(tv, "我哋去街", pron))
        kotlin.test.assertTrue(ClearSpeech.saidIt(ClearSpeech.Ask("a", "a", listOf("公園")), "我朝早去公原散步", pron, "我每天早上去公園散步"))
    }
}
