package srh.desk

import srh.core.BankItem

/**
 * Memory games (2026-12-26: "可否加入幫助記憶遊戲？"). Built for him: pictures with their names (said and shown), so every game is
 * also naming practice; everything in one column, or two narrow columns, on the left (right field loss and neglect); large pictures
 * well apart (double vision); mouse clicks only, no dragging (dyspraxia). Help comes first and fades: he sees the pictures one at a
 * time with each name said, and a wrong pick is shown and the game goes on (never "wrong, try again").
 */
object Memory {
    const val MAX_LEVEL = 5

    // ---- 記住圖片: look at a few pictures, then pick them out ----

    /** One round: [targets] shown one by one, then [options] (targets and others, one column); [delayMs] of waiting before the pick. */
    class Recall(val level: Int, val targets: List<BankItem>, val options: List<BankItem>, val delayMs: Long) {
        fun isTarget(b: BankItem) = targets.any { it.id == b.id }
    }

    /** Items to remember and options per level; level 4 and 5 take the others from the same groups, level 5 also waits longer. */
    fun recallSize(level: Int): Pair<Int, Int> = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 2 to 4; 2 -> 3 to 5; 3 -> 4 to 6; 4 -> 4 to 6; else -> 5 to 7 }
    fun recallDelay(level: Int): Long = when (level.coerceIn(1, MAX_LEVEL)) { 1, 2 -> 0L; 3, 4 -> 3000L; else -> 8000L }
    const val RECALL_ROUNDS = 5

    /**
     * A round from [pool] (group to pictured words, see Sort.pool). Below level 4 the others come from groups far from the targets,
     * so the pick rests on memory alone, not on telling near things apart; from level 4 they share the targets' groups.
     */
    fun recall(level: Int, pool: Map<String, List<BankItem>>, rng: Rng): Recall {
        val (n, all) = recallSize(level)
        val groups = rng.shuffle(pool.keys.toList())
        val targets = mutableListOf<BankItem>()
        // one item from each of n groups, so the pictures are easy to tell apart
        for (g in groups) { if (targets.size == n) break; targets += rng.pick(pool.getValue(g)) }
        val used = targets.map { it.id }.toMutableSet()
        val tg = targets.mapNotNull { Sort.groupOf(it) }.toSet()
        val others = mutableListOf<BankItem>()
        val from = if (level >= 4) groups.filter { it in tg } else groups.filter { g -> g !in tg && tg.none { Sort.close(it, g) } }.ifEmpty { groups.filter { it !in tg } }
        var guard = 0
        while (others.size < all - n && guard++ < 200) {
            val g = from[guard % from.size]
            val b = rng.pick(pool.getValue(g))
            if (b.id !in used) { used += b.id; others += b }
        }
        return Recall(level, targets, rng.shuffle(targets + others), recallDelay(level))
    }

    // ---- 翻牌配對: turn two cards, find the pairs ----

    /** Cards for [pairs] pairs in two columns, left to right then down; each word appears twice. */
    class Pairs(val level: Int, val cards: List<BankItem>) { val pairs get() = cards.size / 2 }

    fun pairsCount(level: Int): Int = when (level.coerceIn(1, MAX_LEVEL)) { 1 -> 2; 2 -> 3; 3 -> 4; 4 -> 5; else -> 6 }
    const val PAIRS_ROUNDS = 3

    /** Words from different groups, so no two cards look alike unless they are a pair. */
    fun pairs(level: Int, pool: Map<String, List<BankItem>>, rng: Rng): Pairs {
        val n = pairsCount(level)
        val words = rng.shuffle(pool.keys.toList()).take(n).map { rng.pick(pool.getValue(it)) }
        return Pairs(level, rng.shuffle(words + words))
    }

    /**
     * The level after a session, from the share of picks or turns that went right: up when nearly everything went right, down when
     * half or less did. [score] 0..1.
     */
    fun nextLevel(level: Int, score: Double): Int = when {
        score >= 0.9 -> (level + 1).coerceAtMost(MAX_LEVEL)
        score <= 0.5 -> (level - 1).coerceAtLeast(1)
        else -> level
    }

    /** A pairs board's score: about two turns a pair (the luck of first looks included) over the turns he took, at most 1. */
    fun pairsScore(pairs: Int, turns: Int): Double = if (turns <= 0) 0.0 else minOf(1.0, pairs * 2.0 / turns)
}
