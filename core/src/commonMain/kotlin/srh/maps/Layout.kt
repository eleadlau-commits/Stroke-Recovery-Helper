package srh.maps

import srh.games.WordNetwork
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A 2D "meaning map" for the word network. Cluster centres come from classical multidimensional scaling of the word-vector cluster
 * similarities stored in network.tsv (so nearby clusters mean similar things); each word sits near its cluster centre, pulled a little
 * toward the clusters of the words it links to. Coordinates are 0..1. A picture of the network, not of the patient.
 */
class SemanticLayout private constructor(val x: DoubleArray, val y: DoubleArray, val placed: BooleanArray, val clusterX: DoubleArray, val clusterY: DoubleArray) {
    companion object {
        fun of(net: WordNetwork): SemanticLayout {
            val k = net.clusterSim.size
            val (cx, cy) = if (k >= 3) mds(net.clusterSim) else DoubleArray(k) { 0.5 } to DoubleArray(k) { 0.5 }
            val n = net.concepts.size; val x = DoubleArray(n); val y = DoubleArray(n); val placed = BooleanArray(n)
            for (i in 0 until n) {
                val c = net.concepts[i].cluster; if (c < 0 || c >= k) continue
                var wx = 0.0; var wy = 0.0; var w = 0.0
                for (l in net.links(i)) { val o = net.concepts[l.other(i)].cluster; if (o in 0 until k) { wx += l.strength * cx[o]; wy += l.strength * cy[o]; w += l.strength } }
                val h = net.concepts[i].id.hashCode(); val ang = (h and 0xffff) / 65535.0 * 6.2832; val rad = 0.012 + ((h ushr 16) and 0xff) / 255.0 * 0.018
                x[i] = (if (w > 0) 0.82 * cx[c] + 0.18 * wx / w else cx[c]) + rad * cos(ang)
                y[i] = (if (w > 0) 0.82 * cy[c] + 0.18 * wy / w else cy[c]) + rad * sin(ang)
                placed[i] = true
            }
            for (i in 0 until n) if (!placed[i]) {   // no cluster: average of placed neighbours, if any
                val nb = net.links(i).map { it.other(i) }.filter { placed[it] }
                if (nb.isNotEmpty()) { x[i] = nb.map { x[it] }.average(); y[i] = nb.map { y[it] }.average(); placed[i] = true }
            }
            return SemanticLayout(x, y, placed, cx, cy)
        }

        /** Classical MDS to 2D: double-centred squared distances, top two eigenvectors by power iteration. Scaled into 0.05..0.95. */
        internal fun mds(sim: List<IntArray>): Pair<DoubleArray, DoubleArray> {
            val k = sim.size
            val d2 = Array(k) { i -> DoubleArray(k) { j -> val d = 1.0 - (sim[i].getOrElse(j) { 0 } + sim[j].getOrElse(i) { 0 }) / 198.0; d * d } }
            val rm = DoubleArray(k) { d2[it].average() }; val gm = rm.average()
            val b = Array(k) { i -> DoubleArray(k) { j -> -0.5 * (d2[i][j] - rm[i] - rm[j] + gm) } }
            fun top(m: Array<DoubleArray>): Pair<Double, DoubleArray> {
                var v = DoubleArray(k) { 1.0 + it % 7 * 0.1 }; var lam = 0.0
                repeat(300) { val w = DoubleArray(k) { i -> var s = 0.0; for (j in 0 until k) s += m[i][j] * v[j]; s }
                    val nrm = sqrt(w.sumOf { it * it }); if (nrm < 1e-12) return 0.0 to v; lam = nrm; v = DoubleArray(k) { w[it] / nrm } }
                return lam to v
            }
            val (l1, v1) = top(b)
            val b2 = Array(k) { i -> DoubleArray(k) { j -> b[i][j] - l1 * v1[i] * v1[j] } }
            val (l2, v2) = top(b2)
            val px = DoubleArray(k) { v1[it] * sqrt(abs(l1)) }; val py = DoubleArray(k) { v2[it] * sqrt(abs(l2)) }
            fun scale(a: DoubleArray): DoubleArray { val lo = a.min(); val hi = a.max(); val r = if (hi - lo < 1e-9) 1.0 else hi - lo; return DoubleArray(k) { 0.05 + 0.9 * (a[it] - lo) / r } }
            return scale(px) to scale(py)
        }
    }
}
