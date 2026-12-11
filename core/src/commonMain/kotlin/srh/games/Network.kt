package srh.games

import kotlin.random.Random

/**
 * The word-link network (content/pack/network.tsv): thousands of words, tens of thousands of typed, weighted links.
 * Every link has a type, a strength 0..1 and a confidence 0..1 (model scores, not human norms: see docs/network.md), its sources, and a difficulty grade 1..5.
 * Words without a picture are used in text and audio tasks only.
 */
class NetConcept(val id: String, val en: String, val yue: String, val jp: String, val pos: String, val grade: Int, val zipf: Double, val register: Char, val pictured: Boolean,
    /** WordNet domain (food, animal, artifact, body, verb, adj ...), the word-vector cluster (-1 if none), and whether it is an everyday thing you can picture. */
    val domain: String = "?", val cluster: Int = -1, val concrete: Boolean = false)
class NetLink(val a: Int, val b: Int, val type: String, val strength: Double, val conf: Double, val src: String, val grade: Int) {
    fun other(i: Int) = if (i == a) b else a
    val humanMade get() = 'h' in src
    /**
     * True when this link's type may be put into words (a typed question or a typed slip sentence): hand-made links, and Claude-written
     * links with confidence 0.75 or more. Hand check (content/src/network_checked.tsv, docs/network.md): 0 of the 93 sampled links in that
     * subset were wrong (0%, under the 10% bar), while 20 of 67 dictionary and embedding links (30%) had the wrong type or direction.
     * "Opposite" is only ever said for a hand-made link: machine antonyms pair things that are merely different (duck and chicken).
     */
    val typedOk get() = if (type == "opposite") humanMade else humanMade || ('l' in src && conf >= 0.75)
}

class WordNetwork(val concepts: List<NetConcept>, val links: List<NetLink>, /** Word-vector cluster similarity 0..99 (from the embeddings). */ val clusterSim: List<IntArray> = emptyList()) {
    /** How close in meaning two words' clusters are, 0..1 (1 = the same cluster). Unknown clusters count as far apart. */
    fun clusterSimilarity(a: Int, b: Int): Double {
        val x = concepts[a].cluster; val y = concepts[b].cluster
        return if (x < 0 || y < 0 || x >= clusterSim.size) 0.0 else clusterSim[x][y] / 99.0
    }
    /** True if two words could both be right for the same question: linked at any strength, or sharing a fairly strong neighbour. */
    fun related(a: Int, b: Int): Boolean {
        if (linked(a, b)) return true
        val na = links(a).filter { it.strength >= 0.4 }.map { it.other(a) }.toSet()
        return links(b).any { it.strength >= 0.4 && it.other(b) in na }
    }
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
            val cs = ArrayList<NetConcept>(); val ls = ArrayList<NetLink>(); val sim = ArrayList<IntArray>(); var mode = ""
            for (raw in text.lineSequence()) {
                val line = raw.trimEnd()
                if (line.isEmpty() || line.startsWith("#")) continue
                if (line.startsWith("@")) { mode = line.substring(1); continue }
                val p = line.split('|')
                when (mode) {
                    "concepts" -> if (p.size >= 9) cs.add(NetConcept(p[0], srh.core.Gloss.strip(p[1]), p[2], p[3], p[4], p[5].toInt(), p[6].toInt() / 10.0, p[7][0], p[8] == "1",
                        p.getOrElse(9) { "?" }, p.getOrNull(10)?.toIntOrNull() ?: -1, p.getOrNull(11) == "1"))
                    "clusters" -> sim.add(line.split(',').map { it.trim().toInt() }.toIntArray())
                    "links" -> if (p.size >= 7) ls.add(NetLink(p[0].toInt(), p[1].toInt(), p[2], p[3].toInt() / 99.0, p[4].toInt() / 99.0, p[5], p[6].toInt()))
                }
            }
            return WordNetwork(cs, ls, sim)
        }
    }
}

