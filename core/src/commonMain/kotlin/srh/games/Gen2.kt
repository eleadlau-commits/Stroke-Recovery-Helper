package srh.games

import kotlin.random.Random

/** Today's date, handed in by the app (the core has no clock). [dow] is 0 for Monday. */
class Today(val year: Int, val month: Int, val day: Int) {
    val days get() = DateMath.toDays(year, month, day)
    val dow get() = DateMath.dow(days)
    companion object { val DEFAULT = Today(2026, 12, 10) }   // a Thursday
}

object DateMath {
    /** Days since 1970-01-01 (proleptic Gregorian). */
    fun toDays(y0: Int, m: Int, d: Int): Long {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468
    }
    fun fromDays(z0: Long): Today {
        val z = z0 + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val m = (mp + (if (mp < 10) 3 else -9)).toInt()
        return Today((yoe + era * 400 + (if (m <= 2) 1 else 0)).toInt(), m, d)
    }
    /** 0 Monday .. 6 Sunday. */
    fun dow(days: Long): Int = (((days % 7) + 7 + 3) % 7).toInt()
    fun addDays(t: Today, n: Int): Today = fromDays(t.days + n)
    /** The next date (after today) that falls on weekday [dow]. */
    fun nextWeekday(t: Today, dow: Int): Today = addDays(t, ((dow - t.dow + 6) % 7) + 1)
    /** 0 winter, 1 spring, 2 summer, 3 autumn (northern hemisphere, the UK). */
    fun season(month: Int): Int = when (month) { 12, 1, 2 -> 0; 3, 4, 5 -> 1; 6, 7, 8 -> 2; else -> 3 }
    /** Hong Kong seasons as people there say them: summer runs from May to September, autumn is October and November. */
    fun seasonHK(month: Int): Int = when (month) { 12, 1, 2 -> 0; 3, 4 -> 1; in 5..9 -> 2; else -> 3 }
    /** Monday of the week after [t]'s week. */
    fun nextWeekMonday(t: Today): Today = addDays(t, 7 - t.dow)
}

/** Generated, parameterised content for orientation, number work and short stories, so it does not run out. */
object Gen2 {
    private fun cell(glyph: String, en: String, yue: String) = Cell(glyph, en, yue)
    private fun uniq(right: Cell, wrong: List<Cell>, n: Int, rng: Random): Pair<List<Cell>, List<Int>> {
        val w = wrong.filter { it != right }.distinct().shuffled(rng).take(n - 1)
        val all = (w + right).shuffled(rng); return all to listOf(all.indexOf(right))
    }

    // ---------------------------------------------------------------- day and date
    private val dayEn = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    private val dayYue = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
    private val monthEn = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    private val monthYue = listOf("一月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月")
    private val seasonCells = listOf(cell("❄️", "winter", "冬天"), cell("🌸", "spring", "春天"), cell("☀️", "summer", "夏天"), cell("🍂", "autumn", "秋天"))
    // Hong Kong winter is cool, not snowy: a wind picture, never snow
    private val seasonCellsHK = listOf(cell("🌬️", "winter", "冬天")) + seasonCells.drop(1)
    fun weekday(i: Int) = cell("", dayEn[i], dayYue[i])
    fun month(m: Int) = cell("", monthEn[m - 1], monthYue[m - 1])
    fun year(y: Int) = cell("", "$y", "${y}年")
    fun date(t: Today) = cell("", "${t.day} ${monthEn[t.month - 1]}", "${t.month}月${t.day}號")
    fun number(n: Int) = cell("$n", "$n", "$n")

