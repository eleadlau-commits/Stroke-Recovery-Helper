package srh.desk

import srh.core.Bank
import srh.core.WrittenJyutping
import java.io.File
import kotlin.test.*

class WordSearchTest {
    private val root = File("../content")
    private val bank by lazy {
        WrittenJyutping.load(File(root, "pack/written_jyutping.tsv").readText())
        Bank.default(emptyList(), File(root, "pack/bank_ext.tsv").readText(), File(root, "phrases.tsv").readText(), ext = true)
    }

    @Test fun gridsHoldEachWordOnceInAllowedDirections() {
        val words = Sort.pool(bank) { File(root, "img/$it.jpg").exists() }.values.flatten()
        val filler = bank.words.flatMap { NamingSession.shownWord(it).toList() }.filter { it.code in 0x4E00..0x9FFF }.distinct()
        val rng = Rng(8)
        for (lv in 1..WordSearch.MAX_LEVEL) repeat(60) {
            val g = WordSearch.make(lv, words, filler, rng)
            val (n, count) = WordSearch.shape(lv)
            assertEquals(n * n, g.chars.size); assertEquals(count, g.words.size)
            for (w in g.words) {
                assertEquals(w.text, w.cells.map { g.chars[it] }.joinToString(""))
                assertEquals(1, WordSearch.occurrences(g.chars, n, w.text, WordSearch.downAllowed(lv)))
                val step = w.cells[1] - w.cells[0]
                assertTrue(step == 1 || (step == n && lv >= 3))
            }
            assertEquals(g.words.sumOf { it.cells.size }, g.words.flatMap { it.cells }.toSet().size)   // no crossings
        }
    }

    @Test fun selectionRunsInALine() {
        assertEquals(listOf(0, 1, 2), WordSearch.extend(listOf(0, 1), 2, 4))
        assertEquals(listOf(5), WordSearch.extend(listOf(0, 1), 5, 4))
        assertEquals(listOf(1, 5), WordSearch.extend(listOf(1), 5, 4))
        assertEquals(listOf(4), WordSearch.extend(listOf(3), 4, 4))   // no wrapping to the next row
    }
}
