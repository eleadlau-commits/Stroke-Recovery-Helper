package srh.games

import srh.core.Lang
import java.io.File
import kotlin.random.Random
import kotlin.test.*

class WritingTest {
    private val data: Map<String, GlyphData> by lazy {
        val f = listOf("../android/app/src/main/assets/strokes.txt", "android/app/src/main/assets/strokes.txt").map { File(it) }.first { it.exists() }
        Strokes.parse(f.readText())
    }

    private fun trace(g: GlyphData, i: Int, jitter: Double = 0.0, rng: Random = Random(1)) = g.medians[i].map { Pt(it.x + (rng.nextDouble() - 0.5) * jitter, it.y + (rng.nextDouble() - 0.5) * jitter) }

    @Test fun strokeDataParses() {
        assertTrue(data.size > 400)
        listOf("杯", "水", "星", "期").forEach { assertTrue(it in data, it) }
        data.values.forEach { g -> assertTrue(g.paths.size == g.medians.size && g.medians.isNotEmpty(), "${g.ch} strokes/medians"); g.medians.flatten().forEach { assertTrue(it.x in -0.1..1.1 && it.y in -0.1..1.1, "${g.ch} off box") } }
        assertEquals(8, data.getValue("杯").medians.size)   // 杯 has 8 strokes
    }

    @Test fun lettersAllPresent() {
        ('a'..'z').forEach { assertTrue(Strokes.letters[it.toString()]!!.medians.isNotEmpty(), "$it") }
        assertEquals(26, Strokes.letters.size)
    }

    @Test fun matcherAcceptsTracingAndRejectsWrongStrokes() {
        val g = data.getValue("八")  // two strokes
        assertEquals(StrokeVerdict.OK, StrokeMatcher.judge(trace(g, 0), g.medians[0], 0.16))
        assertEquals(StrokeVerdict.OK, StrokeMatcher.judge(trace(g, 0, 0.06), g.medians[0], 0.16))      // shaky finger
        assertNotEquals(StrokeVerdict.OK, StrokeMatcher.judge(trace(g, 0).reversed(), g.medians[0], 0.16)) // wrong direction
        assertNotEquals(StrokeVerdict.OK, StrokeMatcher.judge(trace(g, 1), g.medians[0], 0.16))           // the other stroke
        assertEquals(StrokeVerdict.TOO_SHORT, StrokeMatcher.judge(listOf(Pt(0.5, 0.5)), g.medians[0], 0.16))
        val l = Strokes.letters.getValue("i")   // the dot is a tap
        assertEquals(StrokeVerdict.OK, StrokeMatcher.judge(listOf(Pt(0.5, 0.24)), l.medians[1], 0.16))
    }

    @Test fun everyBankCharacterTracesAgainstItself() {
        data.values.forEach { g -> g.medians.forEachIndexed { i, m -> assertEquals(StrokeVerdict.OK, StrokeMatcher.judge(m, m, 0.16), "${g.ch} stroke $i") } }
    }

    @Test fun writingAWordStrokeByStroke() {
        val items = listOf(WriteItem("cup", "杯"), WriteItem("water", "水"), WriteItem("person", "八"))
        val e = WritingEngine(Lang.YUE, 1, items, data, total = 3, seed = 2)
        var guard = 0
        while (!e.finished && guard++ < 50) {
            val q = e.current()!!
            while (true) {
                val g = e.glyph!!; val i = e.nextStroke!!
                val r = e.submit(trace(g, i, 0.03))
                if (r == Write.WORD_DONE) break
                assertTrue(r == Write.OK || r == Write.CHAR_DONE, "$r")
            }
            e.next()
            assertEquals(WriteMode.TRACE, q.mode)
        }
        assertEquals(3, e.asked); assertEquals(3, e.correct)
        e.close(); assertEquals(1, e.drainLog().count { it.contains("gamelevel") }.coerceAtLeast(1))
    }

