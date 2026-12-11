package srh.games

import srh.core.Lang
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random

/** A point in a unit square: x to the right, y downward, both 0..1. */
class Pt(val x: Double, val y: Double)

/**
 * One character or letter to write: its stroke outlines (SVG paths in the source's own space, drawn by the Android side; empty for letters)
 * and each stroke's centre line ("median") in unit-square screen coordinates, in stroke order.
 */
class GlyphData(val ch: String, val paths: List<String>, val medians: List<List<Pt>>)

object Strokes {
    /**
     * Parses assets/strokes.txt written by tools/gen_strokes.py: `char|path;path;...|x,y x,y;x,y ...` (medians already in a 1024 screen square).
     * Data: Make Me a Hanzi (Arphic Public License; derived from Arphic PL KaitiM GB and UKai fonts). See docs/writing.md.
     */
    fun parse(text: String): Map<String, GlyphData> = text.lineSequence().filter { it.isNotBlank() }.mapNotNull { l ->
        runCatching {
            val f = l.split("|")
            GlyphData(f[0], f[1].split(";"), f[2].split(";").map { s -> s.trim().split(" ").map { p -> val xy = p.split(","); Pt(xy[0].toDouble() / 1024.0, xy[1].toDouble() / 1024.0) } })
        }.getOrNull()
    }.associateBy { it.ch }

    /** Lowercase letters as ball-and-stick centre lines in a 0..100 box: baseline y=80, x-height y=40, ascender y=10, descender y=100. */
    private const val LETTERS = """
a|68,48 50,40 34,48 30,60 34,72 50,80 68,72 70,60;70,40 70,80
b|30,10 30,80;30,48 44,40 60,44 70,60 62,76 46,80 30,72
c|68,48 54,40 38,44 30,60 38,76 54,80 68,72
d|68,48 50,40 34,48 30,60 34,72 50,80 68,72 70,60;70,10 70,80
e|30,60 70,60 66,46 50,40 34,48 30,62 36,76 52,80 68,74
f|62,16 50,12 42,22 42,80;30,40 62,40
g|68,48 50,40 34,48 30,60 34,72 50,80 68,72 70,60;70,40 70,88 60,100 42,100 32,94
h|30,10 30,80;30,56 44,42 60,42 70,56 70,80
i|50,40 50,80;50,20 50,28
j|50,40 50,92 42,100 32,98;50,20 50,28
k|30,10 30,80;68,40 30,64;44,56 70,80
l|50,10 50,80
m|24,40 24,80;24,54 34,42 46,42 50,54 50,80;50,54 60,42 72,42 76,54 76,80
n|30,40 30,80;30,56 44,42 60,42 70,56 70,80
o|50,40 34,46 28,60 34,74 50,80 66,74 72,60 66,46 50,40
p|30,40 30,100;30,50 44,40 60,42 70,60 62,76 46,80 30,72
q|68,48 50,40 34,48 30,60 34,72 50,80 68,72 70,60;70,40 70,100
r|30,40 30,80;30,56 40,44 56,42 64,46
s|66,48 54,40 38,44 36,54 50,60 64,66 64,76 50,80 34,74
t|46,18 46,72 54,80 66,78;30,42 64,42
u|30,40 30,64 38,78 52,80 68,70;70,40 70,80
v|28,40 50,80 72,40
w|22,40 36,80 50,48 64,80 78,40
x|30,40 70,80;70,40 30,80
y|28,40 50,80;72,40 52,84 42,100 32,100
z|30,40 70,40 30,80 70,80
"""
    val letters: Map<String, GlyphData> by lazy {
        LETTERS.lines().filter { it.isNotBlank() }.associate { l ->
            val (ch, body) = l.split("|")
            ch to GlyphData(ch, emptyList(), body.split(";").map { s -> s.split(" ").map { p -> val xy = p.split(","); Pt(xy[0].toDouble() / 100.0, xy[1].toDouble() / 100.0) } })
        }
    }
}

enum class StrokeVerdict { OK, TOO_SHORT, OFF }

/** Judges a finger stroke against a stroke's centre line: position, direction and length, all forgiving. */
object StrokeMatcher {
    fun length(p: List<Pt>): Double = p.zipWithNext().sumOf { (a, b) -> hypot(a.x - b.x, a.y - b.y) }

