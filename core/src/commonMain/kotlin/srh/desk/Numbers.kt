package srh.desk

/**
 * Number and time activities. The patient can recite the times tables but confuses quantities, dates and times, so the recited
 * table is the bridge: every task ties a number he can say to a quantity he can see. Pictures are laid out vertically (number line
 * like a thermometer, arrays left-aligned) so nothing depends on the right side of the screen.
 */
enum class NumKind(val title: String) { READ("讀數字"), ARRAY("乘和除"), ADDSUB("加和減"), COMPARE("比較大小"), LINE("直立數線"), CLOCK("認鐘") }

/** Highest level of every number kind (Staircase max). */
const val NUM_MAX_LEVEL = 5

class NumTask(
    val kind: NumKind, val level: Int,
    val prompt: String, val spoken: String,
    val options: List<Option>,
    /** ARRAY: rows x cols dots. COMPARE: [a] and [b]. ADDSUB: [a] dots, then [b] more (add) or [b] crossed out (subtract). */
    val rows: Int = 0, val cols: Int = 0, val a: Int = 0, val b: Int = 0,
    val subtract: Boolean = false,
    /** Dots are drawn only when this is true (lower levels); higher levels are numbers or words only. */
    val dots: Boolean = true,
    /** A sum or a short story shown above the question (書面語), when there is one: "3 + 4 = ?", "每盒 6 隻蛋，3 盒有多少隻？". */
    val text: String = "",
    /** [text] as said, read before the question so the whole question is heard ("一共八個，每四個一組，可以分成幾多組？"). */
    val textSpoken: String = "",
    /** READ: the number is heard (options are figures) instead of seen (options are words). */
    val listen: Boolean = false,
    /** LINE: 0..[lineMax] with a marker at [lineValue]. */
    val lineMax: Int = 0, val lineValue: Int = 0,
    /** CLOCK: the time on the face. */
    val hour: Int = 0, val minute: Int = 0,
    /** CLOCK: which hand the question is about ("hourOnly" draws no long hand; "hour" or "minute" fades the other; "both"). */
    val part: String = "both",
    /** A question answered first, on the same picture (the clock: the short hand before the long hand). */
    val lead: NumTask? = null,
    /** Shown and said after the answer: the fact tied to what he saw ("3 × 4 = 12", 三四十二). */
    val after: String = "", val afterSpoken: String = "",
    /** A strategy hint (never the answer itself): shown and said on "給我提示". */
    val hint: String = "", val hintSpoken: String = "",
)

/** The same task with [lead] asked first. */
fun NumTask.withLead(first: NumTask) = NumTask(kind, level, prompt, spoken, options, rows, cols, a, b, subtract, dots, text, textSpoken, listen,
    lineMax, lineValue, hour, minute, part, first, after, afterSpoken, hint, hintSpoken)

object Numbers {
    fun make(kind: NumKind, level: Int, rng: Rng): NumTask = when (kind) {
        NumKind.READ -> read(level, rng)
        NumKind.ARRAY -> array(level, rng)
        NumKind.ADDSUB -> addsub(level, rng)
        NumKind.COMPARE -> compare(level, rng)
        NumKind.LINE -> line(level, rng)
        NumKind.CLOCK -> clock(level, rng)
    }

