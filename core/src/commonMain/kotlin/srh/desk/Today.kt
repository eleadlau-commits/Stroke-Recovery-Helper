package srh.desk

/** The moment the app opened: plain numbers, so this works without any date library. [dow] 1 = Monday .. 7 = Sunday. */
class Moment(val year: Int, val month: Int, val day: Int, val dow: Int, val hour: Int, val minute: Int)

/** A daily orientation question ("Today" board): one per visit, answered from options stacked top to bottom. */
class OrientQuestion(val kind: String, val prompt: String, val spoken: String, val options: List<Option>)

/**
 * The "Today" board: reality orientation every time the app opens. The date, the weekday and the part of the day are shown large,
 * read aloud, and then one question is asked. The patient confuses dates and times, so the board is the anchor for every session.
 */
object Orientation {
    val weekdays = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")

    /** Part of the day: shown (書面語) and spoken (Cantonese). */
    class Part(val shown: String, val spoken: String)
    val MORNING = Part("上午", "朝早")
    val NOON = Part("中午", "中午")
    val AFTERNOON = Part("下午", "下晝")
    val EVENING = Part("晚上", "夜晚")
    val parts = listOf(MORNING, NOON, AFTERNOON, EVENING)
    fun part(hour: Int): Part = when (hour) { in 5..11 -> MORNING; in 12..13 -> NOON; in 14..18 -> AFTERNOON; else -> EVENING }

    /** 12-hour clock hour as people say it: 0 and 12 are 12. */
    fun hour12(h: Int) = ((h + 11) % 12) + 1

    /** Spoken time: 三點, 三點半, 三點零五分, 三點二十分. */
    fun spokenTime(h: Int, m: Int): String {
        val hh = Zh.num(hour12(h)) + "點"
        return when { m == 0 -> hh; m == 30 -> hh + "半"; m < 10 -> hh + "零" + Zh.num(m) + "分"; else -> hh + Zh.num(m) + "分" }
    }
    /** Written time, digits: 3:05. */
    fun shownTime(h: Int, m: Int) = "${hour12(h)}:${m.toString().padStart(2, '0')}"

    /** The lines of the board, top to bottom (each short, so they stay in the left part of the screen). */
    fun lines(t: Moment): List<String> = listOf(
        "${t.year} 年 ${t.month} 月 ${t.day} 日",
        weekdays[t.dow - 1],
        "${part(t.hour).shown} ${shownTime(t.hour, t.minute)}",
    )

    /** What the voice reads for the board. */
    fun spoken(t: Moment): String =
        "今日係${Zh.year(t.year)}年，${Zh.num(t.month)}月${Zh.num(t.day)}號，${weekdays[t.dow - 1]}。而家係${part(t.hour).spoken}，${spokenTime(t.hour, t.minute)}。"

    /**
     * Today's question. Kinds rotate by day of month so each comes up every few days: weekday, part of day, month, date.
     * Distractors are the neighbours (yesterday, tomorrow; the month before and after), which are the usual confusions.
     */
    fun question(t: Moment, rng: Rng, kind: String? = null): OrientQuestion {
        val k = kind ?: listOf("weekday", "part", "month", "weekday", "date")[t.day % 5]
        return when (k) {
            "part" -> OrientQuestion(k, "現在是上午、中午、下午，還是晚上？", "而家係朝早、中午、下晝，定係夜晚？",
                parts.map { Option(it.shown, it.spoken, it === part(t.hour)) })   // fixed order: the day runs top to bottom
            "month" -> {
                val ms = listOf(t.month, (t.month + 10) % 12 + 1, t.month % 12 + 1, (t.month + 5) % 12 + 1).distinct()
                OrientQuestion(k, "現在是幾月？", "而家係幾月？",
                    rng.shuffle(ms).map { Option("$it 月", Zh.num(it) + "月", it == t.month, if (it == t.month) "target" else "near") })
            }
            "date" -> {
                val dim = daysIn(t.year, t.month)
                val ds = listOf(t.day, if (t.day > 1) t.day - 1 else t.day + 2, if (t.day < dim) t.day + 1 else t.day - 2, if (t.day + 7 <= dim) t.day + 7 else t.day - 7).distinct()
                OrientQuestion(k, "今天是幾月幾日？", "今日係幾月幾號？",
                    rng.shuffle(ds).map { Option("${t.month} 月 $it 日", Zh.num(t.month) + "月" + Zh.num(it) + "號", it == t.day) })
            }
            else -> {
                val i = t.dow - 1
                val ds = listOf(i, (i + 6) % 7, (i + 1) % 7, (i + 3) % 7)
                OrientQuestion("weekday", "今天是星期幾？", "今日係星期幾？", ds.sorted().map { Option(weekdays[it], weekdays[it], it == i) })   // week order, top to bottom
            }
        }
    }

    fun daysIn(y: Int, m: Int) = when (m) { 2 -> if ((y % 4 == 0 && y % 100 != 0) || y % 400 == 0) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }
}
