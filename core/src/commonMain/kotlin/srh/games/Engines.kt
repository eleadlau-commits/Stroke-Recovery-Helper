package srh.games

import srh.core.Lang
import kotlin.random.Random

/** What a tap did. Nothing here is ever shown as "wrong": a MISS reveals the answer and moves on. */
enum class Tap { STEP, RIGHT, MISS }

private fun esc(s: String) = s.replace("\\", " ").replace("\"", " ")

/** Shared bookkeeping: level, streaks, JSON-lines events in the app's append-only log. */
abstract class GameBase(val game: Game, val lang: Lang, startLevel: Int, protected val clock: () -> Long, val sessionId: String) {
    var level = startLevel.coerceIn(1, game.maxLevel); protected set
    private var right = 0; private var miss = 0
    protected val events = mutableListOf<String>()
    private var drained = 0
    private var closed = false
    var stopped = false; private set
    var asked = 0; protected set
    var correct = 0; protected set
    open val finished get() = stopped
    fun stop() { stopped = true }
    /**
     * Record one result and adapt: three unaided successes in a row go up a level; two misses (or two answers that needed one of the
     * last two hint steps) in a row go down one. A success with an early hint neither raises nor lowers the level.
     */
    protected fun result(ok: Boolean, latencyMs: Long, extra: String = "", hints: Int = 0, heavyHelp: Boolean = false) {
        events += "{\"type\":\"game\",\"session\":\"${esc(sessionId)}\",\"at\":${clock()},\"concept\":\"${game.name}\",\"lang\":\"$lang\",\"game\":\"${game.name}\",\"level\":$level,\"correct\":$ok,\"latencyMs\":$latencyMs,\"hints\":$hints$extra}"
        asked++; if (ok) correct++
        when {
            ok && hints == 0 -> { right++; miss = 0; if (right >= 3 && level < game.maxLevel) { level++; right = 0 } }
            ok && !heavyHelp -> {}
            else -> { miss++; right = 0; if (miss >= 2 && level > 1) { level--; miss = 0 } }
        }
    }
    /** A spoken answer rated by the person or the carer. Logged as a rating, never as accuracy, and never moves the level. */
    fun rated(rating: String, rater: String, what: String) {
        events += "{\"type\":\"gamerated\",\"session\":\"${esc(sessionId)}\",\"at\":${clock()},\"concept\":\"${game.name}\",\"lang\":\"$lang\",\"game\":\"${game.name}\",\"level\":$level,\"what\":\"${esc(what)}\",\"rating\":\"${esc(rating)}\",\"rater\":\"${esc(rater)}\"}"
    }
    /** Generative naming: how many more the person named (counted by taps). */
    fun named(count: Int, rater: String) {
        events += "{\"type\":\"gamerated\",\"session\":\"${esc(sessionId)}\",\"at\":${clock()},\"concept\":\"${game.name}\",\"lang\":\"$lang\",\"game\":\"${game.name}\",\"level\":$level,\"what\":\"more\",\"count\":$count,\"rater\":\"${esc(rater)}\"}"
    }
    /** Called when leaving: records the level to resume from. Safe to call twice. */
    fun close() {
        if (closed) return; closed = true
        if (asked > 0) events += "{\"type\":\"gamelevel\",\"session\":\"${esc(sessionId)}\",\"at\":${clock()},\"concept\":\"${game.name}\",\"lang\":\"$lang\",\"game\":\"${game.name}\",\"level\":$level,\"asked\":$asked,\"correct\":$correct}"
    }
    fun drainLog(): List<String> = events.drop(drained).also { drained = events.size }
}