    /**
     * Reading numbers (transcoding), for misread digits (2026-12-21: he misreads the numbers on a clock and sometimes digital times).
     * Seen: the figures are shown, each digit in its own box with the orange end line after the last, and he picks the number in words
     * (十五). Heard: the number is said and he picks the figures. Distractors are diagnostic: the right-hand digit left off (15 read
     * as 1: right field loss), the digits reversed (12 and 21), a neighbour, and for zeros the zero misplaced (105 and 150).
     * Level 1: 1 to 20; 2: two digits; 3: three digits; 4: four digits; 5: zeros inside (105, 2005, 3080).
     */
    fun read(level: Int, rng: Rng): NumTask {
        val v = when (level) {
            1 -> rng.range(1, 20); 2 -> rng.range(21, 99); 3 -> rng.range(100, 999); 4 -> rng.range(1000, 9999)
            else -> rng.pick(listOf(rng.range(1, 9) * 100 + rng.range(1, 9), rng.range(1, 9) * 1000 + rng.range(1, 9), rng.range(1, 9) * 1000 + rng.range(1, 9) * 10, rng.range(1, 9) * 1000 + rng.range(1, 9) * 100 + rng.range(1, 9)))
        }
        val s = v.toString()
        val cands = mutableListOf<Pair<Int, String>>()
        if (v >= 10) cands += v / 10 to "right-cut"
        s.reversed().trimStart('0').toIntOrNull()?.let { if (it != v && it in 1..9999) cands += it to "reversed" }
        if (s.contains('0')) { val z = s.indexOf('0'); if (z + 1 < s.length) { val sw = s.toCharArray().also { val t = it[z]; it[z] = it[z + 1]; it[z + 1] = t }.concatToString().toInt(); if (sw != v) cands += sw to "zero" } }
        // Heard numbers: he says them right but picks other figures, in daily life too (2026-12-23), so half the tasks are heard,
        // and the tens either side (七十: 60, 70, 80) and the teen swap (十七 and 70) are the distractors.
        val listen = rng.int(2) == 0
        if (listen && v >= 10) { cands.add(0, (v - 10).coerceAtLeast(1) to "tens"); cands.add(0, (v + 10).coerceAtMost(9999) to "tens") }
        if (listen && v in 11..19) cands.add(0, (v % 10) * 10 to "teen")
        if (listen && v in 20..90 && v % 10 == 0) cands.add(0, 10 + v / 10 to "teen")
        cands += (v + 1) to "near"; cands += (v - 1).coerceAtLeast(1) to "near"; cands += (v + 10).coerceAtMost(9999) to "near"
        val seen = mutableSetOf(v); val opts = mutableListOf(Option(if (listen) s else Zh.num(v), Zh.num(v), true))
        for ((x, tag) in cands) { if (opts.size == 4) break; if (x in 1..9999 && seen.add(x)) opts += Option(if (listen) "$x" else Zh.num(x), Zh.num(x), false, tag) }
        val places = when (s.length) { 1 -> "一個位"; 2 -> "兩個位：幾十"; 3 -> "三個位：幾百"; else -> "四個位：幾千" }
        return NumTask(NumKind.READ, level, if (listen) "聽一聽，是哪個數字？" else "這個數字怎樣讀？", if (listen) "聽吓，係邊個數字？${Zh.num(v)}。" else "呢個數字點讀？",
            rng.shuffle(opts), a = v, listen = listen,
            after = "$s 讀作「${Zh.num(v)}」", afterSpoken = "${Zh.num(v)}。",
            hint = "數一數有幾個位（$places），由左邊讀到右邊的橙色線。", hintSpoken = "數吓有幾多個位，由左邊讀到右邊嘅橙色線。")
    }

    /** Recited form of a times-table fact, the way it is chanted in Cantonese: 3 x 4 = 12 is 三四十二, 2 x 5 = 10 is 二五一十. */
    fun chant(a: Int, b: Int): String {
        val p = a * b
        val res = if (p == 10) "一十" else if (p < 10) "得" + Zh.num(p) else Zh.num(p)
        return Zh.num(a) + Zh.num(b) + res
    }

    private fun distinctOpts(right: Int, cands: List<Pair<Int, String>>, rng: Rng, unit: String = "", spokenUnit: String = ""): List<Option> {
        val seen = mutableSetOf(right); val out = mutableListOf(Option("$right$unit", Zh.num(right) + spokenUnit, true))
        for ((v, tag) in cands) { if (out.size == 4) break; if (v > 0 && seen.add(v)) out += Option("$v$unit", Zh.num(v) + spokenUnit, false, tag) }
        var k = 1; while (out.size < 4) { val v = right + k * (if (k % 2 == 0) -1 else 1) * ((k + 1) / 2); k++; if (v > 0 && seen.add(v)) out += Option("$v$unit", Zh.num(v) + spokenUnit, false, "near") }
        return rng.shuffle(out)
    }

