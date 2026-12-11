package srh.map

import srh.core.Assist
import kotlin.math.*
import kotlin.random.Random

/** Simulated patients for the semantic-map gate. Generator is deliberately different from the estimator (logit-normal strengths, drift, fatigue, unflagged help). */
class Scenario(val name: String, val clusterSd: Double = 1.5, val pairSd: Double = 1.0, val drift: Double = 0.0, val trend: Double = 0.0,
               val fatigue: Double = 0.0, val help: Double = 0.0, val helpRecorded: Double = 0.7)

class SimResult(val labelled: Double, val labelledCorrect: Double, val labelAccuracy: Double, val pairCoverage: Double, val pairWidth: Double, val clusterCoverage: Double, val clusterWidth: Double)

object MapSim {
    private fun normal(r: Random) = sqrt(-2 * ln(1 - r.nextDouble())) * cos(2 * PI * r.nextDouble())
    private fun expit(x: Double) = 1 / (1 + exp(-x))
    const val PAIRS = 220; const val CLUSTERS = 22

    fun run(sc: Scenario, patients: Int, trialsTotal: Int, seed: Int, est: MapEstimator = MapEstimator(labelsEnabled = true)): SimResult {
        val r = Random(seed); val acc = DoubleArray(7)
        repeat(patients) {
            val m = r.nextDouble(-1.5, 1.5); val z = DoubleArray(CLUSTERS) { normal(r) * sc.clusterSd }
            val base = DoubleArray(PAIRS) { m + z[it / (PAIRS / CLUSTERS)] + normal(r) * sc.pairSd }
            val trials = ArrayList<PairTrial>(); val batches = 5; val per = trialsTotal / batches
            for (b in 0 until batches) {
                if (b > 0) for (e in 0 until PAIRS) base[e] += sc.trend + normal(r) * sc.drift
                val order = (0 until PAIRS).shuffled(r)
                for (t in 0 until per) {
                    val e = order[t % PAIRS]; var q = expit(base[e])
                    if (t.toDouble() / per > 0.7) q *= (1 - sc.fatigue)
                    var p = 0.25 + 0.75 * 0.95 * q
                    val helped = r.nextDouble() < sc.help
                    if (helped) p += (1 - p) * 0.4
                    val flagged = helped && r.nextDouble() < sc.helpRecorded
                    trials += PairTrial("p$e", "c${e / (PAIRS / CLUSTERS)}", r.nextDouble() < p, 4, b * 7.0 + t.toDouble() / per, if (flagged) Assist.PROMPTED else Assist.NONE)
                }
            }
            val fit = est.fit(trials, (batches - 1) * 7.0 + 1.0)
            var lab = 0; var ok = 0; var cov = 0; var w = 0.0
            for (pe in fit.pairs) {
                val e = pe.pair.drop(1).toInt(); val q = expit(base[e]); val ts = if (q <= 0.2) PairState.UNAVAILABLE else if (q >= 0.8) PairState.SECURE else PairState.WOBBLY
                if (pe.state != PairState.UNKNOWN) { lab++; if (pe.state == ts) ok++ }
                if (q >= pe.lo - 0.005 && q <= pe.hi + 0.005) cov++; w += pe.hi - pe.lo
            }
            var ccov = 0; var cw = 0.0
            for (ce in fit.clusters) {
                val c = ce.cluster.drop(1).toInt(); val per2 = PAIRS / CLUSTERS
                val truth = (0 until per2).map { expit(base[c * per2 + it]) }.average()
                if (truth >= ce.lo - 0.05 && truth <= ce.hi + 0.05) ccov++; cw += ce.hi - ce.lo
            }
            acc[0] += lab.toDouble() / PAIRS; acc[1] += ok.toDouble() / PAIRS; acc[2] += if (lab == 0) 0.0 else ok.toDouble() / lab
            acc[3] += cov.toDouble() / PAIRS; acc[4] += w / PAIRS; acc[5] += ccov.toDouble() / CLUSTERS; acc[6] += cw / CLUSTERS
        }
        return SimResult(acc[0] / patients, acc[1] / patients, acc[2] / patients, acc[3] / patients, acc[4] / patients, acc[5] / patients, acc[6] / patients)
    }

    val SCENARIOS = listOf(
        Scenario("clustered"), Scenario("no clusters", clusterSd = 0.0, pairSd = 1.8), Scenario("drift", drift = 0.4), Scenario("therapy trend", trend = 0.3),
        Scenario("fatigue", fatigue = 0.25), Scenario("carer help 20% (70% flagged)", help = 0.2),
        Scenario("all together", drift = 0.3, trend = 0.2, fatigue = 0.2, help = 0.2),
    )
}