/** Pick-the-right-picture games: pattern, odd one out, categories, links, webs, actions, yes/no, instructions, role-plays, clock, money. */
class PickEngine(
    game: Game, lang: Lang, startLevel: Int, val total: Int = 10, seed: Int = 1, clock: () -> Long = { 0L }, sessionId: String = "pick",
    private val currency: Currency = Currency.HKD, private val people: List<Cell> = emptyList(), private val today: Today = Today.DEFAULT, private val gentle: Boolean = false, private val pack: PackContent? = null,
    private val fx: FacetCtx? = null,
    /** Most-to-least: each question starts fully helped and the help fades as answers come right (errorless; default for memory games). */
    val mostToLeast: Boolean = false,
) : GameBase(game, lang, startLevel, clock, sessionId) {
    init { require(game.family == Family.PICK) }
    private val rng = Random(seed)
    private val web = Gen.WebState()
    private var cur: PickQ? = null
    private var shownAt = clock()
    private var step = 0
    private val recent = ArrayDeque<String>()
    /** Option indexes tapped correctly so far in a multi-step question. */
    val done = mutableListOf<Int>()
    /** After a miss: the option indexes to show as the answer. Cleared by [next]. */
    var reveal: List<Int>? = null; private set
    override val finished get() = stopped || (asked >= total && cur == null && reveal == null)

    /** True when no question could be made at all (for example no words in this language): the screen says so kindly instead of crashing. */
    var unavailable = false; private set
    private fun draw(): PickQ? {
        repeat(4) { runCatching { return Gen.make(game, level, rng, currency, web, people, today, pack, fx).let { if (gentle) Gen.gentle(it, rng) else it } } }
        // nothing at this level: try the easier levels before giving up
        for (l in level - 1 downTo 1) runCatching { return Gen.make(game, l, rng, currency, web, people, today, pack, fx).let { if (gentle) Gen.gentle(it, rng) else it } }
        return null
    }

    fun current(): PickQ? {
        if (finished) return null
        cur?.let { return it }
        var q = draw() ?: run { unavailable = asked == 0; stop(); return null }
        var tries = 0
        // multi-step describing and word webs keep one item across several questions, so they are never re-drawn for variety (a re-draw would skip a step)
        while (game != Game.DESCRIBE_IT && game != Game.VERBS && game != Game.WEB && tries++ < 6 && sig(q) in recent) q = draw() ?: break
        recent.addLast(sig(q)); if (recent.size > 4) recent.removeFirst()
        cur = q; step = 0; done.clear(); shownAt = clock(); hidden.clear(); lit.clear(); clue = null; hintStep = 0; helped = 0; heavyUsed = false; pre = 0; given.clear()
        // most-to-least: start helped. These steps are not the person's request, so they never count as help; a replay is skipped (the question is read out anyway).
        if (mostToLeast && q.spoken == null) { while (pre < fadeFrom && hintStep < ladder.size - 1) { if (step(preApplied = true) == null) break; pre++ } }
        return q
    }

    // ---- hints
    /** The ladder for the current question (the game's own, or the default). Cognitive games keep three steps. */
    val ladder: List<Hint> get() = cur?.let { q ->
        q.hints.ifEmpty {
            if (q.answer.size > 1) listOf(Hint(HintKind.FEWER), Hint(HintKind.SHOW_ONE), Hint(HintKind.ANSWER))
            else if (q.options.size <= 2) listOf(Hint(HintKind.REPLAY), Hint(HintKind.ANSWER))
            else listOf(Hint(HintKind.FEWER), Hint(HintKind.HIGHLIGHT), Hint(HintKind.ANSWER))
        }
    } ?: emptyList()
    var hintStep = 0; private set
    /** Options taken away by a "fewer" hint (logged: fewer choices raise the chance of a lucky tap). */
    val hidden = mutableSetOf<Int>()
    /** Options lit by a hint. */
    val lit = mutableSetOf<Int>()
    /** Text of the last clue or count hint, to show. */
    var clue: T? = null; private set
    private var fadeFrom = if (mostToLeast) 2 else 0
    /** Hints the person (or carer) asked for that did something; pre-applied most-to-least steps are not counted. */
    private var helped = 0
    private var heavyUsed = false
    private var pre = 0
    /** The hint steps the person (or carer) was actually given on this question, in order; logged as "hintKinds". */
    private val given = mutableListOf<String>()
    private fun hk() = if (given.isEmpty()) "" else ",\"hintKinds\":[" + given.joinToString(",") { "\"$it\"" } + "]"
    /**
     * Next step of the ladder; returns it so the screen can replay audio etc. ANSWER reveals (logged as helped, not as a success).
     * A step that has nothing to give for this question (a clue with no text, nothing left to point at, too few wrong choices to take away)
     * is skipped, so the next step with something to show comes straight away; ANSWER is always there at the end.
     */
    fun hint(): Hint? { current() ?: return null; return step(preApplied = false) }
    private fun step(preApplied: Boolean): Hint? {
        val q = cur ?: return null
        if (reveal != null) return null
        while (hintStep < ladder.size) {
            val h = ladder[hintStep++]
            val wrong = q.options.indices.filter { it !in q.answer && it !in hidden }
            when (h.kind) {
                HintKind.CLUE, HintKind.COUNT -> if (h.text == null || (h.text.en.isBlank() && h.text.yue.isBlank())) continue else clue = h.text
                // taking away choices only helps when there are at least two wrong ones left; otherwise skip the step (it would do nothing but count)
                HintKind.FEWER -> if (wrong.size < 2) continue else hidden += wrong.shuffled(rng).take(wrong.size / 2)
                HintKind.SHOW_ONE -> q.answer.firstOrNull { it !in done && it !in lit }?.let { lit += it } ?: continue
                HintKind.HIGHLIGHT -> q.answer.filter { it !in done && it !in lit }.ifEmpty { null }?.let { lit += it } ?: continue
                HintKind.ANSWER -> {
                    if (preApplied) { hintStep--; return null }
                    helped++; heavyUsed = true; given += h.kind.name
                    result(false, clock() - shownAt, ",\"steps\":${q.answer.size},\"fewer\":${hidden.size},\"prehints\":$pre" + hk() + (if (q.item.isNotEmpty()) ",\"item\":\"${esc(q.item)}\"" else ""), hints = helped, heavyHelp = true); reveal = q.answer; fadeFrom = (fadeFrom + 1).coerceAtMost(ladder.size - 1)
                    return h
                }
                HintKind.REPLAY -> if (preApplied) continue
            }
            if (!preApplied) { helped++; given += h.kind.name; if (h.kind in HEAVY) heavyUsed = true }
            return h
        }
        return null
    }
    /** Help counts as heavy when it pointed at the answer (lit it, showed one, or gave it), whatever its place on the ladder. */
    private val HEAVY = setOf(HintKind.HIGHLIGHT, HintKind.SHOW_ONE, HintKind.ANSWER)
    private fun sig(q: PickQ) = q.prompt.en + "|" + q.options.joinToString("") { it.glyph + it.en }

    fun answer(i: Int): Tap {
        val q = current() ?: return Tap.MISS
        if (reveal != null || i in done) return Tap.STEP
        val hit = if (q.ordered) i == q.answer[step] else i in q.answer
        if (hit) {
            done += i; step++
            if (step == q.answer.size) {
                result(true, clock() - shownAt, ",\"steps\":${q.answer.size},\"fewer\":${hidden.size},\"prehints\":$pre" + hk() + (if (q.item.isNotEmpty()) ",\"item\":\"${esc(q.item)}\"" else ""), hints = helped, heavyHelp = heavyUsed)
                if (mostToLeast && fadeFrom > 0 && helped == 0) fadeFrom--
                return Tap.RIGHT
            }
            return Tap.STEP
        }
        lastWrong = i
        result(false, clock() - shownAt, ",\"steps\":${q.answer.size},\"fewer\":${hidden.size},\"prehints\":$pre" + hk() + (if (q.item.isNotEmpty()) ",\"item\":\"${esc(q.item)}\"" else ""), hints = helped)
        if (mostToLeast) fadeFrom = (fadeFrom + 1).coerceAtMost(ladder.size - 1)
        reveal = q.answer; return Tap.MISS
    }
    /** The option tapped by mistake, for its explanation. */
    var lastWrong: Int? = null; private set
    /**
     * Production tier: the person said it; [rating] is GOT, NEAR or NOT (self or carer). Logged as a rating. A NOT also counts as a miss for the
     * level, so a spoken-only level can ease when it is too hard; GOT and NEAR never raise it (they are not checked by the app).
     */
    fun rate(rating: String, rater: String) {
        val q = current() ?: return
        rated(rating, rater, if (q.spoken != null) "say" else "why")
        if (rating.startsWith("NOT")) result(false, clock() - shownAt, ",\"rated\":true" + (if (q.item.isNotEmpty()) ",\"item\":\"${esc(q.item)}\"" else "")) else asked++
        cur = null; reveal = null; step = 0; done.clear(); lastWrong = null
    }
    /** After a question with a "say why" or "name more" step, the screen calls this instead of [next] (the result is already logged). */
    fun finishRated(rating: String, rater: String) { rated(rating, rater, "why"); next() }
    /** True when the question was answered correctly and the screen can move on. */
    val answeredRight get() = cur.let { it != null && it.answer.isNotEmpty() && done.size == it.answer.size }
    fun next() { cur = null; reveal = null; step = 0; done.clear(); lastWrong = null }
}

