package srh.games

import srh.core.Lang
import kotlin.random.Random

enum class Family { PICK, ORDER, PAIRS, SCAN, SEQ, WRITE, RATE }
enum class Currency { HKD, GBP }

/** Every activity. [domain] is for the carer's progress view only; the patient sees a picture and a short title. */
enum class Game(val emoji: String, val title: T, val domain: String, val family: Family, val blurb: String) {
    SCAN("🔍", T("搵嘢", "Find them"), "Attention", Family.SCAN, "Find every one of a picture among others, across the whole screen (left and right balanced)."),
    FAMILY("👪", T("認人", "Who is this"), "Memory (people)", Family.PICK, "Name the people in the carer's own photos (add a person with a photo in the word library, category family or people)."),
    SHOPPING("🛒", T("買餸記憶", "Shopping list"), "Memory", Family.PICK, "Look at a short shopping list, then pick out what was on it."),
    SEQUENCE("✨", T("跟住㩒", "Watch and tap"), "Memory", Family.SEQ, "Watch squares light up, then tap them in the same order."),
    PAIRS("🃏", T("記憶配對", "Memory pairs"), "Memory", Family.PAIRS, "Turn cards over and find the matching pairs."),
    PATTERN("🔷", T("跟住係乜", "What comes next"), "Patterns and reasoning", Family.PICK, "Complete a repeating pattern."),
    ODD("🧩", T("邊個唔同", "Odd one out"), "Patterns and reasoning", Family.PICK, "Find the one that is different."),
    CATEGORY("🗂️", T("揀一類", "Which one is"), "Semantic links", Family.PICK, "Pick the picture that belongs to a named group."),
    ANSWER("❓", T("答問題", "Answer questions"), "Reading and conversation", Family.PICK, "Answer everyday questions: yes or no first, then who, what, where, why, how and when (content pack questions)."),
    LINK("🔗", T("邊樣夾", "What goes with it"), "Semantic links", Family.PICK, "Pick what goes with a picture: use, place, pair or part."),
    WEB("🕸️", T("詞語網", "Word web"), "Semantic links", Family.PICK, "Build links around a word: what it is for, where it is, what goes with it."),
    ACTION("🏃", T("動作", "Actions"), "Language beyond nouns", Family.PICK, "Hear an action word and pick its picture."),
    YESNO("👍", T("係定唔係", "Yes or no"), "Language beyond nouns", Family.PICK, "Answer yes/no questions, from pictures to everyday facts."),
    FOLLOW("👆", T("跟指示", "Follow instructions"), "Language beyond nouns", Family.PICK, "Touch things in the order you are told: one, two or three steps."),
    SENTENCE("🧱", T("砌句子", "Build a sentence"), "Language beyond nouns", Family.ORDER, "Put word tiles in order to make a sentence."),
    SCRIPT("🎭", T("日常對話", "Everyday talk"), "Language beyond nouns", Family.PICK, "Choose what to say back in dim sum, shop, phone and clinic role-plays."),
    STEPS("📋", T("排步驟", "Put in order"), "Daily-life sequencing", Family.ORDER, "Put the steps of a daily routine in order (tea, bus, phone call)."),
    WRITE("✍️", T("寫字", "Writing"), "Writing", Family.WRITE, "Write words with a finger: trace, copy, then write from memory. Traditional Chinese (stroke by stroke) and English letters."),
    CART("📝", T("抄寫再默寫", "Copy and recall"), "Writing", Family.WRITE, "Copy a word three times from the model, write it from memory, then say it. Joins writing to naming, and gives a pen-and-paper self-cue."),
    PCA("👄", T("聲音拆解", "Sounds of the word"), "Semantic links", Family.PICK, "Phonological components analysis: which starts the same, which rhymes, how many beats, and (Cantonese) which has the same tone. Choose at levels 1-2, some said aloud from 3."),
    PACE("🤝", T("輪流估", "Get it across"), "Reading and conversation", Family.RATE, "Together only (PACE): take turns to get a hidden picture across by any means (say, gesture, draw, write, point); the other guesses. Rates whether the message got across, not the word."),
    ORIENT("📅", T("今日幾號", "Day and date"), "Orientation", Family.PICK, "Today's day, month, season and date, then calendar questions (yesterday, next Friday, in 10 days)."),
    CALC("🔢", T("數數", "Numbers"), "Number, money, time", Family.PICK, "Counting, adding and taking away, times tables and everyday number problems, generated without end."),
    STORY("📰", T("短故仔", "Read and answer"), "Reading and conversation", Family.PICK, "Short generated stories (one sentence up to a few) with who, what, where and what-came-first questions."),
    DESCRIBE("🗣️", T("講吓發生咩事", "Say what is happening"), "Reading and conversation", Family.RATE, "Look at a scene and say what is happening. The carer (or the person) rates it; hints reveal who, what, where."),
    CLOCK("🕒", T("睇鐘", "Read the clock"), "Number, money, time", Family.PICK, "Read an analogue clock."),
    MATCHCLOCK("⏰", T("邊個鐘", "Which clock"), "Number, money, time", Family.PICK, "Given a time in numbers, pick the clock that shows it."),
    MONEY("💰", T("數錢", "Count money"), "Number, money, time", Family.PICK, "Add up coins and notes (HKD or GBP, set by the carer)."),
    // Semantic therapy activities (core/srh/games/Facets.kt, data content/src/facets.txt). Principles: docs/semantic-therapy.md.
    DESCRIBE_IT("🧠", T("講吓呢樣嘢", "Tell me about it"), "Semantic links", Family.PICK, "Semantic feature analysis: what group, what for, where, what like, what with, which parts, then name it. Choose at levels 1-2, say it (rated) from 3."),
    FEATURES("🏷️", T("邊啲字啱", "Which words fit"), "Semantic links", Family.PICK, "Feature matching: is it ...? (yes/no) at level 1, then pick every word that goes with the picture among verified wrong ones."),
    WORDMATCH("🔤", T("邊個字", "Which word"), "Semantic links", Family.PICK, "Pick the picture's name among close words (its place, use, group, a sibling); a slip explains the exact difference (kitchen is where you find a wok)."),
    GROUP("🧺", T("邊啲同一類", "What belongs"), "Semantic links", Family.PICK, "Pick every member of a group among non-members, then name more members out loud."),
    TOGETHER("🔳", T("邊三樣啱", "Which go together"), "Semantic links", Family.PICK, "Pick the 3 that go best with the middle picture, then say why; reasons are shown on request."),
    VERBS("✋", T("邊個做乜", "Who does what"), "Language beyond nouns", Family.PICK, "Verb webs (VNeST style): who does it, to what, with what, where, then the action word."),
    MISSING("✏️", T("補字", "Missing letter"), "Writing", Family.PICK, "Fill the missing letter (English) or character (Cantonese) of a pictured word.");
    val maxLevel get() = when (this) { WRITE, ORIENT, CALC, STORY, PATTERN, ODD, CATEGORY, FOLLOW, CLOCK, MONEY, SCAN, PAIRS, SEQUENCE, LINK -> 6; else -> 4 }
    /** Needs the feature set (and, in Cantonese, the carer's permission for unchecked wording). */
    val usesFacets get() = this in setOf(DESCRIBE_IT, FEATURES, WORDMATCH, GROUP, TOGETHER, VERBS, MISSING)
    /** Section on the patient's games screen. */
    val section: Section get() = when (domain) {
        "Attention" -> Section.ATTENTION
        "Memory", "Memory (people)" -> Section.MEMORY
        "Patterns and reasoning" -> Section.PATTERNS
        "Semantic links" -> Section.WORDS
        "Language beyond nouns", "Writing", "Reading and conversation" -> Section.LANGUAGE
        "Orientation" -> Section.DAILY
        "Daily-life sequencing" -> Section.DAILY
        else -> Section.NUMBERS
    }
}

