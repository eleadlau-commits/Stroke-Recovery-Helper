package srh.desk

import srh.core.isHan
import srh.speech.CharPron

/**
 * 說清楚 (2026-12-26: he reads single words clearly, but in talk "字音含糊發音不清楚不正確"). Each chain grows from a word to a short
 * phrase to a sentence, so the clear word is carried into connected speech. Every line is first heard slowly; then the characters
 * light up one at a time at a steady, slow beat and he says one syllable per light (syllable pacing), while the app listens.
 * The lines are in 書面語, read aloud in Cantonese, as written text is read in Hong Kong.
 */
object ClearSpeech {
    /** One chain: word | phrase | sentence. */
    val chains: List<List<String>> = listOf(
        "茶|喝茶|我想喝一杯熱茶。", "公園|去公園|我每天早上去公園散步。", "醫生|看醫生|明天下午我去看醫生。",
        "電視|看電視|晚上我和太太一起看電視。", "巴士|坐巴士|我坐巴士去醫院覆診。", "早餐|吃早餐|我七點起床吃早餐。",
        "新聞|聽新聞|我喜歡每天聽新聞。", "教會|去教會|星期日我們一起去教會。", "雨傘|帶雨傘|外面下雨，記得帶雨傘。",
        "電話|打電話|我打電話給我的兒子。", "水果|買水果|姐姐去街市買水果。", "散步|慢慢散步|吃完飯我們慢慢散步。",
        "謝謝|謝謝你|謝謝你今天來探望我。", "天氣|天氣很好|今天天氣很好，我們出去走走。", "聖經|讀聖經|我每天晚上讀一段聖經。",
        "洗手|先洗手|吃飯之前要先洗手。", "睡覺|早點睡覺|今晚我要早點睡覺。", "生日|生日快樂|祝你生日快樂，身體健康。",
    ).map { it.split('|') }

    const val CHAINS_PER_SESSION = 2
    /** Milliseconds per syllable while the characters light up: slow and even. */
    const val BEAT_MS = 900L

    /** A session: [CHAINS_PER_SESSION] chains from [start], each word, phrase, sentence in turn. */
    fun session(start: Int): List<String> = List(CHAINS_PER_SESSION) { chains[(start + it).mod(chains.size)] }.flatten()

    /** The syllables to light, one per Han character, with their place in the line (punctuation is shown, not lit). */
    fun beats(line: String): List<Int> = line.indices.filter { isHan(line[it]) }

    /** How each character of the line came out: heard as written, the right sounds with another tone, or not heard clearly. */
    enum class Mark { CLEAR, TONE, UNCLEAR }

    /**
     * One mark per lit character, from what the recogniser wrote (2026-12-26: he "sounds like a foreigner or a small child speaking
     * Cantonese", so tones as well as consonants matter). The two are lined up by sound without tone; a character matched with the
     * same tone is clear, with another tone it is a tone to work on.
     */
    fun marks(line: String, heard: String, pron: CharPron): List<Mark> {
        fun syl(c: Char) = pron.pronounce(c.toString())?.firstOrNull()
        val a = line.filter(::isHan).map { syl(it) }
        val b = heard.filter(::isHan).map { syl(it) }
        val dp = Array(a.size + 1) { IntArray(b.size + 1) }
        fun same(x: srh.core.Syl?, y: srh.core.Syl?) = x != null && y != null && x.sound == y.sound
        for (i in 1..a.size) for (j in 1..b.size) dp[i][j] = if (same(a[i - 1], b[j - 1])) dp[i - 1][j - 1] + 1 else maxOf(dp[i - 1][j], dp[i][j - 1])
        val out = Array(a.size) { Mark.UNCLEAR }
        var i = a.size; var j = b.size
        while (i > 0 && j > 0) {
            when {
                same(a[i - 1], b[j - 1]) && dp[i][j] == dp[i - 1][j - 1] + 1 -> { out[i - 1] = if (a[i - 1]!!.tone == b[j - 1]!!.tone) Mark.CLEAR else Mark.TONE; i--; j-- }
                dp[i - 1][j] >= dp[i][j - 1] -> i--
                else -> j--
            }
        }
        // a character the recogniser wrote exactly as written is clear whatever its reading table says
        return out.toList()
    }
}
