package srh.desk

// Shared pieces of the Windows (desktop) app's activities. Pure Kotlin so the logic is tested on the JVM here and the
// Compose screens in desktop/ only draw it. Design: https://claude.ai/artifact/EYPqcmAmLe7uvdf511cU5p (docs/desktop.md).

/** Small deterministic random source (xorshift64*), so a session can be replayed in a test. */
class Rng(seed: Long) {
    private var s: Long = if (seed == 0L) 0x2545F4914F6CDD1DL else seed
    fun next(): Long { s = s xor (s ushr 12); s = s xor (s shl 25); s = s xor (s ushr 27); return s * 0x2545F4914F6CDD1DL }
    /** 0 until [n]. */
    fun int(n: Int): Int = ((next() ushr 1) % n).toInt()
    fun range(from: Int, to: Int): Int = from + int(to - from + 1)
    fun float(): Float = ((next() ushr 40).toFloat() / (1L shl 24).toFloat())
    fun <T> pick(list: List<T>): T = list[int(list.size)]
    fun <T> shuffle(list: List<T>): List<T> { val a = list.toMutableList(); for (i in a.size - 1 downTo 1) { val j = int(i + 1); val t = a[i]; a[i] = a[j]; a[j] = t }; return a }
}

/**
 * One answer option. Options are always shown in a single column, top to bottom, numbered 1 to 4 (the right side of the screen may be missed).
 * [shown] is the written (書面語) text, [spoken] the Cantonese read aloud, [tag] says what kind of distractor it is (for the log).
 */
class Option(val shown: String, val spoken: String, val correct: Boolean, val tag: String = if (correct) "target" else "other")

/** Level 1 to [max]: up after [up] right answers in a row given without a hint, down after [down] misses in a row. */
class Staircase(level: Int = 1, val max: Int = 3, val up: Int = 3, val down: Int = 2) {
    var level = level.coerceIn(1, max); private set
    private var rights = 0; private var misses = 0
    /** Returns the change: +1, -1 or 0. A hinted right answer neither raises nor lowers the level. */
    fun record(right: Boolean, hinted: Boolean = false): Int {
        if (right && hinted) { misses = 0; return 0 }
        if (right) { misses = 0; rights++; if (rights >= up && level < max) { level++; rights = 0; return 1 } }
        else { rights = 0; misses++; if (misses >= down && level > 1) { level--; misses = 0; return -1 } }
        return 0
    }
}

/** Cantonese reading of whole numbers, for what the voice says (書面語 screens still show digits). */
object Zh {
    private val d = listOf("零", "一", "二", "三", "四", "五", "六", "七", "八", "九")
    /** 0..9999 as said: 21 二十一, 12 十二, 105 一百零五, 2 二 (兩 is used only before a measure word: see [count]). */
    fun num(n: Int): String {
        require(n in 0..9999)
        if (n < 10) return d[n]
        if (n < 20) return "十" + if (n % 10 == 0) "" else d[n % 10]
        if (n < 100) return d[n / 10] + "十" + if (n % 10 == 0) "" else d[n % 10]
        if (n < 1000) { val r = n % 100; return d[n / 100] + "百" + when { r == 0 -> ""; r < 10 -> "零" + d[r]; r < 20 -> "一" + num(r); else -> num(r) } }
        val r = n % 1000
        return d[n / 1000] + "千" + when { r == 0 -> ""; r < 10 -> "零" + d[r]; r < 20 -> "零一" + num(r); r < 100 -> "零" + num(r); else -> num(r) }
    }
    /** Before a measure word 2 is 兩: 兩個, 十二個. */
    fun count(n: Int): String = if (n == 2) "兩" else num(n)
    /** A year read digit by digit: 2026 二零二六. */
    fun year(y: Int): String = y.toString().map { d[it - '0'] }.joinToString("")
}

/** Minimal JSON line writer for the practice log (strings escaped; numbers and booleans as is; lists of strings or numbers). */
object LogLine {
    fun of(vararg kv: Pair<String, Any?>): String = buildString {
        append('{')
        kv.filter { it.second != null }.forEachIndexed { i, (k, v) -> if (i > 0) append(','); str(k); append(':'); value(v) }
        append('}')
    }
    private fun StringBuilder.value(v: Any?) {
        when (v) {
            null -> append("null")
            is Number, is Boolean -> append(v.toString())
            is List<*> -> { append('['); v.forEachIndexed { i, x -> if (i > 0) append(','); value(x) }; append(']') }
            else -> str(v.toString())
        }
    }
    private fun StringBuilder.str(s: String) {
        append('"')
        for (c in s) when (c) { '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u" + c.code.toString(16).padStart(4, '0')) else append(c) }
        append('"')
    }
}