    /** [hk]: Hong Kong seasons (the currency setting stands for where the person lives). */
    fun orient(level: Int, rng: Random, t: Today, hk: Boolean = true): PickQ {
        val kind = when (level) {
            1 -> listOf("day", "month"); 2 -> listOf("day", "month", "season"); 3 -> listOf("yesterday", "tomorrow", "year", "season")
            4 -> listOf("date", "after", "before"); 5 -> listOf("nextDay", "daysUntil", "date"); else -> listOf("inDays", "inDaysDow", "agoDate")
        }.pick(rng)
        val n = when (level) { 1 -> 2; 2 -> 3; 3 -> 3; else -> 4 }
        fun q(prompt: T, right: Cell, wrong: List<Cell>, say: T = prompt): PickQ { val (o, a) = uniq(right, wrong, n, rng); return PickQ(Game.ORIENT, level, prompt, Stim.None, o, a, say, labels = true) }
        val days = (0..6).map { weekday(it) }
        return when (kind) {
            "day" -> q(T("今日係星期幾？", "What day is it today?"), weekday(t.dow), days)
            "month" -> q(T("而家係幾月？", "What month is it?"), month(t.month), (1..12).map { month(it) })
            "season" -> { val cells = if (hk) seasonCellsHK else seasonCells; q(T("而家係邊個季節？", "What season is it?"), cells[if (hk) DateMath.seasonHK(t.month) else DateMath.season(t.month)], cells) }
            "year" -> q(T("今年係邊一年？", "What year is it?"), year(t.year), listOf(year(t.year - 1), year(t.year + 1), year(t.year - 2), year(t.year + 2)))
            "yesterday" -> q(T("尋日係星期幾？", "What day was yesterday?"), weekday((t.dow + 6) % 7), days)
            "tomorrow" -> q(T("聽日係星期幾？", "What day is tomorrow?"), weekday((t.dow + 1) % 7), days)
            "date" -> q(T("今日係幾多號？", "What is today's date?"), date(t), listOf(-1, 1, -10, 10, 7, -7, 30).map { date(DateMath.addDays(t, it)) })
            "after" -> { val d = rng.nextInt(7); q(T("${dayYue[d]}之後係星期幾？", "What day comes after ${dayEn[d]}?"), weekday((d + 1) % 7), days) }
            "before" -> { val d = rng.nextInt(7); q(T("${dayYue[d]}之前係星期幾？", "What day comes before ${dayEn[d]}?"), weekday((d + 6) % 7), days) }
            // 下個星期五 is the Friday of next week (not the coming Friday, which may be this week): asked that way in both languages
            "nextDay" -> { val d = rng.nextInt(7); val target = DateMath.addDays(DateMath.nextWeekMonday(t), d)
                q(T("下個${dayYue[d]}係幾多號？", "What is the date on ${dayEn[d]} next week?"), date(target), listOf(-7, 7, 1, -1, 14).map { date(DateMath.addDays(target, it)) }) }
            "daysUntil" -> { val d = (0..6).filter { it != t.dow }.pick(rng); val k = DateMath.nextWeekday(t, d).days - t.days
                q(T("仲有幾多日到${dayYue[d]}？", "How many days until ${dayEn[d]}?"), number(k.toInt()), listOf(-1, 1, 2, -2, 7).map { number((k + it).toInt()).takeIf { c -> c.glyph.toInt() > 0 } ?: number(k.toInt() + 3) }) }
            "inDays" -> { val k = listOf(3, 5, 7, 10, 14, 21).pick(rng); val target = DateMath.addDays(t, k)
                q(T("${k}日之後係幾多號？", "What will the date be in $k days?"), date(target), listOf(-1, 1, -7, 7, 10, -10).map { date(DateMath.addDays(target, it)) }) }
            "inDaysDow" -> { val k = listOf(3, 5, 10, 12, 20).pick(rng); val target = DateMath.addDays(t, k)
                q(T("${k}日之後係星期幾？", "What day will it be in $k days?"), weekday(target.dow), days) }
            else -> { val k = listOf(3, 5, 7, 10, 14).pick(rng); val target = DateMath.addDays(t, -k)
                q(T("${k}日之前係幾多號？", "What was the date $k days ago?"), date(target), listOf(-1, 1, -7, 7, 10, -10).map { date(DateMath.addDays(target, it)) }) }
        }
    }

