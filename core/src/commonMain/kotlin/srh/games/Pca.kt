package srh.games

import srh.core.Jyutping
import srh.core.Lang
import srh.core.Syl
import kotlin.random.Random

/**
 * Phonological components analysis (PCA): the sound-side twin of the feature activities. For a picture: which one starts with the
 * same sound, which one rhymes, how many beats, and (Cantonese, level 4) which one has the same tone on the first syllable.
 * Answers are computed from sound data (English: CMU dictionary phones; Cantonese: the pack's Jyutping), so a wrong choice is
 * provably different on the asked component. Cantonese tone questions never use the common merger pairs (2/5, 3/6, 4/6) as
 * the contrast. Spoken answers are rated by the person or the carer until speech scoring can check sounds.
 */
object Pca {
    private class Snd(val en: List<String>, val yue: List<Syl>?)
    private val data: Map<String, Snd> by lazy {
        PCA_DATA.lineSequence().filter { it.isNotBlank() }.associate { l ->
            val p = l.split('|'); p[0] to Snd(p.getOrElse(1) { "" }.split(' ').filter { it.isNotEmpty() }, p.getOrElse(2) { "" }.takeIf { it.isNotEmpty() }?.let { Jyutping.parse(it) })
        }
    }
    enum class Part { START, RHYME, BEATS, TONE }

    private fun vowel(ph: String) = ph.last().isDigit()
    private fun ok(id: String, lang: Lang) = data[id]?.let { if (lang == Lang.EN) it.en.isNotEmpty() else it.yue != null } == true
    /** The asked component of a word's sound, as a comparable key; null if it does not apply. */
    fun key(id: String, part: Part, lang: Lang): String? {
        val s = data[id] ?: return null
        return if (lang == Lang.EN) {
            val ph = s.en.ifEmpty { return null }
            when (part) {
                Part.START -> ph.first().trimEnd('0', '1', '2')
                // rhyme: from the last stressed vowel (or the last vowel) to the end, stress marks dropped
                Part.RHYME -> { val i = ph.indexOfLast { it.endsWith("1") }.takeIf { it >= 0 } ?: ph.indexOfLast { vowel(it) }; if (i < 0) null else ph.drop(i).joinToString(" ") { it.trimEnd('0', '1', '2') } }
                Part.BEATS -> ph.count { vowel(it) }.toString()
                Part.TONE -> null
            }
        } else {
            val y = s.yue ?: return null
            when (part) {
                Part.START -> y.first().initial.ifEmpty { "∅" }
                Part.RHYME -> y.last().let { it.nucleus + it.coda }
                Part.BEATS -> y.size.toString()
                Part.TONE -> y.first().tone.toString()
            }
        }
    }
    private val merger = setOf(setOf("2", "5"), setOf("3", "6"), setOf("4", "6"))
    private fun prompt(p: Part) = when (p) {
        Part.START -> T("邊個開頭嘅音一樣？", "Which one starts with the same sound?")
        Part.RHYME -> T("邊個押韻（尾音一樣）？", "Which one rhymes with it?")
        Part.BEATS -> T("佢有幾多個音節（拍子）？", "How many beats does it have?")
        Part.TONE -> T("邊個第一個字聲調一樣？", "Which one has the same tone at the start?")
    }

    fun question(level: Int, rng: Random, lang: Lang, cells: Map<String, Cell>): PickQ? {
        val pool = cells.keys.filter { ok(it, lang) }
        if (pool.size < 8) return null
        val parts = buildList { add(Part.START); if (level >= 2) { add(Part.RHYME); add(Part.BEATS) }; if (level >= 4 && lang == Lang.YUE) add(Part.TONE) }
        val part = parts.pick(rng)
        val target = pool.shuffled(rng).firstOrNull { t -> key(t, part, lang) != null && (part == Part.BEATS || pool.any { o -> o != t && key(o, part, lang) == key(t, part, lang) }) } ?: return null
        val k = key(target, part, lang)!!
        val cell = cells.getValue(target)
        // spoken from level 3, half the time: say the sound part (rated, never scored)
        if (level >= 3 && rng.nextInt(3) == 0) {
            val sayIt = when (part) {
                Part.START -> T("講出佢開頭嘅音", "Say the first sound of it"); Part.RHYME -> T("講一個同佢押韻嘅字", "Say a word that rhymes with it")
                Part.BEATS -> T("講出嚟，一個音節拍一下", "Say it and tap a beat for each part"); Part.TONE -> T("慢慢講出嚟，留意聲調", "Say it slowly, listening to the tone")
            }
            return PickQ(Game.PCA, level, sayIt, Stim.Big(cell), emptyList(), emptyList(), item = target, spoken = T(cell.yue, cell.en))
        }
        val n = when (level) { 1 -> 2; 2 -> 3; else -> 4 }
        if (part == Part.BEATS) {
            val right = k.toInt(); val opts = (1..4).toList().let { all -> (all - right).shuffled(rng).take(n - 1) + right }.sorted()
            if (right !in 1..4) return null
            val beats = opts.map { Cell("", it.toString(), it.toString(), "") }
            return PickQ(Game.PCA, level, prompt(part), Stim.Big(cell), beats, listOf(opts.indexOf(right)), item = target, hints = hints(),
                why = T("${cell.yue}有${right}個音節。", "${cell.en} has $right beat${if (right == 1) "" else "s"}."))
        }
        val right = pool.filter { o -> o != target && key(o, part, lang) == k && cells.getValue(o).en != cell.en }.shuffled(rng).firstOrNull() ?: return null
        val wrongPool = pool.filter { o -> o != target && key(o, part, lang).let { it != null && it != k && !(part == Part.TONE && setOf(it, k) in merger) } }
        // level 4: the hard kind for starts (same rhyme but a different start) and rhymes (same start but a different rhyme)
        val hard = if (level >= 4) wrongPool.filter { o -> when (part) { Part.START -> key(o, Part.RHYME, lang) == key(target, Part.RHYME, lang); Part.RHYME -> key(o, Part.START, lang) == key(target, Part.START, lang); else -> false } } else emptyList()
        val wrong = (hard.shuffled(rng) + wrongPool.shuffled(rng)).distinct().filter { cells.getValue(it).en != cell.en }.take(n - 1)
        if (wrong.size < n - 1) return null
        val opts = (wrong + right).shuffled(rng)
        val rc = cells.getValue(right)
        val what = when (part) { Part.START -> T("開頭嘅音一樣", "start with the same sound"); Part.RHYME -> T("押韻", "rhyme"); Part.TONE -> T("第一個字聲調一樣", "have the same tone at the start"); else -> T("", "") }
        return PickQ(Game.PCA, level, prompt(part), Stim.Big(cell), opts.map { cells.getValue(it) }, listOf(opts.indexOf(right)), item = target, hints = hints(),
            why = T("${cell.yue}同${rc.yue}${what.yue}。", "${cell.en} and ${rc.en} ${what.en}."))
    }
    private fun hints() = listOf(Hint(HintKind.REPLAY), Hint(HintKind.FEWER), Hint(HintKind.HIGHLIGHT), Hint(HintKind.ANSWER))
}
