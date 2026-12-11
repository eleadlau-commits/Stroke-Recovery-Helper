package srh.map

import srh.core.Assist
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/**
 * One scored trial on a concept pair (two concepts and the relation between them), the unit the semantic map estimates.
 * [day] is the trial's time in days; [options] is how many choices were shown (guessing chance = 1/options).
 */
class PairTrial(val pair: String, val cluster: String, val correct: Boolean, val options: Int, val day: Double, val assist: Assist = Assist.NONE)

enum class PairState { SECURE, WOBBLY, UNAVAILABLE, UNKNOWN }

class PairEstimate(
    val pair: String, val cluster: String, val usableTrials: Int, val helpedTrials: Int,
    /** Posterior mean and 95% range of the chance the person can use the pair on a fair try. */
    val mean: Double, val lo: Double, val hi: Double,
    val pSecure: Double, val pWobbly: Double, val pUnavailable: Double,
    /** UNKNOWN unless labels are enabled AND one state has probability of at least [MapEstimator.LABEL_P]. */
    val state: PairState,
)

class ClusterEstimate(val cluster: String, val pairs: Int, val usableTrials: Int, val mean: Double, val lo: Double, val hi: Double)

class MapFit(val pairs: List<PairEstimate>, val clusters: List<ClusterEstimate>, val kappaMean: Double)

/**
 * Per-patient estimate of how well each concept pair can be used, with uncertainty.
 *
 *  - Chance of a right answer on a fair try: g + (1 - g)(1 - slip) q, with g = 1/options.
 *  - q for each pair has a Beta prior whose mean is that CLUSTER's typical strength (partial pooling) and whose tightness (kappa) is shared.
 *    The cluster means and kappa are NOT plugged in: every pair's posterior averages over a grid of both, weighted by how well each fits.
 *  - Older trials count less ([tauDays], power likelihood), so a patient who is changing is not described by old data.
 *  - Trials where help was given (PROMPTED, MODELLED) are not evidence of unaided strength and are left out of the likelihood (counted in [PairEstimate.helpedTrials]).
 *
 * Labels are OFF by default ([labelsEnabled] = false). The simulation gate in docs/semantic-map.md has not been passed, so nothing
 * that shows a state or a range to a carer may be built on this until it has. Counts and raw results only.
 */
