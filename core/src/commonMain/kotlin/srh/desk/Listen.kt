package srh.desk

import srh.core.isHan
import srh.speech.CharPron

/**
 * "聽新聞和經文": listening (and reading, speaking, sentence building) with graded news, Bible passages and short sermons, for a man who
 * loved the news and sermons and still listens out of habit, but no longer follows them (receptive aphasia on top of anomia).
 *
 * One passage = listen (sentence by sentence, the current one shown large) -> 2 to 4 comprehension questions, one at a time ->
 * rebuild one sentence from its chunks (written expression without typing or dragging) -> say a key word or read a sentence aloud.
 * Levels 1 to 5 grow the passage from one sentence to a paragraph and the options from 2 to 4; the level follows the log.
 */
enum class Genre(val title: String) { NEWS("新聞"), BIBLE("經文"), SERMON("講道"), CARER("照顧者的文章") }

class HandQ(val prompt: String, val right: String, val wrong: List<String>)

/** A passage. [sentences] are lists of chunks (joined, they are the sentence as written). [keys]: word in the text to picture id. */
class Passage(val id: String, val genre: Genre, val level: Int, val title: String, val source: String,
              val sentences: List<List<String>>, val keys: List<Pair<String, String>>, val questions: List<HandQ>, val statements: List<Pair<String, Boolean>>) {
    val lines: List<String> get() = sentences.map { it.joinToString("") }
    val text: String get() = lines.joinToString("")
}

/** One comprehension question. [pictures] runs parallel to options (null = no picture). [lead] is a statement to judge, shown above. */
class LQuestion(val kind: String, val prompt: String, val options: List<Option>, val pictures: List<String?> = options.map { null }, val lead: String? = null) {
    val rightIndex get() = options.indexOfFirst { it.correct }
}

/** The sentence-building task: [chunks] in the right order, [tiles] the order they are shown in (indexes into chunks). */
class Build(val sentence: String, val chunks: List<String>, val tiles: List<Int>,
            /** Every order that is right (2026-12-30: 「晚上我們一起看電視」 and 「我們晚上一起看電視」 are both right). First = as written. */
            val orders: List<List<Int>> = listOf(chunks.indices.toList())) {
    /** Tile label: the chunk without its trailing punctuation. */
    fun label(i: Int) = chunks[i].trimEnd { it in PUNCT }
    private fun fits(o: List<Int>, placed: List<Int>) = o.size > placed.size && o.subList(0, placed.size) == placed
    /** Whether tile [t] may come next after [placed]. */
    fun accepts(placed: List<Int>, t: Int) = orders.any { fits(it, placed) && it[placed.size] == t }
    /** The tile to show as the hint: next in the first right order that fits what he has placed. */
    fun next(placed: List<Int>): Int? = orders.firstOrNull { fits(it, placed) }?.get(placed.size)
    /** The text of [placed] as built: a chunk out of its written place loses its comma (「我今天下午兩點要去覆診。」). */
    fun text(placed: List<Int>): String {
        val body = placed.mapIndexed { k, i -> if (i == k) chunks[i] else label(i) }.joinToString("")
        // a whole sentence ending on a moved chunk still ends with the sentence's full stop
        val end = chunks.last().takeLastWhile { it in PUNCT }
        return if (placed.size == chunks.size && placed.last() != chunks.lastIndex) body + end else body
    }
}

/** What to say: a key word with its picture (levels 1-2) or a sentence to read aloud. */
class SayTask(val text: String, val picture: String?, val isWord: Boolean)

const val LISTEN_MAX_LEVEL = 5
internal const val PUNCT = "，。、；：？！,.;:?!「」『』（）() "

object Listening {
    val all: List<Passage> by lazy { parse(LISTEN_CONTENT) }