    /**
     * Rows of dots ([a] rows of [b]). The question asks how many in all; the hint says to use the times table (rows times dots in a row),
     * and after the answer the fact is shown and chanted. Distractors: the sum (a + b), one row more or less, the digits run together.
     * Level 1: 2 to 4 rows of 2, 5 or 10; level 2: 2 to 5 up to 6; level 3: up to 9 x 9.
     */
    fun array(level: Int, rng: Rng): NumTask {
        if (level == 4) return share(rng)
        if (level >= 5) return story(rng)
        val (a, b) = when (level) {
            1 -> rng.range(2, 4) to rng.pick(listOf(2, 5, 10))
            2 -> rng.range(2, 5) to rng.range(2, 6)
            else -> rng.range(3, 9) to rng.range(3, 9)
        }
        val right = a * b
        val opts = distinctOpts(right, listOf(a + b to "sum", (a + 1) * b to "row+1", (a - 1) * b to "row-1", (a * 10 + b) to "digits"), rng, " 個", "個")
        return NumTask(NumKind.ARRAY, level, "一共有多少個？", "一共有幾多個？", opts, rows = a, cols = b,
            after = "$a 行，每行 $b 個：$a × $b = $right", afterSpoken = "${Zh.count(a)}行，每行${Zh.count(b)}個。${chant(a, b)}。",
            hint = "數一數有幾行，每行有幾個，再用乘數表。", hintSpoken = "數吓有幾多行，每行有幾多個，再用乘數表。")
    }

    /**
     * Level 4: division as making groups (2026-12-23: "每行" for sharing confused him): "有 12 個，每 4 個一組，可以分成幾組？", each
     * group of dots in its own box. Only reached once multiplication is secure (levels 1 to 3).
     */
    private fun share(rng: Rng): NumTask {
        val a = rng.range(2, 5); val b = rng.range(2, 5); val n = a * b
        val opts = distinctOpts(a, listOf(b to "other-factor", n - b to "subtract", a + 1 to "near", n to "total"), rng, " 組", "組")
        return NumTask(NumKind.ARRAY, 4, "可以分成多少組？", "可以分成幾多組？", opts, rows = a, cols = b,
            text = "有 $n 個，每 $b 個一組", textSpoken = "有${Zh.num(n)}個，每${Zh.count(b)}個一組。",
            after = "$n 個，每 $b 個一組，分成 $a 組：$n ÷ $b = $a", afterSpoken = "${Zh.num(n)}個，每${Zh.count(b)}個一組，分成${Zh.count(a)}組。",
            hint = "$b 個 $b 個地數，數到 $n，數一數有幾組。", hintSpoken = "${Zh.count(b)}個${Zh.count(b)}個咁數，數到${Zh.num(n)}，數吓有幾多組。")
    }

    /** Level 5: an everyday story with no dots ("每盒 6 隻蛋，3 盒有多少隻？"). */
    private fun story(rng: Rng): NumTask {
        class S(val unit: String, val box: String, val spokenBox: String)
        val s = rng.pick(listOf(S("隻蛋", "盒", "盒"), S("個橙", "袋", "袋"), S("粒藥", "排", "排"), S("張紙", "疊", "疊")))
        val a = rng.range(2, 9); val b = rng.range(3, 9); val right = a * b
        val opts = distinctOpts(right, listOf(a + b to "sum", (a + 1) * b to "row+1", right + 10 to "near"), rng)
        return NumTask(NumKind.ARRAY, 5, "一共有多少？", "一共有幾多？", opts, rows = a, cols = b, dots = false,
            text = "每${s.box} $b ${s.unit}，$a ${s.box}一共有多少${s.unit.drop(1)}？",
            textSpoken = "每${s.spokenBox}${Zh.count(b)}${s.unit}，${Zh.count(a)}${s.spokenBox}。",
            after = "$a × $b = $right", afterSpoken = "${chant(a, b)}。",
            hint = "每${s.box}一樣多：用乘數表。", hintSpoken = "每${s.spokenBox}一樣多，用乘數表。")
    }

