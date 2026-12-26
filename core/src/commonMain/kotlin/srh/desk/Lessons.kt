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
    fun all(t: Moment, clockStage: Int = 1): List<Lesson> = listOf(readNumbers, equation, multiply, subtract, addSub, divide, placeValue, numberLine, clock(clockStage), week(t))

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
     * Reading a clock, one stage at a time (2026-12-26: "難於理解一個字等於5分鐘。當理解完時針，再講分針，結果又混淆了"). Each lesson
     * teaches only the stage he has reached ([stage], his clock level): show, say, let him say it, with little explanation (talking
     * him through it did not help). Time is read in 字, the number the long hand points at, so there is no five times table. The short
     * hand is thick, short and dark; the long hand thin, long and green; the hand being read is the one drawn in colour.
     */
    fun clock(stage: Int): Lesson = when (stage.coerceIn(1, NUM_MAX_LEVEL)) {
        1 -> Lesson("clock", "認鐘 1：短針", NumKind.CLOCK, 1, listOf(
            Step("這個鐘只有一支針：短針。", "呢個鐘淨係得一支針：短針。", Pic.Clock(3, 0, "hour", hourOnly = true)),
            Step("短針指着 3：3 點。", "短針指住三：三點。", Pic.Clock(3, 0, "hour", hourOnly = true, digital = true)),
            Step("短針指着 7：7 點。", "短針指住七：七點。", Pic.Clock(7, 0, "hour", hourOnly = true, digital = true)),
            Step("短針指着 10：10 點。", "短針指住十：十點。", Pic.Clock(10, 0, "hour", hourOnly = true, digital = true)),
            Step("1 至 5 在右邊。把頭轉向右邊，看到橙色線。", "一至五喺右邊。將個頭轉去右邊，睇到橙色線。", Pic.Clock(2, 0, "hour", hourOnly = true, digital = true)),
        ))
        2 -> Lesson("clock", "認鐘 2：整點", NumKind.CLOCK, 2, listOf(
            Step("現在有兩支針。長針指着 12，不用理會。", "而家有兩支針。長針指住十二，唔使理佢。", Pic.Clock(12, 0, "minute")),
            Step("只看短針：指着 3。3 點。", "淨係睇短針：指住三。三點。", Pic.Clock(3, 0, "hour", digital = true)),
            Step("只看短針：指着 8。8 點。", "淨係睇短針：指住八。八點。", Pic.Clock(8, 0, "hour", digital = true)),
            Step("只看短針：指着 5。5 點。", "淨係睇短針：指住五。五點。", Pic.Clock(5, 0, "hour", digital = true)),
        ))
        3 -> Lesson("clock", "認鐘 3：半點", NumKind.CLOCK, 3, listOf(
            Step("長針指着 12：「正」。3 點正。", "長針指住十二：正。三點正。", Pic.Clock(3, 0, "minute", digital = true)),
            Step("長針指着 6：「半」。3 點半。", "長針指住六：半。三點半。", Pic.Clock(3, 30, "minute", digital = true)),
            Step("先看短針：在 8 和 9 中間，讀 8。", "先睇短針：喺八同九中間，讀八。", Pic.Clock(8, 30, "hour")),
            Step("再看長針：指着 6，「半」。8 點半。", "再睇長針：指住六，半。八點半。", Pic.Clock(8, 30, "minute", digital = true)),
        ))
        4 -> Lesson("clock", "認鐘 4：長針幾個字", NumKind.CLOCK, 4, listOf(
            Step("現在只看長針。長針指着幾，就是幾個字。", "而家淨係睇長針。長針指住幾，就係幾多個字。", Pic.Clock(12, 5, "minute")),
            Step("長針指着 1：1 個字。", "長針指住一：一個字。", Pic.Clock(12, 5, "minute")),
            Step("長針指着 3：3 個字。", "長針指住三：三個字。", Pic.Clock(12, 15, "minute")),
            Step("長針指着 9：9 個字。", "長針指住九：九個字。", Pic.Clock(12, 45, "minute")),
            Step("長針指着 4：4 個字。", "長針指住四：四個字。", Pic.Clock(12, 20, "minute")),
        ))
        else -> Lesson("clock", "認鐘 5：幾點幾個字", NumKind.CLOCK, 5, listOf(
            Step("每次都是先看短針，再看長針。", "每次都係先睇短針，再睇長針。", Pic.Clock(8, 15, null)),
            Step("先看短針：指着 8。8 點。", "先睇短針：指住八。八點。", Pic.Clock(8, 15, "hour")),
            Step("再看長針：指着 3。3 個字。", "再睇長針：指住三。三個字。", Pic.Clock(8, 15, "minute")),
            Step("合起來：8 點 3 個字。", "合埋：八點三個字。", Pic.Clock(8, 15, null, digital = true)),
            Step("先看短針：4 點。再看長針：2 個字。4 點 2 個字。", "先睇短針：四點。再睇長針：兩個字。四點兩個字。", Pic.Clock(4, 10, null, digital = true)),
        ))
    }

    /**
     * Setting the clock by buttons (no dragging, for the dyspraxia): the short hand one hour at a time, the long hand one 字 at a
     * time; the long hand going past 12 moves the short hand on, as on a real clock.
     */
    object ClockSet {
        /** Times to set, never past his stage: whole hours (stages 1 and 2), then half past, then 字. */
        fun targets(rng: Rng, stage: Int = 5): List<Pair<Int, Int>> {
            fun hours(n: Int) = rng.shuffle((1..12).toList()).take(n)
            return when {
                stage <= 2 -> hours(5).map { it to 0 }
                stage == 3 -> hours(5).mapIndexed { i, h -> h to if (i % 2 == 0) 30 else 0 }
                stage == 4 -> rng.shuffle((1..11).toList()).take(5).map { 12 to it * 5 }
                else -> hours(5).map { it to rng.range(1, 11) * 5 }
            }
        }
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
    fun forKind(k: NumKind, t: Moment, clockStage: Int = 1): Lesson = when (k) {
        NumKind.READ -> readNumbers; NumKind.ARRAY -> multiply; NumKind.ADDSUB -> equation; NumKind.COMPARE -> placeValue; NumKind.LINE -> numberLine; NumKind.CLOCK -> clock(clockStage)
    }
}