class MapEstimator(
    private val slip: Double = 0.05, private val tauDays: Double = 45.0, private val labelsEnabled: Boolean = false,
    private val secureAt: Double = 0.8, private val unavailableAt: Double = 0.2,
) {
    companion object {
        const val LABEL_P = 0.9
        private const val G = 100
        private val GRID = DoubleArray(G) { (it + 0.5) / G }
        private val KAPPA = doubleArrayOf(1.0, 2.0, 4.0, 8.0, 16.0, 32.0)
        private val MU = DoubleArray(19) { 0.05 + 0.05 * it }
        /** Prior pmf over the grid for Beta(mu k, (1 - mu) k), no gamma functions needed (normalised on the grid). */
        private val PRIORS: Array<Array<DoubleArray>> = Array(KAPPA.size) { ki -> Array(MU.size) { mi ->
            val a = MU[mi] * KAPPA[ki]; val b = (1 - MU[mi]) * KAPPA[ki]
            val w = DoubleArray(G) { exp((a - 1) * ln(GRID[it]) + (b - 1) * ln(1 - GRID[it])) }
            val s = w.sum(); DoubleArray(G) { w[it] / s }
        } }
        private fun lse(x: DoubleArray): Double { var m = Double.NEGATIVE_INFINITY; for (v in x) if (v > m) m = v; if (m == Double.NEGATIVE_INFINITY) return m; var s = 0.0; for (v in x) s += exp(v - m); return m + ln(s) }
    }

    /** [nowDay] is the day the fit describes (usually the latest trial). */
    fun fit(trials: List<PairTrial>, nowDay: Double): MapFit {
        val byPair = trials.groupBy { it.pair }
        val pairIds = byPair.keys.sorted()
        val clusterOf = pairIds.associateWith { byPair.getValue(it).first().cluster }
        val loglik = HashMap<String, DoubleArray>(); val usable = HashMap<String, Int>(); val helped = HashMap<String, Int>()
        for (id in pairIds) {
            val l = DoubleArray(G); var n = 0; var h = 0
            for (t in byPair.getValue(id)) {
                if (t.assist == Assist.PROMPTED || t.assist == Assist.MODELLED) { h++; continue }
                n++
                val w = exp(-max(0.0, nowDay - t.day) / tauDays); val g = 1.0 / max(2, t.options)
                for (i in 0 until G) { val p = g + (1 - g) * (1 - slip) * GRID[i]; l[i] += w * ln(if (t.correct) p else 1 - p) }
            }
            loglik[id] = l; usable[id] = n; helped[id] = h
        }
        val clusters = pairIds.map { clusterOf.getValue(it) }.distinct().sorted()
        val members = clusters.associateWith { c -> pairIds.filter { clusterOf[it] == c } }
        // logZ[k][c][m] = sum over the cluster's pairs of the log marginal likelihood of their data, plus the log prior of the cluster mean.
        val logZ = Array(KAPPA.size) { ki -> Array(clusters.size) { ci -> DoubleArray(MU.size) { mi ->
            var s = ln(MU[mi] * (1 - MU[mi]))
            val lp = DoubleArray(G) { ln(PRIORS[ki][mi][it] + 1e-300) }
            for (id in members.getValue(clusters[ci])) { val l = loglik.getValue(id); s += lse(DoubleArray(G) { l[it] + lp[it] }) }
            s
        } } }
        val logK = DoubleArray(KAPPA.size) { ki -> var s = 0.0; for (ci in clusters.indices) s += lse(logZ[ki][ci]); s }
        val kLse = lse(logK); val wK = DoubleArray(KAPPA.size) { exp(logK[it] - kLse) }
        val clusterMu = Array(clusters.size) { DoubleArray(MU.size) }   // posterior pmf of each cluster's mean, averaged over kappa
        for (ki in KAPPA.indices) for (ci in clusters.indices) { val z = lse(logZ[ki][ci]); for (mi in MU.indices) clusterMu[ci][mi] += wK[ki] * exp(logZ[ki][ci][mi] - z) }

        val estimates = pairIds.map { id ->
            val ci = clusters.indexOf(clusterOf.getValue(id)); val l = loglik.getValue(id)
            val post = DoubleArray(G)
            for (ki in KAPPA.indices) { val z = lse(logZ[ki][ci])
                for (mi in MU.indices) {
                    val wm = wK[ki] * exp(logZ[ki][ci][mi] - z); if (wm < 1e-9) continue
                    val un = DoubleArray(G) { l[it] + ln(PRIORS[ki][mi][it] + 1e-300) }; val zz = lse(un)
                    for (i in 0 until G) post[i] += wm * exp(un[i] - zz)
                } }
            val tot = post.sum(); for (i in 0 until G) post[i] /= tot
            summarise(id, clusterOf.getValue(id), usable.getValue(id), helped.getValue(id), post)
        }
        val cl = clusters.mapIndexed { ci, c ->
            val (m, lo, hi) = range(clusterMu[ci], MU)
            ClusterEstimate(c, members.getValue(c).size, members.getValue(c).sumOf { usable.getValue(it) }, m, lo, hi)
        }
        return MapFit(estimates, cl, KAPPA.indices.sumOf { KAPPA[it] * wK[it] })
    }

    private fun range(pmf: DoubleArray, xs: DoubleArray): Triple<Double, Double, Double> {
        val s = pmf.sum(); var mean = 0.0; var c = 0.0; var lo = xs.first(); var hi = xs.last(); var gotLo = false
        for (i in pmf.indices) { val p = pmf[i] / s; mean += p * xs[i]; c += p; if (!gotLo && c >= 0.025) { lo = xs[i]; gotLo = true }; if (c <= 0.975) hi = xs[minOf(i + 1, xs.size - 1)] }
        return Triple(mean, lo, hi)
    }

    private fun summarise(id: String, cluster: String, n: Int, h: Int, post: DoubleArray): PairEstimate {
        val (m, lo, hi) = range(post, GRID)
        var pu = 0.0; var ps = 0.0
        for (i in 0 until G) { if (GRID[i] <= unavailableAt) pu += post[i]; if (GRID[i] >= secureAt) ps += post[i] }
        val pw = (1 - pu - ps).coerceAtLeast(0.0)
        val state = if (!labelsEnabled) PairState.UNKNOWN else when {
            ps >= LABEL_P -> PairState.SECURE; pu >= LABEL_P -> PairState.UNAVAILABLE; pw >= LABEL_P -> PairState.WOBBLY; else -> PairState.UNKNOWN }
        return PairEstimate(id, cluster, n, h, m, lo, hi, ps, pw, pu, state)
    }
}