/**
 * One order question. [tokens] in the main right order; [alts] other orders that are just as right (今日我喺屋企 / 我今日喺屋企), each a
 * rearrangement of the same tiles. [pictures] false shows the tiles as words only (the hardest routine level).
 */
class OrderQ(val title: T, val hero: String, val tokens: List<Cell>, val say: T = title, val alts: List<List<Cell>> = emptyList(), val pictures: Boolean = true) {
    val orders: List<List<Cell>> get() = listOf(tokens) + alts.filter { it.size == tokens.size && it.groupingBy { c -> c }.eachCount() == tokens.groupingBy { c -> c }.eachCount() }
}

/** Put tiles in order: daily routines and sentences. A wrong tile just springs back; "show me" lights the next one. */
class OrderEngine(
    game: Game, lang: Lang, startLevel: Int, val total: Int = 5, seed: Int = 1, clock: () -> Long = { 0L }, sessionId: String = "order", private val pack: PackContent? = null,
) : GameBase(game, lang, startLevel, clock, sessionId) {
    init { require(game.family == Family.ORDER) }
    private val rng = Random(seed)
    private var cur: OrderQ? = null
    private var shown = emptyList<Int>()
    private var shownAt = clock()
    private var slips = 0
    private var last: String? = null
    /** Token indexes in the order the person placed them. Equal tiles (the same character twice) are interchangeable. */
    val placed = mutableListOf<Int>()
    /** True right after a tile that did not fit, so the screen can say "try another" gently. Cleared by the next right tile. */
    var slipped = false; private set
    override val finished get() = stopped || (asked >= total && cur == null)

    fun current(): OrderQ? {
        if (finished) return null
        cur?.let { return it }
        val q = make()
        cur = q; placed.clear(); slips = 0; slipped = false; shownAt = clock()
        var order = q.tokens.indices.shuffled(rng); var t = 0
        while (t++ < 20 && q.orders.any { o -> order.map { q.tokens[it] } == o }) order = q.tokens.indices.shuffled(rng)
        shown = order
        return q
    }
    /** Tiles in the order they appear on screen; each entry is an index into the question's tokens. */
    val tiles: List<Int> get() { current(); return shown }

    private fun make(): OrderQ {
        if (game == Game.STEPS) {
            val want = when (level) { 1 -> 3; 2 -> 4; else -> 5 }
            val pool = Content.routines.filter { it.key != last }
            val r = (pool.filter { it.steps.size == want }.ifEmpty { pool.filter { it.steps.size <= want }.ifEmpty { pool } }).pick(rng)
            last = r.key
            // said when it is done: the steps in order, not the title again
            val steps = T(r.steps.joinToString("，") { it.yue }, r.steps.joinToString(", ") { it.en }.replaceFirstChar { it.uppercase() } + ".")
            return OrderQ(T("${r.title.yue}：排好步驟", "${r.title.en}: put the steps in order"), r.hero, r.steps, steps, pictures = level < 4)
        }
        val own = Content.sentences + (pack?.buildable(level.coerceAtMost(4), lang) ?: emptyList())
        val pool = own.filter { it.level == level }.ifEmpty { own.filter { it.level <= level } }.filter { it.hero != last || it.hero == "💬" }.ifEmpty { own }
        val s = pool.pick(rng); last = s.hero
        val yue = lang == Lang.YUE
        val toks = (if (yue) s.yue else s.en).map { Cell("", it, it) }
        // other right orders, matched to the tiles ignoring capitals ("Today I am at home" uses the tile "today")
        val alts = (if (yue) s.altYue else s.altEn).mapNotNull { o -> val left = toks.toMutableList(); o.map { w -> left.removeAt(left.indexOfFirst { it.en.equals(w, ignoreCase = true) }.takeIf { it >= 0 } ?: return@mapNotNull null) } }
        return OrderQ(T("砌好個句子", "Build the sentence"), s.hero, toks, T(s.yue.joinToString(""), s.en.joinToString(" ")), alts)
    }

    val complete get() = cur != null && placed.size == cur!!.tokens.size
    /** Accepted orders that still fit what is placed so far. */
    private fun fitting(q: OrderQ): List<List<Cell>> { val sofar = placed.map { q.tokens[it] }; return q.orders.filter { it.take(sofar.size) == sofar } }
    /** Tap the tile at screen position [pos]. Returns true if it fits next (and is now placed): any tile with the same word counts. */
    fun tap(pos: Int): Boolean {
        val q = current() ?: return false
        if (complete) return false
        val tok = shown[pos]
        if (tok in placed) return false
        if (fitting(q).any { it[placed.size] == q.tokens[tok] }) {
            placed += tok; slipped = false
            if (complete) { result(slips <= 1, clock() - shownAt, ",\"slips\":$slips"); }
            return true
        }
        slips++; slipped = true
        return false
    }
    fun undo() { if (placed.isNotEmpty() && !complete) placed.removeLast() }
    /** Screen position of a tile that goes next. */
    fun hint(): Int? {
        val q = current() ?: return null; if (complete) return null; slips++
        val want = fitting(q).firstOrNull()?.get(placed.size) ?: return null
        return shown.indices.firstOrNull { p -> shown[p] !in placed && q.tokens[shown[p]] == want }
    }
    fun next() { cur = null; placed.clear(); slipped = false }
}

