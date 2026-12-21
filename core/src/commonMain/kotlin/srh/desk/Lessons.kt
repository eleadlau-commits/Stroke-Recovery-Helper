package srh.desk

/** What a lesson step shows on the left. Drawn by the Windows app (desktop/Lessons.kt). */
sealed class Pic {
    /** [rows] rows of [cols] dots; only the first [shown] rows are drawn (rows appear one by one). */
    class Dots(val rows: Int, val cols: Int, val shown: Int = rows) : Pic()
    /** [a] dots, then [b] more drawn as rings (adding), or the last [b] of [a] crossed out (taking away). */
    class Group(val a: Int, val b: Int, val subtract: Boolean) : Pic()
    /** Bundles of ten and single ones, stacked top to bottom (38: three bundles, eight ones). */
    class Tens(val tens: Int, val ones: Int) : Pic()
    /** The vertical number line with the arrow at [value] (null: no arrow). */
    class Line(val max: Int, val step: Int, val value: Int?) : Pic()
    /** A clock face; [focus] "hour" or "minute" draws that hand in the anchor colour. */
    class Clock(val hour: Int, val minute: Int, val focus: String? = null) : Pic()
    /** The week, top to bottom, Monday first; [today] 1..7 is marked, yesterday and tomorrow labelled. */
    class Week(val today: Int) : Pic()
}

class Step(val shown: String, val spoken: String, val pic: Pic)

/** A short taught lesson: a few narrated steps, then a few practice questions of [kind] at [level] (null kind: weekday questions). */
class Lesson(val id: String, val title: String, val kind: NumKind?, val level: Int, val steps: List<Step>)

/**
 * Concept lessons for the number and time activities. Each explains one idea with pictures, one step at a time, read aloud, starting
 * from what he can already do (reciting the times table, counting) and showing what the words mean as quantities. Pictures are vertical
 * and left-aligned, like everything else in the app.
 */
object Lessons {
    fun all(t: Moment): List<Lesson> = listOf(multiply, divide, addSub, placeValue, numberLine, clock, week(t))

    val multiply = Lesson("multiply", "乘數是甚麼", NumKind.ARRAY, 1, listOf(
        Step("這裏有一行，一行有 4 個。", "呢度有一行，一行有四個。", Pic.Dots(3, 4, 1)),
        Step("兩行，每行 4 個：4、8。", "兩行，每行四個：四、八。", Pic.Dots(3, 4, 2)),
        Step("三行，每行 4 個：4、8、12。", "三行，每行四個：四、八、十二。", Pic.Dots(3, 4, 3)),
        Step("乘數表說「三四十二」，意思是：3 行，每行 4 個，一共 12 個。", "乘數表話三四十二，意思係：三行，每行四個，一共十二個。", Pic.Dots(3, 4)),
        Step("所以：行數 × 每行有多少 = 一共有多少。3 × 4 = 12。", "所以，行數乘每行有幾多，就係一共有幾多。三乘四等於十二。", Pic.Dots(3, 4)),
        Step("再試一次：2 行，每行 5 個。「二五一十」：一共 10 個。", "再試一次：兩行，每行五個。二五一十，一共十個。", Pic.Dots(2, 5)),
    ))

    val divide = Lesson("divide", "除數：平均分", NumKind.ARRAY, 4, listOf(
        Step("有 12 個，每行放 4 個。", "有十二個，每行放四個。", Pic.Dots(3, 4, 1)),
        Step("放了一行，再放一行……", "放咗一行，再放一行。", Pic.Dots(3, 4, 2)),
        Step("剛好放了 3 行。12 ÷ 4 = 3。", "啱啱好放咗三行。十二除四，等於三。", Pic.Dots(3, 4)),
        Step("除數就是乘數倒過來：「三四十二」，所以 12 ÷ 4 = 3。", "除數即係乘數倒轉：三四十二，所以十二除四等於三。", Pic.Dots(3, 4)),
    ))

