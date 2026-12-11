package srh.maps

import srh.core.Jyutping
import srh.core.Lang
import srh.core.Rulings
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
    /** Sound errors fitted as one category (formal + nonword): always for Cantonese, and for English when any sound error lacks the real-word flag. */
    val soundMerged: Boolean = true,
    /** Tone errors dropped because they are only a normal tone merger (Rulings.mergedTones). */
    val mergersDropped: Int = 0,
) {
    /** The profile describes fewer than half of the clean naming answers (omissions and unscored answers are not modelled). */
    val minority get() = notUsed > used
    val used get() = counts.sum()
    companion object { const val MIN_TRIES = 30 }
}

object Lesion {
    val LEVELS get() = SpTable.LEVELS
    val CATS get() = SpTable.CATS

    /** Category index for a classifier label, or null when the model has no place for it. Sound errors are 2 (real word), 5 (not a word) or -1 (unknown). */
    fun category(cls: String?, realWord: Boolean?): Int? = when (cls) {
        "CORRECT", "ACCEPTED_VARIANT" -> 0
        "SEMANTIC" -> 1
        "PHONOLOGICAL", "TONE_ERROR" -> when (realWord) { true -> 2; false -> 5; null -> -1 }
        "MIXED" -> 3
        "UNRELATED" -> 4
        "NEOLOGISM" -> 5
        else -> null
    }

    /** True when a Cantonese answer differs from the target only by a normal tone merger (already an accepted variant in the classifier; re-checked for older log lines). */
    fun onlyMerger(target: String?, response: String?, rulings: Rulings = Rulings.PROVISIONAL): Boolean {
        val t = target?.let { Jyutping.parse(it) } ?: return false; val r = response?.let { Jyutping.parse(it) } ?: return false
        return t != r && Jyutping.variantOf(r, t, rulings.mergedTones, rulings)
    }

    /**
     * Fit one language. Sound errors are merged into one category (formal + nonword) for Cantonese always (dense syllables make real-word
     * slips far likelier than the model's English-like toy lexicon allows) and for English whenever any sound error lacks the real-word flag.
     * [targetJp] gives a word's Jyutping so tone errors that are only a normal merger can be dropped.
     */
    fun fit(trials: List<WordTrial>, lang: Lang, targetJp: (String) -> String? = { null }): LesionProfile {
        val say = trials.filter { it.lang == lang && it.task == MapTask.SAY && it.unaided }
        val counts = IntArray(6); var unknownSound = 0; var notUsed = 0; var mergers = 0
        for (t in say) {
            if (t.errorClass == "TONE_ERROR" && lang == Lang.YUE && onlyMerger(targetJp(t.concept), t.responseJp)) { mergers++; continue }   // reported on its own line, not in used or not used
            val c = if (t.correct && t.errorClass == null) 0 else category(t.errorClass, t.realWord)
            when (c) { null -> notUsed++; -1 -> unknownSound++; else -> counts[c]++ }
        }
        val merged = lang == Lang.YUE || unknownSound > 0
        if (merged) { counts[5] += counts[2] + unknownSound; counts[2] = 0 }   // index 5 now holds every sound error
        val used = counts.sum()
        if (used < LesionProfile.MIN_TRIES) return LesionProfile(lang, counts, notUsed, false, null, null, null, null, false, merged, mergers)
        fun probs(i: Int, j: Int): DoubleArray { val p = SpTable.P[i][j]; return if (merged) doubleArrayOf(p[0], p[1], 0.0, p[3], p[4], p[2] + p[5]) else p }
        val n = LEVELS.size; val ll = Array(n) { DoubleArray(n) }; var best = Double.NEGATIVE_INFINITY; var bi = 0; var bj = 0
        for (i in 0 until n) for (j in 0 until n) {
            val pr = probs(i, j); var s = 0.0
            for (c in 0 until 6) if (counts[c] > 0) s += counts[c] * ln(maxOf(pr[c], 0.0005))
            ll[i][j] = s; if (s > best) { best = s; bi = i; bj = j }
        }
        val post = Array(n) { i -> DoubleArray(n) { j -> exp(ll[i][j] - best) } }
        val tot = post.sumOf { it.sum() }; for (r in post) for (j in r.indices) r[j] /= tot
        val ms = DoubleArray(n) { i -> post[i].sum() }; val mp = DoubleArray(n) { j -> post.sumOf { it[j] } }
        // Goodness of fit: G^2 of the best cell. Free shares: 5 split or 4 merged, minus 2 fitted = 3 or 2 df; 5% points 7.81 and 5.99.
        val pr = probs(bi, bj); val total = used.toDouble(); var g2 = 0.0
        for (c in 0 until 6) if (counts[c] > 0) g2 += 2 * counts[c] * ln(counts[c] / (total * maxOf(pr[c], 0.0005)))
        return LesionProfile(lang, counts, notUsed, true, quantiles(ms), quantiles(mp), post, pr, g2 > (if (merged) 5.99 else 7.81), merged, mergers)
    }

    /** Median and central 95% range on the (log-spaced) grid, read off the cumulative sum. */
    private fun quantiles(m: DoubleArray): Triple<Double, Double, Double> {
        fun at(q: Double): Double { var c = 0.0; for (i in m.indices) { c += m[i]; if (c >= q) return LEVELS[i] }; return LEVELS.last() }
        return Triple(at(0.5), at(0.025), at(0.975))
    }
}
