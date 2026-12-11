package srh.core

/**
 * The kinds of naming cue an item can have, least to most help. FIRST_SOUND is made from the word itself, so every item has it;
 * every other kind is offered only when the item has a checked answer for it (content/src/cues.tsv, tools/gen_cues.py).
 */
enum class CueKind { GROUP, USE, PLACE, CLUE, CARRIER, FIRST_SOUND }

/** One cue for one item: the answer in both languages; [key] says what a CLUE is about (order, when, who, does, with, like, opposite). */
class ItemCue(val kind: CueKind, val yue: String, val en: String, val key: String = "") {
    fun of(lang: Lang) = if (lang == Lang.YUE) yue else en
}

/**
 * Item-specific cues (Say it hint ladder, self-cueing card, carer coaching). A cue is never offered for an item that has no sensible
 * answer for it: "Thursday" has a group (a day of the week), a clue (the day after Wednesday), a sentence to finish and its first sound,
 * but no "what is it for" or "where is it". No answer contains the item's own word (checked when the data is generated, and by the tests).
 */
object ItemCues {
    private val rows: Map<String, List<ItemCue>> by lazy { parse(CueData.ROWS) }

    internal fun parse(text: String): Map<String, List<ItemCue>> = text.lineSequence().filter { it.isNotBlank() }.associate { l ->
        val p = l.split('|')
        fun cue(k: CueKind, y: Int, e: Int, key: String = "") = if (p[y].isEmpty() || p[e].isEmpty()) null else ItemCue(k, p[y], p[e], key)
        p[0] to listOfNotNull(cue(CueKind.GROUP, 1, 2), cue(CueKind.USE, 3, 4), cue(CueKind.PLACE, 5, 6), cue(CueKind.CLUE, 8, 9, p[7]), cue(CueKind.CARRIER, 10, 11))
    }

    /** Items with checked cue data (every item of the content pack). */
    val ids: Set<String> get() = rows.keys
    fun known(id: String) = id in rows
    /** The cues this item has an answer for, in ladder order (first sound not included: see [firstSound]). Empty for unknown items. */
    fun of(id: String): List<ItemCue> = rows[id] ?: emptyList()
    fun get(id: String, kind: CueKind): ItemCue? = of(id).firstOrNull { it.kind == kind }

