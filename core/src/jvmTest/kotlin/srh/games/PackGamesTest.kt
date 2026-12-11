package srh.games

import srh.core.Lang
import java.io.File
import kotlin.random.Random
import kotlin.test.*

class PackGamesTest {
    private val pack: PackContent by lazy { PackContent.parse(File("../content/pack/pack.json").readText()) }

    @Test fun jsonParserHandlesTheBasics() {
        val v = Json.parse("""{"a":[1,2.5,-3e2,true,false,null],"b":{"c":"x\"y\\z\n你"},"d":""}""") as Map<*, *>
        assertEquals(listOf(1.0, 2.5, -300.0, true, false, null), v["a"]); assertEquals("x\"y\\z\n你", (v["b"] as Map<*, *>)["c"]); assertEquals("", v["d"])
        assertEquals(emptyList<Any>(), Json.parse(" [ ] ")); assertEquals(emptyMap<String, Any>(), Json.parse("{}"))
    }

    @Test fun packTablesLoad() {
        assertTrue(pack.sentences.size >= 100 && pack.questions.size >= 100 && pack.scripts.size >= 50 && pack.passages.size >= 10 && pack.links.size >= 200)
        assertTrue(pack.passages.all { it.questions.isNotEmpty() }); assertTrue(pack.cells.size >= 400)
        assertTrue(pack.exchanges(3).size > 100); pack.exchanges(3).forEach { assertNotEquals(it.ok.en, it.near.en) }
        (1..4).forEach { assertTrue(pack.buildable(it, Lang.EN).isNotEmpty(), "level $it") }
    }

    @Test fun everyPickGameStaysWellFormedWithThePack() {
        val people = listOf("mum", "dad", "son").map { Cell("🙂", it, it, "c_$it") }
        for (g in Game.values().filter { it.family == Family.PICK }) for (level in 1..g.maxLevel) for (seed in 1..80) {
            val q = Gen.make(g, level, Random(seed), Currency.HKD, Gen.WebState(), people, Today.DEFAULT, pack, FacetCtx(Lang.EN))
            if (q.spoken != null) continue
            assertTrue(q.options.size >= 2 && q.answer.all { it in q.options.indices }, "$g L$level")
            if (g != Game.ODD) assertEquals(q.options.size, q.options.toSet().size, "$g L$level ${q.options.map { it.en }}")
            assertTrue(q.prompt.en.isNotBlank() && q.prompt.yue.isNotBlank(), "$g prompt")
            q.options.forEach { assertTrue(it.glyph.isNotBlank() || (it.en.isNotBlank() && it.yue.isNotBlank()), "$g option") }
        }
    }

    @Test fun packLinksAreRealAndDistractorsAreNotLinked() {
        val linked = pack.links.flatMap { listOf(it.a to it.b, it.b to it.a) }.toSet()
        repeat(500) { i ->
            val q = pack.link(1 + i % 4, Random(i))!!
            val cue = (q.stim as Stim.Big).cell.key; val right = q.options[q.answer[0]].key
            assertTrue(cue to right in linked, "$cue -> $right")
            q.options.filterIndexed { k, _ -> k != q.answer[0] }.forEach { assertFalse(cue to it.key in linked, "distractor ${it.key} is linked to $cue") }
        }
    }

    @Test fun answerQuestionsMatchThePack() {
        val byQ = pack.questions.associateBy { it.q.en }
        repeat(500) { i ->
            val q = pack.answer(1 + i % 4, Random(i))!!; val src = byQ.getValue(q.prompt.en); val a = q.options[q.answer[0]]
            if (src.kind == "yn") assertEquals(src.ans.en.lowercase(), a.en) else assertEquals(src.ans.en, a.en)
            assertFalse(src.kind.endsWith("_personal"))
        }
    }

    @Test fun passageQuestionsMatchThePack() {
        val byQ = pack.passages.flatMap { p -> p.questions.map { (p.text.en) to it } }.associate { it.second.q.en to it }
        repeat(400) { i ->
            val q = pack.passageQuestion(1 + i % 6, Random(i))!!; val (text, src) = byQ.getValue(q.prompt.en)
            assertEquals(text, q.passage!!.en); val a = q.options[q.answer[0]]
            if (src.kind == "yn") assertEquals(src.ans.en.lowercase(), a.en) else assertEquals(src.ans.en, a.en)
        }
    }

    @Test fun orderEngineUsesPackSentences() {
        val e = OrderEngine(Game.SENTENCE, Lang.YUE, 2, total = 40, seed = 1, pack = pack)
        val seen = mutableSetOf<String>()
        repeat(40) { val q = e.current()!!; seen += q.tokens.joinToString("") { it.yue }; for (k in q.tokens.indices) e.tap(e.tiles.indexOf(k)); e.next() }
        assertTrue(seen.size > 10, "variety ${seen.size}")
    }
}