enum class Section(val title: T) {
    ATTENTION(T("留心", "Attention")), MEMORY(T("記憶", "Memory")), PATTERNS(T("圖案同推理", "Patterns and puzzles")),
    WORDS(T("詞語同意思", "Words and meaning")), LANGUAGE(T("語言", "Language")), DAILY(T("日常生活", "Daily life")), NUMBERS(T("數字、錢、時間", "Numbers, money, time")),
}

sealed interface Stim {
    object None : Stim
    /** A row of pictures; null is the gap. */
    class Row(val cells: List<Cell?>) : Stim
    /** One big picture; [label] false hides its word (when the word would give the answer away). */
    class Big(val cell: Cell, val label: Boolean = true) : Stim
    /** A picture with no label (the person has to supply the name). */
    class Photo(val cell: Cell) : Stim
    class Clock(val h: Int, val m: Int) : Stim
    /** A word web: the centre and the links the person has already made. */
    class Web(val center: Cell, val linked: List<Cell>, val label: Boolean = true) : Stim
    /** Rows of pictures kept apart (each group of a sum on its own row, so a row never splits a group). */
    class Rows(val rows: List<List<Cell>>) : Stim
    /** Someone says something. */
    class Bubble(val hero: String, val text: T) : Stim
    /** A picture with its word, one letter or character left out ("PI＿"). */
    class Gap(val cell: Cell, val shown: String) : Stim
}

/** One step of a hint ladder. Least to most: each tap gives the next, stronger step; near-reveals sit second to last. */
enum class HintKind { REPLAY, CLUE, COUNT, FEWER, SHOW_ONE, HIGHLIGHT, ANSWER }
class Hint(val kind: HintKind, val text: T? = null)
/** Name more out loud (generative naming); [model] is shown on request afterwards. */
class More(val ask: T, val model: T)