    fun parse(src: String): List<Passage> {
        val out = mutableListOf<Passage>()
        var head: List<String>? = null
        val sent = mutableListOf<List<String>>(); val keys = mutableListOf<Pair<String, String>>()
        val qs = mutableListOf<HandQ>(); val ts = mutableListOf<Pair<String, Boolean>>()
        fun flush() {
            val h = head ?: return
            out += Passage(h[0], Genre.valueOf(h[1].uppercase()), h[2].toInt(), h[3], h[4], sent.toList(), keys.toList(), qs.toList(), ts.toList())
            sent.clear(); keys.clear(); qs.clear(); ts.clear()
        }
        for (raw in src.lines()) {
            val l = raw.trim(); if (l.length < 2) continue
            val body = l.substring(2).trim()
            when (l[0]) {
                '@' -> { flush(); head = body.split('|').map { it.trim() } }
                'S' -> sent += body.split('/').filter { it.isNotEmpty() }
                'K' -> body.split(' ').filter { it.contains('=') }.forEach { keys += it.substringBefore('=') to it.substringAfter('=') }
                'Q' -> body.split('|').let { qs += HandQ(it[0], it[1], it.drop(2)) }
                'T' -> body.split('|').let { ts += it[0] to (it[1] == "1") }
            }
        }
        flush()
        return out
    }

    /** Options per question: 2 at level 1, 3 at level 2, then 4. */
    fun optionCount(level: Int) = when (level) { 1 -> 2; 2 -> 3; else -> 4 }
    /** Tiles in the sentence-building task. */
    fun chunkCount(level: Int) = when (level) { 1, 2 -> 3; 3 -> 4; else -> 5 }

    fun levelName(level: Int) = listOf("一句", "兩句", "三四句", "一小段（四五句）", "一段（五句以上）")[(level - 1).coerceIn(0, 4)]

    /**
     * A passage of one of [genres] at [level] (the nearest level if there is none), not among [recent] if possible.
     * [extra] are the carer's own texts, which come first when CARER is asked for.
     */
    fun pick(genres: Set<Genre>, level: Int, recent: Collection<String>, rng: Rng, extra: List<Passage> = emptyList()): Passage? {
        val pool = (all + extra).filter { it.genre in genres }
        if (pool.isEmpty()) return null
        val best = pool.minOf { kotlin.math.abs(it.level - level) }
        val at = pool.filter { kotlin.math.abs(it.level - level) == best }
        val fresh = at.filter { it.id !in recent }.ifEmpty { pool.filter { it.id !in recent && it.level <= level }.ifEmpty { at } }
        return rng.pick(fresh)
    }

