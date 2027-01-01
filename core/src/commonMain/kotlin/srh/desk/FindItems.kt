package srh.desk

import srh.core.BankItem

/**
 * 找日常用品 (2027-01-01, the lead: finding pictures of everyday things is more practical). A short list of things to find, as
 * at home or in a shop, among photos of other everyday things laid out across the screen up to the orange line. Photos are large
 * and widely spaced (double vision); the field reaches further right as the level rises (right field loss), and at the top
 * level the other photos are of the same kind as the ones to find. Finishing is automatic once all are found, with a timer.
 */
object FindItems {
    const val MAX_LEVEL = 5
    const val BOARDS = 3

    /** [cols] x [rows] cells over [fieldWidth] of the screen, [find] of them to find; [neat] rows, or shifted a little. */
    class Level(val fieldWidth: Float, val cols: Int, val rows: Int, val find: Int, val neat: Boolean, val similar: Boolean)
    val levels = listOf(
        Level(0.6f, 3, 2, 2, true, false),
        Level(0.75f, 4, 2, 2, true, false),
        Level(0.9f, 4, 3, 3, true, false),
        Level(1f, 5, 3, 3, false, false),
        Level(1f, 5, 3, 4, false, true),
    )
    fun level(n: Int) = levels[(n - 1).coerceIn(0, levels.lastIndex)]

    /** One photo on the board: its word, and where its centre is (0..1 of the field). */
    class Spot(val item: BankItem, val x: Float, val y: Float, val target: Boolean)
    class Board(val level: Int, val find: List<BankItem>, val spots: List<Spot>, val fieldWidth: Float, val cols: Int, val rows: Int)

    /** The everyday things: household and kitchen words, with a picture. */
    fun pool(words: List<BankItem>, hasPicture: (String) -> Boolean) = words.filter { it.category in setOf("household", "kitchen") && hasPicture(it.id) }

    fun make(level: Int, pool: List<BankItem>, rng: Rng): Board {
        val lv = level(level)
        val n = lv.cols * lv.rows
        val byGroup = pool.groupBy { Sort.groupOf(it) }
        val find: List<BankItem>; val others: List<BankItem>
        if (lv.similar) {
            // the things to find and the others from the same few groups (a cup among bowls and plates)
            val grouped = byGroup.filterKeys { it != null }.values.filter { it.size >= 3 }
            val g = rng.shuffle(grouped).take(2).flatten()
            find = rng.shuffle(g).take(lv.find)
            others = rng.shuffle(g.filter { it !in find }) + rng.shuffle(pool.filter { it !in g })
        } else {
            find = rng.shuffle(pool).take(lv.find)
            others = rng.shuffle(pool.filter { it !in find })
        }
        val items = rng.shuffle(find + others.distinctBy { it.id }.take(n - find.size))
        // the things to find never all on the left: at least one in the right half
        val cells = (0 until n).toMutableList()
        val order = rng.shuffle(cells)
        val placed = items.zip(order)
        val spots = placed.map { (b, cell) ->
            val c = cell % lv.cols; val r = cell / lv.cols
            val jx = if (lv.neat) 0f else (rng.float() - 0.5f) * 0.35f
            val jy = if (lv.neat) 0f else (rng.float() - 0.5f) * 0.3f
            Spot(b, (c + 0.5f + jx) / lv.cols, (r + 0.5f + jy) / lv.rows, b in find)
        }.toMutableList()
        if (spots.none { it.target && it.x > 0.5f }) {
            // swap one target with a photo on the right
            val t = spots.indexOfFirst { it.target }; val o = spots.indexOfFirst { !it.target && it.x > 0.5f }
            if (t >= 0 && o >= 0) {
                val a = spots[t]; val b = spots[o]
                spots[t] = Spot(a.item, b.x, b.y, true); spots[o] = Spot(b.item, a.x, a.y, false)
            }
        }
        return Board(level.coerceIn(1, MAX_LEVEL), find, spots, lv.fieldWidth, lv.cols, lv.rows)
    }

    /** After a set of [BOARDS]: up when every board was done with no wrong pick and a typical board under 30 s; down at 2+ boards unfinished. */
    fun nextLevel(level: Int, clean: Int, unfinished: Int, medianMs: Long): Int = when {
        clean >= BOARDS && medianMs in 1..30_000 -> (level + 1).coerceAtMost(MAX_LEVEL)
        unfinished >= 2 -> (level - 1).coerceAtLeast(1)
        else -> level
    }
}
