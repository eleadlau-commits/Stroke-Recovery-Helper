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

    /**
     * After copying a chain, he answers a question about it in his own words (2026-12-26: he copies tones, words and 「我想飲茶」 well;
     * his speech breaks down when he must find the words himself). [keys]: words in an answer that show he said it (Cantonese or
     * written); the chain's sentence is the model, offered only after his own try.
     */
    class Ask(val shown: String, val spoken: String, val keys: List<String>)
    val asks: List<Ask> = listOf(
        Ask("你想喝甚麼？", "你想飲乜嘢？", listOf("茶")),
        Ask("你早上去哪裏散步？", "你朝早去邊度散步？", listOf("公園")),
        Ask("明天下午你去哪裏？", "聽日下晝你去邊度？", listOf("醫生")),
        Ask("晚上你和太太做甚麼？", "夜晚你同太太做乜嘢？", listOf("電視")),
        Ask("你怎樣去醫院？", "你點樣去醫院？", listOf("巴士")),
        Ask("你幾點起床吃早餐？", "你幾點起身食早餐？", listOf("早餐", "點")),
        Ask("你每天喜歡聽甚麼？", "你每日鍾意聽乜嘢？", listOf("新聞")),
        Ask("星期日你們去哪裏？", "星期日你哋去邊度？", listOf("教會", "禮拜")),
        Ask("下雨要記得帶甚麼？", "落雨要記得帶乜嘢？", listOf("遮", "雨傘")),
        Ask("你怎樣找你的兒子？", "你點樣搵你個仔？", listOf("電話")),
        Ask("姐姐去街市買甚麼？", "姐姐去街市買乜嘢？", listOf("水果", "生果")),
        Ask("吃完飯你們做甚麼？", "食完飯你哋做乜嘢？", listOf("散步", "行")),
        Ask("有人來探望你，你對他說甚麼？", "有人嚟探你，你同佢講乜嘢？", listOf("多謝", "謝謝", "唔該")),
        Ask("今天天氣怎樣？", "今日天氣點樣？", listOf("好", "熱", "凍", "冷", "落雨", "下雨", "天氣")),
        Ask("你每晚讀甚麼？", "你每晚讀乜嘢？", listOf("聖經")),
        Ask("吃飯之前要做甚麼？", "食飯之前要做乜嘢？", listOf("洗手")),
        Ask("今晚你要早點做甚麼？", "今晚你要早啲做乜嘢？", listOf("瞓", "睡")),
        Ask("朋友生日，你對他說甚麼？", "朋友生日，你同佢講乜嘢？", listOf("生日快樂", "快樂")),
    )
    /** One thing to say: a line to copy, or (with [ask]) a question to answer, [line] being the model answer. */
    class Item(val line: String, val ask: Ask? = null)
    /**
     * Whether [heard] answers [ask]: a key word in it, by character or by sound (2027-01-01: he said it right and still got
     * 「可以咁講」, because the recogniser writes homophone or Simplified characters). After the model was said, saying the model
     * itself ([model], most of its syllables in order) counts too: repeating it is what he was asked to do.
     */
    fun saidIt(ask: Ask, heard: String, pron: srh.speech.CharPron? = null, model: String? = null): Boolean {
        if (ask.keys.any { heard.contains(it) }) return true
        if (pron == null) return false
        fun sounds(t: String) = t.mapNotNull { c -> pron.pronounce(c.toString())?.firstOrNull()?.let { it.initial + it.nucleus + it.coda } }
        val h = sounds(heard)
        if (h.isEmpty()) return false
        if (ask.keys.any { k -> val w = sounds(k); w.isNotEmpty() && h.windowed(w.size).any { it == w } }) return true
        if (model != null) {
            val m = sounds(model); if (m.isEmpty()) return false
            var i = 0; for (x in h) if (i < m.size && x == m[i]) i++
            return i * 10 >= m.size * 7
        }
        return false
    }

    const val CHAINS_PER_SESSION = 2
    /** Milliseconds per syllable while the characters light up: slow and even. */
    const val BEAT_MS = 900L

    /** A session: [CHAINS_PER_SESSION] chains from [start], each word, phrase, sentence in turn, then his own answer. */
    fun session(start: Int, drill: List<String> = emptyList()): List<Item> =
        // words with a sound he slips on (srh.desk.PronTrack), then one chain, in place of the first chain (2027-01-01)
        drill.map { Item(it) } + List(if (drill.isEmpty()) CHAINS_PER_SESSION else 1) { k ->
            val i = (start + k).mod(chains.size)
            chains[i].map { Item(it) } + Item(chains[i][2], asks[i])
        }.flatten()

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