    // ---------------------------------------------------------------- numbers
    private val countThings = listOf("🍎", "⭐", "🐟", "🔑", "☕", "🍌")
    fun calc(level: Int, rng: Random, cur: Currency = Currency.HKD): PickQ {
        val n = when (level) { 1 -> 3; 2 -> 3; 3 -> 4; else -> 4 }
        fun opts(right: Int, near: List<Int>): Pair<List<Cell>, List<Int>> = uniq(number(right), near.filter { it >= 0 }.map { number(it) } + (1..9).map { number(right + it) }, n, rng)
        fun build(prompt: T, stim: Stim, right: Int, near: List<Int>): PickQ { val (o, a) = opts(right, near); return PickQ(Game.CALC, level, prompt, stim, o, a, labels = false) }
        val ask = T("答案係幾多？", "What is the answer?")
        when (level) {
            1 -> { val k = 1 + rng.nextInt(5); val g = countThings.pick(rng); return build(T("有幾多個？", "How many?"), Stim.Row(List(k) { cell(g, "", "") }), k, listOf(k - 1, k + 1, k + 2)) }
            2 -> { val a = 1 + rng.nextInt(5); val b = 1 + rng.nextInt(5); val g = countThings.pick(rng)
                // each group on its own row, so a row never splits a group
                return build(T("一共有幾多個？", "How many altogether?"), Stim.Rows(listOf(List(a) { cell(g, "", "") }, listOf(cell("+", "", "")), List(b) { cell(g, "", "") })), a + b, listOf(a + b - 1, a + b + 1, a, b)) }
            3 -> { val a = 2 + rng.nextInt(12); val b = 1 + rng.nextInt(minOf(a, 9)); val add = rng.nextBoolean()
                val r = if (add) a + b else a - b; return build(ask, Stim.Big(cell(if (add) "$a + $b" else "$a − $b", "", "")), r, listOf(r - 1, r + 1, if (add) a - b else a + b)) }
            4 -> { val add = rng.nextBoolean(); val a = 10 + rng.nextInt(80); val b = 1 + rng.nextInt(9)
                val (x, y) = if (add) a to minOf(b * 10 + rng.nextInt(10), 99 - a).coerceAtLeast(1) else a to minOf(a - 1, b * 10 + rng.nextInt(10)).coerceAtLeast(1)
                val r = if (add) x + y else x - y; return build(ask, Stim.Big(cell(if (add) "$x + $y" else "$x − $y", "", "")), r, listOf(r - 10, r + 10, r - 1, r + 1)) }
            5 -> { return when (rng.nextInt(3)) {
                0 -> { val a = 15 + rng.nextInt(60); val b = 8 + rng.nextInt(minOf(a - 5, 40)); val r = a + b; build(ask, Stim.Big(cell("$a + $b", "", "")), r, listOf(r - 10, r + 10, r - 1, r + 1)) }
                1 -> { val a = 30 + rng.nextInt(70); val b = 5 + rng.nextInt(minOf(a - 5, 40)); val r = a - b; build(ask, Stim.Big(cell("$a − $b", "", "")), r, listOf(r - 10, r + 10, r - 1, r + 1)) }
                else -> { val a = listOf(2, 5, 10).pick(rng); val b = 2 + rng.nextInt(9); val r = a * b; build(ask, Stim.Big(cell("$a × $b", "", "")), r, listOf(r + a, r - a, a + b)) } } }
            else -> return when (rng.nextInt(4)) {
                0 -> { val a = 3 + rng.nextInt(8); val b = 2 + rng.nextInt(8); val g = listOf("apples" to "個蘋果", "eggs" to "隻蛋", "cups" to "隻杯").pick(rng)
                    build(T("你有${a}${g.second}，再買${b}${g.second}。而家有幾多？", "You have $a ${g.first} and buy $b more. How many now?"), Stim.None, a + b, listOf(a + b - 1, a + b + 1, a - b, b)) }
                1 -> { val cost = 10 + rng.nextInt(40); val pay = listOf(50, 100).first { it > cost }; val r = pay - cost
                    fun m(v: Int) = Gen.fmt(cur, v * 100)
                    val (o, a) = uniq(cell(m(r), m(r), m(r)), listOf(r + 10, r - 10, r + 5, r - 5, r + 1, r - 1, r + 2).filter { it > 0 }.map { cell(m(it), m(it), m(it)) }, n, rng)
                    PickQ(Game.CALC, level, T("一樣嘢要${m(cost)}，你畀${m(pay)}，要找返幾多錢？", "Something costs ${m(cost)} and you pay ${m(pay)}. How much change?"), Stim.None, o, a, labels = false) }
                2 -> { val a = 3 + rng.nextInt(8); val b = 3 + rng.nextInt(8); val r = a * b
                    build(T("$a 包，每包 $b 個。一共幾多個？", "$a bags with $b in each. How many altogether?"), Stim.None, r, listOf(r + a, r - b, a + b, r + 10)) }
                else -> { val b = 2 + rng.nextInt(8); val r = 2 + rng.nextInt(8); val a = b * r
                    build(T("$a 個分畀 $b 個人，人人一樣多。每人幾多個？", "$a shared equally between $b people. How many each?"), Stim.None, r, listOf(r + 1, r - 1, a - b, b)) }
            }
        }
    }

