package srh.desk

/** What a lesson step shows on the left. Drawn by the Windows app (desktop/Lessons.kt). */
sealed class Pic {
    /** [rows] rows of [cols] dots; only the first [shown] rows are drawn (rows appear one by one). */
    class Dots(val rows: Int, val cols: Int, val shown: Int = rows, val groups: Boolean = false) : Pic()
    /** [a] dots, then [b] more drawn as rings (adding), or the last [b] of [a] crossed out (taking away). */
    class Group(val a: Int, val b: Int, val subtract: Boolean) : Pic()
    /** Bundles of ten and single ones, stacked top to bottom (38: three bundles, eight ones). */
    class Tens(val tens: Int, val ones: Int) : Pic()
    /** The vertical number line with the arrow at [value] (null: no arrow). */
    class Line(val max: Int, val step: Int, val value: Int?) : Pic()
    /**
     * A clock face; [focus] "hour" or "minute" draws that hand in the anchor colour. [hourOnly] leaves the minute hand out (one hand
     * at a time); [minuteLabels] writes 5, 10, 15 ... outside the rim (the five times table on the face); [digital] shows the time
     * in figures under the face.
     */
    class Clock(val hour: Int, val minute: Int, val focus: String? = null, val hourOnly: Boolean = false,
                val minuteLabels: Boolean = false, val digital: Boolean = false) : Pic()
    /** A number in figures, each digit in a box, the orange end line after the last; digits from [upto] on are faint. */
    class Numeral(val value: Int, val upto: Int) : Pic()
    /** A sum laid out with its objects: "3" with 3 dots, "+ 2" with 2 rings (or "− 2" with 2 crossed out), "= 5"; [upto] rows shown. */
    class Equation(val a: Int, val b: Int, val subtract: Boolean, val upto: Int) : Pic()
    /** The week, top to bottom, Monday first; [today] 1..7 is marked, yesterday and tomorrow labelled. */
    class Week(val today: Int) : Pic()
}

class Step(val shown: String, val spoken: String, val pic: Pic)

/** A short taught lesson: a few narrated steps, then a few practice questions of [kind] at [level] (null kind: weekday questions). */
class Lesson(val id: String, val title: String, val kind: NumKind?, val level: Int, val steps: List<Step>,
             /** After the steps: the hands-on clock (set the time with buttons) instead of choice questions. */
             val clockPlay: Boolean = false)

/**
 * Concept lessons for the number and time activities. Each explains one idea with pictures, one step at a time, read aloud, starting
 * from what he can already do (reciting the times table, counting) and showing what the words mean as quantities. Pictures are vertical
 * and left-aligned, like everything else in the app.
 */
object Lessons {
    /** Adding and multiplying first; taking away and dividing after them (2026-12-23: "先鞏固加數和乘數，再教減數和除數"). */
    fun all(t: Moment): List<Lesson> = listOf(readNumbers, equation, multiply, subtract, addSub, divide, placeValue, numberLine, clock, week(t))

    /** Reading numbers left to right, place by place, to the orange line (he misreads digits; the right field loss hides the last ones). */
    val readNumbers = Lesson("read", "讀數字：由左讀到右", NumKind.READ, 1, listOf(
        Step("先數一數有幾個位。15 有兩個位。要看到右邊的橙色線才停。", "先數吓有幾多個位。十五有兩個位。要睇到右邊嘅橙色線先停。", Pic.Numeral(15, 0)),
        Step("左邊第一個位是 1，在兩個位的數字裏，就是「十」。", "左邊第一個位係一，喺兩個位嘅數字入面，就係十。", Pic.Numeral(15, 1)),
        Step("右邊是 5。合起來：十五。", "右邊係五。合埋：十五。", Pic.Numeral(15, 2)),
        Step("倒轉就不同：51 是五十一。", "倒轉就唔同：五十一。", Pic.Numeral(51, 2)),
        Step("三個位就是「幾百」：105 是一百零五。中間的 0 讀「零」。", "三個位就係幾百：一百零五。中間嘅零讀做零。", Pic.Numeral(105, 3)),
        Step("四個位就是「幾千」：2026 是二千零二十六。", "四個位就係幾千：二千零二十六。", Pic.Numeral(2026, 4)),
    ))

