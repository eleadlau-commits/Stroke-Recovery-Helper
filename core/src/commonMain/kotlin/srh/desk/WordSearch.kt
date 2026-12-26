package srh.desk

import srh.core.BankItem

/**
 * 找字 (a word search, 2026-12-26: "加入類似 word search 嘅遊戲"). Built for his right field loss, right neglect and double vision:
 * a small grid of large characters well apart, words that run left to right (top to bottom only from level 3, never diagonal or
 * backwards), the words to find listed with their pictures, and every word said when found. He clicks the characters of a word one
 * after another (no dragging, for the dyspraxia).
 */
object WordSearch {
    const val MAX_LEVEL = 5
    const val ROUNDS = 3

    /** A word to find: its written form, its picture word, and the grid cells it covers (row * size + column), in reading order. */
    class Word(val text: String, val item: BankItem, val cells: List<Int>)
    class Grid(val level: Int, val size: Int, val chars: List<Char>, val words: List<Word>)

    /** Grid size and how many words per level. */
    fun shape(level: Int): Pair<Int, Int> = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 4 to 2; 2 -> 5 to 3; 3 -> 5 to 3; 4 -> 6 to 4; else -> 6 to 5 }
    /** Words may also run top to bottom from level 3. */
    fun downAllowed(level: Int) = level >= 3

    /** Two- and three-character words written in Chinese characters only, so each fits a row. */
    fun usable(b: BankItem): String? = NamingSession.shownWord(b).takeIf { w -> w.length in 2..3 && w.all { it.code in 0x4E00..0x9FFF } }

    /**
     * A grid from [words] (pictured words, see Sort.pool). The others characters come from [filler] (characters of everyday words), and
     * from level 5 also from the target words themselves, so a word has to be read, not spotted by one character. Each word appears
     * exactly once along the allowed directions; a grid that fails that is made again.
     */
    fun make(level: Int, words: List<BankItem>, filler: List<Char>, rng: Rng): Grid {
        val (n, count) = shape(level)
        repeat(200) {
            val chosen = mutableListOf<Pair<String, BankItem>>()
            for (b in rng.shuffle(words)) {
                val w = usable(b) ?: continue
                // no two words share a character, so a found word never looks like part of another
                if (chosen.size < count && chosen.none { (o, _) -> o.any { it in w } }) chosen += w to b
            }
            if (chosen.size < count) return@repeat
            val grid = arrayOfNulls<Char>(n * n)
            val placed = mutableListOf<Word>()
            var ok = true
            for ((w, b) in chosen.sortedByDescending { it.first.length }) {
                val spots = mutableListOf<List<Int>>()
                for (r in 0 until n) for (c in 0 until n) {
                    if (c + w.length <= n) spots += List(w.length) { r * n + c + it }
                    if (downAllowed(level) && r + w.length <= n) spots += List(w.length) { (r + it) * n + c }
                }
                // a word fits where its cells are empty (no crossings: one character, one word)
                val free = spots.filter { cs -> cs.all { grid[it] == null } }
                if (free.isEmpty()) { ok = false; break }
                val cs = rng.pick(free)
                cs.forEachIndexed { i, k -> grid[k] = w[i] }
                placed += Word(w, b, cs)
            }
            if (!ok) return@repeat
            val pool = filler.filter { ch -> chosen.none { ch in it.first } } + if (level >= 5) chosen.flatMap { it.first.toList() } else emptyList()
            for (k in grid.indices) if (grid[k] == null) grid[k] = rng.pick(pool)
            val chars = grid.map { it!! }
            if (placed.all { occurrences(chars, n, it.text, downAllowed(level)) == 1 }) return Grid(level, n, chars, placed.sortedBy { it.cells.first() })
        }
        error("no grid for level $level")
    }

    /** How many times [w] reads along rows (and columns when [down]) in [chars]. */
    fun occurrences(chars: List<Char>, n: Int, w: String, down: Boolean): Int {
        var c = 0
        for (r in 0 until n) for (col in 0 until n) {
            if (col + w.length <= n && w.indices.all { chars[r * n + col + it] == w[it] }) c++
            if (down && r + w.length <= n && w.indices.all { chars[(r + it) * n + col] == w[it] }) c++
        }
        return c
    }

    /**
     * After a click: the cells picked so far, if they still run in one line from the first, in order; otherwise a fresh start at
     * the cell just clicked. Returns the new selection.
     */
    fun extend(sel: List<Int>, cell: Int, n: Int): List<Int> {
        if (sel.isEmpty()) return listOf(cell)
        if (cell in sel) return sel.takeWhile { it != cell } + cell
        val last = sel.last()
        val right = cell == last + 1 && cell / n == last / n
        val down = cell == last + n
        val dir = if (sel.size >= 2) sel[1] - sel[0] else null
        return when {
            right && (dir == null || dir == 1) -> sel + cell
            down && (dir == null || dir == n) -> sel + cell
            else -> listOf(cell)
        }
    }

    /** The word the selection spells, if it is one of the grid's words not yet found. */
    fun matched(g: Grid, sel: List<Int>, found: Set<String>): Word? = g.words.firstOrNull { it.text !in found && it.cells == sel }

    fun nextLevel(level: Int, score: Double): Int = Memory.nextLevel(level, score).coerceAtMost(MAX_LEVEL)
}