/** Memory pairs: turn over two cards at a time. Mismatches turn back; the count of turns only steers the level. */
class PairsEngine(
    lang: Lang, startLevel: Int, val rounds: Int = 2, seed: Int = 1, clock: () -> Long = { 0L }, sessionId: String = "pairs",
) : GameBase(Game.PAIRS, lang, startLevel, clock, sessionId) {
    private val rng = Random(seed)
    var cards: List<Cell> = emptyList(); private set
    val faceUp = mutableSetOf<Int>()
    val matched = mutableSetOf<Int>()
    private var first = -1
    private var turns = 0
    private var startedAt = clock()
    val pairs get() = when (level) { 1 -> 3; 2 -> 4; 3 -> 6; 4 -> 8; 5 -> 10; else -> 12 }
    /** Columns: 3 for six cards, 4 up to sixteen, 5 beyond, so even twelve pairs fit a small phone without clipping. */
    val cols get() = if (cards.size <= 6) 3 else if (cards.size <= 16) 4 else 5
    /** Pictures that are hard to tell apart at a glance; a round never deals two from the same set. */
    private val lookAlike = listOf(setOf("train", "station", "bus"), setOf("hospital", "school", "house"), setOf("fire", "firetruck"), setOf("plate", "bowl"),
        setOf("sun", "star"), setOf("tree", "leaf", "flower"), setOf("orange", "apple"), setOf("car", "ambulance", "firetruck"))
    /** At the lowest level the cards are shown for a moment first, so the first minute is a win. */
    val peekFirst get() = level == 1
    private var roundsDone = 0
    override val finished get() = stopped || (roundsDone >= rounds)
    init { deal() }

    private fun deal() {
        val pool = mutableListOf<Cell>()
        for (w in Content.words.values.filter { !it.key.startsWith("a_") && !it.key.startsWith("p_") }.shuffled(rng)) {
            if (pool.size == pairs) break
            if (pool.none { p -> lookAlike.any { p.key in it && w.key in it } }) pool += w
        }
        cards = (pool + pool).shuffled(rng); faceUp.clear(); matched.clear(); first = -1; turns = 0; startedAt = clock()
    }
    val roundComplete get() = matched.size == cards.size

    /** Returns MATCH when a pair was made, MISMATCH when two cards need turning back (call [turnBack]), otherwise FIRST/IGNORED. */
    enum class Flip { FIRST, MATCH, MISMATCH, IGNORED }
    fun flip(i: Int): Flip {
        if (finished || roundComplete || i in matched || i in faceUp) return Flip.IGNORED
        if (pendingBack.isNotEmpty()) return Flip.IGNORED
        faceUp += i
        if (first < 0) { first = i; return Flip.FIRST }
        turns++
        val a = first; first = -1
        return if (cards[a] == cards[i]) { matched += a; matched += i; Flip.MATCH } else { pendingBack = listOf(a, i); Flip.MISMATCH }
    }
    private var pendingBack: List<Int> = emptyList()
    val needsTurnBack get() = pendingBack.isNotEmpty()
    fun turnBack() { pendingBack.forEach { faceUp -= it }; pendingBack = emptyList() }
    /** Call when the round is complete: logs it, adapts, and deals the next round. */
    fun nextRound() {
        if (!roundComplete) return
        val ok = turns <= pairs * 2
        result(ok, clock() - startedAt, ",\"pairs\":$pairs,\"turns\":$turns")
        roundsDone++
        if (!finished) deal()
    }
}