    /**
     * The questions for one passage. [vocab] (written word to picture id) supplies distractor pictures and, for the carer's texts
     * (which have no hand-written questions), the "was X mentioned?" questions.
     */
    fun questions(p: Passage, level: Int, vocab: List<Pair<String, String>>, rng: Rng): List<LQuestion> {
        val n = optionCount(level)
        val out = mutableListOf<LQuestion>()
        val text = p.text
        // Picture question: which of these was mentioned?
        if (p.keys.isNotEmpty()) {
            val (word, pic) = rng.pick(p.keys)
            val others = (all.flatMap { it.keys } + vocab).filter { (w, pc) -> w !in text && !text.contains(w) && pc != pic && p.keys.none { it.second == pc } }
                .distinctBy { it.second }.distinctBy { it.first }
            val wrong = rng.shuffle(others).take(n - 1)
            if (wrong.size == n - 1) {
                val opts = rng.shuffle(listOf(word to pic) + wrong)
                out += LQuestion("pic", "剛才提到下面哪一樣？", opts.map { Option(it.first, it.first, it.first == word, if (it.first == word) "target" else "other") }, opts.map { it.second })
            }
        }
        // Hand-written questions: one at levels 1-2, two at 3, three at 4-5.
        val handN = when (level) { 1, 2 -> 1; 3 -> 2; else -> 3 } + if (p.genre == Genre.BIBLE) 1 else 0   // scripture has no true/false question
        for (q in rng.shuffle(p.questions).take(handN)) {
            val opts = rng.shuffle(listOf(q.right) + q.wrong.take(n - 1))
            out += LQuestion("wh", q.prompt, opts.map { Option(it, it, it == q.right, if (it == q.right) "target" else "other") })
        }
        // True or false.
        // Never for scripture: a "not right" statement would be a changed verse (2026-12-30: 唔想改寫聖經).
        if (p.statements.isNotEmpty() && p.genre != Genre.BIBLE) {
            val (s, t) = rng.pick(p.statements)
            out += LQuestion("tf", "以下說的，對不對？", listOf(Option("對", "對", t, "true"), Option("不對", "不對", !t, "false")), lead = s)
        }
        // The carer's texts: "was X mentioned?" with one word that is in the text and one that is not.
        if (p.questions.isEmpty() && p.statements.isEmpty()) {
            val inText = vocab.filter { text.contains(it.first) }.distinctBy { it.first }
            val notIn = vocab.filter { !text.contains(it.first) && inText.none { k -> k.second == it.second } }
            val picks = listOfNotNull(inText.takeIf { it.isNotEmpty() }?.let { rng.pick(it) to true }, notIn.takeIf { it.isNotEmpty() }?.let { rng.pick(it) to false })
            for ((w, yes) in rng.shuffle(picks)) out += LQuestion("yn", "剛才有沒有提到「${w.first}」？", listOf(Option("有", "有", yes, "yes"), Option("沒有", "沒有", !yes, "no")), lead = null)
        }
        return out
    }

    /** One sentence to rebuild from [chunkCount] tiles (adjacent chunks merged, shortest pairs first), shown in a shuffled order. */
    fun build(p: Passage, level: Int, rng: Rng): Build? {
        val k = chunkCount(level)
        val cands = p.sentences.filter { s -> s.size >= 3 && s.joinToString("").count(::isHan) in 5..28 && !parallel(merge(s, k)) }
            .ifEmpty { p.sentences.filter { it.size >= 2 } }
        if (cands.isEmpty()) return null
        // Shorter sentences at lower levels.
        val sorted = cands.sortedBy { it.joinToString("").length }
        val s = if (level <= 2) sorted.first() else rng.pick(sorted.take(maxOf(1, sorted.size / 2 + 1)))
        val chunks = merge(s, k)
        var order = rng.shuffle(chunks.indices.toList())
        var tries = 0
        while (order == chunks.indices.toList() && chunks.size > 1 && tries++ < 10) order = rng.shuffle(chunks.indices.toList())
        return Build(chunks.joinToString(""), chunks, order)
    }

    /** Chunks that could swap places and still be right (凡事包容，凡事相信) or that look the same: such a sentence has no single order. */
    fun parallel(chunks: List<String>): Boolean {
        val labels = chunks.map { it.trimEnd { c -> c in PUNCT } }
        if (labels.toSet().size < labels.size) return true
        val starts = labels.filter { it.length >= 3 }.map { it.take(2) }
        return starts.toSet().size < starts.size
    }

    fun merge(chunks: List<String>, k: Int): List<String> {
        val c = chunks.toMutableList()
        while (c.size > k) {
            var best = 0
            for (i in 0 until c.size - 1) if (c[i].length + c[i + 1].length < c[best].length + c[best + 1].length) best = i
            c[best] = c[best] + c[best + 1]; c.removeAt(best + 1)
        }
        return c
    }

    /** Levels 1-2: a key word with its picture if there is one; otherwise a sentence (the shortest that is not trivial) to read aloud. */
    fun say(p: Passage, level: Int, rng: Rng): SayTask {
        if (level <= 2 && p.keys.isNotEmpty()) { val (w, pic) = rng.pick(p.keys); return SayTask(w, pic, true) }
        val lines = p.lines.map { clean(it) }
        val max = when (level) { 1, 2 -> 12; 3 -> 18; else -> 26 }
        val fit = lines.filter { it.count(::isHan) in 4..max }
        val s = if (fit.isNotEmpty()) rng.pick(fit) else lines.minByOrNull { it.length }!!.let { l -> if (l.count(::isHan) > max) firstClause(l, max) else l }
        return SayTask(s, null, false)
    }