/** Link types with only a forward wording: asked from the link's first word. */
private val DIRECTED = setOf("cause_effect", "sequence", "action_object", "property")
private fun promptFor(type: String, forward: Boolean): T = when (type) {
    "function" -> if (forward) T("佢係用嚟做乜嘢？", "What is it used for?") else T("邊樣嘢會用到佢？", "What is used for this?")
    "place" -> if (forward) T("喺邊度搵到佢？", "Where is it found?") else T("嗰度有乜嘢？", "What is found there?")
    "part_of" -> if (forward) T("佢係邊樣嘅一部分？", "What is it part of?") else T("佢有邊個部分？", "Which is a part of it?")
    "category" -> if (forward) T("佢屬於邊一類？", "What group is it in?") else T("邊個屬於呢一類？", "Which one belongs to this group?")
    "opposite" -> T("邊個係佢嘅相反？", "Which is the opposite?")
    "action_object" -> T("呢個同乜嘢配？", "What goes with this?")
    "cause_effect" -> T("噉會點？", "What happens then?")
    "sequence" -> T("跟住做乜嘢？", "What comes next?")
    "property" -> T("佢係點樣嘅？", "What is it like?")
    else -> T("邊個同佢最啱一齊？", "Which one goes with it best?")
}

/**
 * Link questions drawn from the network. Strength and grade pick the question; [pictureOnly] keeps it to everyday things that have a verified picture.
 * A wrong option must not be able to be right, so it is kept out if it is linked to the cue or the answer at any strength, shares a fairly strong neighbour with either,
 * or sits in a nearby cluster of the word vectors. Wrong options are everyday, concrete, familiar words (never numbers or abstract words) of the same kind as the answer.
 */
fun WordNetwork.question(level: Int, rng: Random, cells: Map<String, Cell>, pictureOnly: Boolean): PickQ? {
    val range = gradeRange(level)
    fun cellOf(i: Int): Cell? { val c = concepts[i]; return if (pictureOnly) (if (c.concrete) cells[c.id] else null) else Cell("", c.en, c.yue, c.id) }   // all pictures or all words, never a mix
    val ok = links.filter { it.type in WordNetwork.QUESTION_TYPES && (it.conf >= WordNetwork.MIN_CONF || it.humanMade) && it.grade in range && cellOf(it.a) != null && cellOf(it.b) != null &&
        concepts[it.a].register != 'W' && concepts[it.b].register != 'W' }   // text tasks keep to words a Cantonese speaker is likely to say; written-only forms wait for a native check
    if (ok.isEmpty()) return null
    val l = ok[rng.nextInt(ok.size)]
    // Only links made by hand, or written by Claude with confidence 0.75 or more, get a typed question ("Where is it found?"): in a hand check
    // 30% of the machine links had the wrong type. Every other link is asked with the neutral "Which one goes with it best?". "Opposite" only from hand-made links.
    val typed = l.typedOk
    // directed types read "a type b" and have no reverse wording (sad -> cry, not cry -> sad), so they are always asked from a
    val cueI = if (typed && l.type in DIRECTED) l.a else if (rng.nextBoolean()) l.a else l.b; val ansI = l.other(cueI)
    val cue = cellOf(cueI)!!; val ans = cellOf(ansI)!!
    val n = when (level) { 1 -> 2; 2 -> 3; else -> 4 }
    val a = concepts[ansI]; val c0 = concepts[cueI]
    val maxSim = if (level <= 2) 0.12 else 0.22
    fun fits(d: Int): Boolean {
        val x = concepts[d]
        if (d == cueI || d == ansI || x.register == 'W' || x.yue == a.yue || x.yue == c0.yue || x.en == a.en || x.en == c0.en) return false
        if (x.pos != a.pos) return false
        if (a.pos == "n") { if (!x.concrete) return false } else if (x.zipf < 3.8 || x.zipf > 5.5 || x.register !in "PSH") return false   // not rare, and not "have", "be", "do"
        if (pictureOnly && cellOf(d) == null) return false
        if (level <= 2 && (x.domain == a.domain || x.domain == c0.domain)) return false      // easy levels: clearly a different kind of thing
        if (related(cueI, d) || related(ansI, d)) return false
        return clusterSimilarity(cueI, d) < maxSim && clusterSimilarity(ansI, d) < maxSim
    }
    val wrong = ArrayList<Int>()
    var tries = 0
    while (wrong.size < n - 1 && tries++ < 400) {
        val d = if (pictureOnly) (cells.keys.mapNotNull { indexOf(it) }.let { it[rng.nextInt(it.size)] }) else rng.nextInt(concepts.size)
        if (d !in wrong && fits(d)) wrong += d
    }
    if (wrong.size < n - 1) return null
    val opts = (wrong.map { cellOf(it)!! } + ans).shuffled(rng)
    return PickQ(Game.LINK, level, if (typed) promptFor(l.type, cueI == l.a) else promptFor("", true), Stim.Big(cue), opts, listOf(opts.indexOf(ans)))
}

