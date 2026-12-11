package srh.games

import java.io.File
import kotlin.random.Random
import kotlin.test.*

class NetworkTest {
    private val net: WordNetwork by lazy { WordNetwork.parse(File("../content/pack/network.tsv").readText()) }
    private val pack: PackContent by lazy { PackContent.parse(File("../content/pack/pack.json").readText()).also { it.network = net } }

    @Test fun networkIsBigAndWellFormed() {
        assertTrue(net.concepts.size >= 5000, "${net.concepts.size} words"); assertTrue(net.links.size >= 20000, "${net.links.size} links")
        assertEquals(net.concepts.size, net.concepts.map { it.id }.toSet().size)
        net.links.forEach { assertTrue(it.a in net.concepts.indices && it.b in net.concepts.indices && it.a != it.b && it.strength in 0.0..1.0 && it.conf in 0.0..1.0 && it.grade in 1..5 && it.type.isNotEmpty() && it.src.isNotEmpty()) }
        assertEquals(net.links.size, net.links.map { minOf(it.a, it.b) to maxOf(it.a, it.b) }.toSet().size, "one link per pair")
    }

    @Test fun everyHandMadeLinkIsKept() {
        val hand = net.links.filter { it.humanMade }
        assertTrue(hand.size >= 220, "${hand.size}")
        assertTrue(hand.all { it.strength >= 0.84 && it.conf >= 0.9 })
    }

    @Test fun pictureWordsAreTheOnesWithAnImageInThePack() {
        assertEquals(pack.cells.keys, net.concepts.filter { it.pictured }.map { it.id }.toSet())
    }

    @Test fun networkQuestionsAreRealLinksAndDistractorsAreNotLinked() {
        var asked = 0
        for (level in 1..6) for (seed in 1..150) {
            val q = pack.networkLink(level, Random(seed * 7 + level)) ?: continue
            asked++
            val cue = net.indexOf((q.stim as Stim.Big).cell.key)!!; val right = net.indexOf(q.options[q.answer[0]].key)!!
            val l = net.links(cue).first { it.other(cue) == right }
            assertTrue(l.type in WordNetwork.QUESTION_TYPES && l.grade in net.gradeRange(level), "L$level ${l.type} g${l.grade}")
            assertTrue(l.conf >= WordNetwork.MIN_CONF || l.humanMade)
            assertEquals(q.options.size, q.options.map { it.key }.toSet().size)
            q.options.forEachIndexed { k, c -> if (k != q.answer[0]) assertFalse(net.linked(cue, net.indexOf(c.key)!!), "distractor ${c.en} linked to ${(q.stim as Stim.Big).cell.en}") }
            // a question is all pictures or all text, never a mix
            assertEquals(1, (q.options + q.stim.let { (it as Stim.Big).cell }).map { it.glyph.isEmpty() }.toSet().size)
        }
        assertTrue(asked > 600, "asked $asked")
    }

    @Test fun higherLevelsUseWeakerOrRarerLinks() {
        fun avg(level: Int) = (1..300).mapNotNull { pack.networkLink(level, Random(it)) }.map { q ->
            val cue = net.indexOf((q.stim as Stim.Big).cell.key)!!; net.strength(cue, net.indexOf(q.options[q.answer[0]].key)!!) }.average()
        assertTrue(avg(1) > avg(6), "easy ${avg(1)} vs hard ${avg(6)}")
    }
}
