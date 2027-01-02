package srh.desk

import srh.core.Bank
import srh.core.BankItem
import srh.core.CueKind
import srh.core.ItemCues
import srh.core.Lang
import srh.core.Verdict
import srh.core.Written

/** One step of the hint ladder: a question and its answer, shown (書面語) and said (Cantonese). [model] is the last step: the word itself. */
class Hint(val kind: String, val shown: String, val spoken: String, val model: Boolean = false)

/** A word to name from its picture. [shown] is the written form, [spoken] the Cantonese word the voice says and the speech check expects. */
class NamingItem(val id: String, val shown: String, val spoken: String, val jyutping: String, val english: String, val hints: List<Hint>,
                 val category: String = "") {
    /** The question to fit the word: an object, an action, how something is, a person, a place... (2026-12-22: "這是甚麼？" under the
     *  picture for 厚 made him look for an object). Shown (書面語) and spoken (Cantonese). */
    val question: Pair<String, String> get() = NamingSession.question(category)
}

/**
 * Picture naming for word-finding (anomia), with a least-to-most hint ladder: what it is for, where it is, a clue, a sentence to finish,
 * its first sound (a sound-alike character, as the patient practises alone), then the word itself to repeat. Each hint is the item's
 * own checked cue (srh.core.ItemCues): never another word that could compete with the target (carer interview, 2026-12-12).
 * A word missed is asked again once at the end of the session, after the others (spaced retrieval within the session).
 */
class NamingSession(items: List<NamingItem>, val session: String, private val now: () -> Long) {
    private val queue = ArrayDeque(items)
    private val retried = mutableSetOf<String>()
    private val log = mutableListOf<String>()
    var current: NamingItem? = queue.removeFirstOrNull(); private set
    /** Hints shown so far for the current word. */
    var hintsUsed = 0; private set
    private var startedAt = now()
    val done get() = current == null
    /** Words still to answer, this one included (a missed word comes back once, so this can grow). */
    val left get() = queue.size + (if (current != null) 1 else 0)
    var right = 0; private set
    var total = 0; private set
    /** Words named on first sight with no hint, and the time each first answer took: they set the next session's level. */
    var unaided = 0; private set
    val times = mutableListOf<Long>()
    private val seen = mutableSetOf<String>()

    /** The next hint, or null when the ladder is used up. */
    fun nextHint(): Hint? {
        val c = current ?: return null
        val h = c.hints.getOrNull(hintsUsed) ?: return null
        hintsUsed++
        return h
    }
    val modelShown get() = current?.hints?.getOrNull(hintsUsed - 1)?.model == true

    /**
     * Record the answer and move on. [source] is "asr" (speech check), "self" (he rated himself) or "carer".
     * A word not named (or named only after the model) comes back once at the end.
     */
    fun answer(v: Verdict, source: String, heard: String? = null) {
        val c = current ?: return
        total++
        val unaided = hintsUsed == 0
        if (v == Verdict.RIGHT && !modelShown) right++
        if (seen.add(c.id)) { times += now() - startedAt; if (v == Verdict.RIGHT && unaided) this.unaided++ }
        log += LogLine.of("type" to "desk_naming", "session" to session, "at" to now(), "concept" to c.id, "lang" to "yue",
            "verdict" to v.name, "hints" to hintsUsed, "after_model" to modelShown, "unaided" to unaided, "source" to source,
            "heard" to heard, "ms" to (now() - startedAt))
        // asked again later, never straight after itself (2027-01-02: the same question twice in a row)
        if ((v != Verdict.RIGHT || modelShown) && c.id !in retried && queue.isNotEmpty()) { retried += c.id; queue.addLast(c) }
        current = queue.removeFirstOrNull(); hintsUsed = 0; startedAt = now()
    }

    fun drainLog(): List<String> = log.toList().also { log.clear() }

    /**
     * The level for next time, from how many words he named unaided and how quickly (2026-12-23: levels should follow both the
     * answers and the time taken). Up when nearly all came unaided within [FAST_MS] each (median; his speech is slow, so the bar is
     * generous); down when fewer than half came unaided.
     */
    fun nextLevel(level: Int, max: Int = 3): Int {
        val n = seen.size; if (n == 0) return level
        val median = times.sorted()[times.size / 2]
        return when {
            unaided >= n - 1 && median <= FAST_MS -> (level + 1).coerceAtMost(max)
            unaided * 2 < n -> (level - 1).coerceAtLeast(1)
            else -> level
        }
    }

