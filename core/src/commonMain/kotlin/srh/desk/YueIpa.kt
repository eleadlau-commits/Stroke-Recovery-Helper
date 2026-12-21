package srh.desk

/**
 * Jyutping to the IPA tokens of the offline Cantonese voice (sherpa-onnx "vits-cantonese-hf-xiaomaiiwn"). That voice's own lexicon
 * reads many characters wrongly (果 as kuː, 吃 as hɛk, 名 as mɛŋ2) and has no Traditional characters, so the Windows app writes a
 * corrected lexicon from the content pack's Jyutping (chars_jyutping.tsv, bank words) and the voice reads the app's own text.
 * Tokens are space-separated, tones as Chao letters: 1 ˥, 2 ˧˥, 3 ˧, 4 ˨˩, 5 ˩˧, 6 ˨.
 */
object YueIpa {
    private val ini = mapOf("b" to "p", "p" to "p ʰ", "m" to "m", "f" to "f", "d" to "t", "t" to "t ʰ", "n" to "n", "l" to "l", "g" to "k",
        "k" to "k ʰ", "ng" to "ŋ", "h" to "h", "gw" to "k ʷ", "kw" to "k ʷ ʰ", "z" to "ʦ", "c" to "ʦ ʰ", "s" to "s", "j" to "j", "w" to "w")
    private val fin = mapOf(
        "aa" to "a ː", "aai" to "a ː i", "aau" to "a ː u", "aam" to "a ː m", "aan" to "a ː n", "aang" to "a ː ŋ", "aap" to "a ː p ̚", "aat" to "a ː t ̚", "aak" to "a ː k ̚",
        "ai" to "ɐ i", "au" to "ɐ u", "am" to "ɐ m", "an" to "ɐ n", "ang" to "ɐ ŋ", "ap" to "ɐ p ̚", "at" to "ɐ t ̚", "ak" to "ɐ k ̚",
        "e" to "ɛ ː", "ei" to "e i", "eu" to "ɛ ː u", "em" to "ɛ ː m", "en" to "ɛ ː n", "eng" to "ɛ ː ŋ", "ep" to "ɛ ː p ̚", "et" to "ɛ ː t ̚", "ek" to "ɛ ː k ̚",
        "i" to "i ː", "iu" to "i ː u", "im" to "i ː m", "in" to "i ː n", "ing" to "ɪ ŋ", "ip" to "i ː p ̚", "it" to "i ː t ̚", "ik" to "ɪ k ̚",
        "o" to "ɔ ː", "oi" to "ɔ ː i", "ou" to "o u", "om" to "ɔ ː m", "on" to "ɔ ː n", "ong" to "ɔ ː ŋ", "op" to "ɔ ː p ̚", "ot" to "ɔ ː t ̚", "ok" to "ɔ ː k ̚",
        "oe" to "œ ː", "oeng" to "œ ː ŋ", "oek" to "œ ː k ̚", "eoi" to "ɵ y", "eon" to "ɵ n", "eot" to "ɵ t ̚",
        "u" to "u ː", "ui" to "u ː i", "un" to "u ː n", "ung" to "ʊ ŋ", "ut" to "u ː t ̚", "uk" to "ʊ k ̚", "yu" to "y ː", "yun" to "y ː n", "yut" to "y ː t ̚")
    private val tone = mapOf('1' to "˥", '2' to "˧ ˥", '3' to "˧", '4' to "˨ ˩", '5' to "˩ ˧", '6' to "˨")

    /** One syllable (nei5) to tokens, or null if it is not valid Jyutping. */
    fun syllable(s: String): String? {
        val x = s.trim().lowercase()
        if (x.length < 2) return null
        val t = tone[x.last()] ?: return null
        val b = x.dropLast(1)
        if (b == "m") return "m ̩ $t"
        if (b == "ng") return "ŋ $t"
        for (n in listOf(2, 1, 0)) {
            if (n > b.length) continue
            val i = b.take(n); val f = b.drop(n)
            if ((n == 0 || i in ini) && f in fin) return (if (n > 0) ini.getValue(i) + " " else "") + fin.getValue(f) + " " + t
        }
        return null
    }

    /** A word's Jyutping (one syllable per character) to tokens, or null if any syllable is not valid. */
    fun word(jp: String): String? {
        val parts = jp.trim().split(Regex("\\s+")).map { syllable(it) ?: return null }
        return parts.joinToString(" ")
    }

    /**
     * Lexicon lines ("字 tokens") from tab-separated character readings and (word, Jyutping) pairs. Words override characters;
     * a word is kept only when it has one syllable per character.
     */
    fun lexicon(charsTsv: String, words: List<Pair<String, String>>): List<String> {
        val out = LinkedHashMap<String, String>()
        for (l in charsTsv.lineSequence()) { val p = l.split('\t'); if (p.size >= 2 && p[0].length == 1) syllable(p[1])?.let { out[p[0]] = it } }
        for ((w, jp) in words) if (w.length > 1 && w.length == jp.trim().split(Regex("\\s+")).size) word(jp)?.let { out[w] = it }
        return out.map { (k, v) -> "$k $v" }
    }
}