/**
 * One-line explanation after a naming slip, from the network (for words outside the feature set). Only links with [NetLink.typedOk]
 * (hand-made, or Claude-written with confidence 0.75 or more; "opposite" hand-made only) get a typed sentence: in a hand check of 160 links
 * with conf >= 0.75 all 93 of those were right, while 30% of the dictionary and embedding links had the wrong type
 * (content/src/network_checked.tsv). Any other link gives the neutral "different word, same area" line. Null when the words are not linked or not known.
 */
fun WordNetwork.explainSlip(targetId: String, said: String): T? {
    val t = indexOf(targetId) ?: return null
    val norm = said.trim().lowercase(); if (norm.isEmpty()) return null
    val tc = concepts[t]
    if (norm == tc.en.lowercase() || norm == tc.yue) return null
    val link = links(t).filter { l -> concepts[l.other(t)].let { it.en.lowercase() == norm || it.yue == norm } }.maxByOrNull { it.conf } ?: return null
    val sc = concepts[link.other(t)]
    val S = T("「${sc.yue}」", "\u201c${sc.en}\u201d"); val N = T(tc.yue, tc.en)
    val end = T("呢個係${N.yue}。", "This is the ${N.en}.")
    fun j(a: String, b: String) = T(a + end.yue, b + " " + end.en)
    if (!link.typedOk) return j("${S.yue}係唔同嘅字，不過意思相近。", "${S.en} is a different word in the same area.")
    val tFirst = link.a == t   // directed types read "a type b"
    return when (link.type) {
        "same_group", "similar" -> j("${S.yue}同${N.yue}係同一類，但係唔同嘅嘢。", "${S.en} is in the same group, but a different thing.")
        "category" -> if (tFirst) j("${N.yue}係${S.yue}嘅一種。", "${S.en} is the group; this is one kind.") else j("${S.yue}係${N.yue}嘅一種。", "${S.en} is one kind of ${N.en}.")
        "place" -> if (tFirst) j("${S.yue}可以喺${N.yue}搵到。", "You find ${S.en} there.") else j("${N.yue}可以喺${S.yue}搵到。", "${S.en} is where you find it.")
        "part_of" -> if (tFirst) j("${N.yue}係${S.yue}嘅一部分。", "${S.en} is the whole thing; this is a part of it.") else j("${S.yue}係${N.yue}嘅一部分。", "${S.en} is a part of it.")
        "function" -> if (tFirst) j("${S.yue}會用到${N.yue}。", "${S.en} is who or what uses it.") else j("${N.yue}會用到${S.yue}。", "${S.en} is what it uses.")
        "opposite" -> j("${S.yue}係相反。", "${S.en} is the opposite.")
        "sequence" -> if (tFirst) j("${S.yue}係之後先嚟。", "${S.en} comes after it.") else j("${S.yue}係之前嚟。", "${S.en} comes before it.")
        "action_object", "goes_with", "cause_effect" -> j("${S.yue}同${N.yue}有關，常常一齊出現。", "${S.en} goes with it.")
        else -> j("${S.yue}係唔同嘅字，不過意思相近。", "${S.en} is a different word in the same area.")
    }
}

