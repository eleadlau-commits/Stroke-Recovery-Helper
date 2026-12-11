package srh.map

import srh.core.Assist
import java.io.File
import kotlin.test.*

class MapEstimatorTest {
    private fun t(pair: String, ok: Boolean, day: Double = 0.0, a: Assist = Assist.NONE, c: String = "c0") = PairTrial(pair, c, ok, 4, day, a)

    @Test fun moreCleanSuccessesNarrowTheRangeAndRaiseTheMean() {
        val e = MapEstimator()
        val few = e.fit((1..4).map { t("a", true) }, 0.0).pairs.single()
        val many = e.fit((1..12).map { t("a", true) }, 0.0).pairs.single()
        assertTrue(many.mean > few.mean); assertTrue(many.hi - many.lo < few.hi - few.lo); assertTrue(many.lo < many.mean && many.mean < many.hi)
    }

    @Test fun nothingIsLabelledByDefault() {
        val fit = MapEstimator().fit((1..30).map { t("a", true) }, 0.0)
        assertEquals(PairState.UNKNOWN, fit.pairs.single().state)
        assertEquals(PairState.SECURE, MapEstimator(labelsEnabled = true).fit((1..30).map { t("a", true) }, 0.0).pairs.single().state)
    }

    @Test fun helpedTrialsAreCountedButNotUsedAsEvidence() {
        val e = MapEstimator()
        val withHelp = e.fit((1..6).map { t("a", false) } + (1..10).map { t("a", true, a = Assist.MODELLED) }, 0.0).pairs.single()
        val without = e.fit((1..6).map { t("a", false) }, 0.0).pairs.single()
        assertEquals(10, withHelp.helpedTrials); assertEquals(6, withHelp.usableTrials); assertEquals(without.mean, withHelp.mean, 1e-9)
    }

    @Test fun oldTrialsCountLess() {
        val e = MapEstimator(tauDays = 20.0)
        val old = (1..8).map { t("a", false, day = 0.0) } + (1..4).map { t("a", true, day = 60.0) }
        val noDiscount = MapEstimator(tauDays = 1e9).fit(old, 60.0).pairs.single().mean
        assertTrue(e.fit(old, 60.0).pairs.single().mean > noDiscount)
    }

    @Test fun clusterNeighboursPullAnUntestedPairTowardTheirLevel() {
        val data = (0 until 8).flatMap { p -> (1..6).map { t("p$p", false) } } + listOf(t("lonely", true))
        val fit = MapEstimator().fit(data, 0.0)
        val lonely = fit.pairs.first { it.pair == "lonely" }; val alone = MapEstimator().fit(listOf(t("lonely", true)), 0.0).pairs.single()
        assertTrue(lonely.mean < alone.mean)
    }

    /** Quick regression on the simulator (full gate: run with -Dsrh.gate=1, writes build/semantic-map-gate.txt). */
    @Test fun simulatorRunsAndPoolingNarrowsRanges() {
        val r = MapSim.run(MapSim.SCENARIOS[0], 2, 1100, 5)
        assertTrue(r.pairWidth < 0.7 && r.pairCoverage > 0.5, "width ${r.pairWidth} coverage ${r.pairCoverage}")
    }

    @Test fun gateReport() {
        if (System.getProperty("srh.gate") == null && System.getenv("SRH_GATE") == null) return
        val n = (System.getenv("SRH_GATE_N") ?: "10").toInt()
        val sb = StringBuilder("scenario | labelled | labelled+correct | label acc | pair coverage | pair width | cluster coverage | cluster width (N=$n, 1100 trials)\n")
        for (sc in MapSim.SCENARIOS) { val r = MapSim.run(sc, n, 1100, 11)
            sb.append("%s | %.2f | %.2f | %.2f | %.2f | %.2f | %.2f | %.2f\n".format(sc.name, r.labelled, r.labelledCorrect, r.labelAccuracy, r.pairCoverage, r.pairWidth, r.clusterCoverage, r.clusterWidth)) }
        File("build/semantic-map-gate.txt").writeText(sb.toString()); println(sb)
    }
}