/** One question. [answer] lists the option indexes to tap, in order (usually one). */
class PickQ(
    val game: Game, val level: Int, val prompt: T, val stim: Stim, val options: List<Cell>, val answer: List<Int>,
    val say: T = prompt, val labels: Boolean = true,
    /** False when the answers can be tapped in any order (shopping list). */
    val ordered: Boolean = true,
    /** Shown first with a Ready button, then hidden (shopping list). */
    val study: List<Cell>? = null,
    /** A short text to read (stories). Hidden after Ready when [hidePassage]. */
    val passage: T? = null, val hidePassage: Boolean = false,
    /** Per option: why it fits or not (shown after the answer, and for a slip the exact difference). */
    val notes: List<T?> = emptyList(),
    /** The model reason, shown after the answer; with [askWhy] the person is first asked to say why (rated, never scored). */
    val why: T? = null, val askWhy: Boolean = false,
    /** Production tier: no options; the person says it, then rates (self or carer); [spoken] is the model shown on request. */
    val spoken: T? = null,
    val more: More? = null,
    /** The hint ladder; empty means the default for the game. */
    val hints: List<Hint> = emptyList(),
    /** Item key, so hint use can be followed per item. */
    val item: String = "",
    /** Said on the study screen before Ready (shopping list: "Remember the list"); [say] is the question after it. */
    val studySay: T? = null,
)

fun <X> List<X>.pick(rng: Random): X = this[rng.nextInt(size)]
private fun lv(level: Int, a: Int, b: Int, c: Int, d: Int, e: Int = d, f: Int = e) = when (level) { 1 -> a; 2 -> b; 3 -> c; 4 -> d; 5 -> e; else -> f }

/** A pattern question in plain form, so tests can check it. */
class PatternSpec(val full: List<Cell>, val gap: Int, val unit: Int, val options: List<Cell>, val answerIndex: Int)

object Gen {
    private val shapes = listOf("🔵", "⭐", "🔶", "🔷", "⚫", "🔺", "🔻", "💠", "🔸", "⬛").map { Cell(it) }
    private fun options(correct: List<Cell>, others: List<Cell>, rng: Random): Pair<List<Cell>, List<Int>> {
        val opts = (correct + others).shuffled(rng)
        return opts to correct.map { opts.indexOf(it) }
    }

    fun pattern(level: Int, rng: Random): PatternSpec {
        val pool = shapes.shuffled(rng)
        val unit: List<Cell> = when (level) {
            1 -> listOf(pool[0], pool[1])
            2 -> if (rng.nextBoolean()) listOf(pool[0], pool[0], pool[1]) else listOf(pool[0], pool[1], pool[1])
            3 -> listOf(pool[0], pool[1], pool[2])
            4 -> if (rng.nextBoolean()) listOf(pool[0], pool[1], pool[2], pool[3]) else listOf(pool[0], pool[0], pool[1], pool[1])
            5 -> listOf(pool[0], pool[1], pool[2], pool[3], pool[4])
            else -> if (rng.nextBoolean()) listOf(pool[0], pool[1], pool[2], pool[1], pool[3], pool[4]) else listOf(pool[0], pool[0], pool[1], pool[2], pool[2], pool[3])
        }
        val len = when (level) { 1 -> 6; 2 -> 7; 3 -> 8; 4 -> 9; 5 -> 11; else -> 13 }
        val full = List(len) { unit[it % unit.size] }
        val gap = when (level) { 1 -> len - 1; 2 -> if (rng.nextBoolean()) len - 1 else unit.size + rng.nextInt(len - unit.size); else -> rng.nextInt(len) }
        val correct = full[gap]
        val near = unit.filter { it != correct }.distinct().shuffled(rng)
        val far = shapes.filter { it !in unit }.shuffled(rng)
        val n = lv(level, 2, 3, 3, 4, 5, 6)
        val wrong = (near + far).take(n - 1)
        val (opts, ans) = options(listOf(correct), wrong, rng)
        return PatternSpec(full, gap, unit.size, opts, ans[0])
    }

    private fun far(rng: Random, not: Set<String>, n: Int) = Content.words.values.filter { it.key !in not && !it.key.startsWith("a_") && !it.key.startsWith("p_") }.shuffled(rng).take(n)