    // ---------------------------------------------------------------- short stories
    class Person(val glyph: String, val en: String, val yue: String)
    class Act(val key: String, val verbEn: String, val pastEn: String, val yue: String, val objects: List<Cell>, val places: List<Cell>)
    private fun c(g: String, en: String, yue: String) = Cell(g, en, yue, "")
    val people = listOf(Person("👩", "woman", "個女人"), Person("👨", "man", "個男人"), Person("👧", "girl", "個女仔"), Person("👦", "boy", "個男仔"), Person("👵", "grandma", "婆婆"), Person("👴", "grandpa", "公公"))
    private val kitchen = c("🍳", "kitchen", "廚房"); private val bedroom = c("🛌", "bedroom", "睡房"); private val garden = c("🌷", "garden", "花園"); private val shop = c("🏪", "shop", "舖頭")
    private val bathroom = c("🚿", "bathroom", "浴室"); private val hospital = c("🏥", "hospital", "醫院")
    val places = listOf(kitchen, bedroom, garden, shop, bathroom, hospital)
    private val foods = listOf(c("🍎", "an apple", "蘋果"), c("🍞", "some bread", "麵包"), c("🥚", "an egg", "隻蛋"), c("🍌", "a banana", "香蕉"), c("🍚", "some rice", "飯"))
    private val drinks = listOf(c("🍵", "some tea", "茶"), c("💧", "some water", "水"), c("🥛", "some milk", "牛奶"), c("🧃", "some juice", "果汁"))
    private val acts = listOf(
        Act("eat", "eat", "ate", "食咗", foods, listOf(kitchen, garden)),
        Act("drink", "drink", "drank", "飲咗", drinks, listOf(kitchen, garden, bedroom)),
        Act("read", "read", "read", "睇咗", listOf(c("📖", "a book", "本書"), c("📰", "the newspaper", "報紙")), listOf(bedroom, garden)),
        Act("buy", "buy", "bought", "買咗", foods + drinks, listOf(shop)),
        Act("cook", "cook", "cooked", "煮咗", listOf(c("🍚", "some rice", "飯"), c("🐟", "a fish", "條魚"), c("🥚", "an egg", "隻蛋"), c("🍲", "some soup", "湯")), listOf(kitchen)),
        Act("wash", "wash", "washed", "洗咗", listOf(c("☕", "a cup", "隻杯"), c("🍽️", "a plate", "隻碟"), c("👕", "a shirt", "件衫")), listOf(kitchen, bathroom)),
    )
    class Scene(val who: Person, val act: Act, val obj: Cell, val place: Cell) {
        val sentence get() = T("${who.yue}喺${place.yue}${act.yue}${obj.yue}。", "The ${who.en} ${act.pastEn} ${obj.en} in the ${place.en}.")
        val strip get() = listOf(Cell(who.glyph), obj, place)
    }
    fun scene(rng: Random, who: Person = people.pick(rng)): Scene { val a = acts.pick(rng); return Scene(who, a, a.objects.pick(rng), a.places.pick(rng)) }

