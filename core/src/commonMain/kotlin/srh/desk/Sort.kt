package srh.desk

import srh.core.Bank
import srh.core.BankItem

/** One sorting question: four pictured words in one column, one of them the answer; [category] is the group (Sort.groups). */
class SortTask(val level: Int, val category: String, val items: List<BankItem>, val answer: Int,
               val shown: String, val spoken: String, val after: String, val afterSpoken: String,
               /** Level 5: then say why. [same]: three of one group, no picking: "what do they have in common?" */
               val why: Boolean = false, val same: Boolean = false, val whyShown: String = "", val whySpoken: String = "",
               /** The groups whose name (or a word for it) in his answer shows he knows why. */
               val reasonGroups: List<String> = emptyList())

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
    const val MAX_LEVEL = 5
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

    /** Words that name a group, or say what it is for, in his answer to "why" (spoken Cantonese and written forms). */
    val keywords: Map<String, List<String>> = mapOf(
        "fruit" to listOf("水果", "生果"), "vegetable" to listOf("蔬菜", "青菜", "菜", "瓜"), "drink" to listOf("飲品", "飲", "喝"),
        "animal" to listOf("動物", "生物"), "clothes" to listOf("衫", "褲", "鞋", "襪", "衣服", "著", "穿", "戴"),
        "body" to listOf("身體", "身"), "transport" to listOf("交通", "車", "坐", "搭", "載人"),
        "furniture" to listOf("傢俬", "家具", "傢具", "傢私"), "appliance" to listOf("電器", "插電", "用電", "電"),
        "tableware" to listOf("餐具", "食飯", "吃飯", "碗", "筷"), "stationery" to listOf("文具", "寫字", "讀書", "寫"),
        "family" to listOf("屋企人", "家人", "親人", "親戚", "屋企"), "job" to listOf("職業", "工作", "做嘢", "返工", "份工"),
        "place" to listOf("地方", "場所"), "weather" to listOf("天氣", "落雨", "打風"),
    )
    /** True when [transcript] names one of [groups] (or says what it is): his reason is right. */
    fun reasonHeard(groups: List<String>, transcript: String): Boolean =
        groups.any { g -> (keywords[g].orEmpty() + listOfNotNull(Sort.groups[g]?.first, Sort.groups[g]?.second)).any { transcript.contains(it) } }

    /**
     * A hint before the reason is given (2027-01-01: he needs time, and a hint first): the group word's first character, not the word.
     * Shown and spoken; null when the group has no word.
     */
    fun whyHint(t: SortTask): Pair<String, String>? {
        val (_, sp) = groups[t.reasonGroups.firstOrNull() ?: t.category] ?: return null
        val who = if (t.same) "它們" to "佢哋" else "其他幾樣" to "其他幾樣"
        return "提示：${who.first}都是……第一個字是「${sp.first()}」。" to "提示：${who.second}都係……第一個字係${sp.first()}。"
    }

    fun make(level: Int, pool: Map<String, List<BankItem>>, rng: Rng): SortTask {
        val lv = level.coerceIn(1, MAX_LEVEL)
        if (lv == 5) {
            // 2026-12-26: "讓使用者說出為何該類不同，又或者為何該類相同". Half: three of one group, "what is the same?"; half: the odd one
            // out, then "why is it different?". The reason is said for him when he cannot say it.
            val base = make(3, pool, rng)
            val (gw, gs) = groups.getValue(base.category)
            if (rng.int(2) == 0) {
                val three = rng.shuffle(pool.getValue(base.category)).take(3)
                val (ew, es) = explain.getValue(base.category)
                return SortTask(5, base.category, three, -1, "這三樣有甚麼相同？", "呢三樣有乜嘢相同？",
                    "它們都是$gw。$ew", "佢哋都係$gs。$es", why = true, same = true, whyShown = "這三樣有甚麼相同？說出來。",
                    whySpoken = "呢三樣有乜嘢相同？講出嚟。", reasonGroups = listOf(base.category))
            }
            val odd = base.items[base.answer]
            return SortTask(5, base.category, base.items, base.answer, base.shown, base.spoken, base.after, base.afterSpoken, why = true,
                whyShown = "為甚麼${NamingSession.shownWord(odd)}不同類？說出來。", whySpoken = "點解${odd.yue}唔同類？講出嚟。",
                reasonGroups = listOf(base.category, groupOfId.getValue(odd.id)))
        }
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

    /** What each group is, in a sentence (書面語 shown, Cantonese said): the teaching (2026-12-24: "可以設立分類教學嗎？"). */
    val explain: Map<String, Pair<String, String>> = mapOf(
        "fruit" to ("水果：樹上長出來的果實，多數甜甜的，洗乾淨就可以直接吃。" to "生果：喺樹上面生出嚟，多數甜甜哋，洗乾淨就可以直接食。"),
        "vegetable" to ("蔬菜：青菜和瓜，多數要煮熟才吃，例如炒菜、煲湯。" to "菜：青菜同瓜，多數要煮熟先食，例如炒菜、煲湯。"),
        "drink" to ("飲品：可以喝的東西，倒在杯裏喝。" to "飲品：可以飲嘅嘢，倒喺杯入面飲。"),
        "animal" to ("動物：會走、會飛或會游泳的生物。" to "動物：會行、會飛，或者會游水嘅生物。"),
        "clothes" to ("衣服鞋襪：穿在身上、腳上，或戴在頭上的東西。" to "衫褲鞋襪：著喺身上、腳上，或者戴喺頭上嘅嘢。"),
        "body" to ("身體部位：我們身體的一部分。" to "身體部位：我哋身體嘅一部分。"),
        "transport" to ("交通工具：載人去不同地方的車、船和飛機。" to "交通工具：車、船、飛機，載人去唔同地方。"),
        "place" to ("地方：我們可以去的地方，例如醫院、公園。" to "地方：我哋可以去嘅地方，例如醫院、公園。"),
        "furniture" to ("家具：家裏用來坐、睡和放東西的大件東西，不用插電。" to "傢俬：屋企用嚟坐、瞓、放嘢嘅大件嘢，唔使插電。"),
        "appliance" to ("電器：要插電才可以用的機器。" to "電器：要插電先用得嘅機器。"),
        "tableware" to ("餐具：吃飯時用的碗、碟和筷子。" to "餐具：食飯嗰陣用嘅碗、碟、筷子。"),
        "stationery" to ("文具：寫字和讀書時用的東西。" to "文具：寫字、讀書用嘅嘢。"),
        "family" to ("家人：和我們有親屬關係的人，例如爸爸、媽媽。" to "屋企人：同我哋有親戚關係嘅人，例如爸爸、媽媽。"),
        "job" to ("職業：人們做的工作，例如醫生、老師。" to "職業：人做嘅工作，例如醫生、老師。"),
        "weather" to ("天氣：天空的變化，例如下雨、颳風。" to "天氣：天上面嘅變化，例如落雨、打風。"),
    )

    /** One teaching step: one group with some of its words, or two close groups side by side with how to tell them apart. */
    class Step(val groups: List<String>, val shown: String, val spoken: String)
    private val contrast = mapOf(
        listOf("fruit", "vegetable") to ("水果多數甜，可以直接吃；蔬菜多數要煮熟才吃。" to "生果多數甜，可以直接食；菜多數要煮熟先食。"),
        listOf("furniture", "appliance") to ("家具不用插電；電器要插電才可以用。" to "傢俬唔使插電；電器要插電先用得。"),
        listOf("family", "job") to ("家人是我們的親人；職業是人做的工作。" to "屋企人係我哋嘅親人；職業係人做嘅工作。"),
    )
    /** The teaching, in order: close groups next to each other, each pair followed by the step that tells them apart. */
    val steps: List<Step> = run {
        val order = listOf("fruit", "vegetable", "+fruit,vegetable", "drink", "animal", "clothes", "body", "transport", "place",
            "furniture", "appliance", "+furniture,appliance", "tableware", "stationery", "family", "job", "+family,job", "weather")
        order.map { k ->
            if (k.startsWith("+")) { val g = k.drop(1).split(','); val (w, y) = contrast.getValue(g); Step(g, w, y) }
            else { val (w, y) = explain.getValue(k); Step(listOf(k), w, y) }
        }
    }
    /** One lesson: [LESSON_STEPS] steps from [start], going round. */
    const val LESSON_STEPS = 6
    fun lesson(start: Int): List<Step> = List(LESSON_STEPS) { steps[(start + it).mod(steps.size)] }

    /** After a session: up a level after [PER_SESSION]-1 or more right with a median time within [FAST_MS], down after half or fewer. */
    fun nextLevel(level: Int, right: Int, total: Int, medianMs: Long = 0): Int = when {
        total >= PER_SESSION && right >= total - 1 && medianMs <= FAST_MS -> (level + 1).coerceAtMost(MAX_LEVEL)
        total > 0 && right * 2 <= total -> (level - 1).coerceAtLeast(1)
        else -> level
    }
}