    /**
     * Adding and taking away, tied to dots; adding made secure before taking away (2026-12-23). Level 1: add within 10; level 2: add
     * within 20; level 3: take away within 10 (dots crossed out); level 4: both within 20, dots; level 5: change from a note in Hong
     * Kong dollars, or two-digit sums without dots.
     * Distractors: the other operation (adding when it should take away is the usual confusion), one more or less.
     */
    fun addsub(level: Int, rng: Rng): NumTask {
        if (level >= 5 && rng.int(2) == 0) {
            val note = rng.pick(listOf(10, 20, 50, 100)); val price = rng.range(1, note - 1)
            val right = note - price
            val opts = distinctOpts(right, listOf(note + price to "other-op", right + 1 to "near", right - 1 to "near", price to "price"), rng, " 元", "蚊")
            return NumTask(NumKind.ADDSUB, 5, "要找回多少錢？", "要找返幾多錢？", opts, a = note, b = price, subtract = true, dots = false,
                text = "用 $note 元買 $price 元的東西", textSpoken = "用${Zh.num(note)}蚊買${Zh.num(price)}蚊嘅嘢。", after = "$note − $price = $right 元", afterSpoken = "${Zh.num(note)}蚊減${Zh.num(price)}蚊，找返${Zh.num(right)}蚊。",
                hint = "找錢就是減數：大的減細的。", hintSpoken = "找錢即係減數，大嘅減細嘅。")
        }
        val sub = when (level) { 1, 2 -> false; 3 -> true; else -> rng.int(2) == 0 }
        val top = when (level) { 1, 3 -> 10; 2, 4 -> 20; else -> 99 }
        val a: Int; val b: Int
        if (sub) { a = rng.range(3, top); b = rng.range(1, a - 1) } else { a = rng.range(1, top - 2); b = rng.range(1, top - a) }
        val right = if (sub) a - b else a + b
        val other = if (sub) a + b else maxOf(a, b) - minOf(a, b)
        val sign = if (sub) "−" else "+"
        val opts = distinctOpts(right, listOf(other to "other-op", right + 1 to "near", right - 1 to "near", right + 10 to "near"), rng)
        return NumTask(NumKind.ADDSUB, level, if (sub) "拿走後還有多少？" else "加起來有多少？", if (sub) "攞走之後仲有幾多？" else "加埋有幾多？", opts,
            a = a, b = b, subtract = sub, dots = level <= 4, text = "$a $sign $b = ?", textSpoken = "${Zh.num(a)}${if (sub) "減" else "加"}${Zh.num(b)}。",
            after = "$a $sign $b = $right", afterSpoken = "${Zh.num(a)}${if (sub) "減" else "加"}${Zh.num(b)}，等於${Zh.num(right)}。",
            hint = if (sub) "減數是拿走：數一數剩下的。" else "加數是放在一起：全部一起數。", hintSpoken = if (sub) "減數即係攞走，數吓剩返幾多。" else "加數即係放埋一齊，全部一齊數。")
    }