    /** Scenes for a story at this level: 1 sentence, 2 people, one person twice, three steps, then longer. */
    fun scenes(level: Int, rng: Random): List<Scene> {
        val ps = people.shuffled(rng)
        return when (level) {
            1 -> listOf(scene(rng, ps[0]))
            2 -> listOf(scene(rng, ps[0]), scene(rng, ps[1]))
            3 -> listOf(scene(rng, ps[0]), scene(rng, ps[0]))
            4 -> List(3) { scene(rng, ps[0]) }
            5 -> listOf(scene(rng, ps[0]), scene(rng, ps[0]), scene(rng, ps[1]))
            else -> listOf(scene(rng, ps[0]), scene(rng, ps[1]), scene(rng, ps[0]), scene(rng, ps[1]))
        }
    }
    private fun personCell(p: Person) = Cell(p.glyph, p.en, p.yue)
    /** What someone did, as a choice: "ate an apple" / 食咗蘋果. */
    private fun deed(s: Scene) = Cell(s.obj.glyph, "${s.act.pastEn} ${s.obj.en}", "${s.act.yue}${s.obj.yue}")
    private fun joinT(l: List<T>) = T(l.joinToString("") { it.yue }, l.joinToString(" ") { it.en })

    fun story(level: Int, rng: Random): PickQ {
        val sc = scenes(level, rng)
        val passage = if (sc.size == 1) sc[0].sentence else T(sc.withIndex().joinToString("") { (i, s) -> (if (i > 0) "跟住" else "") + s.sentence.yue }, sc.withIndex().joinToString(" ") { (i, s) -> (if (i > 0) "Then " else "") + s.sentence.en.let { if (i > 0) it.replaceFirstChar { ch -> ch.lowercase() } else it } })
        val s = sc.pick(rng); val n = when (level) { 1 -> 2; 2 -> 3; else -> 4 }
        val kinds = buildList { add("what"); add("where"); if (sc.map { it.who }.toSet().size > 1) add("who"); if (sc.size >= 2 && sc.map { it.who }.toSet().size == 1) add("first"); if (level >= 3) add("yesno") }
        val prompt: T; val right: Cell; val wrong: List<Cell>; var yesno: Boolean? = null
        // a wrong option is never something the story also supports (the woman may have eaten twice)
        when (kinds.pick(rng)) {
            "what" -> { prompt = T("${s.who.yue}${s.act.yue}啲乜？", "What did the ${s.who.en} ${s.act.verbEn}?"); right = s.obj
                // the same kind of thing first (other foods for "eat"); never anything this person did with this action in the story
                val free = { o: Cell -> sc.none { it.who == s.who && it.act == s.act && it.obj == o } && o != s.obj }
                wrong = s.act.objects.filter(free).distinct().shuffled(rng).take(n - 1).let { w -> w + acts.flatMap { it.objects }.filter(free).distinct().filter { it !in w }.shuffled(rng) }.take(n - 1) }
            "where" -> { prompt = T("${s.who.yue}喺邊度${s.act.yue}${s.obj.yue}？", "Where did the ${s.who.en} ${s.act.verbEn} ${s.obj.en}?"); right = s.place
                wrong = places.filter { p -> sc.none { it.who == s.who && it.act == s.act && it.obj == s.obj && it.place == p } } }
            "who" -> { prompt = T("邊個喺${s.place.yue}${s.act.yue}${s.obj.yue}？", "Who ${s.act.pastEn} ${s.obj.en} in the ${s.place.en}?"); right = personCell(s.who)
                wrong = people.filter { p -> sc.none { it.who == p && it.act == s.act && it.obj == s.obj && it.place == s.place } }.map { personCell(it) } }
            "first" -> { val f = sc[0]
                // the choices are things she did (or might have done), never bare objects
                prompt = T("${f.who.yue}最先做咗啲乜？", "What did the ${f.who.en} do first?"); right = deed(f)
                val later = sc.drop(1).map { deed(it) }.filter { it != right }
                wrong = later + acts.flatMap { a -> a.objects.map { o -> deed(Scene(f.who, a, o, a.places[0])) } }.filter { d -> sc.none { deed(it) == d } }.shuffled(rng) }
            else -> { val truth = rng.nextBoolean(); yesno = truth
                val shown = if (truth) s.place else places.filter { p -> p != s.place && sc.none { o -> o.who == s.who && o.act == s.act && o.obj == s.obj && o.place == p } }.pick(rng)
                prompt = T("${s.who.yue}喺${shown.yue}${s.act.yue}${s.obj.yue}，係咪？", "Did the ${s.who.en} ${s.act.verbEn} ${s.obj.en} in the ${shown.en}?"); right = if (truth) Gen.YES else Gen.NO; wrong = listOf(Gen.YES, Gen.NO) }
        }
        val picture = if (level == 1) Stim.Row(s.strip) else Stim.None
        if (yesno != null) return PickQ(Game.STORY, level, prompt, picture, listOf(Gen.YES, Gen.NO), listOf(if (yesno) 0 else 1), passage = passage, hidePassage = level >= 4)
        val (o, a) = uniq(right, wrong, n, rng)
        return PickQ(Game.STORY, level, prompt, picture, o, a, passage = passage, hidePassage = level >= 4, labels = true)
    }
}

