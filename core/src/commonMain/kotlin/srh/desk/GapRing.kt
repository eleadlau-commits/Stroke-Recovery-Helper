package srh.desk

/**
 * 缺口向哪邊 (2026-12-28). The hospital suggested a phone app ("Eye-Search") in which a ring with a gap turns, stops, and the patient
 * picks the ring whose gap points the same way. For his right homonymous field loss the version here makes him look to the right:
 * the ring turns while it moves right, in the right half at first and from further left as the level rises (the "ramp-step" movement of hemianopia
 * search training) and its gap is shown only there; the rings to pick from are spread further right as the level rises, and grow
 * fainter. It is practice in looking right, not a treatment of the field loss or of the double vision.
 */
object GapRing {
    const val MAX_LEVEL = 5
    const val TRIALS = 10

    /** A ring to pick: where it is (0..1 of the play area, left to right and top to bottom) and its gap (0 right, 1 down-right ... 7 up-right, eighths of a turn clockwise). */
    class Ring(val x: Float, val y: Float, val gap: Int)

    /**
     * One trial: the ring turns at [startX], moves to [endX] while it turns, and stops with its gap at [gap];
     * then [options] appear, one of them the same gap. [contrast] 1 is full ink; lower is fainter.
     */
    class Trial(val level: Int, val gap: Int, val startX: Float, val midX: Float, val endX: Float, val y: Float, val options: List<Ring>, val contrast: Float) {
        val answer get() = options.indexOfFirst { it.gap == gap }
    }

    /** Gaps used: up, right, down, left; the four diagonals as well at level 5. */
    fun gaps(level: Int): List<Int> = if (level >= 5) (0..7).toList() else listOf(0, 2, 4, 6)

    fun options(level: Int) = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 2; 2, 3 -> 3; else -> 4 }
    fun contrast(level: Int) = when (level.coerceIn(1, MAX_LEVEL)) { 1, 2 -> 1f; 3 -> 0.75f; 4 -> 0.55f; else -> 0.4f }
    /**
     * Where the ring starts and stops. It turns and moves at the same time, smoothly (2027-01-02: 「可否一路轉一路移動」): in the right
     * half at levels 1 and 2 (2026-12-30), then from further left, so he follows it across into the right.
     */
    fun startX(level: Int) = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 0.5f; 2 -> 0.55f; 3 -> 0.35f; 4 -> 0.2f; else -> 0.15f }
    /** How far right the ring ends. */
    fun endX(level: Int) = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 0.7f; 2 -> 0.8f; 3 -> 0.85f; 4 -> 0.88f; else -> 0.9f }
    /** Half the gap, in degrees: smaller as the level rises (2027-01-02: the gap was too big), never so small that doubled images hide it. */
    fun gapHalf(level: Int) = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 18f; 2 -> 16f; 3 -> 14f; 4 -> 12f; else -> 11f }
    /** Where the rings to pick may stand, left to right: the right half at first, then the whole width. */
    private fun spread(level: Int) = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 0.5f to 0.85f; 2 -> 0.45f to 0.88f; 3 -> 0.3f to 0.88f; 4 -> 0.15f to 0.9f; else -> 0.12f to 0.9f }

    /** The levels in words, for the level picker. */
    val levelNames = listOf("在右邊轉，揀兩個", "更右邊，揀三個", "由中間走去右邊", "由左邊走去右邊，淡一點", "斜的缺口，更淡")

    fun trial(level: Int, rng: Rng): Trial {
        val lv = level.coerceIn(1, MAX_LEVEL)
        val all = gaps(lv)
        val gap = rng.pick(all)
        val n = options(lv)
        // the others differ from the target; at level 5 one of them is its mirror (left for right), the usual slip
        val others = rng.shuffle(all.filter { it != gap }).toMutableList()
        if (lv >= 5) { val mirror = (12 - gap) % 8; if (mirror != gap) { others.remove(mirror); others.add(0, mirror) } }
        val gapsShown = rng.shuffle(listOf(gap) + others.take(n - 1))
        // spread the options in a row from the left towards the right limit, the target anywhere among them
        val (left, right) = spread(lv)
        val xs = List(n) { i -> if (n == 1) right else left + (right - left) * i / (n - 1) }
        val ys = List(n) { if (lv >= 4) 0.45f + 0.25f * rng.int(2) else 0.55f }
        val start = startX(lv) + if (lv >= 5) 0.1f * rng.int(2) else 0f
        val end = endX(lv)
        return Trial(lv, gap, start, start + (end - start) * 0.45f, end, 0.3f, gapsShown.mapIndexed { i, g -> Ring(xs[i], ys[i], g) }, contrast(lv))
    }

    /** Direction words, for the feedback: 向上, 向右下 ... */
    val names = listOf("向右" to "向右", "向右下" to "向右下", "向下" to "向下", "向左下" to "向左下", "向左" to "向左", "向左上" to "向左上", "向上" to "向上", "向右上" to "向右上")

    /** After a session of [TRIALS]: up at 9 right with a typical answer under 6 s, down at 6 or fewer. */
    fun nextLevel(level: Int, right: Int, total: Int, medianMs: Long): Int = when {
        total >= TRIALS && right >= total - 1 && medianMs <= 6000 -> (level + 1).coerceAtMost(MAX_LEVEL)
        total > 0 && right * 10 <= total * 6 -> (level - 1).coerceAtLeast(1)
        else -> level
    }
}