    companion object {
        const val FAST_MS = 15000L
        /** Ladder order, least help first. At most [maxCues] item cues, then the first sound, then the model. */
        private val order = listOf(CueKind.USE, CueKind.PLACE, CueKind.CLUE, CueKind.GROUP, CueKind.CARRIER)

        fun hintsFor(b: BankItem, maxCues: Int = 3): List<Hint> {
            val cues = ItemCues.of(b.id).sortedBy { order.indexOf(it.kind) }.take(maxCues).map { c ->
                val q = ItemCues.question(c.kind, c.key, Lang.YUE)
                // 佢 in a cue: the animal (牠) or person (他/她) itself; in a sentence to finish, or about an action or feeling, a person (他);
                // otherwise the thing itself (它: "佢做乜？一直跳" for the heart)
                val own = Written.pronounFor(b.category, b.id)
                val who = if (own == '它' && (c.kind == CueKind.CARRIER || b.category in setOf("action", "adjective", "feeling"))) '他' else own
                Hint(c.kind.name, Written.swc(q, who) + "　" + Written.swc(c.yue, who), q + c.yue)
            }
            val fs = ItemCues.firstSound(b.yue, Lang.YUE, b.jyutping, carerPresent = false)
            val first = if (fs.isBlank()) null else if (ItemCues.isSoundAlikeCue(fs)) Hint("FIRST_SOUND", "讀音好像「${fs.removePrefix("好似「").removeSuffix("」")}」", "讀音$fs")
                else Hint("FIRST_SOUND", "第一個字是「$fs」", "第一個字係$fs")
            val model = Hint("MODEL", shownWord(b), b.yue, model = true)
            // A word of two or more characters: its first character is the first hint (2026-12-24: "多於一個字的答案系統可以說出第一個
            // 字作為提示"); the Cantonese character, as that is the word he says.
            val han = b.yue.filter { srh.core.isHan(it) }
            if (han.length >= 2) return listOf(Hint("FIRST_SOUND", "第一個字是「${han[0]}」", "第一個字係${han[0]}")) + cues + model
            return cues + listOfNotNull(first) + model
        }

        val ABSTRACT = setOf("social", "phrase", "time")

        fun shownWord(b: BankItem): String = Written.swc(b.yue)

        fun item(b: BankItem) = NamingItem(b.id, shownWord(b), b.yue, b.jyutping, b.english, hintsFor(b), b.category)

        fun question(category: String): Pair<String, String> = when (category) {
            "action" -> "他在做甚麼？" to "佢做緊乜嘢？"
            "adjective" -> "圖中的東西是怎樣的？" to "幅圖入面嘅嘢係點樣㗎？"
            "feeling" -> "他覺得怎樣？" to "佢覺得點呀？"
            "people" -> "這是誰？" to "呢個係邊個？"
            "place" -> "這是甚麼地方？" to "呢度係乜嘢地方？"
            "time" -> "這是甚麼時候？" to "呢個係幾時？"
            "social" -> "這時候會說甚麼？" to "呢個時候會講乜嘢？"
            else -> "這是甚麼？" to "呢個係乜嘢？"
        }

        /**
         * Words for one session: pictured everyday words (not probes), at most [difficulty], not practised in [recent], mixed categories
         * (no category priming: a block of fruit makes every answer "fruit"). [hasPicture] says whether the pack has a picture for an id.
         */
        fun pick(bank: Bank, hasPicture: (String) -> Boolean, difficulty: Int, recent: Set<String>, n: Int, rng: Rng): List<BankItem> {
            // No words too abstract to picture (2026-12-23: 「你嘅」 could not be told from its picture): greetings, question words,
            // pronouns and times of day are left to the sentence and listening activities.
            val pool = bank.words.filter { it.id in bank.trainable.toSet() && hasPicture(it.id) && it.difficulty <= difficulty && ItemCues.known(it.id) &&
                it.category !in ABSTRACT }
            val fresh = pool.filter { it.id !in recent }.ifEmpty { pool }
            val byCat = rng.shuffle(fresh).groupBy { it.category }.values.map { it.toMutableList() }.toMutableList()
            val out = mutableListOf<BankItem>()
            while (out.size < n && byCat.any { it.isNotEmpty() }) for (g in rng.shuffle(byCat)) { if (out.size < n && g.isNotEmpty()) out += g.removeAt(0) }
            return out
        }
    }
}