    /**
     * The first sound of a word: Cantonese its first syllable (one character), English its first letter, or the two letters of one sound (th, sh, ch ...).
     * A one-character Cantonese word: its first character is the whole answer. With a carer at the screen ([carerPresent]) the cue is the
     * opening sound in Jyutping (杯 bui1 -> b…), a prompt for the carer to say. On their own the person gets a near-neighbour with the same
     * onset and rhyme in ANOTHER tone, said aloud and shown (杯 bui1 -> 好似「背」 bui3, [soundAlikeCue]): Jyutping letters mean nothing to most
     * readers. Never an exact homophone (筆 bat1 -> 畢 bat1 would say the answer, and repeating it would count as naming). None: the onset.
     */
    fun firstSound(word: String, lang: Lang, jyutping: String? = null, carerPresent: Boolean = true): String {
        val w = Gloss.strip(word).trim()
        if (w.isEmpty()) return ""
        if (lang == Lang.YUE && w.length == 1 && !carerPresent) soundAlikeCue(w, jyutping)?.let { return it }
        if (lang == Lang.YUE && w.length == 1) return jyutping?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { jyutOnset(it) + "…" } ?: ""
        if (lang == Lang.YUE) return w.take(1)
        val lower = w.lowercase()
        val n = if (lower.length > 2 && lower.take(2) in DIGRAPHS) 2 else 1
        return w.take(n).replaceFirstChar { it.uppercase() } + "…"
    }
    private val alike: Map<String, String> by lazy {
        SoundAlikeData.ROWS.lineSequence().filter { it.isNotBlank() }.associate { l -> l.split('|').let { "${it[0]}|${it[1]}" to it[2] } }
    }
    /**
     * A common character with the same onset and rhyme as a one-character Cantonese word but a different tone (never the same tone, never a
     * normal tone merger of it: Rulings.mergedTones), and never a word in the library itself: 杯 bui1 -> 背 bui3, 豬 zyu1 -> 住 zyu6.
     * From the HKCanCor corpus, hand-checked (tools/gen_sound_alike.py). Null when there is none (the cue is then the onset).
     */
    fun soundAlike(word: String, jyutping: String?): String? {
        val syl = jyutping?.trim()?.lowercase()?.split(' ')?.firstOrNull()?.takeIf { it.isNotEmpty() } ?: return alike.entries.firstOrNull { it.key.startsWith("$word|") }?.value
        return alike["$word|$syl"]
    }
    /** The spoken sound-alike cue (好似「背」), or null. Spoken Cantonese in every written style: it is said aloud. */
    fun soundAlikeCue(word: String, jyutping: String?): String? = soundAlike(word, jyutping)?.let { "好似「$it」" }
    /** The sound-alike character's own Jyutping (背 -> bui3), or null. */
    fun soundAlikeJyutping(word: String, jyutping: String?): String? {
        val a = soundAlike(word, jyutping) ?: return null
        return alikeJp[a]
    }
    private val alikeJp: Map<String, String> by lazy {
        SoundAlikeData.ROWS.lineSequence().filter { it.isNotBlank() }.associate { l -> l.split('|').let { it[2] to it[3] } }
    }
    /** True when a cue line is a sound-alike cue (it is played aloud when shown). */
    fun isSoundAlikeCue(line: String) = line.startsWith("好似「") && line.endsWith("」")

    /** The Jyutping initial (gw, kw, ng, b, ...); a syllable with no initial gives its first letter (屋 uk1 -> u). */
    private fun jyutOnset(jp: String): String {
        val syl = jp.split(' ').first()
        for (i in listOf("gw", "kw", "ng")) if (syl.startsWith(i) && syl.length > 2) return i
        return syl.take(1)
    }
    private val DIGRAPHS = setOf("th", "sh", "ch", "ph", "wh", "kn", "wr", "qu")

    /** The question the person asks themselves for a cue kind (self-cueing card). A CLUE's question follows its [ItemCue.key]. */
    fun question(kind: CueKind, key: String, lang: Lang): String {
        val (y, e) = when (kind) {
            CueKind.GROUP -> "係邊一類？" to "What group?"
            CueKind.USE -> "用嚟做乜？" to "What is it for?"
            CueKind.PLACE -> "喺邊度？" to "Where is it?"
            CueKind.CARRIER -> "點樣講落去？" to "How does it go?"
            CueKind.FIRST_SOUND -> "第一個音？" to "First sound?"
            CueKind.CLUE -> when (key) {
                "order" -> "前後係乜？" to "Before, after?"
                "when" -> "幾時？" to "When?"
                "who" -> "係邊個？" to "Who is it?"
                "does" -> "佢做乜？" to "What does it do?"
                "with" -> "用乜嘢？" to "With what?"
                "opposite" -> "相反係乜？" to "The opposite?"
                else -> "似乜嘢？" to "What is it like?"
            }
        }
        return if (lang == Lang.YUE) y else e
    }

    /**
     * The self-cueing card for one item: at most [max] questions the item has an answer for, always ending with the first sound.
     * The card never shows a question that cannot be answered for this item.
     */
    fun selfQuestions(id: String, max: Int = 4): List<ItemCue> {
        val have = of(id).filter { it.kind != CueKind.CARRIER }
        val fs = ItemCue(CueKind.FIRST_SOUND, "", "")
        if (have.isEmpty() && !known(id)) return listOf(ItemCue(CueKind.GROUP, "", ""), fs)   // carer-added word: its group is its category
        return have.take(max - 1) + fs
    }
}
