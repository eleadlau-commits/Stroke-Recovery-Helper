package srh.games

import kotlin.random.Random

/**
 * The word-link network (content/pack/network.tsv): thousands of words, tens of thousands of typed, weighted links.
 * Every link has a type, a strength 0..1 and a confidence 0..1 (model scores, not human norms: see docs/network.md), its sources, and a difficulty grade 1..5.
 * Words without a picture are used in text and audio tasks only.
 */
class NetConcept(val id: String, val en: String, val yue: String, val jp: String, val pos: String, val grade: Int, val zipf: Double, val register: Char, val pictured: Boolean)
class NetLink(val a: Int, val b: Int, val type: String, val strength: Double, val conf: Double, val src: String, val grade: Int) {
    fun other(i: Int) = if (i == a) b else a
    val humanMade get() = 'h' in src
}

class WordNetwork(val concepts: List<NetConcept>, val links: List<NetLink>) {
    private val index = concepts.withIndex().associate { it.value.id to it.index }
    private val adj: Map<Int, List<NetLink>> = buildMap<Int, MutableList<NetLink>> {
        for (l in links) { getOrPut(l.a) { mutableListOf() }.add(l); getOrPut(l.b) { mutableListOf() }.add(l) }
    }
    fun indexOf(id: String) = index[id]
    fun links(i: Int): List<NetLink> = adj[i] ?: emptyList()
    /** Strength of the link between two words, or 0 if there is none. */
    fun strength(a: Int, b: Int) = links(a).firstOrNull { it.other(a) == b }?.strength ?: 0.0
    fun linked(a: Int, b: Int) = links(a).any { it.other(a) == b }
    /** Words linked to [i] with at least [minStrength], strongest first: the "what comes to mind" list a carer or a game can use. */
    fun neighbours(i: Int, minStrength: Double = 0.0, minConf: Double = 0.0) =
        links(i).filter { it.strength >= minStrength && it.conf >= minConf }.sortedByDescending { it.strength }.map { concepts[it.other(i)] to it }

    /** Which grade of link suits a game level (1 easiest): strong, common links first; weaker, rarer ones for a high-level patient. */
    fun gradeRange(level: Int): IntRange = when (level) { 1 -> 1..2; 2 -> 1..3; 3 -> 2..3; 4 -> 3..4; 5 -> 3..5; else -> 4..5 }

    companion object {
        /** Link types that make a clear question ("which goes with...", "where is it found"); loose "related" and "similar" links are kept out of the games. */
        val QUESTION_TYPES = setOf("goes_with", "function", "place", "part_of", "opposite", "action_object", "category", "cause_effect", "sequence", "property")
        const val MIN_CONF = 0.45

        fun parse(text: String): WordNetwork {
            val cs = ArrayList<NetConcept>(); val ls = ArrayList<NetLink>(); var mode = ""
            for (raw in text.lineSequence()) {
                val line = raw.trimEnd()
                if (line.isEmpty() || line.startsWith("#")) continue
                if (line.startsWith("@")) { mode = line.substring(1); continue }
                val p = line.split('|')
                when (mode) {
                    "concepts" -> if (p.size >= 9) cs.add(NetConcept(p[0], p[1], p[2], p[3], p[4], p[5].toInt(), p[6].toInt() / 10.0, p[7][0], p[8] == "1"))
                    "links" -> if (p.size >= 7) ls.add(NetLink(p[0].toInt(), p[1].toInt(), p[2], p[3].toInt() / 99.0, p[4].toInt() / 99.0, p[5], p[6].toInt()))
                }
            }
            return WordNetwork(cs, ls)
        }
    }
}

private fun promptFor(type: String, forward: Boolean): T = when (type) {
    "function" -> if (forward) T("佢係用嚟做乜嘢？", "What is it used for?") else T("邊樣嘢會用到佢？", "What is used for this?")
    "place" -> if (forward) T("喺邊度搵到佢？", "Where is it found?") else T("嗰度有乜嘢？", "What is found there?")
    "part_of" -> if (forward) T("佢係邊樣嘅一部分？", "What is it part of?") else T("佢有邊個部分？", "Which is a part of it?")
    "category" -> if (forward) T("佢屬於邊一類？", "What group is it in?") else T("邊個屬於呢一類？", "Which one belongs to this group?")
    "opposite" -> T("邊個係佢嘅相反？", "Which is the opposite?")
    "action_object" -> T("呢個同乜嘢配？", "What goes with this?")
    "cause_effect" -> T("噉會引起乜嘢？", "What does this lead to?")
    "sequence" -> T("跟住做乜嘢？", "What comes next?")
    "property" -> T("佢係點樣嘅？", "What is it like?")
    else -> T("邊個同佢最啱一齊？", "Which one goes with it best?")
}

/** Link questions drawn from the network. Strength and grade pick the question; [pictureOnly] keeps it to words that have a verified picture. */
fun WordNetwork.question(level: Int, rng: Random, cells: Map<String, Cell>, pictureOnly: Boolean): PickQ? {
    val range = gradeRange(level)
    fun cellOf(i: Int): Cell? { val c = concepts[i]; return if (pictureOnly) cells[c.id] else Cell("", c.en, c.yue, c.id) }   // all pictures or all words, never a mix
    val ok = links.filter { it.type in WordNetwork.QUESTION_TYPES && (it.conf >= WordNetwork.MIN_CONF || it.humanMade) && it.grade in range && cellOf(it.a) != null && cellOf(it.b) != null &&
        concepts[it.a].register != 'W' && concepts[it.b].register != 'W' }   // text tasks keep to words a Cantonese speaker is likely to say; written-only forms wait for a native check
    if (ok.isEmpty()) return null
    val l = ok[rng.nextInt(ok.size)]
    val cueI = if (rng.nextBoolean()) l.a else l.b; val ansI = l.other(cueI)
    val cue = cellOf(cueI)!!; val ans = cellOf(ansI)!!
    val n = when (level) { 1 -> 2; 2 -> 3; else -> 4 }
    // a wrong option must not be linked to the cue at all. Easy levels: unrelated words. Harder levels: words that are linked to the right answer (plausible, close), never to the cue.
    val close = links(ansI).filter { it.strength >= 0.5 }.map { it.other(ansI) }.filter { it != cueI && !linked(cueI, it) && cellOf(it) != null }.shuffled(rng)
    val pool = (if (pictureOnly) cells.keys.mapNotNull { indexOf(it) } else List(40) { rng.nextInt(concepts.size) })
        .filter { it != cueI && it != ansI && !linked(cueI, it) && cellOf(it) != null && concepts[it].register != 'W' && concepts[it].yue != concepts[ansI].yue }.distinct().shuffled(rng)
    val nearCount = when { level >= 4 -> 2; level >= 2 -> 1; else -> 0 }
    val wrong = (close.take(nearCount) + pool).distinct().take(n - 1).map { cellOf(it)!! }
    if (wrong.size < n - 1) return null
    val opts = (wrong + ans).shuffled(rng)
    return PickQ(Game.LINK, level, promptFor(l.type, cueI == l.a), Stim.Big(cue), opts, listOf(opts.indexOf(ans)))
}
