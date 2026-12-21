package srh.desk

/**
 * Number and time activities. The patient can recite the times tables but confuses quantities, dates and times, so the recited
 * table is the bridge: every task ties a number he can say to a quantity he can see. Pictures are laid out vertically (number line
 * like a thermometer, arrays left-aligned) so nothing depends on the right side of the screen.
 */
enum class NumKind(val title: String) { ARRAY("乘數表和數量"), COMPARE("比較大小"), LINE("直立數線"), CLOCK("認鐘") }

class NumTask(
    val kind: NumKind, val level: Int,
    val prompt: String, val spoken: String,
    val options: List<Option>,
    /** ARRAY: rows x cols dots. COMPARE: [a] and [b]. */
    val rows: Int = 0, val cols: Int = 0, val a: Int = 0, val b: Int = 0,
    /** LINE: 0..[lineMax] with a marker at [lineValue]. */
    val lineMax: Int = 0, val lineValue: Int = 0,
    /** CLOCK: the time on the face. */
    val hour: Int = 0, val minute: Int = 0,
    /** Shown and said after the answer: the fact tied to what he saw ("3 × 4 = 12", 三四十二). */
    val after: String = "", val afterSpoken: String = "",
    /** A strategy hint (never the answer itself): shown and said on "給我提示". */
    val hint: String = "", val hintSpoken: String = "",
)

object Numbers {
    fun make(kind: NumKind, level: Int, rng: Rng): NumTask = when (kind) {
        NumKind.ARRAY -> array(level, rng)
        NumKind.COMPARE -> compare(level, rng)
        NumKind.LINE -> line(level, rng)
        NumKind.CLOCK -> clock(level, rng)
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
     * Which is bigger (or smaller). Level 1: 1 to 9, with the dots shown beside each number; level 2: two-digit numbers, often the same
     * digits swapped (38 and 83), which is where place value breaks down; level 3: three digits.
     */
    fun compare(level: Int, rng: Rng): NumTask {
        var a: Int; var b: Int
        when (level) {
            1 -> { a = rng.range(1, 9); do { b = rng.range(1, 9) } while (b == a) }
            2 -> { val x = rng.range(1, 9); var y: Int; do { y = rng.range(1, 9) } while (y == x)
                if (rng.int(2) == 0) { a = x * 10 + y; b = y * 10 + x } else { a = x * 10 + y; do { b = rng.range(10, 99) } while (b == a) } }
            else -> { a = rng.range(100, 999); do { b = a + rng.range(-120, 120) } while (b == a || b !in 100..999) }
        }
        val bigger = rng.int(3) != 0   // mostly "bigger", sometimes "smaller", so the answer is read, not guessed from habit
        val right = if (bigger) maxOf(a, b) else minOf(a, b)
        val opts = listOf(a, b).map { Option("$it", Zh.num(it), it == right) }   // two options, top and bottom
        return NumTask(NumKind.COMPARE, level, if (bigger) "哪個數字比較大？" else "哪個數字比較小？", if (bigger) "邊個數字大啲？" else "邊個數字細啲？", opts, a = a, b = b,
            after = if (bigger) "${maxOf(a, b)} 比 ${minOf(a, b)} 大" else "${minOf(a, b)} 比 ${maxOf(a, b)} 小",
            afterSpoken = if (bigger) "${Zh.num(maxOf(a, b))}比${Zh.num(minOf(a, b))}大" else "${Zh.num(minOf(a, b))}比${Zh.num(maxOf(a, b))}細",
            hint = if (level == 1) "看看哪邊的點比較多。" else "先比較最前面的數字。", hintSpoken = if (level == 1) "睇吓邊度嘅點多啲。" else "先比較最前面嗰個數字。")
    }

    /**
     * A vertical number line (0 at the bottom, like a thermometer) with a marker: what number is it at? Level 1: 0 to 10, whole numbers;
     * level 2: 0 to 100, tens; level 3: 0 to 100, fives. Distractors: neighbours on the line and the mirror (max - value), which is
     * what reading the line upside down gives.
     */
    fun line(level: Int, rng: Rng): NumTask {
        val (max, step) = when (level) { 1 -> 10 to 1; 2 -> 100 to 10; else -> 100 to 5 }
        var v: Int; do { v = rng.range(1, max / step - 1) * step } while (v * 2 == max)
        val opts = distinctOpts(v, listOf(v + step to "near", v - step to "near", (max - v) to "mirror", v + 2 * step to "near"), rng)
        return NumTask(NumKind.LINE, level, "箭嘴指着哪個數字？", "箭咀指住邊個數字？", opts, lineMax = max, lineValue = v,
            after = "箭嘴指着 $v", afterSpoken = "箭咀指住${Zh.num(v)}",
            hint = "由下面的 0 開始，一格一格向上數。", hintSpoken = "由下面嘅零開始，一格一格向上數。")
    }

    /** Written (書面語) time: 3 時正, 3 時半, 3 時 15 分. */
    fun shownClock(h: Int, m: Int) = when (m) { 0 -> "$h 時正"; 30 -> "$h 時半"; else -> "$h 時 $m 分" }
    /** Cantonese said time: 三點, 三點半, 三點三 (15 min = 3 字), 三點九. */
    fun spokenClock(h: Int, m: Int) = when (m) { 0 -> Zh.num(h) + "點"; 30 -> Zh.num(h) + "點半"; else -> Zh.num(h) + "點" + Zh.num(m / 5) }

    /**
     * An analogue clock face. Level 1: o'clock; level 2: o'clock and half past; level 3: quarters. Distractors are diagnostic:
     * the mirror hour (3 and 9: the right half of the face is where he may not look), the hands swapped, and the hour next to it.
     */
    fun clock(level: Int, rng: Rng): NumTask {
        val h = rng.range(1, 12)
        val m = when (level) { 1 -> 0; 2 -> rng.pick(listOf(0, 30)); else -> rng.pick(listOf(0, 15, 30, 45)) }
        fun opt(hh: Int, mm: Int, tag: String) = Option(shownClock(hh, mm), spokenClock(hh, mm), hh == h && mm == m, tag)
        val mirror = (12 - h).let { if (it == 0) 12 else it }
        val swapped = (m / 5).let { if (it == 0) 12 else it } to (h % 12) * 5   // hour hand read as the minute hand and the other way round
        val cands = listOf(opt(mirror, m, "mirror"), opt(swapped.first, swapped.second, "swapped"), opt(h % 12 + 1, m, "near"), opt((h + 10) % 12 + 1, m, "near"), opt(h, (m + 30) % 60, "half"))
        val out = mutableListOf(opt(h, m, "target")); val seen = mutableSetOf(h to m)
        for (o in cands) { if (out.size == 4) break; val key = o.shown; if (out.none { it.shown == key }) out += o }
        seen.clear()
        return NumTask(NumKind.CLOCK, level, "這個鐘是幾點？", "呢個鐘係幾點？", rng.shuffle(out), hour = h, minute = m,
            after = "現在是 ${shownClock(h, m)}", afterSpoken = spokenClock(h, m),
            hint = "短的針指着鐘點，長的針指着分鐘。記得看鐘的右邊。", hintSpoken = "短針指住幾點，長針指住幾多個字。記住睇埋個鐘嘅右邊。")
    }
}
