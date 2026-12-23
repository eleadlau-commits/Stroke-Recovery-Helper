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
    /** Shown and said after the answer: the fact tied to what he saw ("3 × 4 = 12", 三四十二). */
    val after: String = "", val afterSpoken: String = "",
    /** A strategy hint (never the answer itself): shown and said on "給我提示". */
    val hint: String = "", val hintSpoken: String = "",
)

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

    /** Level 5 of the clock: time passing. The face shows now; "半小時後是幾點？". */
    private fun later(rng: Rng): NumTask {
        val h = rng.range(1, 12); val m = rng.pick(listOf(0, 30)); val add = rng.pick(listOf(30, 60, 90, 120))
        val t = h * 60 + m + add; val hh = ((t / 60 - 1) % 12) + 1; val mm = t % 60
        fun opt(x: Int, y: Int, tag: String) = Option(shownClock(x, y), spokenClock(x, y), x == hh && y == mm, tag)
        val back = h * 60 + m - add + 12 * 60; val bh = ((back / 60 - 1) % 12) + 1; val bm = back % 60
        val cands = listOf(opt(hh, mm, "target"), opt(bh, bm, "earlier"), opt(h, m, "now"), opt(hh % 12 + 1, mm, "near"), opt(hh, (mm + 30) % 60, "half"))
        val out = mutableListOf<Option>(); for (o in cands) if (out.size < 4 && out.none { it.shown == o.shown }) out += o
        val span = when (add) { 30 -> "半小時"; 60 -> "一小時"; 90 -> "一個半小時"; else -> "兩小時" }
        val spanSpoken = when (add) { 30 -> "半個鐘"; 60 -> "一個鐘"; 90 -> "個半鐘"; else -> "兩個鐘" }
        return NumTask(NumKind.CLOCK, 5, "${span}後是幾點？", "${spanSpoken}之後係幾點？", rng.shuffle(out), hour = h, minute = m, text = "現在是 ${shownClock(h, m)}", textSpoken = "而家係${spokenClock(h, m)}。",
            after = "${shownClock(h, m)} 再過$span：${shownClock(hh, mm)}", afterSpoken = "${spokenClock(h, m)}，再過${spanSpoken}，係${spokenClock(hh, mm)}。",
            hint = "長針轉一個圈是一小時。", hintSpoken = "長針行一個圈就係一個鐘。")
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
        if (level >= 5) return later(rng)
        val m = when (level) { 1 -> 0; 2 -> rng.pick(listOf(0, 30)); 3 -> rng.pick(listOf(0, 15, 30, 45)); else -> rng.range(1, 11) * 5 }
        fun opt(hh: Int, mm: Int, tag: String) = Option(shownClock(hh, mm), spokenClock(hh, mm), hh == h && mm == m, tag)
        val mirror = (12 - h).let { if (it == 0) 12 else it }
        val swapped = (m / 5).let { if (it == 0) 12 else it } to (h % 12) * 5   // hour hand read as the minute hand and the other way round
        val cands = listOf(opt(mirror, m, "mirror"), opt(swapped.first, swapped.second, "swapped"), opt(h % 12 + 1, m, "near"), opt((h + 10) % 12 + 1, m, "near"), opt(h, (m + 30) % 60, "half"))
        val out = mutableListOf(opt(h, m, "target")); val seen = mutableSetOf(h to m)
        for (o in cands) { if (out.size == 4) break; val key = o.shown; if (out.none { it.shown == key }) out += o }
        seen.clear()
        return NumTask(NumKind.CLOCK, level, "這個鐘是幾點？", "呢個鐘係幾點？", rng.shuffle(out), hour = h, minute = m,
            after = "現在是 ${shownClock(h, m)}" + fiveRule(m), afterSpoken = spokenClock(h, m) + fiveRuleSpoken(m),
            hint = if (m == 0) "先只看短針：它指着哪個數字，就是幾點。記得看鐘的右邊。" else "先看短針是幾點；再看長針指着的數字，用「五」的乘數表算分鐘。",
            hintSpoken = if (m == 0) "先淨係睇短針：佢指住邊個數字，就係幾點。記住睇埋個鐘嘅右邊。" else "先睇短針係幾點；再睇長針指住邊個數字，用五嘅乘數表計幾多分鐘。")
    }

    /** The minutes tied to the five times table he can recite: 長針指着 3：三五十五. */
    private fun fiveRule(m: Int) = if (m == 0) "" else "（長針指着 ${m / 5}：${m / 5} × 5 = $m）"
    private fun fiveRuleSpoken(m: Int) = if (m == 0) "" else "。長針指住${Zh.num(m / 5)}，" + (if (m / 5 <= 9) chant(minOf(m / 5, 5), maxOf(m / 5, 5)) else "${Zh.num(m / 5)}乘五，${Zh.num(m)}") + "。"
}
