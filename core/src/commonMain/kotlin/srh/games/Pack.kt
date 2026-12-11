package srh.games

import kotlin.random.Random

/** A small JSON reader (objects become Map, arrays List, numbers Double, plus String, Boolean, null) so the core needs no library. */
object Json {
    fun parse(s: String): Any? { val p = P(s); val v = p.value(); p.ws(); require(p.i == s.length) { "trailing text at ${p.i}" }; return v }
    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            return when (val c = s[i]) {
                '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws(); if (s[i] == '}') { i++; return m }
                    while (true) { ws(); val k = str(); ws(); require(s[i++] == ':'); m[k] = value(); ws(); val d = s[i++]; if (d == '}') return m; require(d == ',') } ; @Suppress("UNREACHABLE_CODE") m }
                '[' -> { i++; val l = ArrayList<Any?>(); ws(); if (s[i] == ']') { i++; return l }
                    while (true) { l += value(); ws(); val d = s[i++]; if (d == ']') return l; require(d == ',') } ; @Suppress("UNREACHABLE_CODE") l }
                '"' -> str()
                't' -> { i += 4; true }
                'f' -> { i += 5; false }
                'n' -> { i += 4; null }
                else -> { val st = i; while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++; require(i > st) { "bad json at $st: $c" }; s.substring(st, i).toDouble() }
            }
        }
        fun str(): String {
            require(s[i++] == '"'); val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(e)
                    }
                    else -> sb.append(c)
                }
            }
        }
    }
}

class PackQuestion(val id: String, val kind: String, val q: T, val ans: T)
class PackTurn(val n: Int, val speaker: String, val text: T)
class PackScript(val id: String, val title: T, val level: Int, val turns: List<PackTurn>)
class PackPQ(val kind: String, val q: T, val ans: T)
class PackPassage(val id: String, val level: Int, val title: T, val text: T, val questions: List<PackPQ>)
class PackSentence(val id: String, val level: Int, val text: T)
class PackLink(val a: String, val b: String, val rel: String)