    /** The written sum and the objects side by side, one symbol at a time (objects are easier for him; the link to the sum is what fails). */
    val equation = Lesson("equation", "加數：算式和實物", NumKind.ADDSUB, 1, listOf(
        Step("這裏有 3 個。寫出來就是「3」。", "呢度有三個。寫出嚟就係三。", Pic.Equation(3, 2, false, 1)),
        Step("再放 2 個。「+」的意思是「再放」。寫成「3 + 2」。", "再放兩個。加號嘅意思係再放。寫成三加二。", Pic.Equation(3, 2, false, 2)),
        Step("「=」的意思是「一共有」。數一數：一共 5 個。", "等號嘅意思係一共有。數吓：一共五個。", Pic.Equation(3, 2, false, 3)),
        Step("所以 3 + 2 = 5：3 個，再放 2 個，一共 5 個。", "所以三加二等於五：三個，再放兩個，一共五個。", Pic.Equation(3, 2, false, 3)),
        Step("再試一次：4 個，再放 3 個，一共 7 個。4 + 3 = 7。", "再試一次：四個，再放三個，一共七個。四加三等於七。", Pic.Equation(4, 3, false, 3)),
    ))

    /** Taking away, taught only after adding (its own lesson, practice at the first taking-away level). */
    val subtract = Lesson("subtract", "減數：拿走", NumKind.ADDSUB, 3, listOf(
        Step("現在有 5 個。寫出來是「5」。", "而家有五個。寫出嚟係五。", Pic.Equation(5, 2, true, 1)),
        Step("拿走 2 個（打了交叉）。「−」的意思是「拿走」。寫成「5 − 2」。", "攞走兩個，打咗交叉。減號嘅意思係攞走。寫成五減二。", Pic.Equation(5, 2, true, 2)),
        Step("「=」一共還有多少？3 個。所以 5 − 2 = 3。", "等號：仲有幾多？三個。所以五減二等於三。", Pic.Equation(5, 2, true, 3)),
        Step("加數，數目變多；減數，數目變少。", "加數，數目變多；減數，數目變少。", Pic.Equation(5, 2, true, 3)),
    ))

    val multiply = Lesson("multiply", "乘數是甚麼", NumKind.ARRAY, 1, listOf(
        Step("這裏有一行，一行有 4 個。", "呢度有一行，一行有四個。", Pic.Dots(3, 4, 1)),
        Step("兩行，每行 4 個：4、8。", "兩行，每行四個：四、八。", Pic.Dots(3, 4, 2)),
        Step("三行，每行 4 個：4、8、12。", "三行，每行四個：四、八、十二。", Pic.Dots(3, 4, 3)),
        Step("乘數表說「三四十二」，意思是：3 行，每行 4 個，一共 12 個。", "乘數表話三四十二，意思係：三行，每行四個，一共十二個。", Pic.Dots(3, 4)),
        Step("所以：行數 × 每行有多少 = 一共有多少。3 × 4 = 12。", "所以，行數乘每行有幾多，就係一共有幾多。三乘四等於十二。", Pic.Dots(3, 4)),
        Step("再試一次：2 行，每行 5 個。「二五一十」：一共 10 個。", "再試一次：兩行，每行五個。二五一十，一共十個。", Pic.Dots(2, 5)),
    ))

    /** Dividing as making groups ("每 4 個一組，分成幾組？"), taught after multiplying; 2026-12-23: "每行" sharing confused him. */
    val divide = Lesson("divide", "除數：分組", NumKind.ARRAY, 4, listOf(
        Step("有 12 個。我們每 4 個放成一組。", "有十二個。我哋每四個放埋一組。", Pic.Dots(3, 4, 0, groups = true)),
        Step("第 1 組：4 個。", "第一組：四個。", Pic.Dots(3, 4, 1, groups = true)),
        Step("第 2 組：再 4 個。", "第二組：再四個。", Pic.Dots(3, 4, 2, groups = true)),
        Step("第 3 組：再 4 個。12 個剛好分完。", "第三組：再四個。十二個啱啱好分晒。", Pic.Dots(3, 4, 3, groups = true)),
        Step("12 個，每 4 個一組，分成 3 組。寫成「12 ÷ 4 = 3」。", "十二個，每四個一組，分成三組。寫成十二除四等於三。", Pic.Dots(3, 4, 3, groups = true)),
        Step("檢查：3 組，每組 4 個，「三四十二」，一共 12 個。對了。", "檢查吓：三組，每組四個，三四十二，一共十二個。啱喇。", Pic.Dots(3, 4, 3, groups = true)),
    ))

