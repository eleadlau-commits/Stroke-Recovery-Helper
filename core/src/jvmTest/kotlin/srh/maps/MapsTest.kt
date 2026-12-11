package srh.maps

import srh.core.Lang
import srh.games.WordNetwork
import java.io.File
import kotlin.random.Random
import kotlin.test.*

class MapsTest {
    private val net: WordNetwork by lazy { WordNetwork.parse(File("../content/pack/network.tsv").readText()) }
    private fun attempt(c: String, lang: String, credit: String, cls: String, day: Int, matched: String? = null, realWord: Boolean? = null, assist: String = "NONE") =
        "{\"type\":\"attempt\",\"session\":\"s\",\"id\":1,\"concept\":\"$c\",\"lang\":\"$lang\",\"at\":${day * 86_400_000L},\"stage\":\"CUED\",\"mode\":\"TRAIN\",\"source\":\"CARER\",\"class\":\"$cls\",\"credit\":\"$credit\",\"cues\":0,\"v\":2,\"cueLevel\":\"NONE\",\"assist\":\"$assist\",\"carerPresent\":true" +
            (matched?.let { ",\"matched\":\"$it\"" } ?: "") + (realWord?.let { ",\"realWord\":$it" } ?: "") + "}"
    private fun choice(c: String, lang: String, ok: Boolean, picked: String, day: Int) =
        "{\"type\":\"choice\",\"session\":\"s\",\"at\":${day * 86_400_000L},\"concept\":\"$c\",\"lang\":\"$lang\",\"picked\":\"$picked\",\"options\":4,\"correct\":$ok,\"class\":\"X\",\"latencyMs\":1,\"again\":false,\"v\":2,\"cueLevel\":\"NONE\",\"assist\":\"NONE\",\"carerPresent\":false}"

    @Test fun readsAttemptsChoicesAndSkipsErrorless() {
        val t = Trials.read(listOf(attempt("apple", "YUE", "FULL", "CORRECT", 1), choice("dog", "EN", false, "cat", 2),
            attempt("apple", "YUE", "FULL", "CORRECT", 1).replace("CUED", "ERRORLESS"), "{\"type\":\"gamelevel\"}"))
        assertEquals(2, t.size); assertEquals(MapTask.UNDERSTAND, t[1].task); assertEquals("cat", t[1].response)
    }

    @Test fun spTableIsAProbabilityTableAndTypicalIsMostlyCorrect() {
        for (r in SpTable.P) for (c in r) assertEquals(1.0, c.sum(), 0.01)
        val i = SpTable.LEVELS.indexOfFirst { it >= 0.99 }; assertTrue(SpTable.P[i][i][0] > 0.9)
        val lo = SpTable.P[0][0]; assertTrue(lo[0] < 0.3, "very weak weights should rarely name correctly")
    }

    /** Parameter recovery: counts generated from a known grid cell should be fitted near that cell. */
    @Test fun recoversWeakMeaningVersusWeakSound() {
        fun counts(i: Int, j: Int, n: Int, seed: Int): IntArray { val r = Random(seed); val p = SpTable.P[i][j]; val c = IntArray(6)
            repeat(n) { var u = r.nextDouble(); var k = 0; while (k < 5 && u > p[k]) { u -= p[k]; k++ }; c[k]++ }; return c }
        fun lines(c: IntArray): List<String> { val cls = listOf("CORRECT", "SEMANTIC", "PHONOLOGICAL", "MIXED", "UNRELATED", "NEOLOGISM"); var d = 0
            return c.indices.flatMap { k -> List(c[k]) { attempt("apple", "YUE", if (k == 0) "FULL" else "NONE", cls[k], d++ / 10, realWord = if (k == 2) true else null) } } }
        val n = SpTable.LEVELS.size
        val semWeak = Lesion.fit(Trials.read(lines(counts(4, n - 3, 150, 1))), Lang.YUE)
        val sndWeak = Lesion.fit(Trials.read(lines(counts(n - 3, 4, 150, 2))), Lang.YUE)
        assertTrue(semWeak.fitted && sndWeak.fitted)
        assertTrue(semWeak.s!!.first < semWeak.p!!.first, "meaning weaker: s ${semWeak.s} p ${semWeak.p}")
        assertTrue(sndWeak.p!!.first < sndWeak.s!!.first, "sound weaker: s ${sndWeak.s} p ${sndWeak.p}")
        assertTrue(semWeak.s!!.second <= SpTable.LEVELS[4] && SpTable.LEVELS[4] <= semWeak.s!!.third)
    }

    @Test fun tooFewTriesGivesNoFit() {
        val p = Lesion.fit(Trials.read(List(10) { attempt("apple", "YUE", "FULL", "CORRECT", it) }), Lang.YUE)
        assertFalse(p.fitted); assertNull(p.s); assertEquals(10, p.used)
    }