    fun make(game: Game, level: Int, rng: Random, cur: Currency, web: WebState, people: List<Cell> = emptyList(), today: Today = Today.DEFAULT, pack: PackContent? = null, fx: FacetCtx? = null): PickQ = when (game) {
        Game.DESCRIBE_IT -> retry { fx?.let { Facets.sfa(level, rng, it) } }
        Game.VERBS -> retry { fx?.let { Facets.sfa(level, rng, it, verbs = true) } }
        Game.FEATURES -> retry { fx?.let { Facets.featureMatch(level, rng, it) } }
        Game.WORDMATCH -> retry { fx?.let { Facets.wordMatch(level, rng, it) } }
        Game.GROUP -> retry { fx?.let { Facets.group(level, rng, it) } }
        Game.TOGETHER -> retry { fx?.let { Facets.together(level, rng, it) } }
        Game.MISSING -> retry { fx?.let { Facets.missing(level, rng, it) } }
        Game.PCA -> retry { pack?.let { p -> Pca.question(level, rng, fx?.lang ?: srh.core.Lang.EN, p.cells) } }
        Game.ODD -> (if (fx != null && level >= 2 && rng.nextBoolean()) Facets.odd(level, rng, fx) else null) ?: odd(level, rng)
        Game.PATTERN -> {
            val p = pattern(level, rng)
            PickQ(game, level, T("乜嘢啱放喺空位？", "What fits in the gap?"), Stim.Row(p.full.mapIndexed { i, c -> if (i == p.gap) null else c }), p.options, listOf(p.answerIndex), labels = false)
        }
        Game.CATEGORY -> category(level, rng)
        Game.LINK -> (if (pack != null && rng.nextInt(3) > 0) (pack.networkLink(level, rng) ?: pack.link(level, rng)) else null) ?: link(level, rng)
        Game.ANSWER -> pack?.answer(level, rng) ?: yesno(level, rng)
        Game.WEB -> webQ(level, rng, web)
        Game.ACTION -> action(level, rng)
        Game.YESNO -> yesno(level, rng)
        Game.FOLLOW -> follow(level, rng)
        Game.SCRIPT -> script(level, rng, pack, cur)
        Game.CLOCK -> clock(level, rng)
        Game.MATCHCLOCK -> matchClock(level, rng)
        Game.ORIENT -> Gen2.orient(level, rng, today, hk = cur == Currency.HKD)
        Game.CALC -> Gen2.calc(level, rng, cur)
        Game.STORY -> (if (pack != null && rng.nextBoolean()) pack.passageQuestion(level, rng) else null) ?: Gen2.story(level, rng)
        Game.FAMILY -> family(level, rng, people)
        Game.SHOPPING -> shopping(level, rng)
        Game.MONEY -> money(level, rng, cur)
        else -> error("not a pick game: $game")
    }

    private fun retry(f: () -> PickQ?): PickQ { repeat(20) { f()?.let { return it } }; error("no question could be made") }

    /** Dry run: can this game make a question now (right words in this language, a content pack, enough people)? Uses fresh state, so nothing is changed. */
    fun playable(game: Game, level: Int, pack: PackContent?, lang: Lang, allowUnchecked: Boolean = false, people: List<Cell> = emptyList(), cur: Currency = Currency.HKD): Boolean =
        (1..3).any { seed -> runCatching { make(game, level, Random(seed), cur, WebState(), people, Today.DEFAULT, pack, FacetCtx(lang, allowUnchecked)) }.isSuccess }

    /** Severe-impairment variant: one right answer and one other, nothing more to look at. Multi-step and any-order questions are left as they are. */
    fun gentle(q: PickQ, rng: Random): PickQ {
        if (q.answer.size != 1 || q.options.size <= 2 || q.study != null) return q
        val right = q.answer[0]; val other = q.options.indices.filter { it != right && q.options[it] != q.options[right] }.ifEmpty { return q }.pick(rng)
        val keep = listOf(right, other).shuffled(rng)
        // staged hints stay (a clue is still a clue); taking choices away means nothing with two left
        return PickQ(q.game, q.level, q.prompt, q.stim, keep.map { q.options[it] }, listOf(keep.indexOf(right)), q.say, q.labels, q.ordered, null, q.passage, q.hidePassage,
            notes = if (q.notes.isEmpty()) emptyList() else keep.map { q.notes.getOrNull(it) }, why = q.why, askWhy = q.askWhy, more = q.more,
            hints = q.hints.filter { it.kind != HintKind.FEWER }, item = q.item, studySay = q.studySay)
    }

