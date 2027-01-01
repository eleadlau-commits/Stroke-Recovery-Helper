package srh.desk

import srh.games.Json

/** One logged answer of the Windows app (desk_* lines of the practice log). */
class Rec(val type: String, val kind: String, val level: Int, val right: Boolean, val hinted: Boolean, val ms: Long, val tag: String, val at: Long,
          val concept: String = "", val missedLeft: Int = 0, val missedRight: Int = 0, val found: Int = 0, val total: Int = 0)

/**
 * Watches progress and moves the level, from the log alone (no network): a level goes up once the recent answers at it are mostly
 * right without a hint and not slow, and down when most recent ones were missed. It also turns the log into plain sentences for the
 * carer: level, recent accuracy and its change, and error patterns worth acting on (mirror-image clock times, adding instead of
 * multiplying, reading the number line upside down, missing the right side of the scanning board).
 */
object Tracker {
    fun parse(lines: Sequence<String>): List<Rec> = lines.mapNotNull { l ->
        if (!l.contains("\"desk_")) return@mapNotNull null
        @Suppress("UNCHECKED_CAST") val m = runCatching { Json.parse(l) as Map<String, Any?> }.getOrNull() ?: return@mapNotNull null
        fun s(k: String) = m[k]?.toString() ?: ""
        fun n(k: String) = (m[k] as? Number)?.toLong() ?: 0L
        fun b(k: String) = m[k] == true
        when (val t = s("type")) {
            "desk_number" -> Rec(t, s("kind"), n("level").toInt(), b("right"), b("hinted"), n("ms"), s("chosen"), n("at"), concept = s("lesson"))
            "desk_clockset", "desk_skip", "desk_lesson" -> Rec(t, s("kind"), n("level").toInt(), b("right"), false, n("ms"), "", n("at"))
            "desk_today" -> Rec(t, s("kind"), 1, b("right"), false, n("ms"), s("tag"), n("at"))
            "desk_naming" -> Rec(t, "naming", 1, s("verdict") == "RIGHT" && !b("after_model"), n("hints") > 0, n("ms"), s("verdict"), n("at"), concept = s("concept"))
            "desk_pron" -> Rec(t, "pron", 1, false, false, 0, s("heard"), n("at"), concept = s("target"))
            "desk_find" -> Rec(t, "find", n("level").toInt(), b("right"), false, n("ms"), "", n("at"))
            "desk_scan" -> Rec(t, "scan", n("level").toInt(), n("found") == n("total") && !b("cued"), b("cued"), n("ms"), "", n("at"),
                missedLeft = n("missed_left").toInt(), missedRight = n("missed_right").toInt(), found = n("found").toInt(), total = n("total").toInt())
            "desk_sentence" -> Rec(t, s("kind"), n("level").toInt(), b("right"), false, n("ms"), "", n("at"), concept = s("concept"))
            "desk_clear" -> Rec(t, "clear", 1, b("right"), false, n("ms"), "", n("at"), concept = s("line"))
            "desk_sort" -> Rec(t, "sort", n("level").toInt(), b("right"), false, n("ms"), s("chosen"), n("at"), concept = s("category"))
            "desk_wordsearch" -> Rec(t, "wordsearch", n("level").toInt(), b("right"), n("hinted") > 0, n("ms"), "", n("at"), total = n("words").toInt())
            "desk_memory" -> Rec(t, s("game"), n("level").toInt(), b("right"), false, n("ms"), "", n("at"), total = n("pairs").toInt())
            "desk_listen" -> Rec(t, s("kind"), n("level").toInt(), b("right"), b("hinted"), n("ms"), s("passage"), n("at"), concept = s("genre"))
            else -> null
        }
    }.toList()

    /** Answers needed at a level before it can go up, and how many must be right without a hint. */
    const val WINDOW = 6
    const val NEED = 5
    /** A median answer time above this (ms) holds the level: right but still effortful. */
    const val SLOW_MS = 25_000L

    /** The level to use next for one number kind, from its records (oldest first) and the current level. */
    fun nextLevel(recs: List<Rec>, kind: NumKind, current: Int): Int {
        // Only answers since he last worked above this level count: after a step down, the level is earned again, not restored at once.
        val all = recs.filter { it.type == "desk_number" && it.kind == kind.name }
        val at = all.drop(all.indexOfLast { it.level > current } + 1).filter { it.level == current }
        val recent = at.takeLast(WINDOW)
        if (recent.size >= WINDOW) {
            val good = recent.count { it.right && !it.hinted }
            val median = recent.map { it.ms }.sorted()[recent.size / 2]
            if (good >= NEED && median <= SLOW_MS && current < NUM_MAX_LEVEL) return current + 1
        }
        val last4 = at.takeLast(4)
        if (last4.size == 4 && last4.count { it.right } <= 1 && current > 1) return current - 1
        return current
    }

    /** Every fourth task revisits the level below, so earlier steps stay firm while the level rises. */
    fun practiceLevel(current: Int, n: Int): Int = if (current > 1 && n % 4 == 3) current - 1 else current