/** Find every one of a picture among others. Targets are spread evenly over the left and right halves, always including both edge columns. */
class ScanEngine(
    lang: Lang, startLevel: Int, val rounds: Int = 3, seed: Int = 1, clock: () -> Long = { 0L }, sessionId: String = "scan",
) : GameBase(Game.SCAN, lang, startLevel, clock, sessionId) {
    private val rng = Random(seed)
    class Kit(val target: String, val easy: List<String>, val similar: List<String>)
    private val sets = listOf(
        Kit("🍎", listOf("🐟", "🚗", "⭐", "🔑", "🐱"), listOf("🍅", "🍒", "🍓", "🌶️")),
        Kit("⭐", listOf("🐱", "🍞", "🚌", "🔑"), listOf("🌙", "☀️", "🔶", "🌼")),
        Kit("🐱", listOf("🍎", "🚗", "🔑", "🍞"), listOf("🐶", "🐰", "🐭", "🐷")),
        Kit("🔑", listOf("🍎", "🐟", "🚌", "🐱"), listOf("🔨", "🔒", "🔧", "✂️")),
    )
    var cols = 3; var rows = 4; private set
    var glyphs: List<String> = emptyList(); private set
    var isTarget: List<Boolean> = emptyList(); private set
    var targetGlyph = ""; private set
    val found = mutableSetOf<Int>()
    private val foundAt = mutableMapOf<Int, Long>()
    private var slips = 0
    private var startedAt = clock()
    private var roundsDone = 0
    val targetCount get() = isTarget.count { it }
    val roundComplete get() = found.size == targetCount
    override val finished get() = stopped || roundsDone >= rounds
    init { deal() }
    fun colOf(i: Int) = i % cols

    private fun deal() {
        // at most 5 columns and 8 rows, so every tile stays 48 dp or more on a 360 x 640 dp phone
        val (c, r, n) = when (level) { 1 -> Triple(3, 4, 3); 2 -> Triple(4, 5, 4); 3 -> Triple(4, 6, 5); 4 -> Triple(5, 6, 6); 5 -> Triple(5, 7, 8); else -> Triple(5, 8, 10) }
        cols = c; rows = r
        val s = sets.pick(rng); targetGlyph = s.target
        val pool = if (level >= 3) s.similar else s.easy
        val total = c * r
        val hits = mutableSetOf<Int>()
        // both edge columns first, then alternate halves (the first of an odd count alternates by round parity)
        val left = (0 until total).filter { it % c < c / 2 }; val right = (0 until total).filter { it % c >= (c + 1) / 2 }
        hits += (0 until total).filter { it % c == 0 }.pick(rng); hits += (0 until total).filter { it % c == c - 1 }.pick(rng)
        var side = roundsDone % 2
        while (hits.size < n) { val cand = (if (side == 0) left else right).filter { it !in hits }; if (cand.isNotEmpty()) hits += cand.pick(rng); side = 1 - side }
        isTarget = List(total) { it in hits }
        glyphs = List(total) { if (it in hits) s.target else pool.pick(rng) }
        found.clear(); foundAt.clear(); slips = 0; startedAt = clock()
    }
    /** HIT for a new target, MISS otherwise (a gentle nudge on screen, no penalty). */
    fun tap(i: Int): Tap {
        if (finished || roundComplete) return Tap.STEP
        if (i in found) return Tap.STEP
        return if (isTarget[i]) { found += i; foundAt[i] = clock() - startedAt; Tap.RIGHT } else { slips++; Tap.MISS }
    }
    fun nextRound() {
        if (!roundComplete) return
        // Neglect shows as the left side taking much longer than the right: log when the last target on each side was found.
        val lIdx = isTarget.indices.filter { isTarget[it] && colOf(it) < cols / 2 }; val rIdx = isTarget.indices.filter { isTarget[it] && colOf(it) >= (cols + 1) / 2 }
        val lMs = lIdx.maxOfOrNull { foundAt[it] ?: 0L } ?: 0L; val rMs = rIdx.maxOfOrNull { foundAt[it] ?: 0L } ?: 0L
        result(slips <= targetCount, clock() - startedAt, ",\"targets\":$targetCount,\"slips\":$slips,\"left\":${lIdx.size},\"right\":${rIdx.size},\"leftMs\":$lMs,\"rightMs\":$rMs")
        roundsDone++
        if (!finished) deal()
    }
}