    /**
     * Which is bigger (or smaller). Level 1: 1 to 9, with the dots shown beside each number; level 2: two-digit numbers, often the same
     * digits swapped (38 and 83), which is where place value breaks down; level 3: three digits.
     */
    fun compare(level: Int, rng: Rng): NumTask {
        var a: Int; var b: Int
        when (level) {
            1 -> { a = rng.range(1, 9); do { b = rng.range(1, 9) } while (b == a) }
            2 -> { val x = rng.range(1, 9); var y: Int; do { y = rng.range(1, 9) } while (y == x)
                if (rng.int(2) == 0) { a = x * 10 + y; b = y * 10 + x } else { a = x * 10 + y; do { b = rng.range(10, 99) } while (b == a) } }
            3 -> { a = rng.range(100, 999); do { b = a + rng.range(-120, 120) } while (b == a || b !in 100..999) }
            4 -> { a = rng.range(100, 999); b = rng.range(1000, 2000); if (rng.int(2) == 0) { val t = a; a = b; b = t } }   // more digits is bigger
            else -> return compareSums(rng)
        }
        val bigger = rng.int(3) != 0   // mostly "bigger", sometimes "smaller", so the answer is read, not guessed from habit
        val right = if (bigger) maxOf(a, b) else minOf(a, b)
        val opts = listOf(a, b).map { Option("$it", Zh.num(it), it == right) }   // two options, top and bottom
        return NumTask(NumKind.COMPARE, level, if (bigger) "哪個數字比較大？" else "哪個數字比較小？", if (bigger) "邊個數字大啲？" else "邊個數字細啲？", opts, a = a, b = b,
            after = if (bigger) "${maxOf(a, b)} 比 ${minOf(a, b)} 大" else "${minOf(a, b)} 比 ${maxOf(a, b)} 小",
            afterSpoken = if (bigger) "${Zh.num(maxOf(a, b))}比${Zh.num(minOf(a, b))}大" else "${Zh.num(minOf(a, b))}比${Zh.num(maxOf(a, b))}細",
            hint = if (level == 1) "看看哪邊的點比較多。" else "先比較最前面的數字。", hintSpoken = if (level == 1) "睇吓邊度嘅點多啲。" else "先比較最前面嗰個數字。")
    }

    /** Level 5: which is bigger, a times-table fact or a number ("3 × 4" or "15")? The recited fact has to become a quantity. */
    private fun compareSums(rng: Rng): NumTask {
        val x = rng.range(2, 9); val y = rng.range(2, 9); val p = x * y
        var n: Int; do { n = p + rng.range(-6, 6) } while (n == p || n <= 0)
        val bigger = rng.int(3) != 0
        val prodWins = if (bigger) p > n else p < n
        val opts = rng.shuffle(listOf(Option("$x × $y", Zh.num(x) + "乘" + Zh.num(y), prodWins, "product"), Option("$n", Zh.num(n), !prodWins, "number")))
        return NumTask(NumKind.COMPARE, 5, if (bigger) "哪個比較大？" else "哪個比較小？", if (bigger) "邊個大啲？" else "邊個細啲？", opts, a = p, b = n, dots = false,
            after = "$x × $y = $p，${if (p > n) "$p 比 $n 大" else "$p 比 $n 小"}", afterSpoken = "${chant(x, y)}。${Zh.num(p)}比${Zh.num(n)}${if (p > n) "大" else "細"}。",
            hint = "先用乘數表算出 $x × $y。", hintSpoken = "先用乘數表計${Zh.num(x)}乘${Zh.num(y)}。")
    }

    /**
     * A vertical number line (0 at the bottom, like a thermometer) with a marker: what number is it at? Level 1: 0 to 10, whole numbers;
     * level 2: 0 to 100, tens; level 3: 0 to 100, fives. Distractors: neighbours on the line and the mirror (max - value), which is
     * what reading the line upside down gives.
     */
    fun line(level: Int, rng: Rng): NumTask {
        val (max, step) = when (level) { 1 -> 10 to 1; 2 -> 100 to 10; 3 -> 100 to 5; 4 -> 1000 to 100; else -> 1000 to 50 }
        var v: Int; do { v = rng.range(1, max / step - 1) * step } while (v * 2 == max)
        val opts = distinctOpts(v, listOf(v + step to "near", v - step to "near", (max - v) to "mirror", v + 2 * step to "near"), rng)
        return NumTask(NumKind.LINE, level, "箭嘴指着哪個數字？", "箭咀指住邊個數字？", opts, lineMax = max, lineValue = v,
            after = "箭嘴指着 $v", afterSpoken = "箭咀指住${Zh.num(v)}",
            hint = "由下面的 0 開始，一格一格向上數。", hintSpoken = "由下面嘅零開始，一格一格向上數。")
    }