    /** What each level of a kind covers, for the carer. */
    fun levelName(kind: NumKind, level: Int): String = when (kind) {
        NumKind.READ -> listOf("1 至 20", "兩位數", "三位數", "四位數", "中間有 0 的數字")
        NumKind.ARRAY -> listOf("2、5、10 的乘數", "2 至 6 的乘數", "全部乘數表", "除數（平均分）", "生活應用題")
        NumKind.ADDSUB -> listOf("10 以內加數", "10 以內減數", "20 以內加減", "兩位數加減", "買東西找錢")
        NumKind.COMPARE -> listOf("1 至 9（有圓點）", "兩位數", "三位數", "位數不同", "乘數和數字比較")
        NumKind.LINE -> listOf("0 至 10", "0 至 100（每格 10）", "0 至 100（每格 5）", "0 至 1000（每格 100）", "0 至 1000（每格 50）")
        NumKind.CLOCK -> Numbers.clockStages
    }[(level - 1).coerceIn(0, 4)]

    class Insight(val title: String, val lines: List<String>)

    /** Plain sentences for the carer's progress page, newest information first within each activity. */
    fun insights(recs: List<Rec>, levels: (NumKind) -> Int, wordOf: (String) -> String): List<Insight> {
        val out = mutableListOf<Insight>()
        for (k in NumKind.values()) {
            val r = recs.filter { it.type == "desk_number" && it.kind == k.name }
            if (r.isEmpty()) continue
            val lv = levels(k)
            val lines = mutableListOf("現在第 $lv 級：${levelName(k, lv)}。")
            val last = r.takeLast(10); val before = r.dropLast(10).takeLast(10)
            lines += "最近 ${last.size} 題答對 ${last.count { it.right }} 題" + if (before.size >= 5) "（之前 ${before.size} 題答對 ${before.count { it.right }} 題）。" else "。"
            val wrong = r.takeLast(20).filter { !it.right }
            fun count(tag: String) = wrong.count { it.tag == tag }
            when (k) {
                NumKind.CLOCK -> { if (count("mirror") >= 2) lines += "有 ${count("mirror")} 次選了左右對調的鐘點（例如 3 時和 9 時）：可能看漏鐘的右邊。提醒他看到橙色線。"
                    if (count("swapped") >= 2) lines += "有 ${count("swapped")} 次把長針和短針弄錯：建議看「認鐘」講解。" }
                NumKind.ARRAY -> { if (count("sum") >= 2) lines += "有 ${count("sum")} 次把乘數當作加數：建議看「乘數是甚麼」講解。"
                    if (count("digits") >= 2) lines += "有 ${count("digits")} 次把兩個數字連在一起讀：位值概念未穩。" }
                NumKind.ADDSUB -> if (count("other-op") >= 2) lines += "有 ${count("other-op")} 次加減調轉：建議看「加和減」講解。"
                NumKind.LINE -> if (count("mirror") >= 2) lines += "有 ${count("mirror")} 次由上向下讀數線：提醒他 0 在下面。"
                NumKind.COMPARE -> {}
                NumKind.READ -> { if (count("right-cut") >= 2) lines += "有 ${count("right-cut")} 次漏讀了最右邊的數位（例如把 15 讀成 1）：與右邊視野缺損有關。提醒他看到橙色線才停。"
                    if (count("reversed") >= 2) lines += "有 ${count("reversed")} 次把數位倒轉（例如 12 和 21）。"
                    if (count("zero") >= 2) lines += "有 ${count("zero")} 次弄錯 0 的位置（例如 105 和 150）。" }
            }
            val acc = if (last.isEmpty()) 1.0 else last.count { it.right }.toDouble() / last.size
            if (last.size >= 6 && acc < 0.5) lines += "最近答對不到一半：建議先看這部分的講解課程，再練習。"
            val hinted = last.count { it.hinted }
            if (hinted >= 4) lines += "最近 ${last.size} 題有 $hinted 題用了提示。"
            out += Insight(k.title, lines)
        }
        val nm = recs.filter { it.type == "desk_naming" }
        if (nm.isNotEmpty()) {
            val last = nm.takeLast(30)
            val missed = last.filter { !it.right }.groupBy { it.concept }.filter { it.value.size >= 2 }.keys.take(6).map(wordOf)
            val lines = mutableListOf("最近 ${last.size} 個詞語，自己說出 ${last.count { it.right && !it.hinted }} 個，用提示後說出 ${last.count { it.right && it.hinted }} 個。")
            if (missed.isNotEmpty()) lines += "仍然難說出：${missed.joinToString("、")}。可以在日常生活中多用這些詞語。"
            out += Insight("找字", lines)
        }
        val sc = recs.filter { it.type == "desk_scan" }
        if (sc.isNotEmpty()) {
            val last = sc.takeLast(6)
            val l = last.sumOf { it.missedLeft }; val r = last.sumOf { it.missedRight }
            val lines = mutableListOf("現在第 ${last.last().level} 級。最近 ${last.size} 版漏看：左邊 $l 個，右邊 $r 個。")
            if (r >= l + 2) lines += "右邊漏看較多：日常生活中也提醒他把頭轉向右邊，看到盡頭。"
            if (last.count { it.hinted } >= 3) lines += "常常需要「右邊還有」的提醒。"
            out += Insight("掃描", lines)
        }
        val td = recs.filter { it.type == "desk_today" }
        if (td.isNotEmpty()) {
            val last = td.takeLast(10)
            out += Insight("今天（日期和時間）", listOf("最近 ${last.size} 次答對 ${last.count { it.right }} 次。" +
                last.filter { !it.right }.groupBy { it.kind }.maxByOrNull { it.value.size }?.let { (k, v) -> " 較常答錯：${mapOf("weekday" to "星期幾", "part" to "上午下午", "month" to "月份", "date" to "日期")[k] ?: k}（${v.size} 次）。" }.orEmpty()))
        }
        return out
    }
}
