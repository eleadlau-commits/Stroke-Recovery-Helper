package srh.desk

import srh.core.Bank
import srh.core.WrittenJyutping
import java.io.File
import kotlin.test.*

class SentencesTest {
    private val root = File("../content")
    private val bank = run {
        WrittenJyutping.load(File(root, "pack/written_jyutping.tsv").readText())
        Bank.default(emptyList(), File(root, "pack/bank_ext.tsv").readText(), File(root, "phrases.tsv").readText(), ext = true)
    }
    private val pic = { id: String -> File(root, "img/$id.jpg").exists() }

    @Test fun everyBuildLevelHasSentences() {
        val rng = Rng(3)
        for (lv in 1..Sentences.MAX_LEVEL) repeat(30) {
            val b = Sentences.build(lv, rng)
            assertEquals(minOf(lv + 2, 5), b.chunks.size); assertNotEquals(b.chunks.indices.toList(), b.tiles)
        }
    }

    @Test fun clozeHasOneWordThatFits() {
        val pool = Sentences.clozePool(bank, pic)
        assertTrue(pool.size > 100, "${pool.size}")
        val rng = Rng(5)
        for (lv in 1..Sentences.MAX_LEVEL) repeat(200) {
            val c = Sentences.cloze(lv, pool, bank, pic, rng)
            assertEquals(if (lv >= 3) 4 else 3, c.options.size)
            assertEquals(c.item, c.options[c.answer]); assertTrue(c.shown.contains("＿＿")); assertFalse(c.full.contains("＿＿"))
            val fam = Sentences.clozeFamily(c.item.category)
            c.options.filter { it != c.item }.forEach { assertNotEquals(fam, Sentences.clozeFamily(it.category), "${c.shown} ${it.yue}") }
        }
    }

    @Test fun broaderWordsAreHintsNotAnswers() {
        assertEquals("花", Broader.said("rose", "玫瑰", "花")?.spoken)
        assertNull(Broader.said("rose", "玫瑰", "玫瑰花"))
        assertEquals("水果", Broader.said("mango", "芒果", "水果")?.written)
        assertNull(Broader.said("peanut", "花生", "花生"))
        assertNull(Broader.said("car", "汽車", "車"))   // 車 is accepted for a car (srh.core.Alternates), not a hint
    }

    @Test fun namingLevelFollowsAnswersAndTime() {
        var t = 0L
        fun run(rightUnaided: Int, ms: Long): Int {
            val items = List(8) { NamingItem("w$it", "字", "字", "zi6", "w", emptyList()) }
            val s = NamingSession(items, "s") { t }
            repeat(8) { i -> t += ms; s.answer(if (i < rightUnaided) srh.core.Verdict.RIGHT else srh.core.Verdict.NOT_YET, "asr") }
            return s.nextLevel(2)
        }
        assertEquals(3, run(8, 5000)); assertEquals(2, run(8, 30000)); assertEquals(1, run(3, 5000)); assertEquals(2, run(6, 5000))
    }
}
