package srh.games

import srh.core.Lang
import kotlin.random.Random
import kotlin.test.*

/** The item-cue rule in the games: a question, clue or hint is offered only when it has a real answer, and never gives the word away. */
class CueRulesTest {
    @Test fun featureTermsThatContainTheNameAreNeverCues() {
        // phone: "phone people" / 打電話 contains the word
        assertTrue(Facets.yesDirect("phone", Facet.USE).isNotEmpty())
        assertTrue(Facets.cueable("phone", Facet.USE).isEmpty(), Facets.cueable("phone", Facet.USE).toString())
        assertNull(Facets.namingHints("phone", Lang.YUE)!!.use)
        // the Cantonese use cue never doubles 用嚟 (用嚟用嚟飲嘢)
        assertEquals("用嚟飲嘢", Facets.namingHints("cup", Lang.YUE)!!.use)
        for (it in Facets.items) for (f in Facet.values()) for (k in Facets.cueable(it.id, f)) assertFalse(Facets.leaks(it, Facets.term(f, k).text), "${it.id} $f $k")
    }

    @Test fun describeItAndWordMatchNeverShowTheNameBeforeTheNamingStep() {
        for (lang in listOf(Lang.EN, Lang.YUE)) for (level in 1..4) repeat(60) { seed ->
            val ctx = FacetCtx(lang, allowUnchecked = true); val rng = Random(seed * 31 + level)
            repeat(8) {
                val q = Facets.sfa(level, rng, ctx) ?: return@repeat
                val item = Facets.item(q.item) ?: return@repeat
                if (q.prompt.en.startsWith("Can you name")) return@repeat
                val shown = q.options.filterIndexed { i, _ -> i in q.answer }.map { T(it.yue, it.en) } + listOfNotNull(q.spoken)
                shown.forEach { t -> assertFalse(Facets.leaks(item, t), "${item.id} L$level: ${t.en} / ${t.yue}") }
            }
            val w = Facets.wordMatch(level, rng, ctx) ?: return@repeat
            val item = Facets.item(w.item)!!
            w.hints.mapNotNull { it.text }.forEach { t -> assertFalse(Facets.leaks(item, t), "${item.id}: ${t.en}") }
        }
    }

    @Test fun aHintStepWithNothingToGiveIsSkippedAndTheStepsGivenAreLogged() {
        val e = PickEngine(Game.ODD, Lang.EN, 1, total = 3, seed = 4)
        val q0 = e.current()!!
        // a ladder with an empty clue: the first tap goes straight to the next step that does something
        val f = PickEngine::class.java.getDeclaredField("cur"); f.isAccessible = true
        f.set(e, PickQ(q0.game, q0.level, q0.prompt, q0.stim, q0.options, q0.answer, hints = listOf(Hint(HintKind.CLUE, null), Hint(HintKind.CLUE, T("", "")), Hint(HintKind.HIGHLIGHT), Hint(HintKind.ANSWER))))
        assertEquals(HintKind.HIGHLIGHT, e.hint()!!.kind)
        assertEquals(HintKind.ANSWER, e.hint()!!.kind)
        val line = e.drainLog().last()
        assertTrue("\"hintKinds\":[\"HIGHLIGHT\",\"ANSWER\"]" in line, line)
    }
}
