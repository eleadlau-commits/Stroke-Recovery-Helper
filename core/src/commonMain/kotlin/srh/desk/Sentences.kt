package srh.desk

import srh.core.Bank
import srh.core.BankItem
import srh.core.CueKind
import srh.core.ItemCues
import srh.core.Written

/** A fill-in-the-blank question: [shown] with "＿＿" (書面語), the options (pictured at level 1), one of them [answer]. */
class Cloze(val level: Int, val item: BankItem, val shown: String, val spoken: String, val full: String, val fullSpoken: String,
            val options: List<BankItem>, val answer: Int, val pictures: Boolean)

/**
 * 句子練習 (2026-12-23: "組句子的練習很好，可以加多這方面嘅題目。可否加詞語填充題？"): sentence building from chunks, as in the
 * listening activity, with short everyday sentences, and filling a word into a sentence. Levels:
 *  building: 3 chunks, 4, then 5; filling: three pictured choices, three words, then four words.
 * The wrong choices in a fill-in always come from a clearly other group, so only one word fits ("我想飲＿＿": 茶, never 咖啡 beside it).
 */
object Sentences {
    const val MAX_LEVEL = 4
    const val PER_SESSION = 8
    const val FAST_MS = 25000L

    /** Short everyday sentences in 書面語, chunks split by "|". */
    val sentences: List<String> = listOf(
        "我|喝|茶。", "媽媽|在|煮飯。", "今天|天氣|很好。", "他|去|公園。", "我|想|睡覺。", "爸爸|看|報紙。", "我們|去|飲茶。",
        "姐姐|買|水果。", "我|要|吃藥。", "小狗|在|睡覺。", "外面|下雨|了。", "我|刷|牙。", "我|很|開心。", "他|在|唱歌。",
        "我|每天早上|去|散步。", "媽媽|在廚房|煮|晚飯。", "我|想|喝|一杯水。", "他|坐巴士|去|醫院。", "我們|一起|去|教會。",
        "早上|我|吃了|麵包。", "姐姐|打電話|給|我。", "我|喜歡|聽|新聞。", "醫生|說|我|好多了。", "天氣冷，|要|穿|外套。",
        "我|用毛巾|洗|臉。", "外面下雨，|記得|帶|雨傘。", "晚上|我們|一起|看電視。", "我|今天|很|累。",
        "星期日|我們|去|教會|做禮拜。", "我|早上七點|起床|刷牙|洗臉。", "媽媽|在|超市|買了|很多菜。", "我|要記得|每天|按時|吃藥。",
        "吃完飯|我|去|公園|散步。", "天氣很熱，|我|想|吃|雪糕。", "他|坐|地鐵|去|探朋友。", "我|和|太太|一起|去飲茶。",
        "孫仔|來|探|我|和太太。", "我|每天|聽|一段|聖經。",
        "今天下午兩點，|我|要|去|覆診。", "醫生|叫我|每天|多|做運動。", "星期六早上|我們|一家人|去|飲茶。",
        "我|吃完早餐|就|去|散步。", "牧師|在|教會|講|一篇道。", "我|每天晚上|十點|上床|睡覺。",
    )

    fun build(level: Int, rng: Rng): Build {
        // at most five tiles: six do not fit the screen; the top level uses the longer five-part sentences again
        val n = minOf(level.coerceIn(1, MAX_LEVEL) + 2, 5)
        val s = rng.pick(sentences.filter { it.count { c -> c == '|' } + 1 == n })
        val chunks = s.split('|')
        var order = rng.shuffle(chunks.indices.toList()); var tries = 0
        while (order == chunks.indices.toList() && tries++ < 10) order = rng.shuffle(chunks.indices.toList())
        return Build(chunks.joinToString(""), chunks, order)
    }

    /** Carriers that fit any word of a group and so test nothing ("呢個係＿＿"). */
    private val generic = setOf("呢個係＿＿", "佢係＿＿", "佢係一個＿＿", "呢度係＿＿", "呢種動物係＿＿")

    fun clozePool(bank: Bank, hasPicture: (String) -> Boolean): List<Pair<BankItem, String>> = bank.words.mapNotNull { b ->
        val c = ItemCues.get(b.id, CueKind.CARRIER)?.yue ?: return@mapNotNull null
        if (c in generic || !c.contains("＿＿") || b.category !in Sort.family || !hasPicture(b.id)) null else b to c
    }

    fun cloze(level: Int, pool: List<Pair<BankItem, String>>, bank: Bank, hasPicture: (String) -> Boolean, rng: Rng): Cloze {
        val lv = level.coerceIn(1, MAX_LEVEL)
        // a sentence frame first, then a word for it: otherwise "我想食＿＿" (99 foods) would be nearly every question
        val carrier = rng.pick(pool.map { it.second }.distinct())
        val item = rng.pick(pool.filter { it.second == carrier }).first
        val fam = clozeFamily(item.category)
        val others = bank.words.filter { it.category in Sort.family && clozeFamily(it.category) != fam && hasPicture(it.id) && it.difficulty <= 3 }
        val n = if (lv >= 3) 4 else 3
        val wrong = rng.shuffle(others.groupBy { it.category }.values.toList()).take(n - 1).map { rng.pick(it) }
        val opts = rng.shuffle(listOf(item) + wrong)
        val word = NamingSession.shownWord(item)
        val shown = Written.swc(carrier.replace("＿＿", "〔〕"), person = item.category == "people").replace("〔〕", "＿＿")
        return Cloze(lv, item, shown, carrier.replace("＿＿", "，乜嘢") + "？", shown.replace("＿＿", word), carrier.replace("＿＿", item.yue),
            opts, opts.indexOf(item), pictures = lv == 1)
    }

    /**
     * Groups that can never stand as the wrong word for each other in a sentence: an animal can be food (我想食鴨), and one goes to a
     * station as to a place (我而家去地鐵).
     */
    fun clozeFamily(category: String): Int = when (category) {
        "animal" -> Sort.family.getValue("food"); "transport" -> Sort.family.getValue("place"); else -> Sort.family.getValue(category)
    }

    fun nextLevel(level: Int, right: Int, total: Int, medianMs: Long): Int = when {
        total >= PER_SESSION && right >= total - 1 && medianMs <= FAST_MS -> (level + 1).coerceAtMost(MAX_LEVEL)
        total > 0 && right * 2 <= total -> (level - 1).coerceAtLeast(1)
        else -> level
    }
}
