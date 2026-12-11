package srh.core

import kotlin.random.Random

/** How alike two items sound in a language, 0..1. Used to pick look-alike (sound-alike) distractors. */
fun soundSim(lex: Lexicon, a: String, b: String, lang: Lang): Double {
    val x = lex.lexemeFor(a, lang) ?: return 0.0
    val y = lex.lexemeFor(b, lang) ?: return 0.0
    return if (lang == Lang.YUE) {
        val sa = x.forms.firstNotNullOfOrNull { it.jyutping }?.let { Jyutping.parse(it) }
        val sb = y.forms.firstNotNullOfOrNull { it.jyutping }?.let { Jyutping.parse(it) }
        if (sa == null || sb == null) 0.0 else Jyutping.sim(sa, sb)
    } else {
        val pa = x.forms.firstNotNullOfOrNull { it.phonemes }; val pb = y.forms.firstNotNullOfOrNull { it.phonemes }
        if (pa == null || pb == null) 0.0 else seqSim(pa, pb) { p, q -> if (p == q) 0.0 else 1.0 }
    }
}

/** One word-to-picture question. The word is heard and shown; the person taps a picture. */
class ChoiceQ(val target: String, val options: List<String>, val word: String, val jyutping: String?, val repeatOfMiss: Boolean)

/**
 * Word-to-picture matching, scored automatically (no carer needed). Starts with 3 pictures; grows to 4 after three right in a row and
 * shrinks to 2 after two misses. Distractors get harder with the level: unrelated, then same category, then sound-alike.
 * A miss is never called wrong: the right picture is shown, and the word returns once later with fewer choices.
 */
class ChoiceEngine(
    private val bank: Bank, private val lex: Lexicon, items: List<String>, val lang: Lang,
    seed: Int = 1, startSize: Int = 2, private val maxSize: Int = 4, private val distractorPool: Collection<String>? = null, private val clock: () -> Long = { 0L }, val sessionId: String = "choice", private val maxMs: Long = 15 * 60_000L,
    private val startedAt: Long = clock(),
    /** A carer is at the screen (logged on every trial). */
    private val carerPresent: Boolean = false,
) {
    private val rng = Random(seed)
    private val queue = ArrayDeque(items.map { it to false })
    private val events = mutableListOf<String>()
    private var drained = 0
    private var streakRight = 0
    private var streakMiss = 0
    var size = startSize.coerceIn(2, maxSize.coerceIn(2, 4)); private set
    private var shownAt = clock()
    private var cur: ChoiceQ? = null
    private var revealed: String? = null
    var right = 0; private set
    var total = 0; private set
    var stopped = false; private set
    val finished get() = stopped || (revealed == null && (queue.isEmpty() || (total > 0 && clock() - startedAt >= maxMs)))
    val choices get() = size
    /** Set after a miss: the correct item to show highlighted on the screen. Cleared by [next]. */
    val reveal get() = revealed

    fun current(): ChoiceQ? {
        if (finished) return null
        cur?.let { return it }
        val (id, again) = queue.first()
        val n = if (again) 2 else size
        val q = ChoiceQ(id, options(id, n), word(id), jp(id), again).also { cur = it; shownAt = clock() }
        return q
    }

    private fun word(id: String) = lex.lexemeFor(id, lang)!!.canonical
    private fun jp(id: String) = if (lang == Lang.YUE) lex.lexemeFor(id, lang)!!.forms.firstNotNullOfOrNull { it.jyutping } else null

    private fun options(target: String, n: Int): List<String> {
        val cat = lex.concept(target).category
        // No two options may show the same picture; only ids in distractorPool (if given) appear as distractors.
        val used = mutableSetOf(TextBank.picture(target))
        val pool = bank.items.filter { it.id != target && it.isPhrase == bank.item(target).isPhrase && (distractorPool == null || it.id in distractorPool) }
            .map { it.id }.filter { used.add(TextBank.picture(it)) }
        val level = (n - 2) + (if (streakRight >= 2) 1 else 0)
        val picked = mutableListOf<String>()
        val same = pool.filter { lex.concept(it).category == cat }
        val diff = pool.filter { lex.concept(it).category != cat }
        val alike = pool.sortedByDescending { soundSim(lex, target, it, lang) }.take(4)
        // A small pool (few words switched on) cannot fill every option: show fewer options rather than crash.
        repeat((n - 1).coerceAtMost(pool.size)) { i ->
            val src = when {
                level >= 2 && i == 0 && alike.any { it !in picked } -> alike.filter { it !in picked }
                level >= 1 && same.any { it !in picked } && i <= 1 -> same.filter { it !in picked }
                else -> diff.filter { it !in picked }
            }.ifEmpty { pool.filter { it !in picked } }
            if (src.isNotEmpty()) picked += src[rng.nextInt(src.size)]
        }
        return (picked + target).shuffled(rng)
    }

    /** The person taps a picture. Returns true when it is the right one. */
    fun answer(id: String): Boolean {
        val q = current() ?: return false
        val ok = id == q.target
        total++; if (ok) right++
        val cls = if (ok) ErrorClass.CORRECT else lex.relation(id, q.target)?.let { ErrorClass.SEMANTIC } ?: if (lex.concept(id).category == lex.concept(q.target).category) ErrorClass.SEMANTIC else ErrorClass.UNRELATED
        events += "{\"type\":\"choice\",\"session\":\"$sessionId\",\"at\":${clock()},\"concept\":\"${q.target}\",\"lang\":\"$lang\",\"picked\":\"$id\",\"options\":${q.options.size},\"correct\":$ok,\"class\":\"$cls\",\"latencyMs\":${clock() - shownAt},\"again\":${q.repeatOfMiss}," +
            // A repeat comes straight after the answer was shown, with fewer options: logged as modelled.
            TrialLog.common(if (q.repeatOfMiss) "FEWER_OPTIONS" else "NONE", if (q.repeatOfMiss) Assist.MODELLED else if (carerPresent) Assist.CARER_PRESENT else Assist.NONE, carerPresent) +
            ",\"foils\":${TrialLog.foilsJson(lex, q.target, q.options, lang)}}"
        queue.removeFirst()
        if (ok) { streakRight++; streakMiss = 0; if (streakRight >= 3 && size < maxSize.coerceIn(2, 4)) { size++; streakRight = 0 } }
        else {
            streakMiss++; streakRight = 0; revealed = q.target
            if (!q.repeatOfMiss) queue.add(minOf(2, queue.size), q.target to true)
            if (streakMiss >= 2 && size > 2) { size--; streakMiss = 0 }
        }
        cur = null
        return ok
    }

    /** After a miss the right picture is shown; "next" moves on. */
    fun next() { revealed = null; cur = null; shownAt = clock() }
    fun stop() { stopped = true }
    fun drainLog(): List<String> = events.drop(drained).also { drained = events.size }
}