    /** n points evenly spaced along the line. */
    fun resample(p: List<Pt>, n: Int = 20): List<Pt> {
        if (p.size == 1) return List(n) { p[0] }
        val total = length(p); if (total == 0.0) return List(n) { p[0] }
        val out = mutableListOf(p[0]); var seg = 0; var acc = 0.0
        for (k in 1 until n) {
            val target = total * k / (n - 1)
            while (seg < p.size - 2 && acc + hypot(p[seg + 1].x - p[seg].x, p[seg + 1].y - p[seg].y) < target) { acc += hypot(p[seg + 1].x - p[seg].x, p[seg + 1].y - p[seg].y); seg++ }
            val a = p[seg]; val b = p[seg + 1]; val d = hypot(b.x - a.x, b.y - a.y)
            val t = if (d == 0.0) 0.0 else ((target - acc) / d).coerceIn(0.0, 1.0)
            out += Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        }
        return out
    }

    /** [tol] is in units of the writing box (0.16 is about a sixth of its width). */
    fun judge(user: List<Pt>, ref: List<Pt>, tol: Double): StrokeVerdict {
        if (ref.isEmpty() || user.isEmpty()) return StrokeVerdict.TOO_SHORT
        val refLen = length(ref); val userLen = length(user)
        if (refLen < 0.1) return if (user.all { near(it, ref[0], tol * 1.6) }) StrokeVerdict.OK else StrokeVerdict.OFF   // a dot: a tap in the right place
        if (user.size < 2) return StrokeVerdict.TOO_SHORT
        if (userLen < refLen * 0.4) return StrokeVerdict.TOO_SHORT
        val u = resample(user); val r = resample(ref)
        val mean = u.indices.sumOf { hypot(u[it].x - r[it].x, u[it].y - r[it].y) } / u.size
        val startOk = near(u.first(), r.first(), tol * 1.6); val endOk = near(u.last(), r.last(), tol * 1.6)
        return if (mean <= tol && startOk && endOk) StrokeVerdict.OK else StrokeVerdict.OFF
    }
    private fun near(a: Pt, b: Pt, d: Double) = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y)) <= d
}

enum class WriteMode { TRACE, COPY, RECALL }
class WriteItem(val concept: String, val text: String)
class WriteQ(val item: WriteItem, val glyphs: List<GlyphData>, val mode: WriteMode)
enum class Write { IGNORED, OK, RETRY, HELPED, CHAR_DONE, WORD_DONE }

/**
 * Writing by finger: trace the character with the next stroke lit (level 1 to 2), copy it from a faint model (3 to 4), write it from memory with
 * a hint on request (5 to 6). Strokes are judged one at a time against the model's centre line. Positive only: a stroke that does not fit is
 * simply not kept; after two tries the model stroke is shown and filled in ("helped"). Strokes may be drawn in any order; order slips are only logged.
 */