    private val oddPrompt = T("邊個唔同？", "Which one is different?")
    private fun odd(level: Int, rng: Random): PickQ {
        val same: List<Cell>; val odd: Cell
        when (level) {
            1 -> { val s = shapes.shuffled(rng); same = List(3) { s[0] }; odd = Content.w(listOf("apple", "dog", "car", "key", "bed", "cup").pick(rng)) }
            2 -> { val (a, b) = listOf("🔵" to "⚫", "🔶" to "🔷", "⭐" to "🔺", "⚫" to "🔵").pick(rng); same = List(3) { Cell(a) }; odd = Cell(b) }
            else -> {
                val near = listOf("kitchen" to "house", "house" to "kitchen", "clothes" to "body", "body" to "clothes", "vehicle" to "tool", "tool" to "vehicle", "animal" to "fruit", "fruit" to "animal")
                val (c1, c2) = if (level == 3) Content.categories.shuffled(rng).let { it[0].key to it[1].key } else near.pick(rng)
                same = Content.categories.first { it.key == c1 }.members.shuffled(rng).take(if (level == 3) 3 else level.coerceAtMost(6)).map { Content.w(it) }
                odd = Content.w(Content.categories.first { it.key == c2 }.members.pick(rng))
            }
        }
        val all = same + odd; val order = all.indices.shuffled(rng)   // by position, because the repeated pictures are equal
        return PickQ(Game.ODD, level, oddPrompt, Stim.None, order.map { all[it] }, listOf(order.indexOf(all.size - 1)), labels = level >= 3)
    }

    private fun category(level: Int, rng: Random): PickQ {
        val cat = Content.categories.pick(rng)
        val target = cat.members.pick(rng)
        val n = lv(level, 2, 3, 4, 4, 5, 6)
        val others = Content.categories.filter { it !== cat }
        val wrong = if (level >= 3) {
            val near = listOf(cat.key to when (cat.key) { "kitchen" -> "house"; "house" -> "kitchen"; "clothes" -> "body"; "body" -> "clothes"; "vehicle" -> "tool"; "tool" -> "vehicle"; "animal" -> "fruit"; else -> "animal" })
            val nc = Content.categories.first { it.key == near.first().second }
            (nc.members.shuffled(rng).take(2) + others.filter { it !== nc }.map { it.members.pick(rng) }.shuffled(rng)).take(n - 1)
        } else others.shuffled(rng).map { it.members.pick(rng) }.take(n - 1)
        val (opts, ans) = options(listOf(Content.w(target)), wrong.map { Content.w(it) }, rng)
        return PickQ(Game.CATEGORY, level, T("邊樣係${cat.name.yue}？", "Touch the one that is ${cat.name.en}"), Stim.None, opts, ans)
    }

    /** Words that are also right for a cue, beyond its own link (a tree has leaves and flowers; a house has every room thing). */
    private val alsoFits = mapOf("tree" to setOf("leaf", "flower", "bird"), "house" to setOf("door", "bath", "toilet", "bed", "sofa", "lamp", "chair"),
        "fish" to setOf("sea", "boat"), "car" to setOf("road", "key"), "bus" to setOf("road", "station"), "train" to setOf("station"), "eye" to setOf("glasses"),
        "soap" to setOf("bath", "a_wash"), "cup" to setOf("a_drink", "plate", "bowl"), "spoon" to setOf("bowl", "fork", "knife", "plate", "a_eat"), "fork" to setOf("knife", "spoon", "plate", "a_eat"))
    private fun link(level: Int, rng: Random): PickQ {
        val l = Content.links.pick(rng)
        val used = setOf(l.cue, l.answer, l.near)
        val cueCat = Content.categoryOf(l.cue)?.key; val ansCat = Content.categoryOf(l.answer)?.key
        // a wrong option must not also fit: not in the cue's or the answer's group, not linked to the cue either way, not a part or partner of it
        fun clear(w: String) = w !in used && Content.categoryOf(w)?.key.let { it == null || (it != cueCat && it != ansCat) } && w !in alsoFits[l.cue].orEmpty() &&
            Content.links.none { (it.cue == l.cue && it.answer == w) || (it.cue == w && it.answer == l.cue) }
        val wrongFar = Content.links.map { it.answer }.distinct().filter { clear(it) }.shuffled(rng)
        val near = listOf(l.near).filter { n -> Content.categoryOf(n)?.key.let { k -> k == null || (k != cueCat && k != ansCat) } && n !in alsoFits[l.cue].orEmpty() }
        val wrong = (when (level) { 1 -> wrongFar.take(1); 2 -> near.ifEmpty { wrongFar.take(1) }; 3 -> near + wrongFar.take(1); else -> near + wrongFar.take(2) }).ifEmpty { wrongFar.take(1) }
        val prompt = when (l.kind) {
            "where" -> T("喺邊度搵到佢？", "Where would you find it?")
            "part of" -> T("邊樣係佢嘅一部分？", "What is part of it?")
            "function" -> T("佢用嚟做咩？", "What is it used with or for?")
            else -> T("邊個同佢最啱一齊？", "Which one goes with it best?")
        }
        val (opts, ans) = options(listOf(Content.w(l.answer)), wrong.distinct().map { Content.w(it) }, rng)
        return PickQ(Game.LINK, level, prompt, Stim.Big(Content.w(l.cue)), opts, ans)
    }

