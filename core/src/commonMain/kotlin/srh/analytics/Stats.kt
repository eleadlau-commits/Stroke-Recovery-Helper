package srh.analytics

import srh.core.Lang
import kotlin.math.*

const val DAY_MS = 86_400_000L

/** k of n with an honest interval. Few attempts are flagged, never dressed up as a trend. */
class Rate(val k: Int, val n: Int) {
    val p: Double get() = if (n == 0) 0.0 else k.toDouble() / n
    val pct: Int get() = (p * 100).roundToInt()
    val lo: Double get() = Stats.wilson(k, n).first
    val hi: Double get() = Stats.wilson(k, n).second
    val few: Boolean get() = n < Stats.MIN_N
    fun label(): String = if (n == 0) "no data" else "$pct% ($k of $n)" + if (few) ", few data" else ""
    fun clearlyAbove(o: Rate) = n >= Stats.MIN_N && o.n >= Stats.MIN_N && lo > o.hi
}

enum class Trend(val word: String) { UP("higher in the later half"), DOWN("lower in the later half"), FLAT("similar throughout"), UNCLEAR("too little data to say") }

object Stats {
    /** Fewest attempts before a rate is treated as more than an impression. */
    const val MIN_N = 10

    /** Wilson 95% score interval: behaves sensibly for small n and for rates near 0 or 1. */
    fun wilson(k: Int, n: Int, z: Double = 1.96): Pair<Double, Double> {
        if (n == 0) return 0.0 to 1.0
        val p = k.toDouble() / n; val z2 = z * z
        val centre = (p + z2 / (2 * n)) / (1 + z2 / n)
        val half = z * sqrt(p * (1 - p) / n + z2 / (4.0 * n * n)) / (1 + z2 / n)
        return max(0.0, centre - half) to min(1.0, centre + half)
    }

    /** Earlier vs later rate. Only says rising or falling when the intervals do not overlap. */
    fun trend(early: Rate, late: Rate): Trend = when {
        early.n < 8 || late.n < 8 -> Trend.UNCLEAR
        late.lo > early.hi -> Trend.UP
        late.hi < early.lo -> Trend.DOWN
        else -> Trend.FLAT
    }

    fun median(xs: List<Long>): Long? = if (xs.isEmpty()) null else xs.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

    /** Exponential smoothing that skips empty weeks, so a missing week is a gap and not a zero. */
    fun ema(xs: List<Double?>, alpha: Double = 0.5): List<Double?> {
        var s: Double? = null
        return xs.map { x -> if (x == null) null else { s = if (s == null) x else alpha * x + (1 - alpha) * s!!; s } }
    }

    /** Monday-based week number in the carer's local time (tzOffsetMs from UTC). */
    fun week(at: Long, tz: Long): Long = ((at + tz).floorDiv(DAY_MS) + 3).floorDiv(7L)
    fun day(at: Long, tz: Long): Long = (at + tz).floorDiv(DAY_MS)
    fun weekStartDay(week: Long): Long = week * 7 - 3

    /** Difference of two means needing at least [min] in both halves. */
    fun meanTrend(early: List<Double>, late: List<Double>, tol: Double): Trend = when {
        early.size < 8 || late.size < 8 -> Trend.UNCLEAR
        late.average() > early.average() + tol -> Trend.UP
        late.average() < early.average() - tol -> Trend.DOWN
        else -> Trend.FLAT
    }
}

object Dates {
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    /** Civil date from days since 1970-01-01 (Hinnant's algorithm), so no platform date classes are needed. */
    fun civil(epochDay: Long): Triple<Int, Int, Int> {
        val z = epochDay + 719468; val era = z.floorDiv(146097L); val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100); val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt(); val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        return Triple((yoe + era * 400 + (if (m <= 2) 1 else 0)).toInt(), m, d)
    }
    fun iso(epochDay: Long): String = civil(epochDay).let { (y, m, d) -> "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}" }
    fun short(epochDay: Long): String = civil(epochDay).let { (_, m, d) -> "$d ${months[m - 1]}" }
    fun isoTime(at: Long, tz: Long): String { val t = (at + tz).mod(DAY_MS); return iso(Stats.day(at, tz)) + " " + (t / 3_600_000).toString().padStart(2, '0') + ":" + (t / 60_000 % 60).toString().padStart(2, '0') }
}

fun Lang.display() = if (this == Lang.YUE) "Cantonese" else "English"
