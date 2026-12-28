package srh.desk

import srh.core.BankItem

/**
 * Memory games (2026-12-26: "可否加入幫助記憶遊戲？"). Built for him: pictures with their names (said and shown), so every game is
 * also naming practice; everything in one column, or two narrow columns, on the left (right field loss and neglect); large pictures
 * well apart (double vision); mouse clicks only, no dragging (dyspraxia). Help comes first and fades: he sees the pictures one at a
 * time with each name said, and a wrong pick is shown and the game goes on (never "wrong, try again").
 */
object Memory {
    const val MAX_LEVEL = 5

    // ---- 記住圖片: look at a few pictures, then pick them out ----

    /** One round: [targets] shown one by one, then [options] (targets and others, one column); [delayMs] of waiting before the pick. */
    class Recall(val level: Int, val targets: List<BankItem>, val options: List<BankItem>, val delayMs: Long) {
        fun isTarget(b: BankItem) = targets.any { it.id == b.id }
    }

    /** Items to remember and options per level; level 4 and 5 take the others from the same groups, level 5 also waits longer. */
    fun recallSize(level: Int): Pair<Int, Int> = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 2 to 4; 2 -> 3 to 5; 3 -> 4 to 6; 4 -> 4 to 6; else -> 5 to 7 }
    fun recallDelay(level: Int): Long = when (level.coerceIn(1, MAX_LEVEL)) { 1, 2 -> 0L; 3, 4 -> 3000L; else -> 8000L }
    const val RECALL_ROUNDS = 5

    /**
     * A round from [pool] (group to pictured words, see Sort.pool). Below level 4 the others come from groups far from the targets,
     * so the pick rests on memory alone, not on telling near things apart; from level 4 they share the targets' groups.
     */
    fun recall(level: Int, pool: Map<String, List<BankItem>>, rng: Rng): Recall {
        val (n, all) = recallSize(level)
        val groups = rng.shuffle(pool.keys.toList())
        val targets = mutableListOf<BankItem>()
        // one item from each of n groups, so the pictures are easy to tell apart
        for (g in groups) { if (targets.size == n) break; targets += rng.pick(pool.getValue(g)) }
        val used = targets.map { it.id }.toMutableSet()
        val tg = targets.mapNotNull { Sort.groupOf(it) }.toSet()
        val others = mutableListOf<BankItem>()
        val from = if (level >= 4) groups.filter { it in tg } else groups.filter { g -> g !in tg && tg.none { Sort.close(it, g) } }.ifEmpty { groups.filter { it !in tg } }
        var guard = 0
        while (others.size < all - n && guard++ < 200) {
            val g = from[guard % from.size]
            val b = rng.pick(pool.getValue(g))
            if (b.id !in used) { used += b.id; others += b }
        }
        return Recall(level, targets, rng.shuffle(targets + others), recallDelay(level))
    }

    // ---- 翻牌配對: turn two cards, find the pairs ----

    /** Cards for [pairs] pairs, left to right then down; each word appears twice. All are shown face up first. */
    class Pairs(val level: Int, val cards: List<BankItem>) { val pairs get() = cards.size / 2 }

    /** More cards (2026-12-26: "可否給予更多張數"): 3, 4, 6, 8, then 10 pairs. */
    fun pairsCount(level: Int): Int = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 3; 2 -> 4; 3 -> 6; 4 -> 8; else -> 10 }
    /** Columns of the board: rows of at most five, as square as fits. */
    fun pairsColumns(cards: Int): Int = when { cards <= 6 -> 3; cards <= 16 -> 4; else -> 5 }
    const val PAIRS_ROUNDS = 3

    /** Words from different groups, so no two cards look alike unless they are a pair. */
    fun pairs(level: Int, pool: Map<String, List<BankItem>>, rng: Rng): Pairs {
        val n = pairsCount(level)
        val words = rng.shuffle(pool.keys.toList()).take(n).map { rng.pick(pool.getValue(it)) }
        return Pairs(level, rng.shuffle(words + words))
    }

    // ---- 記數字: see and hear a number, then pick it out (2026-12-26: "通常忘記數字, 新學嘅知識, 剛說過的説話") ----

    /**
     * One number to remember, in an everyday frame ("房間 305 號"): [shown] and [spoken] while he looks and says it back, then it is
     * hidden and he types [value] on a keypad, seeing and correcting what he typed before it is checked (he sometimes says a number
     * right and presses the wrong key). [heardOnly]: heard, not seen; [delayMs]: a wait first.
     */
    class NumberRound(val level: Int, val value: String, val shown: String, val spoken: String, val heardOnly: Boolean, val delayMs: Long,
                      val ask: String, val askSpoken: String)

    const val NUMBER_ROUNDS = 6
    private val d = listOf("零", "一", "二", "三", "四", "五", "六", "七", "八", "九")
    /** A number said digit by digit, as phone numbers and codes are: 2917 二九一七. */
    fun digits(v: String) = v.map { d[it - '0'] }.joinToString("")
    /** Digits per level (2026-12-26: "一個三位數或更長的號碼"): 3 to 7. */
    fun numberLength(level: Int) = level.coerceIn(1, MAX_LEVEL) + 2

    /**
     * Level 1: three digits (a room, a bus); 2: four (the end of a phone number); 3: five; 4: six; 5: seven, each a little longer, with
     * a wait before typing from level 3. Three digits are said as a number (三百零五), longer ones digit by digit, as people say them.
     */
    fun number(level: Int, rng: Rng): NumberRound {
        val lv = level.coerceIn(1, MAX_LEVEL)
        val len = numberLength(lv)
        fun make(): String { val a = rng.range(1, 9); return (listOf(a) + List(len - 1) { rng.range(0, 9) }).joinToString("") }
        var v = make(); while (v.toSet().size < 2 || v.zipWithNext().any { (x, y) -> x == y && v.count { it == x } > 2 }) v = make()
        val frames = when (len) {
            3 -> listOf("房間 %s 號" to "%s號房", "%s 號巴士" to "%s號巴士", "床位 %s 號" to "%s號床")
            4 -> listOf("電話尾四個字：%s" to "電話尾四個字係%s", "密碼：%s" to "密碼係%s", "門牌：%s 號" to "門牌%s號")
            else -> listOf("號碼：%s" to "號碼係%s", "編號：%s" to "編號係%s", "會員號碼：%s" to "會員號碼係%s")
        }
        val (fs, fy) = rng.pick(frames)
        val said = if (len == 3) Zh.num(v.toInt()) else digits(v)
        return NumberRound(lv, v, fs.format(v), fy.format(said), false, when (lv) { 1, 2 -> 0L; 3, 4 -> 3000L; else -> 5000L },
            "剛才的號碼是甚麼？用數字鍵輸入。", "頭先個號碼係乜嘢？用數字鍵打出嚟。")
    }

    // ---- 剛才說了甚麼: hear a sentence, then answer about it ----

    /** A question about a heard sentence: the right answer first in [options] (shuffled when asked). */
    class Ask(val shown: String, val spoken: String, val options: List<String>)
    /** An everyday sentence (said in Cantonese, shown in 書面語 after the questions) and questions about it. */
    class Said(val spoken: String, val shown: String, val asks: List<Ask>)

    /**
     * Everyday things someone might tell him: where, when, who, what. Each has two questions; the wrong options are of the same
     * kind (another place, another day), so the answer comes from what he heard, not from sense alone.
     */
    val said: List<Said> = listOf(
        Said("聽日朝早我哋去街市買魚。", "明天早上我們去街市買魚。", listOf(Ask("去哪裏？", "去邊度？", listOf("街市", "醫院", "公園", "銀行")), Ask("買甚麼？", "買乜嘢？", listOf("魚", "雞", "菜", "生果")))),
        Said("星期三下晝要去醫院覆診。", "星期三下午要去醫院覆診。", listOf(Ask("星期幾？", "星期幾？", listOf("星期三", "星期一", "星期五", "星期日")), Ask("去哪裏？", "去邊度？", listOf("醫院", "街市", "教會", "公園")))),
        Said("你個仔今晚七點會打電話嚟。", "你的兒子今晚七時會打電話來。", listOf(Ask("誰會打電話來？", "邊個會打電話嚟？", listOf("兒子", "女兒", "醫生", "朋友")), Ask("幾點？", "幾點？", listOf("七時", "五時", "九時", "三時")))),
        Said("今日食晏食咗叉燒飯。", "今天午飯吃了叉燒飯。", listOf(Ask("吃了甚麼？", "食咗乜嘢？", listOf("叉燒飯", "雞飯", "麵", "粥")), Ask("哪一餐？", "邊一餐？", listOf("午飯", "早餐", "晚飯", "下午茶")))),
        Said("星期日朝早我哋一齊去教會。", "星期日早上我們一起去教會。", listOf(Ask("去哪裏？", "去邊度？", listOf("教會", "醫院", "街市", "茶樓")), Ask("星期幾？", "星期幾？", listOf("星期日", "星期六", "星期三", "星期一")))),
        Said("把遮放咗喺門口。", "雨傘放了在門口。", listOf(Ask("甚麼東西？", "乜嘢嘢？", listOf("雨傘", "鎖匙", "銀包", "眼鏡")), Ask("放在哪裏？", "放咗喺邊？", listOf("門口", "床上", "廚房", "枱上")))),
        Said("你副眼鏡喺梳化上面。", "你的眼鏡在沙發上面。", listOf(Ask("甚麼東西？", "乜嘢嘢？", listOf("眼鏡", "雨傘", "電話", "鎖匙")), Ask("在哪裏？", "喺邊度？", listOf("沙發上面", "床上面", "枱上面", "門口")))),
        Said("今晚嫲嫲嚟屋企食飯。", "今晚嫲嫲來家裏吃飯。", listOf(Ask("誰來？", "邊個嚟？", listOf("嫲嫲", "醫生", "姐姐", "朋友")), Ask("甚麼時候？", "幾時？", listOf("今晚", "明天", "今早", "星期日")))),
        Said("聽日落雨，記得帶遮。", "明天下雨，記得帶雨傘。", listOf(Ask("明天天氣怎樣？", "聽日天氣點？", listOf("下雨", "天晴", "颳風", "好凍")), Ask("要帶甚麼？", "要帶乜嘢？", listOf("雨傘", "外套", "帽", "水")))),
        Said("醫生話每日行半個鐘。", "醫生說每天走路半小時。", listOf(Ask("誰說的？", "邊個講嘅？", listOf("醫生", "姑娘", "兒子", "朋友")), Ask("每天走多久？", "每日行幾耐？", listOf("半小時", "一小時", "十分鐘", "兩小時")))),
        Said("我哋坐巴士去公園散步。", "我們坐巴士去公園散步。", listOf(Ask("坐甚麼去？", "坐乜嘢去？", listOf("巴士", "的士", "地鐵", "小巴")), Ask("去哪裏？", "去邊度？", listOf("公園", "街市", "醫院", "教會")))),
        Said("食完早餐要食藥。", "吃完早餐要吃藥。", listOf(Ask("要吃甚麼？", "要食乜嘢？", listOf("藥", "生果", "麵包", "粥")), Ask("甚麼時候？", "幾時？", listOf("吃完早餐", "吃完晚飯", "睡覺前", "中午")))),
        Said("下個禮拜五係你生日。", "下星期五是你的生日。", listOf(Ask("哪一天？", "邊一日？", listOf("星期五", "星期二", "星期日", "星期四")), Ask("那天是甚麼日子？", "嗰日係乜嘢日子？", listOf("生日", "覆診", "放假", "結婚")))),
        Said("姐姐今朝買咗橙同蘋果。", "姐姐今天早上買了橙和蘋果。", listOf(Ask("誰買的？", "邊個買嘅？", listOf("姐姐", "哥哥", "媽媽", "朋友")), Ask("買了甚麼？", "買咗乜嘢？", listOf("橙和蘋果", "香蕉和梨", "魚和菜", "麵包和奶")))),
        Said("我哋三點鐘去飲茶。", "我們三時去飲茶。", listOf(Ask("幾點？", "幾點？", listOf("三時", "八時", "五時", "十二時")), Ask("去做甚麼？", "去做乜嘢？", listOf("飲茶", "買餸", "睇醫生", "散步")))),
        Said("物理治療師星期二上嚟屋企。", "物理治療師星期二上來家裏。", listOf(Ask("誰上來？", "邊個上嚟？", listOf("物理治療師", "醫生", "兒子", "鄰居")), Ask("星期幾？", "星期幾？", listOf("星期二", "星期四", "星期六", "星期一")))),
    )

    const val SAID_ROUNDS = 5

    /** One round: the sentence and the questions for [level]. 1: shown and heard, one question; 2: heard only, one question; 3: heard only, both questions; 4: as 3 after a wait; 5: two sentences, one question on each. */
    class SaidRound(val level: Int, val items: List<Said>, val asks: List<Pair<Ask, List<String>>>, val shownWhileHeard: Boolean, val delayMs: Long)

    fun said(level: Int, rng: Rng): SaidRound {
        val lv = level.coerceIn(1, MAX_LEVEL)
        val pick = rng.shuffle(said).take(if (lv == 5) 2 else 1)
        val asks = when (lv) { 1, 2 -> listOf(rng.pick(pick[0].asks)); 3, 4 -> pick[0].asks; else -> pick.map { rng.pick(it.asks) } }
        return SaidRound(lv, pick, asks.map { it to rng.shuffle(it.options) }, lv == 1, if (lv >= 4) 5000L else 0L)
    }

    /**
     * The level after a session, from the share of picks or turns that went right: up when nearly everything went right, down when
     * half or less did. [score] 0..1.
     */
    fun nextLevel(level: Int, score: Double): Int = when {
        score >= 0.9 -> (level + 1).coerceAtMost(MAX_LEVEL)
        score <= 0.5 -> (level - 1).coerceAtLeast(1)
        else -> level
    }

    /** A pairs board's score: about two turns a pair (the luck of first looks included) over the turns he took, at most 1. */
    fun pairsScore(pairs: Int, turns: Int): Double = if (turns <= 0) 0.0 else minOf(1.0, pairs * 2.0 / turns)

    /** How long the open cards stay up before they turn over by themselves (2026-12-28: "限定時間看，然後自動反轉"): 3 s a pair. */
    fun previewMs(pairs: Int): Long = pairs * 3000L
}