    val addSub = Lesson("addsub", "加和減", NumKind.ADDSUB, 1, listOf(
        Step("這裏有 3 個。", "呢度有三個。", Pic.Group(3, 0, false)),
        Step("再放 2 個（空心的）。", "再放兩個，空心嗰啲。", Pic.Group(3, 2, false)),
        Step("加起來一共 5 個：3 + 2 = 5。加數：放在一起，數目變多。", "加埋一共五個：三加二等於五。加數即係放埋一齊，數目變多。", Pic.Group(3, 2, false)),
        Step("現在有 5 個，拿走 2 個（打了交叉的）。", "而家有五個，攞走兩個，打咗交叉嗰啲。", Pic.Group(5, 2, true)),
        Step("剩下 3 個：5 − 2 = 3。減數：拿走，數目變少。", "剩返三個：五減二等於三。減數即係攞走，數目變少。", Pic.Group(5, 2, true)),
        Step("記住：+ 是放在一起，− 是拿走。", "記住：加號係放埋一齊，減號係攞走。", Pic.Group(3, 2, false)),
    ))

    val placeValue = Lesson("place", "數字的大小：十位和個位", NumKind.COMPARE, 2, listOf(
        Step("38 是 3 個十，加 8 個一。", "三十八係三個十，加八個一。", Pic.Tens(3, 8)),
        Step("83 是 8 個十，加 3 個一。", "八十三係八個十，加三個一。", Pic.Tens(8, 3)),
        Step("83 的「十」比較多，所以 83 比 38 大。", "八十三嘅十多啲，所以八十三比三十八大。", Pic.Tens(8, 3)),
        Step("比較兩個數字：先看最前面的一位。", "比較兩個數字：先睇最前面嗰個位。", Pic.Tens(3, 8)),
    ))

    val numberLine = Lesson("line", "直立數線", NumKind.LINE, 1, listOf(
        Step("數線好像溫度計：0 在最下面。", "數線好似溫度計咁，零喺最下面。", Pic.Line(10, 1, 0)),
        Step("每向上一格，就多 1。箭嘴指着 3。", "每向上一格，就多一。箭咀指住三。", Pic.Line(10, 1, 3)),
        Step("越高，數字越大。8 比 3 高，所以 8 比 3 大。", "越高，數字越大。八比三高，所以八比三大。", Pic.Line(10, 1, 8)),
        Step("這條數線每格是 10：10、20、30、40。箭嘴指着 40。", "呢條數線每格係十：十、二十、三十、四十。箭咀指住四十。", Pic.Line(100, 10, 40)),
    ))

    val clock = Lesson("clock", "認鐘：短針和長針", NumKind.CLOCK, 1, listOf(
        Step("短針指着鐘點。現在短針指着 3。", "短針指住幾點。而家短針指住三。", Pic.Clock(3, 0, "hour")),
        Step("長針指着 12，就是「正」：3 時正。", "長針指住十二，就係正：三點正。", Pic.Clock(3, 0, "minute")),
        Step("長針指着 6，就是半點：3 時半。", "長針指住六，就係半：三點半。", Pic.Clock(3, 30, "minute")),
        Step("長針每走一個數字是 5 分鐘（一個字）。長針指着 3：3 時 15 分，即「三點三」。", "長針每行一個字係五分鐘。長針指住三，就係三點三，即係三點十五分。", Pic.Clock(3, 15, "minute")),
        Step("1 至 5 在鐘的右邊：看鐘時，要看到右邊的橙色線。", "一至五喺個鐘嘅右邊。睇鐘嘅時候，記住睇到右邊嘅橙色線。", Pic.Clock(4, 0, "hour")),
    ))

    fun week(t: Moment): Lesson {
        val d = Orientation.weekdays; val i = t.dow - 1
        val y = d[(i + 6) % 7]; val tm = d[(i + 1) % 7]
        return Lesson("week", "一星期有七天", null, 1, listOf(
            Step("一星期有七天，由星期一排到星期日。", "一個星期有七日，由星期一排到星期日。", Pic.Week(t.dow)),
            Step("今天是${d[i]}。", "今日係${d[i]}。", Pic.Week(t.dow)),
            Step("昨天是$y，明天是$tm。", "尋日係$y，聽日係$tm。", Pic.Week(t.dow)),
            Step("星期六和星期日是周末。", "星期六同星期日係週末。", Pic.Week(t.dow)),
        ))
    }

    /** The lesson that explains a kind (for "看講解" offered when answers go wrong). */
    fun forKind(k: NumKind, t: Moment): Lesson = when (k) {
        NumKind.ARRAY -> multiply; NumKind.ADDSUB -> addSub; NumKind.COMPARE -> placeValue; NumKind.LINE -> numberLine; NumKind.CLOCK -> clock
    }
}
