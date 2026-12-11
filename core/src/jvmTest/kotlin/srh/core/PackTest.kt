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
    /** Bracketed glosses ("put on (hat, glasses)") are for the carer: matching, voices and patient screens use the bare word. */
    @Test fun bracketedGlossesAreNeverMatchedShownOrSpoken() {
        assertEquals("put on", Gloss.strip("put on (hat, glasses)")); assertEquals("short", Gloss.strip("short (height)"))
        assertEquals("father-in-law", Gloss.strip("father-in-law (husband's father)")); assertEquals("cha chaan teng", Gloss.strip("cha chaan teng (HK café)"))
        assertEquals("(only)", Gloss.strip("(only)")); assertEquals("tea", Gloss.strip("tea"))
        val glossed = bank.items.filter { '(' in it.english }
        assertTrue(glossed.size >= 4, glossed.map { it.id }.toString())
        val lex = bank.lexicon()
        for (b in glossed) {
            val w = lex.lexemeFor(b.id, Lang.EN)!!.canonical
            assertFalse('(' in w, w); assertEquals(Gloss.strip(b.english), w)
            assertTrue(lex.find(w).any { it.conceptId == b.id }, "said \"$w\" does not match ${b.id}")
        }
        assertEquals("put on", srh.games.Cell("", "put on (hat, glasses)", "戴").label(Lang.EN))
        val net = srh.games.WordNetwork.parse(File(dir, "pack/network.tsv").readText())
        assertTrue(net.concepts.none { '(' in it.en }, net.concepts.filter { '(' in it.en }.take(5).joinToString { it.en })
    }
    @Test fun distractorsAreRealIds() { val ids = bank.items.map { it.id }.toSet(); for (b in bank.words) assertTrue(b.distractors.all { it in ids }, b.id) }
    @Test fun pictureLessWordsAreAllowedButCounted() {
        // Words with neither an image file nor an emoji are fine in the pack; the app leaves them out of picture exercises until a photo is added.
        val imgs = File(dir, "img").list()!!.map { it.removeSuffix(".jpg") }.toSet()
        val missing = bank.words.filter { it.id !in imgs && it.emoji == "❓" }.map { it.id }
        println("words with no picture at all (hidden from picture exercises): ${missing.size}")
        val shown = bank.words.size - missing.size
        assertTrue(shown >= 300, "only $shown words have a picture or emoji")
    }
    @Test fun tilesWorkOnWholePack() {
        val lex = bank.lexicon()
        for (b in bank.words) for (l in Lang.values()) {
            val e = TileEngine(lex, listOf(b.id), l); var g = 0
            while (!e.complete && g++ < 60) assertTrue(e.tap(e.hint() ?: error("no hint ${b.id}")), b.id)
        }
    }
}