    /** Said and shown time, in 字 (the number the long hand points at), never in minutes: 3 點, 3 點半, 3 點 3 個字. */
    fun shownClock(h: Int, m: Int) = when (m) { 0 -> "$h 點"; 30 -> "$h 點半"; else -> "$h 點 ${m / 5} 個字" }
    /** Cantonese said time: 三點, 三點半, 三點三個字. */
    fun spokenClock(h: Int, m: Int) = when (m) { 0 -> Zh.num(h) + "點"; 30 -> Zh.num(h) + "點半"; else -> Zh.num(h) + "點" + Zh.num(m / 5) + "個字" }

    /** The clock stages, one idea each, for the carer and the lessons (Tracker.levelName). */
    val clockStages = listOf("整點（長針在 12）", "半點（長針在 6）", "長針：幾個字", "先短針、後長針", "一次讀出幾點幾個字")

    /** The hour hand's question: "短針指着幾點？" (the long hand faint, never missing). Distractors: mirror hour, the hours either side, the long hand's number. */
    private fun hourTask(level: Int, h: Int, m: Int, rng: Rng, show: Int = level): NumTask {
        fun opt(x: Int, tag: String) = Option("$x 點", Zh.num(x) + "點", x == h, tag)
        val longAt = if (m == 0) 12 else m / 5
        val mirror = (12 - h).let { if (it == 0) 12 else it }
        val cands = listOf(opt(mirror, "mirror"), opt(longAt, "swapped"), opt(h % 12 + 1, "near"), opt((h + 10) % 12 + 1, "near"), opt((h + 1) % 12 + 1, "near"))
        val out = mutableListOf(opt(h, "target")); for (o in cands) if (out.size < 4 && out.none { it.shown == o.shown }) out += o
        val between = m >= 10
        return NumTask(NumKind.CLOCK, show, "短針指着幾點？", "短針指住幾點？", rng.shuffle(out), hour = h, minute = m,
            part = "hour",
            after = "短針指着 $h：$h 點", afterSpoken = "短針指住${Zh.num(h)}，${Zh.num(h)}點。",
            hint = if (between) "短針在兩個數字中間：讀剛剛走過的那個（較小的）。" else "只看短針（粗、短）：指着哪個數字，就是幾點。",
            hintSpoken = if (between) "短針喺兩個數字中間：讀啱啱行過嗰個，細啲嗰個。" else "淨係睇短針，粗粗短短嗰支：指住邊個數字，就係幾點。")
    }

    /** The long hand's question: "長針指着幾個字？" (the short hand faint). Distractors: the mirror number and the numbers either side. */
    private fun minuteTask(level: Int, h: Int, m: Int, rng: Rng): NumTask {
        val n = m / 5
        fun opt(x: Int, tag: String) = Option("$x 個字", Zh.num(x) + "個字", x == n, tag)
        val cands = listOf(12 - n to "mirror", n + 1 to "near", n - 1 to "near", n + 2 to "near", n - 2 to "near").filter { it.first in 1..11 }.map { opt(it.first, it.second) }
        val out = mutableListOf(opt(n, "target")); for (o in cands) if (out.size < 4 && out.none { it.shown == o.shown }) out += o
        return NumTask(NumKind.CLOCK, level, "長針指着幾個字？", "長針指住幾多個字？", rng.shuffle(out), hour = h, minute = m, part = "minute",
            after = if (level >= 4) shownClock(h, m) else "長針指着 $n：$n 個字", afterSpoken = if (level >= 4) "短針指住${Zh.num(h)}，長針指住${Zh.num(n)}：${spokenClock(h, m)}。" else "長針指住${Zh.num(n)}，${Zh.num(n)}個字。",
            hint = "只看長針（幼、長、綠色）：指着哪個數字，就是幾個字。不用計分鐘。", hintSpoken = "淨係睇長針，幼幼長長嗰支綠色：指住邊個數字，就係幾多個字。唔使計分鐘。")
    }

