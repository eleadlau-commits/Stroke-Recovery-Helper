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

    /** The links that get a typed question or sentence must have a hand-check error rate under 10% (content/src/network_checked.tsv). */
    @Test fun typedLinksPassTheHandCheck() {
        val rows = File("../content/src/network_checked.tsv").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('|') }
        var n = 0; var bad = 0
        for (r in rows) {
            val a = net.indexOf(r[0]) ?: continue; val b = net.indexOf(r[1]) ?: continue
            val l = net.links(a).firstOrNull { it.other(a) == b && it.type == r[2] } ?: continue
            if (!l.typedOk) continue
            n++; if (r[4] != "ok") bad++
        }
        assertTrue(n >= 50, "only $n hand-checked typed links")
        assertTrue(bad * 10 < n, "typed links: $bad of $n wrong in the hand check (10% or more): use the neutral prompt")
    }

    /** "Which is the opposite?" only for hand-made links (the base build asked duck -> chicken as an opposite, from a ConceptNet antonym). */
    @Test fun oppositeOnlyFromHandMadeLinks() {
        for (level in 1..6) for (seed in 1..300) {
            val q = pack.networkLink(level, Random(seed * 13 + level)) ?: continue
            if (q.prompt.en != "Which is the opposite?") continue
            val cue = net.indexOf((q.stim as Stim.Big).cell.key)!!; val right = net.indexOf(q.options[q.answer[0]].key)!!
            assertTrue(net.links(cue).first { it.other(cue) == right }.humanMade, "opposite asked from a machine link: ${(q.stim as Stim.Big).cell.en}")
        }
        val duck = net.indexOf("duck")!!; val chicken = net.indexOf("chicken")!!
        val l = net.links(duck).first { it.other(duck) == chicken }
        if (l.type == "opposite") assertFalse(l.typedOk)
        assertFalse(net.explainSlip("chicken", "duck")?.en.orEmpty().contains("opposite"))
        assertTrue(net.links.filter { it.type == "opposite" && it.typedOk }.all { it.humanMade })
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

    /** A wrong option must never be able to be right. Generates thousands of questions and checks every wrong option against the whole network, at every level. */
    @Test fun noWrongOptionCanAlsoBeRight() {
        var asked = 0; val dump = StringBuilder()
        for (level in 1..6) for (seed in 1..700) {
            val q = pack.networkLink(level, Random(seed * 31 + level)) ?: continue
            asked++
            val cue = net.indexOf((q.stim as Stim.Big).cell.key)!!; val right = net.indexOf(q.options[q.answer[0]].key)!!
            val a = net.concepts[right]
            q.options.forEachIndexed { k, o ->
                if (k == q.answer[0]) return@forEachIndexed
                val d = net.indexOf(o.key)!!; val x = net.concepts[d]
                assertFalse(net.linked(cue, d) || net.linked(right, d), "L$level linked: ${x.en}")
                assertFalse(net.related(cue, d) || net.related(right, d), "L$level shares a neighbour: ${net.concepts[cue].en}/${a.en} vs ${x.en}")
                assertTrue(net.clusterSimilarity(cue, d) < 0.22 && net.clusterSimilarity(right, d) < 0.22, "L$level close in meaning: ${x.en}")
                assertTrue(x.pos == a.pos && x.register != 'W', "L$level kind: ${x.en}")
                if (a.pos == "n") assertTrue(x.concrete, "L$level abstract option ${x.en}") else assertTrue(x.zipf in 3.8..5.5, "L$level rare or function-word option ${x.en}")
                assertTrue(x.en !in setOf("thousand", "hundred", "million", "billion"), "number as option ${x.en}")
                if (level <= 2) assertTrue(x.domain != a.domain && x.domain != net.concepts[cue].domain, "L$level easy option in the same domain: ${x.en}")
                dump.append("$level|${net.concepts[cue].id}|${a.id}|${x.id}\n")
            }
        }
        assertTrue(asked > 1500, "asked $asked")
        File("build").mkdirs(); File("build/network_questions.txt").writeText(dump.toString())
    }

    @Test fun pictureQuestionsUseOnlyEverydayThings() {
        repeat(1500) { i ->
            val q = pack.network!!.question(1 + i % 6, Random(i), pack.cells, pictureOnly = true) ?: return@repeat
            (q.options + (q.stim as Stim.Big).cell).forEach { assertTrue(net.concepts[net.indexOf(it.key)!!].concrete && it.glyph.isNotEmpty(), "picture option ${it.en}") }
        }
    }

    @Test fun linkGameGoesUpToLevelSix() = assertEquals(6, Game.LINK.maxLevel)
}