    val addSub = Lesson("addsub", "加和減", NumKind.ADDSUB, 4, listOf(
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

    /**
     * Reading a clock, rebuilt for him (2026-12-21: the lead explained the clock and he still did not follow; he studied physics but
     * time, dates and arithmetic are confused). One hand at a time: first the short hand alone (a one-handed clock), then the long
     * hand alone, read with the five times table he can still recite (長針指着 3 → 三五十五 → 15 分), then both. The digital time is
     * shown beside the face throughout, as a bridge. One step links to what a physicist knows (angles and rates), and the last puts
     * the right half of the face, which his field loss hides, back in view. Then he sets the clock himself with buttons.
     */
    val clock = Lesson("clock", "認鐘（一步一步）", NumKind.CLOCK, 1, listOf(
        Step("鐘有兩支針。我們一次只看一支。先看短針。", "個鐘有兩支針。我哋一次淨係睇一支。先睇短針。", Pic.Clock(3, 0, "hour", hourOnly = true)),
        Step("短針指着 3，就是 3 點。", "短針指住三，就係三點。", Pic.Clock(3, 0, "hour", hourOnly = true, digital = true)),
        Step("短針指着 7，就是 7 點。", "短針指住七，就係七點。", Pic.Clock(7, 0, "hour", hourOnly = true, digital = true)),
        Step("短針在 3 和 4 中間：還是 3 點多，未到 4 點。", "短針喺三同四中間：即係三點幾，未到四點。", Pic.Clock(3, 30, "hour", hourOnly = true)),
        Step("現在看長針。長針講分鐘。鐘面外面的小數字是 5、10、15……就是「五」的乘數表。", "而家睇長針。長針講幾多分鐘。鐘面外面嘅細數字係五、十、十五，即係五嘅乘數表。", Pic.Clock(12, 5, "minute", minuteLabels = true)),
        Step("長針指着 1：一五得五，就是 5 分鐘。", "長針指住一：一五得五，即係五分鐘。", Pic.Clock(12, 5, "minute", minuteLabels = true)),
        Step("長針指着 3：三五十五，就是 15 分鐘。", "長針指住三：三五十五，即係十五分鐘。", Pic.Clock(12, 15, "minute", minuteLabels = true)),
        Step("長針指着 6：五六三十，就是 30 分鐘，也叫「半」。", "長針指住六：五六三十，即係三十分鐘，又叫半。", Pic.Clock(12, 30, "minute", minuteLabels = true)),
        Step("長針指着 12：剛好一個圈，就是「正」（0 分鐘）。", "長針指住十二：啱啱行完一個圈，就係正，零分鐘。", Pic.Clock(12, 0, "minute", minuteLabels = true)),
        Step("合起來：短針指着 7 → 7 點；長針指着 3 → 三五十五 → 15 分。所以是 7:15。", "合埋一齊：短針指住七，係七點；長針指住三，三五十五，係十五分。所以係七點十五分。", Pic.Clock(7, 15, minuteLabels = true, digital = true)),
        Step("用物理的角度看：長針每小時轉 360°（每分鐘 6°）；短針每小時只轉 30°。所以長針轉一個圈，短針只走一格。", "用物理嘅角度睇：長針每個鐘轉三百六十度，每分鐘六度；短針每個鐘只係轉三十度。所以長針行一個圈，短針先行一格。", Pic.Clock(4, 0, "hour", digital = true)),
        Step("1 至 5 在鐘的右邊，容易看漏。看鐘時，把頭轉向右邊，看到橙色線為止。", "一至五喺個鐘嘅右邊，好容易睇漏。睇鐘嘅時候，將個頭轉去右邊，睇到橙色線為止。", Pic.Clock(2, 10, minuteLabels = true)),
        Step("現在你自己撥鐘：按按鈕移動長針和短針。", "而家你自己撥個鐘：撳掣郁長針同短針。", Pic.Clock(12, 0, minuteLabels = true, digital = true)),
    ), clockPlay = true)

    /**
     * Setting the clock by buttons (no dragging, for the dyspraxia): the short hand one hour at a time, the long hand five minutes at a
     * time; the long hand going past 12 moves the short hand on, as on a real clock. Targets start with o'clock and grow to five minutes.
     */
    object ClockSet {
        fun targets(rng: Rng): List<Pair<Int, Int>> = listOf(3 to 0, 7 to 0, 2 to 30, 3 to 15) +
            listOf(rng.range(1, 12) to rng.pick(listOf(15, 45)), rng.range(1, 12) to rng.range(1, 11) * 5)
        /** Minutes since 12:00 (0 until 720) after a step of [delta] minutes. */
        fun step(total: Int, delta: Int) = ((total + delta) % 720 + 720) % 720
        fun hour(total: Int) = (total / 60).let { if (it == 0) 12 else it }
        fun minute(total: Int) = total % 60
    }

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
        NumKind.READ -> readNumbers; NumKind.ARRAY -> multiply; NumKind.ADDSUB -> equation; NumKind.COMPARE -> placeValue; NumKind.LINE -> numberLine; NumKind.CLOCK -> clock
    }
}