/** Build a word from tiles: Chinese characters or English letters, plus a couple of extra tiles. Auto-scored. */
class TileEngine(private val lex: Lexicon, items: List<String>, val lang: Lang, seed: Int = 1, private val clock: () -> Long = { 0L }, val sessionId: String = "tiles", private val carerPresent: Boolean = false) {
    private val rng = Random(seed)
    private val queue = ArrayDeque(items)
    private val events = mutableListOf<String>()
    private var drained = 0
    private val placed = mutableListOf<Int>()
    private var tiles: List<String> = emptyList()
    private var shownAt = clock()
    private var mistakes = 0
    private var hints = 0
    var stopped = false; private set
    var done = 0; private set
    val finished get() = stopped || queue.isEmpty()
    val target: String? get() = queue.firstOrNull()?.let { lex.lexemeFor(it, lang)!!.canonical }
    val concept: String? get() = queue.firstOrNull()

    private fun parts(w: String): List<String> = if (lang == Lang.YUE) w.map { it.toString() } else w.lowercase().filter { it.isLetter() }.map { it.toString() }

    /** Tiles in a fixed shuffled order for this item (stable while the item is on screen). */
    fun tiles(): List<String> {
        if (tiles.isEmpty()) {
            val t = target ?: return emptyList()
            val real = parts(t)
            val pool = if (lang == Lang.YUE) "水火山人大小中手口日月木金土".map { it.toString() } else "etaoinshrdlu".map { it.toString() }
            val extra = pool.filter { it !in real }.shuffled(rng).take(if (real.size <= 2) 2 else 3)
            tiles = (real + extra).shuffled(rng)
        }
        return tiles
    }
    /** Indices of tiles currently placed, in order. */
    val placedTiles: List<Int> get() = placed.toList()
    val built: String get() = placed.joinToString("") { tiles[it] }

    /** Tap a tile. A tile that is the wrong next one is simply not placed (no error message): it springs back. Returns true if placed. */
    fun tap(i: Int): Boolean {
        val t = target ?: return false; tiles()
        if (i in placed) return false
        val want = parts(t)
        if (placed.size < want.size && tiles[i] == want[placed.size]) {
            placed += i
            if (placed.size == want.size) complete()
            return true
        }
        mistakes++
        return false
    }
    /** Index of the tile that goes next, for the "show me" hint. */
    fun hint(): Int? { val w = parts(target ?: return null); if (placed.size >= w.size) return null; return tiles().indices.firstOrNull { it !in placed && tiles[it] == w[placed.size] }?.also { hints++ } }
    fun undo() { if (placed.isNotEmpty()) placed.removeLast() }
    private fun complete() {
        events += "{\"type\":\"tiles\",\"session\":\"$sessionId\",\"at\":${clock()},\"concept\":\"${queue.first()}\",\"lang\":\"$lang\",\"slips\":$mistakes,\"hints\":$hints,\"latencyMs\":${clock() - shownAt}," +
            TrialLog.common(if (hints > 0) "TILE_HINT" else "NONE", if (hints > 0) Assist.PROMPTED else if (carerPresent) Assist.CARER_PRESENT else Assist.NONE, carerPresent) + "}"
        done++
    }
    val complete get() = target != null && placed.size == parts(target!!).size
    fun next() { queue.removeFirstOrNull(); placed.clear(); tiles = emptyList(); mistakes = 0; hints = 0; shownAt = clock() }
    fun stop() { stopped = true }
    fun drainLog(): List<String> = events.drop(drained).also { drained = events.size }
}