    /** Word webs go through three links per word. */
    class WebState { var item: Content.Web? = null; var step = 0; val linked = mutableListOf<Cell>() }
    private fun webQ(level: Int, rng: Random, st: WebState): PickQ {
        if (st.item == null || st.step >= 3) { st.item = Content.webs.pick(rng); st.step = 0; st.linked.clear() }
        val w = st.item!!
        val (key, prompt, pool) = when (st.step) {
            0 -> Triple(w.use, T("佢用嚟做咩？", "What do you do with it?"), w.useWrong)
            1 -> Triple(w.where, T("佢喺邊度？", "Where is it?"), w.whereWrong)
            else -> Triple(w.goes, T("邊個同佢一齊？", "What goes with it?"), w.goesWrong)
        }
        // level 4: as many choices as level 3, but pictures only (no words under them)
        val n = lv(level, 2, 3, 4, 4)
        val wrong = pool.filter { it != key }.shuffled(rng).take(n - 1)
        val (opts, ans) = options(listOf(Content.w(key)), wrong.map { Content.w(it) }, rng)
        val q = PickQ(Game.WEB, level, prompt, Stim.Web(Content.w(w.item), st.linked.toList()), opts, ans, labels = level < 4)
        st.linked += Content.w(key); st.step++
        return q
    }

    private fun action(level: Int, rng: Random): PickQ {
        val t = Content.actions.pick(rng)
        val n = lv(level, 2, 3, 4, 5)
        val wrong = Content.actions.filter { it != t }.shuffled(rng).take(n - 1)
        val c = Content.w(t)
        val (opts, ans) = options(listOf(c), wrong.map { Content.w(it) }, rng)
        return PickQ(Game.ACTION, level, T("邊個係「${c.yue}」？", "Which one is “${c.en}”?"), Stim.None, opts, ans, labels = false)
    }

    val YES = Cell("👍", "yes", "係", "yes"); val NO = Cell("👎", "no", "唔係", "no")
    /** "an apple", "a dog", but "rain", "the sun" and "grapes" (plural words take no article). */
    fun an(w: String) = when (w) { in Content.pluralWords, in Content.massWords -> w; in Content.theWords -> "the $w"; else -> if (w.first() in "aeiou") "an $w" else "a $w" }
    /** "Is this an apple?", "Is this rain?", "Are these grapes?" */
    fun isThis(w: String) = if (w in Content.pluralWords) "Are these $w?" else "Is this ${an(w)}?"
    private fun yesno(level: Int, rng: Random): PickQ {
        val yes = rng.nextBoolean()
        val q: Triple<Cell, T, Boolean> = when (level) {
            1 -> {
                val things = Content.words.values.filter { !it.key.startsWith("a_") && !it.key.startsWith("p_") }
                val t = things.pick(rng); val x = if (yes) t else things.filter { it != t }.pick(rng)
                Triple(t, T("呢個係唔係${x.yue}？", isThis(x.en)), yes)
            }
            2 -> {
                val cat = Content.categories.pick(rng); val t = Content.w(cat.members.pick(rng))
                val c = if (yes) cat else Content.categories.filter { it !== cat }.pick(rng)
                Triple(t, T("${t.yue}係唔係${c.name.yue}？", if (t.en in Content.pluralWords) "Are ${t.en} ${c.plural}?" else "Is ${an(t.en)} ${c.name.en}?"), yes)
            }
            else -> { val f = Content.facts.filter { it.level == level || (level == 4 && it.level == 3) }.pick(rng); Triple(Cell(f.glyph), f.q, f.yes) }
        }
        // levels 1-2 ask about the picture, so its word stays hidden (it would give the answer away)
        return PickQ(Game.YESNO, level, q.second, Stim.Big(q.first, label = level >= 3), listOf(YES, NO), listOf(if (q.third) 0 else 1))
    }

    private fun follow(level: Int, rng: Random): PickQ {
        val steps = lv(level, 1, 2, 3, 3, 4, 5); val n = lv(level, 4, 5, 6, 6, 8, 9)
        val pool: List<String> = if (level == 4) Content.categories.filter { it.members.size >= n }.pick(rng).members.shuffled(rng) else
            Content.categories.shuffled(rng).flatMap { it.members.shuffled(rng).take(2) }
        val chosen = pool.distinct().take(n).map { Content.w(it) }
        val seq = chosen.shuffled(rng).take(steps)
        val order = chosen.indices.shuffled(rng); val opts = order.map { chosen[it] }
        val ans = seq.map { opts.indexOf(it) }
        val en = "Touch " + seq.joinToString(", then ") { "the ${it.en}" }
        val yue = seq.joinToString("，跟住") { "㩒${it.yue}" }
        return PickQ(Game.FOLLOW, level, T(yue, en), Stim.None, opts, ans, labels = level < 4)
    }