/**
 * Describe a scene: the person says it, the carer (or the person) rates it. The ladder is feature prompts first (who, doing what,
 * to what, where: questions only, the person still finds the words), then "say it all in one sentence", then reveals of the words,
 * then the model sentence. Levels go up only on Got it with no hint; a reveal counts as heavy help.
 */
class DescribeEngine(
    lang: srh.core.Lang, startLevel: Int, val total: Int = 5, seed: Int = 1, clock: () -> Long = { 0L }, sessionId: String = "describe",
) : GameBase(Game.DESCRIBE, lang, startLevel, clock, sessionId) {
    private val rng = Random(seed)
    var scenes: List<Gen2.Scene> = emptyList(); private set
    var hints = 0; private set
    private var shownAt = clock()
    val sentence get() = joinText(scenes.map { it.sentence })
    private fun joinText(l: List<T>) = T(l.joinToString("") { it.yue }, l.joinToString(" ") { it.en })
    override val finished get() = stopped || (asked >= total && scenes.isEmpty())
    init { deal() }
    private fun deal() { scenes = Gen2.scenes(minOf(level, 4).let { if (it <= 1) 1 else it - 1 }.coerceAtLeast(1), rng); hints = 0; shownAt = clock() }
    /** The opening instruction, said when a scene appears. Past tense, like the model sentence (食咗 / ate). */
    val instruction get() = T("講吓發生咗咩事", "Tell me what happened")

    /** The feature prompts for the first scene, in ladder order. */
    val prompts: List<T> get() = scenes.firstOrNull()?.let { s -> listOf(
        T("邊個？", "Who is it?"), T("佢做咗乜嘢？", "What did they do?"),
        T("佢${s.act.yue}乜嘢？", "What did they ${s.act.verbEn}?"), T("喺邊度？", "Where were they?"),
        T("而家用一句講晒佢。", "Now say it all in one sentence.")) }.orEmpty()
    /** Steps after the prompts: 1 the words (who, what, where), 2 the whole sentence. */
    val reveals get() = (hints - prompts.size).coerceAtLeast(0)
    val maxHints get() = prompts.size + 2
    fun hint() { if (hints < maxHints) hints++ }
    fun rate(r: Rating) {
        result(r == Rating.GOT_IT, clock() - shownAt, ",\"rating\":\"$r\",\"prompts\":${minOf(hints, prompts.size)},\"reveals\":$reveals,\"scenes\":${scenes.size}",
            hints = hints, heavyHelp = reveals > 0)
        scenes = emptyList(); if (!finished) deal()
    }
    enum class Rating { GOT_IT, NEARLY, NOT_YET }
}