class WritingEngine(
    lang: Lang, startLevel: Int, items: List<WriteItem>, private val glyphs: Map<String, GlyphData>, val total: Int = 5, seed: Int = 1,
    clock: () -> Long = { 0L }, sessionId: String = "write",
    /** Copy and recall (CART): each word is copied three times from the model, then written from memory, then said aloud (rated). */
    val cart: Boolean = false,
) : GameBase(if (cart) Game.CART else Game.WRITE, lang, startLevel, clock, sessionId) {
    /** CART step for the current word: 0 to 2 copies, 3 from memory, 4 say it. */
    var cartStep = 0; private set
    /** CART: the word is written; now the person says it, and rates it (or the carer does). */
    val sayPending get() = cart && cartStep == 4
    private val rng = Random(seed)
    private val pool = items
    private var q: WriteQ? = null
    private var shownAt = clock()
    var charIndex = 0; private set
    val drawn = mutableSetOf<Int>()
    private var fails = 0; private var helps = 0; private var failsWord = 0; private var slips = 0
    private val recent = ArrayDeque<String>()
    override val finished get() = stopped || (asked >= total && q == null) || (q == null && usable().isEmpty())

    /** No word in the list can be written in this script (for example no words chosen yet): the screen says so kindly. */
    val noWords get() = asked == 0 && q == null && usable().isEmpty()
    val mode get() = if (cart) (if (cartStep < 3) WriteMode.COPY else WriteMode.RECALL) else when (level) { 1, 2 -> WriteMode.TRACE; 3, 4 -> WriteMode.COPY; else -> WriteMode.RECALL }
    private val tol get() = when (mode) { WriteMode.TRACE -> 0.16; WriteMode.COPY -> 0.15; WriteMode.RECALL -> 0.19 }
    private val budget get() = if (lang == Lang.YUE) listOf(8, 14, 20, 28, 36, 60)[level - 1] else listOf(3, 4, 5, 6, 7, 9)[level - 1]
    private fun parts(t: String): List<String> = if (lang == Lang.YUE) t.map { it.toString() } else t.lowercase().filter { it in 'a'..'z' }.map { it.toString() }
    private fun cost(t: String): Int = if (lang == Lang.YUE) parts(t).sumOf { glyphs[it]?.medians?.size ?: 999 } else parts(t).size
    private fun writable(i: WriteItem) = parts(i.text).isNotEmpty() && parts(i.text).all { it in glyphs }
    private fun usable(): List<WriteItem> = pool.filter { writable(it) }.let { all -> all.filter { cost(it.text) <= budget }.ifEmpty { all.sortedBy { cost(it.text) }.take(5) } }

    fun current(): WriteQ? {
        if (finished) return null
        q?.let { return it }
        val u = usable(); if (u.isEmpty()) return null
        var it = u.pick(rng); var t = 0
        while (t++ < 8 && it.concept in recent && u.size > recent.size) it = u.pick(rng)
        recent.addLast(it.concept); if (recent.size > 4) recent.removeFirst()
        val nq = WriteQ(it, parts(it.text).map { c -> glyphs.getValue(c) }, mode)
        q = nq; charIndex = 0; drawn.clear(); fails = 0; helps = 0; failsWord = 0; slips = 0; shownAt = clock()
        return nq
    }
    val glyph: GlyphData? get() = current()?.glyphs?.getOrNull(charIndex)
    /** The stroke to light in trace mode and to show as a hint. */
    val nextStroke: Int? get() = glyph?.let { g -> g.medians.indices.firstOrNull { it !in drawn } }

    /** The finger lifted: [points] is the stroke in unit-square coordinates. */
    fun submit(points: List<Pt>): Write {
        val g = glyph ?: return Write.IGNORED
        val order = g.medians.indices.filter { it !in drawn }
        val expected = order.firstOrNull() ?: return Write.IGNORED   // a tap after the word is done (the screen also stops listening then)
        val v = StrokeMatcher.judge(points, g.medians[expected], tol)
        if (v == StrokeVerdict.TOO_SHORT) return Write.IGNORED
        var accepted = if (v == StrokeVerdict.OK) expected else order.drop(1).firstOrNull { StrokeMatcher.judge(points, g.medians[it], tol) == StrokeVerdict.OK }
        if (accepted != null && accepted != expected) slips++
        var out = Write.OK
        if (accepted == null) {
            fails++; failsWord++
            if (fails < 2) return Write.RETRY
            accepted = expected; helps++; out = Write.HELPED   // two tries: show the stroke and fill it in
        }
        drawn += accepted; fails = 0
        if (drawn.size < g.medians.size) return out
        val qq = q!!
        if (charIndex + 1 < qq.glyphs.size) { charIndex++; drawn.clear(); return Write.CHAR_DONE }
        val strokes = qq.glyphs.sumOf { it.medians.size }
        if (cart && cartStep < 3) {   // a copy: logged, but only the write-from-memory step counts for the level
            events += "{\"type\":\"cartcopy\",\"session\":\"${sessionId.replace("\"", "")}\",\"at\":${clock()},\"lang\":\"$lang\",\"text\":\"${qq.item.text.replace("\"", "")}\",\"copy\":${cartStep + 1},\"helps\":$helps}"
            return Write.WORD_DONE
        }
        result(helps <= maxOf(1, strokes / 4), clock() - shownAt, ",\"text\":\"${qq.item.text.replace("\"", "")}\",\"mode\":\"${qq.mode}\",\"strokes\":$strokes,\"helps\":$helps,\"fails\":$failsWord,\"orderSlips\":$slips")
        return Write.WORD_DONE
    }
    /** The person asked to see the model (write-from-memory mode): counts as help. */
    fun hint() { if (q != null) helps++ }
    val wordComplete get() = q != null && charIndex == q!!.glyphs.size - 1 && drawn.size == glyph!!.medians.size
    fun next() {
        val qq = q
        if (cart && qq != null && cartStep < 4) {
            cartStep++
            if (cartStep <= 3) { q = WriteQ(qq.item, qq.glyphs, mode); charIndex = 0; drawn.clear(); fails = 0; helps = 0; failsWord = 0; slips = 0; shownAt = clock() }
            return
        }
        q = null; cartStep = 0
    }
    /** CART last step: the person said the word; GOT_IT, NEARLY or NOT_YET, by the person or the carer. Logged as a rating, not accuracy. */
    fun sayRated(rating: String, rater: String) { val qq = q ?: return; rated(rating, rater, qq.item.concept); q = null; cartStep = 0 }
}
