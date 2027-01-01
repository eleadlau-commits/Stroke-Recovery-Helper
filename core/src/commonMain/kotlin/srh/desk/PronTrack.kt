package srh.desk

import srh.core.BankItem
import srh.core.Jyutping
import srh.core.Syl
import srh.core.isHan
import srh.speech.CharPron

/**
 * His own sound slips, from what the recogniser wrote when he read or said a known target (2027-01-01: the lead asked the app to
 * follow his pronunciation and make practice from it). Only a character that came back as a DIFFERENT character with one part of its
 * sound changed counts: the same consonant and vowel with another tone (tone slip), or one consonant or one vowel changed. Two parts
 * changed is taken as another word, not a slip. Everyday "lazy" sounds (n for l, no ng-, -n for -ng, -t for -k) are not slips.
 *
 * Limits, said plainly to the carer: the recogniser tends to write the word it expects, so many slips never show; it often writes the
 * right character for a slightly wrong sound. So what is found is a lower bound, and a slip counts only once it has come back twice.
 */
object PronTrack {
    data class Slip(val part: String, val want: String, val got: String)

    private fun lazyInitial(a: String, b: String) = setOf(a, b) == setOf("n", "l") || setOf(a, b) == setOf("ng", "")
    private fun lazyFinal(a: Syl, b: Syl) = a.nucleus == b.nucleus && (setOf(a.coda, b.coda) == setOf("ng", "n") || setOf(a.coda, b.coda) == setOf("k", "t"))

    fun slips(target: String, heard: String, pron: CharPron): List<Slip> {
        val ta = target.filter(::isHan); val hb = heard.filter(::isHan)
        if (ta.isEmpty() || ta.length != hb.length) return emptyList()
        val out = mutableListOf<Slip>()
        for (i in ta.indices) {
            if (ta[i] == hb[i]) continue
            val x = pron.pronounce(ta[i].toString())?.firstOrNull() ?: continue
            val y = pron.pronounce(hb[i].toString())?.firstOrNull() ?: continue
            val di = x.initial != y.initial && !lazyInitial(x.initial, y.initial)
            val df = (x.nucleus + x.coda) != (y.nucleus + y.coda) && !lazyFinal(x, y)
            val dt = x.tone != y.tone
            if (di && df) continue
            if (di && dt || df && dt) continue
            if (di) out += Slip("initial", x.initial, y.initial)
            if (df) out += Slip("final", x.nucleus + x.coda, y.nucleus + y.coda)
            if (dt) out += Slip("tone", x.tone.toString(), y.tone.toString())
        }
        return out
    }

    /** Slips that came back at least [min] times over [pairs] (target, heard), commonest first. */
    fun weak(pairs: List<Pair<String, String>>, pron: CharPron, min: Int = 2): List<Pair<Slip, Int>> =
        pairs.flatMap { (t, h) -> slips(t, h, pron) }.groupingBy { it }.eachCount().filter { it.value >= min }.toList().sortedByDescending { it.second }

    private fun has(s: Syl, slip: Slip) = when (slip.part) {
        "initial" -> s.initial == slip.want
        "final" -> s.nucleus + s.coda == slip.want
        else -> s.tone.toString() == slip.want
    }

    /** [n] short words with the sound he slips on, for 說清楚 to practise: one or two syllables, the sound in the first. */
    fun drill(slip: Slip, words: List<BankItem>, rng: Rng, n: Int = 3): List<String> {
        val fit = words.filter { w ->
            val s = Jyutping.parse(w.jyutping) ?: return@filter false
            s.size in 1..2 && has(s[0], slip) && !w.isPhrase
        }
        return rng.shuffle(fit).map { it.yue }.distinct().take(n)
    }

    private val initialName = mapOf("" to "沒有聲母", "ng" to "ng", "gw" to "gw", "kw" to "kw")
    /** The slip in words for the carer: 「n」讀成「l」, 第 2 聲讀成第 5 聲. */
    fun describe(s: Slip): String = when (s.part) {
        "initial" -> "聲母「${initialName[s.want] ?: s.want}」讀成「${initialName[s.got] ?: s.got}」"
        "final" -> "韻母「${s.want}」讀成「${s.got}」"
        else -> "第 ${s.want} 聲讀成第 ${s.got} 聲"
    }

    /** (target, heard) from the log, newest [last]. */
    fun pairs(recs: List<Rec>, last: Int = 300): List<Pair<String, String>> =
        recs.filter { it.type == "desk_pron" && it.concept.isNotBlank() && it.tag.isNotBlank() }.takeLast(last).map { it.concept to it.tag }

    /** For the carer's progress page: the slips found, and what the recogniser can and cannot tell. */
    fun insight(recs: List<Rec>, pron: CharPron): Tracker.Insight? {
        val p = pairs(recs)
        if (p.isEmpty()) return null
        val w = weak(p, pron)
        val lines = if (w.isEmpty()) listOf("在 ${p.size} 次讀句子和說名稱中，未找到重複出現的發音偏差。")
            else w.take(4).map { (s, n) -> describe(s) + "：$n 次" } + "「說清楚」會先練有這些音的詞語。"
        return Tracker.Insight("發音", lines + "注意：電腦辨識常把接近的音寫成正確的字，所以很多偏差聽不出；只有同一個偏差出現兩次或以上才列出。聲調最難判斷。")
    }
}
