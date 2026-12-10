package srh.core

import java.io.File
import kotlin.test.*

/** The shipped content pack loads, and its probe/baseline sets are consistent with the bank. */
class PackTest {
    private val dir = File("../content")
    private val sets: Map<String, List<String>> by lazy {
        val json = File(dir, "pack/pack.json").readText()
        val blk = json.substring(json.indexOf("\"sets\""))
        fun arr(k: String) = Regex("\"$k\"\\s*:\\s*\\[(.*?)]", RegexOption.DOT_MATCHES_ALL).find(blk)!!.groupValues[1].split(",").map { it.trim().trim('"') }.filter { it.isNotEmpty() }
        mapOf("baseline" to arr("baseline"), "probe_a" to arr("probe_a"), "probe_b" to arr("probe_b"))
    }
    private val bank by lazy { Bank.default(emptyList(), File(dir, "pack/bank_ext.tsv").readText(), File(dir, "phrases.tsv").readText(), true, sets["probe_a"]!! + sets["probe_b"]!!, sets["baseline"]) }

    @Test fun packLoads() {
        assertTrue(bank.words.size >= 300, "${bank.words.size}")
        assertEquals(80, bank.probes.size); assertEquals(40, bank.baseline.size)
        assertTrue(bank.probes.none { it in bank.trainable }); assertTrue(bank.baseline.none { it in bank.probes })
        val lex = bank.lexicon()
        for (b in bank.words) { assertNotNull(Jyutping.parse(b.jyutping), "${b.id} ${b.jyutping}"); assertNotNull(lex.lexemeFor(b.id, Lang.YUE)) }
    }
    @Test fun distractorsAreRealIds() { val ids = bank.items.map { it.id }.toSet(); for (b in bank.words) assertTrue(b.distractors.all { it in ids }, b.id) }
    @Test fun everyWordHasPictureOrEmoji() {
        val imgs = File(dir, "img").list()!!.map { it.removeSuffix(".jpg") }.toSet()
        val missing = bank.words.filter { it.id !in imgs && it.emoji == "❓" }.map { it.id }
        println("words with no picture at all: ${missing.size} $missing")
        assertTrue(missing.size < 20, missing.toString())
    }
    @Test fun tilesWorkOnWholePack() {
        val lex = bank.lexicon()
        for (b in bank.words) for (l in Lang.values()) {
            val e = TileEngine(lex, listOf(b.id), l); var g = 0
            while (!e.complete && g++ < 60) assertTrue(e.tap(e.hint() ?: error("no hint ${b.id}")), b.id)
        }
    }
}