    /** Replies that would fit almost anything said ("Yes, please", "Thank you"): never used as a wrong choice. */
    private fun generic(t: T): Boolean { val w = t.en.lowercase().trim().trimEnd('.', '!', '?').split(Regex("[ ,]+")).filter { it.isNotEmpty() }
        return w.size <= 3 && w.firstOrNull() in setOf("yes", "no", "ok", "okay", "thank", "thanks", "sure", "please", "fine", "sorry", "good", "all", "here") }
    private fun script(level: Int, rng: Random, pack: PackContent? = null, cur: Currency = Currency.HKD): PickQ {
        val exs = Content.exchanges + (pack?.exchanges(when (level) { 1 -> 1; 2 -> 2; else -> 3 }) ?: emptyList())
        val e0 = exs.pick(rng)
        val e = if (cur == Currency.GBP && "ten dollars" in e0.they.en) Content.Exchange(e0.hero, T(e0.they.yue.replace("十蚊", "十英鎊"), e0.they.en.replace("ten dollars", "ten pounds")), e0.ok, e0.near, e0.group) else e0
        // wrong replies come from other scenes only: a reply from the same conversation can also fit (audit: about one in four did)
        val other = exs.filter { it.group != e.group && it.ok.en != e.ok.en && it.ok.yue != e.ok.yue && !generic(it.ok) }.map { it.ok }.distinctBy { it.en }.shuffled(rng)
        val wrong = other.take(when (level) { 1 -> 1; 2, 3 -> 2; else -> 3 })
        // script training: from level 3 the reply is often said, not chosen (rated by the person or carer, model on request)
        if (level >= 3 && rng.nextBoolean()) return PickQ(Game.SCRIPT, level, T("你點樣答佢？講出嚟。", "What would you say back? Say it."), Stim.Bubble(e.hero, e.they), emptyList(), emptyList(), say = e.they, spoken = e.ok, item = e.ok.en)
        val all = (listOf(e.ok) + wrong).map { Cell("", it.en, it.yue) }
        val order = all.indices.shuffled(rng)
        // staged cues: the start of the reply (only when that does not give a short reply away), fewer choices, the reply lit, then shown
        val words = e.ok.en.split(" ")
        val firstWords = if (e.ok.yue.length >= 4 && words.size >= 3) T(e.ok.yue.take(if (e.ok.yue.length >= 6) 2 else 1) + "…", words.first() + " …") else null
        return PickQ(Game.SCRIPT, level, T("你點樣答佢？", "What would you say back?"), Stim.Bubble(e.hero, e.they), order.map { all[it] }, listOf(order.indexOf(0)), say = e.they, item = e.ok.en,
            hints = listOfNotNull(firstWords?.let { Hint(HintKind.CLUE, it) }, Hint(HintKind.FEWER), Hint(HintKind.HIGHLIGHT), Hint(HintKind.ANSWER)))
    }

    private fun fmtTime(h: Int, m: Int) = "$h:${m.toString().padStart(2, '0')}"
    private class ClockSpec(val h: Int, val m: Int, val right: String, val wrong: List<String>)
    private fun clockSpec(level: Int, rng: Random): ClockSpec {
        val h = 1 + rng.nextInt(12)
        // steps get finer as the level rises: hours, halves, quarters, five minutes, then any minute
        val m = when (level) { 1 -> 0; 2 -> listOf(0, 30).pick(rng); 3 -> listOf(0, 15, 30, 45).pick(rng); 4 -> 5 * rng.nextInt(12); else -> rng.nextInt(60) }
        val right = fmtTime(h, m)
        val cands = linkedSetOf<String>()
        fun add(hh: Int, mm: Int) { cands += fmtTime(((hh + 11) % 12) + 1, mm) }
        add(h + 1, m); add(h - 1, m)
        if (level >= 2) { add(h, if (m == 30) 0 else 30) }
        if (level >= 3) { add(m / 5 + if (m == 0) 12 else 0, h * 5 % 60) }   // hands swapped: the classic confusion
        if (level >= 4) { add(h, (m + 5) % 60); add(h, (m + 55) % 60) }
        if (level >= 6) { add(h, (m + 1) % 60); add(h, (m + 59) % 60); add(h, (m + 2) % 60) }
        cands.remove(right)
        return ClockSpec(h, m, right, cands.toList().take(lv(level, 3, 3, 4, 4, 4, 5) - 1))
    }
    private fun clock(level: Int, rng: Random): PickQ {
        val c = clockSpec(level, rng)
        val (opts, ans) = options(listOf(Cell(c.right, c.right, c.right)), c.wrong.map { Cell(it, it, it) }, rng)
        return PickQ(Game.CLOCK, level, T("幾點鐘？", "What time is it?"), Stim.Clock(c.h, c.m), opts, ans)
    }
    /** Clock faces as options are written "clock:H:MM"; the Android side draws them. */
    private fun matchClock(level: Int, rng: Random): PickQ {
        val c = clockSpec(level, rng)
        val (opts, ans) = options(listOf(Cell("clock:${c.right}")), c.wrong.map { Cell("clock:$it") }, rng)
        return PickQ(Game.MATCHCLOCK, level, T("邊個鐘係${c.right}？", "Which clock shows ${c.right}?"), Stim.Big(Cell(c.right, c.right, c.right)), opts, ans, labels = false)
    }