/**
 * Timed games (2026-12-28: "加設計時器？看看使用者有否比之前更快完成"): the time a board took, set against his earlier boards of the same
 * game and level (the same size of board), so a faster time means faster, not an easier board.
 */
object Timing {
    /** His earlier times (ms) for [type]/[kind] at [level], oldest first; boards of no time are left out. */
    fun earlier(recs: List<Rec>, type: String, kind: String, level: Int): List<Long> =
        recs.filter { it.type == type && it.kind == kind && it.level == level && it.ms > 0 }.map { it.ms }

    /** 1 分 20 秒, 45 秒. */
    fun say(ms: Long): String { val s = ((ms + 500) / 1000).toInt(); return if (s >= 60) "${s / 60} 分 ${s % 60} 秒" else "$s 秒" }
    /** The same, as said: 一分二十秒. */
    fun spoken(ms: Long): String { val s = ((ms + 500) / 1000).toInt(); return if (s >= 60) Zh.num(s / 60) + "分" + (if (s % 60 > 0) Zh.num(s % 60) + "秒" else "鐘") else Zh.num(s) + "秒" }

    /**
     * The line shown (and said) after a board: this time, and how it compares with the last board at the same level and with his
     * best there. Slower is said plainly, never as a failure.
     */
    fun compare(ms: Long, before: List<Long>): Pair<String, String> {
        val now = "這次用了 ${say(ms)}。"; val nowS = "今次用咗${spoken(ms)}。"
        if (before.isEmpty()) return now + "下次可以比較。" to nowS
        val last = before.last(); val best = before.min()
        val diff = last - ms
        val vs = when {
            ms < best -> "比之前最快的 ${say(best)} 還要快，是新紀錄！" to "比之前最快仲要快，新紀錄！"
            diff >= 1000 -> "比上次（${say(last)}）快了 ${say(diff)}。" to "比上次快咗${spoken(diff)}。"
            diff <= -1000 -> "上次用了 ${say(last)}。" to ""
            else -> "和上次差不多。" to "同上次差唔多。"
        }
        return now + vs.first to nowS + vs.second
    }
}