    @Test fun soundErrorsMergeForCantoneseAndWhenTheFlagIsMissing() {
        assertEquals(-1, Lesion.category("PHONOLOGICAL", null)); assertEquals(2, Lesion.category("TONE_ERROR", true)); assertEquals(5, Lesion.category("TONE_ERROR", false))
        fun mk(lang: String, rw: Boolean?) = List(25) { attempt("apple", lang, "FULL", "CORRECT", it) } + List(10) { attempt("apple", lang, "NONE", "PHONOLOGICAL", it, realWord = rw) }
        val yue = Lesion.fit(Trials.read(mk("YUE", true)), Lang.YUE); assertTrue(yue.soundMerged); assertEquals(0, yue.counts[2]); assertEquals(10, yue.counts[5])
        val enSplit = Lesion.fit(Trials.read(mk("EN", true)), Lang.EN); assertFalse(enSplit.soundMerged); assertEquals(10, enSplit.counts[2])
        val enUnknown = Lesion.fit(Trials.read(mk("EN", null)), Lang.EN); assertTrue(enUnknown.soundMerged); assertEquals(35, enUnknown.used)
    }

    @Test fun normalToneMergerIsDropped() {
        assertTrue(Lesion.onlyMerger("ping4 gwo2", "ping4 gwo5")); assertFalse(Lesion.onlyMerger("ping4 gwo2", "ping4 gwo3"))
        val line = attempt("apple", "YUE", "NONE", "TONE_ERROR", 1).replace("\"v\":2", "\"jyutping\":\"ping4 gwo5\",\"v\":2")
        val p = Lesion.fit(Trials.read(listOf(line)), Lang.YUE) { "ping4 gwo2" }; assertEquals(1, p.mergersDropped); assertEquals(0, p.used)
    }

    @Test fun omissionsHeavyProfileIsFlaggedAsMinority() {
        val lines = List(30) { attempt("apple", "YUE", "FULL", "CORRECT", it) } + List(40) { attempt("apple", "YUE", "NONE", "NO_RESPONSE", it) }
        assertTrue(Lesion.fit(Trials.read(lines), Lang.YUE).minority)
    }

    @Test fun layoutPlacesMostPictureWordsInsideTheSquare() {
        val lay = SemanticLayout.of(net)
        val pics = net.concepts.indices.filter { net.concepts[it].pictured }
        assertTrue(pics.count { lay.placed[it] } > pics.size * 0.8)
        for (i in pics) if (lay.placed[i]) { assertTrue(lay.x[i] in -0.1..1.1 && lay.y[i] in -0.1..1.1) }
        // words in the same cluster sit closer together than random pairs
        val r = Random(3); var same = 0.0; var rnd = 0.0; var ns = 0; var nr = 0
        repeat(4000) { val a = pics[r.nextInt(pics.size)]; val b = pics[r.nextInt(pics.size)]; if (a == b || !lay.placed[a] || !lay.placed[b]) return@repeat
            val d = kotlin.math.hypot(lay.x[a] - lay.x[b], lay.y[a] - lay.y[b]); if (net.concepts[a].cluster == net.concepts[b].cluster) { same += d; ns++ } else { rnd += d; nr++ } }
        if (ns > 0) assertTrue(same / ns < rnd / nr)
    }

    @Test fun buildsAllFourMapsWithGroupRangesOnlyWhenEnoughData() {
        val words = net.concepts.filter { it.pictured && it.domain == "food" }.take(8).map { it.id }
        val lines = words.flatMapIndexed { i, w -> List(3) { d -> attempt(w, "YUE", if ((i + d) % 2 == 0) "FULL" else "NONE", if ((i + d) % 2 == 0) "CORRECT" else "SEMANTIC", d, matched = words[(i + 1) % words.size]) } } +
            words.flatMap { w -> List(3) { d -> attempt(w, "EN", "FULL", "CORRECT", d) } }
        val r = Maps.build(lines, net, { c, _ -> c }, { "other" })
        val m = r.meaning[Lang.YUE to MapTask.SAY]!!
        assertEquals(words.size, m.dots.size)
        val food = m.regions.first { it.region == "food" }; assertNotNull(food.estimate); assertTrue(food.estimate!!.second <= food.estimate!!.first)
        assertTrue(r.confusion.total > 0); assertTrue(r.confusion.swaps.all { it.lang == Lang.YUE })
        val ov = r.overlay[MapTask.SAY]!!; assertEquals(words.size, ov.pairs.size); assertNull(ov.overlap)   // fewer than 20 paired words
        assertTrue(ov.pairs.all { it.quadrant == Quadrant.BOTH || it.quadrant == Quadrant.EN_ONLY })
        val few = Maps.build(lines.take(4), net, { c, _ -> c }, { "other" }).meaning[Lang.YUE to MapTask.SAY]!!
        assertTrue(few.regions.all { it.estimate == null })
    }

    @Test fun overlapIsPositiveWhenTheSameWordsFailInBothLanguages() {
        val ps = List(40) { i -> val ok = i % 2 == 0; LangPair("w$i", 3, if (ok) 3 else 0, 3, if (ok) 3 else 0, if (ok) Quadrant.BOTH else Quadrant.NEITHER) }
        val o = Maps.logOdds(ps); assertTrue(o.second > 0)
    }
}