    private val shopPool = Content.categories.first { it.key == "fruit" }.members + listOf("carrot", "egg", "chicken", "fish")
    private fun shopping(level: Int, rng: Random): PickQ {
        val n = lv(level, 2, 3, 4, 5); val total = lv(level, 4, 6, 8, 9)
        val picked = shopPool.shuffled(rng).take(total); val want = picked.take(n)
        val all = picked.map { Content.w(it) }; val order = all.indices.shuffled(rng)
        val opts = order.map { all[it] }
        return PickQ(Game.SHOPPING, level, T("張單有啲乜？", "What was on the list?"), Stim.None, opts, want.indices.map { order.indexOf(it) },
            ordered = false, study = want.map { Content.w(it) }, studySay = T("記住張單", "Remember the list"))
    }

    /** People from the carer's own photos. Level 1 to 3: photo to name; from level 2 every other question is name to photo. */
    private fun family(level: Int, rng: Random, people: List<Cell>): PickQ {
        require(people.size >= 2) { "need at least two people" }
        val target = people.pick(rng); val n = minOf(people.size, lv(level, 2, 3, 4, 4))
        val others = people.filter { it != target }.shuffled(rng).take(n - 1)
        val reverse = level >= 2 && rng.nextBoolean()
        return if (!reverse) {
            val names = (listOf(target) + others).map { Cell("", it.en, it.yue, it.key) }
            val (opts, ans) = options(listOf(names[0]), names.drop(1), rng)
            PickQ(Game.FAMILY, level, T("佢係邊個？", "Who is this?"), Stim.Photo(target), opts, ans)
        } else {
            val (opts, ans) = options(listOf(target), others, rng)
            PickQ(Game.FAMILY, level, T("邊個係${target.yue}？", "Which one is ${target.en}?"), Stim.None, opts, ans, labels = false)
        }
    }

    /** Coins are drawn round, notes as rectangles (HK: up to $10 is a coin; UK: up to £2). */
    fun isCoin(c: Currency, v: Int) = if (c == Currency.HKD) v <= 1000 else v <= 200
    fun denominations(c: Currency) = if (c == Currency.HKD) listOf(100, 200, 500, 1000, 2000, 5000) else listOf(10, 20, 50, 100, 200, 500, 1000)
    fun fmt(c: Currency, v: Int): String = if (c == Currency.HKD) "$${v / 100}" else if (v < 100) "${v}p" else if (v % 100 == 0) "£${v / 100}" else "£${v / 100}.${(v % 100).toString().padStart(2, '0')}"
    /** The coins shown and the right total, for tests. */
    fun moneySum(coins: List<Int>) = coins.sum()
    private fun money(level: Int, rng: Random, cur: Currency): PickQ {
        val d = denominations(cur)
        val count = level
        val small = if (level <= 2) d.take(4) else d
        val coins = List(count) { small.pick(rng) }.sortedDescending()
        val sum = coins.sum()
        val cands = linkedSetOf<Int>()
        coins.forEach { if (sum - it > 0) cands += sum - it }
        cands += sum + d.first(); cands += sum + coins.first(); if (sum > d.first()) cands += sum - d.first()
        cands.remove(sum)
        val n = lv(level, 3, 3, 4, 4, 5, 5)
        val wrong = cands.toList().filter { it > 0 }.shuffled(rng).take(n - 1).toMutableList()
        var k = 1; while (wrong.size < n - 1) { val v = sum + k * d.first(); if (v != sum && v !in wrong) wrong += v; k++ }
        val (opts, ans) = options(listOf(Cell(fmt(cur, sum), fmt(cur, sum), fmt(cur, sum))), wrong.map { Cell(fmt(cur, it), fmt(cur, it), fmt(cur, it)) }, rng)
        val prompt = if (count == 1) T("呢個值幾多錢？", "What is this worth?") else T("一共幾多錢？", "How much is it altogether?")
        // key "coin:V" or "note:V" lets the screen draw a coin or a note with the amount on it
        return PickQ(Game.MONEY, level, prompt, Stim.Row(coins.map { Cell(fmt(cur, it), fmt(cur, it), fmt(cur, it), (if (isCoin(cur, it)) "coin:" else "note:") + it) }), opts, ans)
    }
}