    /**
     * The clock, one hand at a time (2026-12-26: he could not grasp that one 字 is five minutes, and mixed the hands up once the long
     * hand followed the short one). Time is read in 字, the number the long hand points at, as said in Cantonese (八點三個字), so there
     * is nothing to multiply. Every clock has both hands, the short hand where it really is for the minutes (2026-12-26: a short hand
     * on 3 with no long hand is not 3 o'clock). Level 1: o'clock, the long hand at 12. 2: half past, the long hand at 12 or 6. 3: the
     * long hand read alone (幾個字), the short hand faint near 12, so only the long hand changes. 4: both, in a fixed order: first the
     * short hand ([lead]), then the long hand. 5: the whole time in one answer (八點三個字).
     */
    fun clock(level: Int, rng: Rng): NumTask {
        val h = rng.range(1, 12)
        return when (level) {
            1 -> hourTask(1, h, 0, rng).let { t -> NumTask(NumKind.CLOCK, 1, "這個鐘是幾點？", "呢個鐘係幾點？", t.options.map { Option(it.shown, it.spoken, it.correct, it.tag) }, hour = h, minute = 0,
                part = "hour", after = "長針指着 12：就是 $h 點正", afterSpoken = "長針指住十二，係${Zh.num(h)}點正。",
                hint = "長針指着 12，不用理會。只看短針：指着哪個數字，就是幾點。", hintSpoken = "長針指住十二，唔使理佢。淨係睇短針：指住邊個數字，就係幾點。") }
            2 -> {
                val m = rng.pick(listOf(0, 30, 30))
                fun opt(x: Int, y: Int, tag: String) = Option(shownClock(x, y), spokenClock(x, y), x == h && y == m, tag)
                val cands = listOf(opt(h, 30 - m, "half"), opt(h % 12 + 1, m, "near"), opt(6, if (m == 30) 0 else 30, "swapped"), opt((12 - h).let { if (it == 0) 12 else it }, m, "mirror"))
                val out = mutableListOf(opt(h, m, "target")); for (o in cands) if (out.size < 4 && out.none { it.shown == o.shown }) out += o
                NumTask(NumKind.CLOCK, 2, "這個鐘是幾點？", "呢個鐘係幾點？", rng.shuffle(out), hour = h, minute = m, part = "both",
                    after = if (m == 30) "長針指着 6：$h 點半" else "長針指着 12：$h 點正", afterSpoken = if (m == 30) "長針指住六，係${Zh.num(h)}點半。" else "長針指住十二，係${Zh.num(h)}點正。",
                    hint = "先看短針是幾點。再看長針：指着 12 是「正」，指着 6 是「半」。", hintSpoken = "先睇短針係幾點。再睇長針：指住十二係正，指住六係半。")
            }
            3 -> minuteTask(3, 12, rng.range(1, 11) * 5, rng)
            4 -> { val m = rng.range(1, 11) * 5; minuteTask(4, h, m, rng).withLead(hourTask(4, h, m, rng)) }
            else -> {
                val m = rng.range(1, 11) * 5; val n = m / 5
                fun opt(x: Int, y: Int, tag: String) = Option(shownClock(x, y), spokenClock(x, y), x == h && y == m, tag)
                // the hands swapped (the long hand's number read as the hour), the next hour (short hand nearly there), the mirror 字
                val cands = listOf(opt(n, h * 5 % 60, "swapped"), opt(h % 12 + 1, m, "near"), opt(h, (12 - n) * 5, "mirror"), opt(h, (n % 11 + 1) * 5, "near"), opt((12 - h).let { if (it == 0) 12 else it }, m, "mirror"))
                val out = mutableListOf(opt(h, m, "target")); for (o in cands) if (out.size < 4 && out.none { it.shown == o.shown }) out += o
                NumTask(NumKind.CLOCK, 5, "這個鐘是幾點？", "呢個鐘係幾點？", rng.shuffle(out), hour = h, minute = m, part = "both",
                    after = shownClock(h, m), afterSpoken = "短針指住${Zh.num(h)}，長針指住${Zh.num(n)}：${spokenClock(h, m)}。",
                    hint = "先看短針是幾點，再看長針是幾個字。", hintSpoken = "先睇短針係幾點，再睇長針係幾多個字。")
            }
        }
    }
}
