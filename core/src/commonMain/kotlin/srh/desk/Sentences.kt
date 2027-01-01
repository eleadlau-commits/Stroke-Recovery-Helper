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
        "吃完飯|我|去|公園|散步。", "天氣很熱，|我|想|吃|雪糕。", "他|坐|地鐵|去|探望朋友。", "我|和|太太|一起|去飲茶。",
        "孫子|來|探望|我|和太太。", "我|每天|聽|一段|聖經。",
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
        return Build(chunks.joinToString(""), chunks, order, orders(chunks))
    }

    private val people = setOf("我", "我們", "他", "她", "媽媽", "爸爸", "姐姐", "醫生", "牧師", "孫子", "太太")
    private val timeWord = Regex("今天|明天|昨天|早上|晚上|下午|中午|星期|每天|點")

    /**
     * The right orders of [chunks]: as written, and with a time and a person at the start swapped. In Chinese the time may come
     * before or after the person (「我今天很累」 = 「今天我很累」), so both are right (2026-12-30).
     */
    fun orders(chunks: List<String>): List<List<Int>> {
        val asWritten = chunks.indices.toList()
        if (chunks.size < 3) return listOf(asWritten)
        val a = chunks[0].trimEnd { it in PUNCT }; val b = chunks[1].trimEnd { it in PUNCT }
        val swap = (a in people && timeWord.containsMatchIn(b) && b !in people) || (b in people && timeWord.containsMatchIn(a) && a !in people)
        val out = mutableListOf(asWritten)
        if (swap) out += listOf(1, 0) + asWritten.drop(2)
        // Two people who can change places, both right as sentences (2027-01-01: 「姐姐打電話給我」 and 「我打電話給姐姐」). The
        // tiles give no picture of who calls whom, so either is right.
        val labels = chunks.map { it.trimEnd { c -> c in PUNCT } }
        for (a in labels.indices) for (b in a + 1 until labels.size) {
            if (labels[a] !in people || labels[b] !in people) continue
            if (b - a < 2 || labels.subList(a + 1, b).none { it in setOf("給", "和", "探望", "打電話", "陪", "幫") }) continue
            out += asWritten.map { when (it) { a -> b; b -> a; else -> it } }
        }
        return out.distinct()
    }

    /** Carriers that fit any word of a group and so test nothing ("呢個係＿＿"). */
    private val generic = setOf("呢個係＿＿", "佢係＿＿", "佢係一個＿＿", "呢度係＿＿", "呢種動物係＿＿")

    /**
     * The written form of each fill-in sentence, checked by hand (2026-12-24: "佢揸＿＿" came out as "它拿＿＿", a different meaning and
     * the wrong pronoun). A sentence frame not listed here is not used. "〔佢〕" is the pronoun, written for the word that fills it.
     */
    val written: Map<String, String> = mapOf(
        "佢住喺醫院嘅＿＿" to "他住在醫院的＿＿", "佢係我＿＿" to "〔佢〕是我的＿＿", "佢哋召咗＿＿" to "他們叫了＿＿",
        "佢揸＿＿" to "他駕駛＿＿", "個湯淡咗，加啲＿＿" to "湯淡了，加一點＿＿", "咖啡加奶加＿＿" to "咖啡加奶加＿＿",
        "多士搽＿＿" to "多士塗上＿＿", "我住喺一間＿＿" to "我住在一間＿＿", "我住喺＿＿" to "我住在＿＿",
        "我出＿＿晾衫" to "我到＿＿晾衣服", "我哋落＿＿行吓" to "我們到＿＿上走走", "我喺＿＿等車" to "我在＿＿等車",
        "我坐＿＿去" to "我坐＿＿去", "我想食＿＿" to "我想吃＿＿", "我想飲＿＿" to "我想喝＿＿", "我搭＿＿上山" to "我坐＿＿上山",
        "我搭＿＿去" to "我坐＿＿去", "我而家去＿＿" to "我現在去＿＿", "我踩＿＿去" to "我騎＿＿去", "星期日去行＿＿" to "星期日去爬＿＿",
        "杯茶加啲＿＿" to "茶裏加一點＿＿", "炒菜之前落啲＿＿" to "炒菜之前放一點＿＿", "紅茶加片＿＿" to "紅茶加一片＿＿",
        "腸粉淋啲＿＿" to "腸粉淋上＿＿", "過馬路要睇＿＿" to "過馬路要看＿＿", "餃子點＿＿" to "餃子蘸＿＿",
    )
    /** Words left out: soup is "eaten" in speech but drunk in writing (我想吃湯 is wrong); a lift and an escalator both fit 我搭＿＿上樓. */
    private val skip = setOf("soup", "lift", "escalator")

    fun clozePool(bank: Bank, hasPicture: (String) -> Boolean): List<Pair<BankItem, String>> = bank.words.mapNotNull { b ->
        val c = ItemCues.get(b.id, CueKind.CARRIER)?.yue ?: return@mapNotNull null
        if (b.id in skip || c !in written || c in generic || !c.contains("＿＿") || b.category !in Sort.family || !hasPicture(b.id)) null else b to c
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
        val shown = writtenOf(carrier, item)
        return Cloze(lv, item, shown, carrier.replace("＿＿", "，乜嘢") + "？", shown.replace("＿＿", word), carrier.replace("＿＿", item.yue),
            opts, opts.indexOf(item), pictures = lv == 1)
    }

    /** The checked written sentence for [carrier] filled by [item], still with "＿＿" for the word. */
    fun writtenOf(carrier: String, item: BankItem): String =
        (written[carrier] ?: Written.swc(carrier.replace("＿＿", "〔〕"), Written.pronounFor(item.category, item.id)).replace("〔〕", "＿＿"))
            .replace("〔佢〕", Written.pronounFor(item.category, item.id).toString())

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
