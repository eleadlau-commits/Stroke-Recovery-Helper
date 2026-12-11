package srh.maps

import srh.core.Lang
import kotlin.math.exp
import kotlin.math.ln

/**
 * Map 1, the "lesion profile": fit an approximate semantic-phonological (SP) naming model to one language's naming errors.
 * Two numbers come out, each a fraction of a typical speaker's strength: meaning-to-word (s) and word-to-sound (p).
 * It summarises the MIX of errors. It is an estimate, not a diagnosis, and not a brain location.
 */
class LesionProfile(
    val lang: Lang,
    /** Tries the model can use, per category (correct, semantic, formal, mixed, unrelated, nonword). */
    val counts: IntArray,
    /** Unaided naming tries the model cannot use (no answer, circumlocution, unscored, other language...). */
    val notUsed: Int,
    val fitted: Boolean,
    /** Posterior median and 95% range of s and p, as fractions of typical (1.0 = typical). Null when not fitted. */
    val s: Triple<Double, Double, Double>?, val p: Triple<Double, Double, Double>?,
    /** Posterior over the grid [s][p], for drawing the region. */
    val grid: Array<DoubleArray>?,
    /** Predicted shares at the best grid cell, to set beside the observed shares. */
    val predicted: DoubleArray?,
    /** True when the best-fitting model still describes the counts poorly (the pattern may be outside what this model can produce). */
    val poorFit: Boolean,
) {
    val used get() = counts.sum()
    companion object { const val MIN_TRIES = 30 }
}

object Lesion {
    val LEVELS get() = SpTable.LEVELS
    val CATS get() = SpTable.CATS

    /** Category index for a classifier label, or null when the model has no place for it. Sound errors need the real-word flag. */
    fun category(cls: String?, realWord: Boolean?): Int? = when (cls) {
        "CORRECT", "ACCEPTED_VARIANT" -> 0
        "SEMANTIC" -> 1
        "PHONOLOGICAL", "TONE_ERROR" -> when (realWord) { true -> 2; false -> 5; null -> null }
        "MIXED" -> 3
        "UNRELATED" -> 4
        "NEOLOGISM" -> 5
        else -> null
    }

    fun fit(trials: List<WordTrial>, lang: Lang): LesionProfile {
        val say = trials.filter { it.lang == lang && it.task == MapTask.SAY && it.unaided }
        val counts = IntArray(6); var notUsed = 0
        for (t in say) { val c = if (t.correct && t.errorClass == null) 0 else category(t.errorClass, t.realWord); if (c == null) notUsed++ else counts[c]++ }
        if (counts.sum() < LesionProfile.MIN_TRIES) return LesionProfile(lang, counts, notUsed, false, null, null, null, null, false)
        val n = LEVELS.size; val ll = Array(n) { DoubleArray(n) }; var best = Double.NEGATIVE_INFINITY; var bi = 0; var bj = 0
        for (i in 0 until n) for (j in 0 until n) {
            val pr = SpTable.P[i][j]; var s = 0.0
            for (c in 0 until 6) if (counts[c] > 0) s += counts[c] * ln(maxOf(pr[c], 0.0005))
            ll[i][j] = s; if (s > best) { best = s; bi = i; bj = j }
        }
        val post = Array(n) { i -> DoubleArray(n) { j -> exp(ll[i][j] - best) } }
        val tot = post.sumOf { it.sum() }; for (r in post) for (j in r.indices) r[j] /= tot
        val ms = DoubleArray(n) { i -> post[i].sum() }; val mp = DoubleArray(n) { j -> post.sumOf { it[j] } }
        // Goodness of fit: G^2 of the best cell against the observed counts; 6 categories give 5 free shares, minus 2 fitted = 3 df, and 7.81 is the 5% point.
        val pr = SpTable.P[bi][bj]; val total = counts.sum().toDouble(); var g2 = 0.0
        for (c in 0 until 6) if (counts[c] > 0) g2 += 2 * counts[c] * ln(counts[c] / (total * maxOf(pr[c], 0.0005)))
        return LesionProfile(lang, counts, notUsed, true, quantiles(ms), quantiles(mp), post, pr, g2 > 7.81)
    }

    /** Median and central 95% range on the (log-spaced) grid, read off the cumulative sum. */
    private fun quantiles(m: DoubleArray): Triple<Double, Double, Double> {
        fun at(q: Double): Double { var c = 0.0; for (i in m.indices) { c += m[i]; if (c >= q) return LEVELS[i] }; return LEVELS.last() }
        return Triple(at(0.5), at(0.025), at(0.975))
    }
}
