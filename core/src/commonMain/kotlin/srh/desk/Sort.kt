package srh.desk

import srh.core.Bank
import srh.core.BankItem

/** One sorting question: four pictured words in one column, one of them the answer. */
class SortTask(val level: Int, val category: String, val items: List<BankItem>, val answer: Int,
               val shown: String, val spoken: String, val after: String, val afterSpoken: String)

/**
 * 分類 (sorting words into groups), for the semantic system behind word-finding (2026-12-22: he is unsure what belongs together).
 * Four pictures with their names, in one column; the levels move from naming the group to finding the odd one out unaided:
 *  1. "哪一個是水果？" one of the group among three from clearly other groups;
 *  2. "哪一個不是食物？" three of the group and one other;
 *  3. "哪一個不同類？" the same, but he must find the group himself;
 *  4. as 3, with the odd one from a related group (a drink among foods, an animal among nature).
 * Groups that overlap (food and drink; kitchen, household and health things) are never set against each other below level 4,
 * and never at all where one word could sit in both.
 */
object Sort {
    const val MAX_LEVEL = 4
    const val PER_SESSION = 8
    /** A level goes up only when answers also came without long hesitation (median per question). */
    const val FAST_MS = 20000L

    /** Written (書面語) and spoken name of each group used. */
    val groups: Map<String, Pair<String, String>> = linkedMapOf(
        "food" to ("食物" to "食物"), "drink" to ("飲品" to "飲品"), "animal" to ("動物" to "動物"), "clothes" to ("衣服鞋襪" to "衫褲鞋襪"),
        "body" to ("身體部位" to "身體部位"), "transport" to ("交通工具" to "交通工具"), "kitchen" to ("廚房用品" to "廚房用品"),
        "household" to ("家居用品" to "屋企用品"), "nature" to ("大自然" to "大自然"), "place" to ("地方" to "地方"), "people" to ("人物" to "人物"),
    )
    /** Families of groups that are too close to set against each other at levels 1-3 (a knife is kitchen and household). */
    internal val family = mapOf("food" to 0, "drink" to 0, "kitchen" to 1, "household" to 1, "animal" to 2, "nature" to 2,
        "clothes" to 3, "body" to 4, "people" to 5, "transport" to 6, "place" to 7)
    /** Related pairs for level 4: close enough to make him think, never overlapping. */
    private val near = mapOf("food" to "drink", "drink" to "food", "animal" to "nature", "nature" to "animal", "transport" to "place",
        "place" to "transport", "clothes" to "body", "body" to "clothes", "people" to "body")

    fun pool(bank: Bank, hasPicture: (String) -> Boolean): Map<String, List<BankItem>> =
        bank.words.filter { it.category in groups && hasPicture(it.id) && it.difficulty <= 3 }.groupBy { it.category }.filterValues { it.size >= 4 }

    fun make(level: Int, pool: Map<String, List<BankItem>>, rng: Rng): SortTask {
        val lv = level.coerceIn(1, MAX_LEVEL)
        val cats = pool.keys.toList()
        val cat = rng.pick(if (lv == 4) cats.filter { near[it] in pool } else cats)
        val (gw, gs) = groups.getValue(cat)
        fun from(c: String, n: Int) = rng.shuffle(pool.getValue(c)).take(n)
        fun far(n: Int): List<BankItem> {
            val others = rng.shuffle(cats.filter { family[it] != family[cat] }).take(n)
            return others.map { rng.pick(pool.getValue(it)) }
        }
        return if (lv == 1) {
            val target = from(cat, 1).first()
            val all = rng.shuffle(listOf(target) + far(3))
            SortTask(lv, cat, all, all.indexOf(target), "哪一個是$gw？", "邊個係$gs？",
                "${NamingSession.shownWord(target)}是$gw。", "${target.yue}係$gs。")
        } else {
            val odd = if (lv == 4) rng.pick(pool.getValue(near.getValue(cat))) else far(1).first()
            val all = rng.shuffle(from(cat, 3) + odd)
            val oddGroup = groups.getValue(odd.category)
            val q = if (lv == 2) "哪一個不是$gw？" to "邊個唔係$gs？" else "哪一個不同類？" to "邊個唔同類？"
            SortTask(lv, cat, all, all.indexOf(odd), q.first, q.second,
                "其他三個都是$gw，${NamingSession.shownWord(odd)}是${oddGroup.first}。", "其他三個都係$gs，${odd.yue}係${oddGroup.second}。")
        }
    }

    /** After a session: up a level after [PER_SESSION]-1 or more right with a median time within [FAST_MS], down after half or fewer. */
    fun nextLevel(level: Int, right: Int, total: Int, medianMs: Long = 0): Int = when {
        total >= PER_SESSION && right >= total - 1 && medianMs <= FAST_MS -> (level + 1).coerceAtMost(MAX_LEVEL)
        total > 0 && right * 2 <= total -> (level - 1).coerceAtLeast(1)
        else -> level
    }
}
