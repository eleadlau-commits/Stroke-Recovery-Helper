package srh.desk

/** Simple line shapes for the scanning game: easy to tell apart at a glance, no reading needed. */
enum class Shape(val label: String) { CIRCLE("圓形"), SQUARE("正方形"), TRIANGLE("三角形"), STAR("星形"), CROSS("十字"), DIAMOND("菱形") }

/** One shape on the board. [x], [y] are 0..1 inside the search field (x = 0 is the field's left edge). */
class ScanItem(val index: Int, val x: Float, val y: Float, val shape: Shape, val target: Boolean)

/**
 * A search board. [fieldWidth] is the share of the screen width the field spans, starting at the left edge; the orange anchor line
 * is drawn at its right edge, and the level moves it further right as he learns to look that way.
 */
class ScanBoard(val level: Int, val target: Shape, val items: List<ScanItem>, val fieldWidth: Float) {
    val targets get() = items.count { it.target }
}

/** How a board went. Misses are split by side so the carer can see whether the right side is still being missed. */
class ScanResult(val found: Int, val total: Int, val missedLeft: Int, val missedRight: Int, val wrongTaps: Int, val cued: Boolean) {
    val complete get() = found == total
}

/**
 * Visual scanning training for right-sided field loss and inattention: find every copy of one shape, then say "done".
 * Training rules: search left to right and top to bottom to the anchor line; at least half of the targets sit in the right half of
 * the field; if he says "done" with targets still left, a cue points right (the anchor line), once. The field widens with the level.
 */
object Scan {
    /**
     * Neat rows first (as on therapy sheets: they teach an orderly left-to-right, top-to-bottom search), then the same fields scattered,
     * which is harder and closer to real life (2026-12-22). [neat] = shapes on a straight grid.
     */
    class Level(val fieldWidth: Float, val cols: Int, val rows: Int, val targets: Int, val similar: Boolean, val neat: Boolean)
    val levels = listOf(
        Level(0.55f, 4, 3, 4, false, true),
        Level(0.70f, 5, 4, 5, false, true),
        Level(0.85f, 6, 4, 6, true, true),
        Level(0.70f, 5, 4, 5, false, false),
        Level(0.85f, 6, 4, 6, true, false),
        Level(0.97f, 7, 5, 7, true, false),
    )
    val maxLevel get() = levels.size

    /** Shapes that look alike, for higher levels: the distractors share most of their outline with the target. */
    private val alike = mapOf(Shape.STAR to listOf(Shape.CROSS, Shape.DIAMOND), Shape.CROSS to listOf(Shape.STAR, Shape.SQUARE),
        Shape.DIAMOND to listOf(Shape.SQUARE, Shape.TRIANGLE), Shape.SQUARE to listOf(Shape.DIAMOND, Shape.CIRCLE),
        Shape.CIRCLE to listOf(Shape.SQUARE, Shape.DIAMOND), Shape.TRIANGLE to listOf(Shape.DIAMOND, Shape.STAR))

    fun make(level: Int, rng: Rng): ScanBoard {
        val lv = levels[(level - 1).coerceIn(0, levels.size - 1)]
        val target = rng.pick(Shape.values().toList())
        val others = if (lv.similar) alike.getValue(target) else Shape.values().filter { it != target && it !in alike.getValue(target) }
        val cells = (0 until lv.cols * lv.rows).toList()
        val rightCells = cells.filter { it % lv.cols >= (lv.cols + 1) / 2 }   // strictly the right half
        val leftCells = cells - rightCells.toSet()
        val nRight = (lv.targets + 1) / 2
        val targetCells = (rng.shuffle(rightCells).take(nRight) + rng.shuffle(leftCells).take(lv.targets - nRight)).toSet()
        val items = cells.mapIndexed { i, c ->
            val col = c % lv.cols; val row = c / lv.cols
            val jx = if (lv.neat) 0f else (rng.float() - 0.5f) * 0.5f; val jy = if (lv.neat) 0f else (rng.float() - 0.5f) * 0.5f
            ScanItem(i, ((col + 0.5f + jx) / lv.cols).coerceIn(0.04f, 0.96f), ((row + 0.5f + jy) / lv.rows).coerceIn(0.05f, 0.95f),
                if (c in targetCells) target else rng.pick(others), c in targetCells)
        }
        return ScanBoard(level, target, items, lv.fieldWidth)
    }

    fun score(board: ScanBoard, tapped: Set<Int>, cued: Boolean): ScanResult {
        val t = board.items.filter { it.target }
        val missed = t.filter { it.index !in tapped }
        return ScanResult(t.size - missed.size, t.size, missed.count { it.x < 0.5f }, missed.count { it.x >= 0.5f },
            tapped.count { i -> board.items.getOrNull(i)?.target == false }, cued)
    }

    /** Next level: up after a board done completely without the cue and with at most one wrong tap; down after a board with 2+ misses. */
    fun nextLevel(level: Int, r: ScanResult): Int = when {
        r.complete && !r.cued && r.wrongTaps <= 1 -> (level + 1).coerceAtMost(maxLevel)
        r.total - r.found >= 2 -> (level - 1).coerceAtLeast(1)
        else -> level
    }

    fun log(board: ScanBoard, r: ScanResult, ms: Long, at: Long, session: String) = LogLine.of(
        "type" to "desk_scan", "session" to session, "at" to at, "level" to board.level, "field" to board.fieldWidth.toDouble(),
        "found" to r.found, "total" to r.total, "missed_left" to r.missedLeft, "missed_right" to r.missedRight, "wrong_taps" to r.wrongTaps,
        "cued" to r.cued, "ms" to ms)
}
