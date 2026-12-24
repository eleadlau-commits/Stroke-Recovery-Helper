package srh.desk

import srh.core.Bank
import srh.core.BankItem

/** One sorting question: four pictured words in one column, one of them the answer; [category] is the group (Sort.groups). */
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

    /**
     * Everyday groups (2026-12-24: the lead found the old groups hard and some wrong: a lift under places, an escalator under
     * transport). Each group lists its words by hand, only clear, common members: a word that could sit in two groups, or in none
     * (lift, escalator, traffic light, medicine, money), is left out. Written (書面語) and spoken name of each group.
     */
    val groups: Map<String, Pair<String, String>> = linkedMapOf(
        "fruit" to ("水果" to "生果"), "vegetable" to ("蔬菜" to "菜"), "drink" to ("飲品" to "飲品"), "animal" to ("動物" to "動物"),
        "clothes" to ("衣服鞋襪" to "衫褲鞋襪"), "body" to ("身體部位" to "身體部位"), "transport" to ("交通工具" to "交通工具"),
        "furniture" to ("家具" to "傢俬"), "appliance" to ("電器" to "電器"), "tableware" to ("餐具" to "餐具"),
        "stationery" to ("文具" to "文具"), "family" to ("家人" to "屋企人"), "job" to ("職業" to "職業"), "place" to ("地方" to "地方"),
        "weather" to ("天氣" to "天氣"),
    )
    /** The words of each group, by picture id. */
    val members: Map<String, List<String>> = mapOf(
        "fruit" to "apple orange banana grapes strawberry watermelon pear lemon pineapple peach mango cherry kiwi durian lychee dragonfruit pomelo papaya persimmon longan",
        "vegetable" to "vegetable carrot broccoli cabbage choysum spinach lettuce cucumber eggplant pumpkin wintermelon bittermelon celery whiteradish onion",
        "drink" to "water tea coffee juice beer wine soymilk cola milktea lemontea",
        "animal" to "dog cat bird fish horse cow pig rabbit duck tiger elephant monkey sheep lion panda bear deer giraffe",
        "clothes" to "shirt trousers shoes socks hat coat dress scarf gloves jacket tshirt shorts pyjamas slippers jumper sandals boots",
        "body" to "hand foot eye ear nose mouth leg arm tooth face head hair neck finger knee shoulder",
        "transport" to "car bus train bicycle taxi plane boat mtr ambulance minibus tram ferry motorbike lorry",
        "furniture" to "bed chair sofa table wardrobe stool bookshelf desk",
        "appliance" to "tv fridge fan aircon washing_machine ricecooker microwave oven computer radio hairdryer vacuum",
        "tableware" to "fork spoon chopsticks bowl plate cup",
        "stationery" to "pen pencil ruler eraser stapler glue notebook",
        "family" to "mother father grandmother grandfather brother sister husband wife grandson granddaughter",
        "job" to "doctor nurse teacher policeman cook driver fireman postman farmer waiter hairdresser",
        "place" to "hospital school park market restaurant supermarket bank clinic library cinema airport beach postoffice pharmacy",
        "weather" to "rain cloud snow wind rainbow typhoon thunder lightning",
    ).mapValues { it.value.split(' ') }
    private val groupOfId: Map<String, String> = members.flatMap { (g, ids) -> ids.map { it to g } }.toMap()
    fun groupOf(b: BankItem): String? = groupOfId[b.id]

    /**
     * Families of the bank's own categories (used by the sentence fill-in to keep wrong words from a clearly other group). A knife is
     * kitchen and household, so those two are one family.
     */
    internal val family = mapOf("food" to 0, "drink" to 0, "kitchen" to 1, "household" to 1, "animal" to 2, "nature" to 2,
        "clothes" to 3, "body" to 4, "people" to 5, "transport" to 6, "place" to 7)
    /** Groups that are close (food with food, things at home): never set against each other below level 4. */
    private val close = listOf(setOf("fruit", "vegetable", "drink"), setOf("furniture", "appliance", "tableware"), setOf("family", "job"))
    fun close(a: String, b: String) = a == b || close.any { a in it && b in it }
    /** Related pairs for level 4: close enough to make him think, never overlapping. */
    private val near = mapOf("fruit" to "vegetable", "vegetable" to "fruit", "drink" to "fruit", "furniture" to "appliance",
        "appliance" to "furniture", "tableware" to "appliance", "family" to "job", "job" to "family", "clothes" to "body", "body" to "clothes",
        "transport" to "place", "place" to "transport", "stationery" to "tableware")

    fun pool(bank: Bank, hasPicture: (String) -> Boolean): Map<String, List<BankItem>> =
        bank.words.filter { it.id in groupOfId && hasPicture(it.id) }.groupBy { groupOfId.getValue(it.id) }.filterValues { it.size >= 4 }

    fun make(level: Int, pool: Map<String, List<BankItem>>, rng: Rng): SortTask {
        val lv = level.coerceIn(1, MAX_LEVEL)
        val cats = pool.keys.toList()
        val cat = rng.pick(if (lv == 4) cats.filter { near[it] in pool } else cats)
        val (gw, gs) = groups.getValue(cat)
        fun from(c: String, n: Int) = rng.shuffle(pool.getValue(c)).take(n)
        fun far(n: Int): List<BankItem> {
            val picked = mutableListOf<String>()
            for (c in rng.shuffle(cats)) if (!close(c, cat) && picked.none { close(it, c) }) picked += c
            return picked.take(n).map { rng.pick(pool.getValue(it)) }
        }
        return if (lv == 1) {
            val target = from(cat, 1).first()
            val all = rng.shuffle(listOf(target) + far(3))
            SortTask(lv, cat, all, all.indexOf(target), "哪一個是$gw？", "邊個係$gs？",
                "${NamingSession.shownWord(target)}是$gw。", "${target.yue}係$gs。")
        } else {
            val odd = if (lv == 4) rng.pick(pool.getValue(near.getValue(cat))) else far(1).first()
            val all = rng.shuffle(from(cat, 3) + odd)
            val oddGroup = groups.getValue(groupOfId.getValue(odd.id))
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