/** The content pack's language tables (content/pack/pack.json): sentences, questions, role-play scripts, passages and word links. */
class PackContent(
    /** Words with a picture in the pack: id to cell (key = id, so the app shows the pack photo). */
    val cells: Map<String, Cell>, private val cat: Map<String, String>, private val group: Map<String, String>,
    val sentences: List<PackSentence>, val questions: List<PackQuestion>, val scripts: List<PackScript>, val passages: List<PackPassage>, val links: List<PackLink>,
) {
    private val partners: Map<String, Set<String>> = links.flatMap { listOf(it.a to it.b, it.b to it.a) }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    fun related(a: String, b: String) = b in (partners[a] ?: emptySet())

    /** The big weighted word-link network (network.tsv), when the app has loaded it. */
    var network: WordNetwork? = null
    /** A link question from the network: half picture-only, half text (any word with a Cantonese reading we trust). Null if there is no network. */
    fun networkLink(level: Int, rng: Random): PickQ? = network?.question(level, rng, cells, pictureOnly = rng.nextBoolean())

    /**
     * Reply-choice exchanges from the role-play scripts: what the other person says, the reply that fits, and (as [Content.Exchange.near])
     * a reply from a different script. A reply from the same script is never used as a wrong choice: in the audit about one in four also fitted.
     */
    fun exchanges(maxLevel: Int): List<Content.Exchange> {
        val use = scripts.filter { it.level <= maxLevel }
        return use.withIndex().flatMap { (i, s) ->
            val elsewhere = (1 until use.size).asSequence().map { use[(i + it) % use.size] }.flatMap { o -> o.turns.filter { it.speaker == "patient" }.asSequence() }
            s.turns.zipWithNext().filter { (a, b) -> a.speaker == "other" && b.speaker == "patient" }.mapNotNull { (a, b) ->
                val near = elsewhere.firstOrNull { it.text.en != b.text.en && it.text.yue != b.text.yue } ?: return@mapNotNull null
                Content.Exchange("🗣️", a.text, b.text, near.text, group = s.id)
            }
        }
    }

    /** Link types where a "near" wrong option (same kind of thing as the answer) is too often also right (kitchen: oven, but also fridge). */
    private val farOnly = setOf("place_of", "action_object", "wears", "used_for_by", "cause_effect")
    /**
     * Link questions drawn from the pack: cue, the linked answer, and distractors that are not linked to the cue in any way (in the pack, and
     * in the word network when it is loaded). For place, action, wearing, user and cause links every distractor is a different kind of thing.
     */
    fun link(level: Int, rng: Random): PickQ? {
        val usable = links.filter { it.a in cells && it.b in cells }
        if (usable.isEmpty()) return null
        val l = usable.pick(rng)
        val cue = l.a; val ans = l.b
        val net = network; val ci = net?.indexOf(cue); val ai = net?.indexOf(ans)
        fun netLinked(d: String): Boolean { if (net == null) return false; val di = net.indexOf(d) ?: return false
            return (ci != null && net.related(ci, di)) || (ai != null && net.linked(ai, di)) }
        // a distractor must not be linked to the cue, nor share the answer's group (a spoon is as good as a knife for a fork)
        val pool = cells.keys.filter { it != cue && it != ans && !related(cue, it) && group[it] != group[ans] && group[it] != group[cue] && !netLinked(it) }
        val near = if (l.rel in farOnly) emptyList() else pool.filter { cat[it] == cat[ans] }.shuffled(rng)
        val far = pool.filter { cat[it] != cat[ans] && cat[it] != cat[cue] }.shuffled(rng)
        val n = when (level) { 1 -> 2; 2 -> 3; else -> 4 }
        val wrong = (if (level >= 2) near.take(if (level >= 3) 2 else 1) else emptyList()) + far
        if (wrong.distinct().size < n - 1) return null
        val opts = (wrong.distinct().take(n - 1).map { cells.getValue(it) } + cells.getValue(ans)).shuffled(rng)
        val prompt = when (l.rel) {
            "used_for_by" -> T("邊個會用佢？", "Who uses it?"); "place_of" -> T("嗰度有乜嘢／邊個？", "What or who is found there?")
            "part_of" -> T("佢係邊樣嘅一部分？", "What is it part of?"); "opposite" -> T("邊個係佢嘅相反？", "Which is the opposite?")
            "same_group" -> T("邊個同佢同一類？", "Which is in the same group?"); "action_object" -> T("呢個動作配邊樣嘢？", "What goes with this action?")
            "maker_product" -> T("佢出產乜嘢？", "What does it give or make?"); "wears" -> T("呢度著乜嘢？", "What do you wear on it?")
            "cause_effect" -> T("噉會點？", "What happens then?"); "sequence" -> T("跟住做乜嘢？", "What comes next?")
            else -> T("邊個同佢最啱一齊？", "Which one goes with it best?")
        }
        return PickQ(Game.LINK, level, prompt, Stim.Big(cells.getValue(cue)), opts, listOf(opts.indexOf(cells.getValue(ans))))
    }

    /** Answer-the-question items: yes/no questions, and who/what/where/why/how/when questions as a choice of answers. */
    fun answer(level: Int, rng: Random): PickQ? {
        val general = questions.filter { !it.kind.endsWith("_personal") && it.kind != "choice" }
        val yn = general.filter { it.kind == "yn" }
        val wh = general.filter { it.kind.startsWith("wh_") && (level >= 3 || it.kind in setOf("wh_what", "wh_where", "wh_who")) }
        if (level == 1 || wh.isEmpty() || (yn.isNotEmpty() && rng.nextInt(3) == 0)) {
            val q = yn.ifEmpty { return null }.pick(rng); val yes = q.ans.en.lowercase() == "yes"
            return PickQ(Game.ANSWER, level, q.q, Stim.None, listOf(Gen.YES, Gen.NO), listOf(if (yes) 0 else 1))
        }
        val q = wh.pick(rng); val right = Cell("", q.ans.en, q.ans.yue)
        val n = when (level) { 2 -> 3; else -> 4 }
        // wrong answers of the same kind (a "why" gets other "because" answers), so the right one cannot be picked out by its form
        val same = wh.filter { it.kind == q.kind && it.ans.en != q.ans.en && it.ans.yue != q.ans.yue }.map { Cell("", it.ans.en, it.ans.yue) }.distinct().shuffled(rng)
        val wrong = (same + wh.filter { it.kind != q.kind && it.ans.en != q.ans.en }.map { Cell("", it.ans.en, it.ans.yue) }.distinct().shuffled(rng)).distinct().take(n - 1)
        val opts = (wrong + right).shuffled(rng)
        return PickQ(Game.ANSWER, level, q.q, Stim.None, opts, listOf(opts.indexOf(right)))
    }

    /** A passage with one of its questions, for reading comprehension. */
    fun passageQuestion(level: Int, rng: Random): PickQ? {
        val maxLv = when (level) { 1, 2 -> 1; 3, 4 -> 2; else -> 3 }
        val p = passages.filter { it.level <= maxLv && it.questions.isNotEmpty() }.ifEmpty { return null }.pick(rng)
        val q = p.questions.pick(rng)
        val passage = p.text
        return if (q.kind == "yn") PickQ(Game.STORY, level, q.q, Stim.None, listOf(Gen.YES, Gen.NO), listOf(if (q.ans.en.lowercase() == "yes") 0 else 1), passage = passage, hidePassage = level >= 4)
        else {
            val right = Cell("", q.ans.en, q.ans.yue)
            // same kind of answer first (who with who, where with where); never an answer this passage would also support
            val mine = p.questions.map { it.ans.en }.toSet()
            val all = passages.flatMap { it.questions }.filter { it.kind != "yn" && it.ans.en != q.ans.en && it.ans.en !in mine }
            val wrong = (all.filter { it.kind == q.kind }.map { Cell("", it.ans.en, it.ans.yue) }.distinct().shuffled(rng) + all.map { Cell("", it.ans.en, it.ans.yue) }.distinct().shuffled(rng)).distinct().take(3)
            val opts = (wrong + right).shuffled(rng)
            PickQ(Game.STORY, level, q.q, Stim.None, opts, listOf(opts.indexOf(right)), passage = passage, hidePassage = level >= 4)
        }
    }

    /** Sentences to build from tiles: Cantonese by character, English by word; short enough for the level. */
    fun buildable(level: Int, lang: srh.core.Lang): List<Content.Sentence> = sentences.filter { it.level == level }.mapNotNull { s ->
        val yue = s.text.yue.filter { it !in "，。？！、 ,.?!" }.map { it.toString() }
        val en = s.text.en.trimEnd('.', '?', '!').split(" ").filter { it.isNotEmpty() }
        if (yue.size in 2..9 && en.size in 2..9) Content.Sentence(level, "💬", en, yue) else null
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun parse(json: String): PackContent {
            val root = Json.parse(json) as Map<String, Any?>
            fun list(k: String) = (root[k] as? List<Map<String, Any?>>) ?: emptyList()
            fun s(m: Map<String, Any?>, k: String) = (m[k] as? String) ?: ""
            val items = list("items")
            val cells = items.filter { s(it, "img").isNotEmpty() }.associate { s(it, "id") to Cell(s(it, "emoji").ifEmpty { "❓" }, s(it, "en"), s(it, "yue"), s(it, "id")) }
            val cat = items.associate { s(it, "id") to s(it, "cat") }
            val group = items.associate { s(it, "id") to s(it, "group").ifEmpty { s(it, "id") } }
            val turns = list("script_turns").groupBy { s(it, "script") }.map { (id, ts) ->
                val f = ts.first()
                PackScript(id, T(s(f, "title_yue"), s(f, "title_en"), person = true), (f["level"] as? Double)?.toInt() ?: 1,
                    ts.sortedBy { (it["n"] as Double).toInt() }.map { PackTurn((it["n"] as Double).toInt(), s(it, "speaker"), T(s(it, "yue"), s(it, "en"), person = true)) })
            }
            val pq = list("passage_questions").groupBy { s(it, "passage") }
            return PackContent(cells, cat, group,
                list("sentences").map { PackSentence(s(it, "id"), (it["level"] as Double).toInt(), T(s(it, "yue"), s(it, "en"), person = true)) },
                list("questions").map { PackQuestion(s(it, "id"), s(it, "kind"), T(s(it, "yue"), s(it, "en"), person = true), T(s(it, "ans_yue"), s(it, "ans_en"), person = true)) },
                turns,
                list("passages").map { p -> PackPassage(s(p, "id"), (p["level"] as Double).toInt(), T(s(p, "title_yue"), s(p, "title_en"), person = true), T(s(p, "yue"), s(p, "en"), person = true),
                    (pq[s(p, "id")] ?: emptyList()).map { PackPQ(s(it, "kind"), T(s(it, "yue"), s(it, "en"), person = true), T(s(it, "ans_yue"), s(it, "ans_en"), person = true)) }) },
                list("links").map { PackLink(s(it, "a"), s(it, "b"), s(it, "rel")) })
        }
    }
}