    private fun clean(s: String) = s.trim()
    private fun firstClause(s: String, max: Int): String {
        val parts = s.split('，', '；', '：')
        val b = StringBuilder()
        for (p in parts) { if (b.isNotEmpty() && (b.length + p.length) > max) break; if (b.isNotEmpty()) b.append('，'); b.append(p) }
        return b.toString().trimEnd { it in PUNCT } + "。"
    }

    /**
     * How much of [target] was read aloud, 0..1, from the recogniser's transcript [heard]: longest common subsequence of syllables,
     * compared by sound without tone (his tones are imprecise, and a homophone character is not an error). Unknown characters compare as is.
     */
    fun readScore(target: String, heard: String, pron: CharPron): Double {
        fun toks(s: String) = s.filter(::isHan).map { c -> pron.pronounce(c.toString())?.firstOrNull()?.sound ?: c.toString() }
        val a = toks(target); val b = toks(heard)
        if (a.isEmpty()) return 0.0
        val dp = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in 1..a.size) for (j in 1..b.size) dp[i][j] = if (a[i - 1] == b[j - 1]) dp[i - 1][j - 1] + 1 else maxOf(dp[i - 1][j], dp[i][j - 1])
        return dp[a.size][b.size].toDouble() / a.size
    }
    fun verdictOf(score: Double) = when { score >= 0.8 -> "RIGHT"; score >= 0.5 -> "CLOSE"; else -> "NOT_YET" }

    /**
     * A carer's own text (today's news, the verses of Sunday's sermon) as a passage: split into sentences, each sentence into chunks at
     * commas and then into words found in [vocab] (two characters at a time otherwise); key words are the vocab words in it that have a picture.
     */
    fun fromText(id: String, title: String, text: String, vocab: List<Pair<String, String>>): Passage {
        val sentences = splitSentences(text).take(40).map { chunk(it, vocab.map { v -> v.first }) }
        val han = text.count(::isHan)
        val level = when { sentences.size <= 1 && han <= 25 -> 1; sentences.size <= 2 && han <= 50 -> 2; sentences.size <= 4 && han <= 100 -> 3; sentences.size <= 6 && han <= 180 -> 4; else -> 5 }
        val keys = vocab.filter { text.contains(it.first) && it.first.length >= 2 }.sortedByDescending { it.first.length }.distinctBy { it.second }.take(6)
        return Passage(id, Genre.CARER, level, title.ifBlank { sentences.firstOrNull()?.joinToString("")?.take(12) ?: "文章" }, "照顧者加入", sentences, keys, emptyList(), emptyList())
    }

    fun splitSentences(text: String): List<String> {
        val out = mutableListOf<String>(); val b = StringBuilder()
        for (c in text.replace('\r', '\n')) {
            if (c == '\n') { if (b.isNotBlank()) out += b.toString().trim(); b.clear(); continue }
            b.append(c)
            if (c in "。！？；!?") { if (b.isNotBlank()) out += b.toString().trim(); b.clear() }
        }
        if (b.isNotBlank()) out += b.toString().trim()
        return out.filter { s -> s.any(::isHan) }
    }

    /** Chunks of a sentence: split after commas; long clauses split again into known words, else pairs of characters. */
    fun chunk(sentence: String, words: List<String>): List<String> {
        val clauses = mutableListOf<String>(); val b = StringBuilder()
        for (c in sentence) { b.append(c); if (c in "，、：,:") { clauses += b.toString(); b.clear() } }
        if (b.isNotEmpty()) clauses += b.toString()
        val known = words.filter { it.length >= 2 }.sortedByDescending { it.length }
        val out = mutableListOf<String>()
        for (cl in clauses) {
            if (cl.count(::isHan) <= 4) { out += cl; continue }
            var i = 0; val parts = mutableListOf<String>()
            while (i < cl.length) {
                val w = known.firstOrNull { cl.startsWith(it, i) }
                val len = w?.length ?: minOf(2, cl.length - i)
                var piece = cl.substring(i, i + len); i += len
                while (i < cl.length && cl[i] in PUNCT) { piece += cl[i]; i++ }   // punctuation stays on the chunk before it
                parts += piece
            }
            out += merge(parts, maxOf(1, (cl.length + 2) / 3))
        }
        return out
    }

    // ---- Levels and the carer's summary, from the log (type desk_listen) ----

    val questionKinds = setOf("pic", "wh", "tf", "yn")
    const val WINDOW = 8
    const val NEED = 7

    /** Up when 7 of the last 8 questions at the level were right first time without looking at the text; down when 3 of the last 5 were missed. */
    fun nextLevel(recs: List<Rec>, current: Int): Int {
        val all = recs.filter { it.type == "desk_listen" && it.kind in questionKinds }
        val at = all.drop(all.indexOfLast { it.level > current } + 1).filter { it.level == current }
        val recent = at.takeLast(WINDOW)
        if (recent.size >= WINDOW && recent.count { it.right && !it.hinted } >= NEED && current < LISTEN_MAX_LEVEL) return current + 1
        val last5 = at.takeLast(5)
        if (last5.size == 5 && last5.count { !it.right } >= 3 && current > 1) return current - 1
        return current
    }

    fun insight(recs: List<Rec>, level: Int): Tracker.Insight? {
        val r = recs.filter { it.type == "desk_listen" }
        if (r.isEmpty()) return null
        val lines = mutableListOf("現在第 $level 級：${levelName(level)}。")
        val q = r.filter { it.kind in questionKinds }.takeLast(20)
        if (q.isNotEmpty()) lines += "最近 ${q.size} 條理解題答對 ${q.count { it.right }} 條" + (q.count { it.hinted }.takeIf { it > 0 }?.let { "（其中 $it 條先看了文字）" } ?: "") + "。"
        fun acc(k: String) = q.filter { it.kind == k }.let { if (it.size >= 3) it.count { x -> x.right } * 100 / it.size else null }
        val wh = acc("wh"); val tf = acc("tf"); val pic = acc("pic")
        if (pic != null && wh != null && pic - wh >= 30) lines += "認出提到的東西（圖片題 $pic%）比回答「誰、甚麼、哪裏」（$wh%）容易：他抓到關鍵詞，但未完全明白句子。"
        if (tf != null && tf < 60) lines += "「對不對」題只答對 $tf%：判斷句子意思仍然困難，可以和他一起再聽一次，再討論。"
        val looked = q.count { it.hinted }
        if (q.size >= 6 && looked * 2 >= q.size) lines += "常常要看文字才答到：閱讀可能比聆聽好，平日聽新聞時可以開字幕。"
        val b = r.filter { it.kind == "build" }.takeLast(10)
        if (b.isNotEmpty()) lines += "砌句：最近 ${b.size} 句，一次砌對 ${b.count { it.right }} 句。"
        val s = r.filter { it.kind == "say" }.takeLast(10)
        if (s.isNotEmpty()) lines += "讀出／說出：最近 ${s.size} 次，說對 ${s.count { it.right }} 次。"
        val byGenre = r.filter { it.kind in questionKinds }.takeLast(40).groupBy { it.concept }.filter { it.value.size >= 4 }
        if (byGenre.size >= 2) lines += byGenre.entries.joinToString("，") { (g, v) -> "${runCatching { Genre.valueOf(g).title }.getOrDefault(g)} ${v.count { it.right } * 100 / v.size}%" } + "。"
        return Tracker.Insight("聽新聞和經文", lines)
    }
}