/** Watch squares light up, then tap them in the same order. A slip replays the pattern (only the first one counts in the log), so the person is never stuck. */
class SequenceEngine(
    lang: Lang, startLevel: Int, val rounds: Int = 4, seed: Int = 1, clock: () -> Long = { 0L }, sessionId: String = "seq",
) : GameBase(Game.SEQUENCE, lang, startLevel, clock, sessionId) {
    private val rng = Random(seed)
    var pattern: List<Int> = emptyList(); private set
    /** Counts every new pattern, so the screen replays even when a new pattern equals the last one. */
    var round = 0; private set
    var pos = 0; private set
    var retry = false; private set
    private var shownAt = clock()
    val cols get() = if (level <= 2) 2 else if (level <= 5) 3 else 4
    val cells get() = cols * cols
    private val length get() = when (level) { 1 -> 2; 2 -> 3; 3 -> 4; 4 -> 5; 5 -> 6; else -> 7 }
    val complete get() = pattern.isNotEmpty() && pos == pattern.size
    override val finished get() = stopped || (asked >= rounds && pattern.isEmpty())
    init { deal() }

    private fun deal() {
        val n = length
        var p: List<Int>
        var tries = 0
        do {
            val l = mutableListOf<Int>()
            repeat(n) { var c: Int; do { c = rng.nextInt(cells) } while (l.isNotEmpty() && l.last() == c); l += c }
            p = l; tries++
        } while (tries < 50 && n >= 3 && !(p.any { it % cols == 0 } && p.any { it % cols == cols - 1 }))   // both sides appear
        pattern = p; pos = 0; retry = false; shownAt = clock(); round++
    }
    /** RIGHT when the whole pattern is done, STEP while it is going well, MISS on the first slip (then replay it). */
    fun tap(i: Int): Tap {
        if (pattern.isEmpty() || complete) return Tap.STEP
        if (i == pattern[pos]) {
            pos++
            if (complete) { if (!retry) result(true, clock() - shownAt, ",\"length\":${pattern.size}"); return Tap.RIGHT }
            return Tap.STEP
        }
        if (!retry) { result(false, clock() - shownAt, ",\"length\":${pattern.size}"); retry = true; pos = 0; return Tap.MISS }
        pos = 0; return Tap.MISS   // a slip after the replay: show the pattern again, never leave the person stuck
    }
    fun next() { pattern = emptyList(); if (!finished) deal() }
}