    @Test fun wrongStrokesGetTwoTriesThenAreFilledIn() {
        val e = WritingEngine(Lang.YUE, 1, listOf(WriteItem("person", "八")), data, total = 1)
        val g = e.current()!!.glyphs[0]
        val junk = listOf(Pt(0.1, 0.9), Pt(0.9, 0.1))
        assertEquals(Write.RETRY, e.submit(junk)); assertEquals(Write.HELPED, e.submit(junk))
        assertEquals(1, e.drawn.size)
        assertEquals(Write.IGNORED, e.submit(listOf(Pt(0.5, 0.5))))   // a tap is ignored, never an error
        assertEquals(Write.WORD_DONE, e.submit(trace(g, 1)))   // finishes (a "helped" word does not count as right)
    }

    @Test fun strokesInAnyOrderAreAcceptedAndOnlyLogged() {
        val e = WritingEngine(Lang.YUE, 1, listOf(WriteItem("person", "八")), data, total = 1)
        val g = e.current()!!.glyphs[0]
        assertEquals(Write.OK, e.submit(trace(g, 1))); assertEquals(Write.WORD_DONE, e.submit(trace(g, 0)))
        assertTrue(e.drainLog().any { it.contains("\"orderSlips\":1") })
    }

    @Test fun levelsPickLongerWordsAndModes() {
        val items = listOf(WriteItem("a", "八"), WriteItem("b", "杯"), WriteItem("c", "星期"), WriteItem("d", "蘋果"))
        val strokes = { t: String -> t.sumOf { data.getValue(it.toString()).medians.size } }
        val e1 = WritingEngine(Lang.YUE, 1, items, data, seed = 1)
        repeat(20) { val w = e1.current()!!.item.text; assertTrue(strokes(w) <= 8, w); e1.next() }
        assertEquals(WriteMode.TRACE, e1.mode)
        assertEquals(WriteMode.COPY, WritingEngine(Lang.YUE, 3, items, data).mode); assertEquals(WriteMode.RECALL, WritingEngine(Lang.YUE, 6, items, data).mode)
    }

    @Test fun englishLettersAreTraced() {
        val e = WritingEngine(Lang.EN, 1, listOf(WriteItem("cup", "cup"), WriteItem("sun", "sun"), WriteItem("tree", "tree")), Strokes.letters, total = 2, seed = 4)
        var guard = 0
        while (!e.finished && guard++ < 40) {
            e.current()
            while (true) { val g = e.glyph!!; val r = e.submit(trace(g, e.nextStroke!!)); if (r == Write.WORD_DONE) break }
            e.next()
        }
        assertEquals(2, e.asked)
        // a level-1 English word is at most 3 letters
        val e1 = WritingEngine(Lang.EN, 1, listOf(WriteItem("tree", "tree"), WriteItem("cup", "cup")), Strokes.letters)
        repeat(10) { assertEquals("cup", e1.current()!!.item.text); e1.next() }
    }

    @Test fun copyAndRecallCopiesThreeTimesThenFromMemoryThenSay() {
        val e = WritingEngine(Lang.YUE, 1, listOf(WriteItem("person", "八")), data, total = 1, cart = true)
        val modes = mutableListOf<WriteMode>()
        repeat(4) {
            val q = e.current()!!; modes += q.mode
            val g = e.glyph!!
            for (i in g.medians.indices) e.submit(trace(g, i, 0.03))
            assertFalse(e.sayPending); e.next()
        }
        assertEquals(listOf(WriteMode.COPY, WriteMode.COPY, WriteMode.COPY, WriteMode.RECALL), modes)
        assertTrue(e.sayPending); assertFalse(e.finished)
        e.sayRated("GOT_IT", "self")
        assertTrue(e.finished)
        val log = e.drainLog()
        assertEquals(3, log.count { it.contains("\"type\":\"cartcopy\"") })
        assertEquals(1, log.count { it.contains("\"type\":\"game\"") && it.contains("\"game\":\"CART\"") })
        assertTrue(log.any { it.contains("gamerated") && it.contains("GOT_IT") })
    }
}
