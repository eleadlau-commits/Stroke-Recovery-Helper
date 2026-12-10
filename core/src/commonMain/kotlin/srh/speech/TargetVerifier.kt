package srh.speech

import srh.core.*

enum class SylCheck { OK, TONE, SOUND, MISSING, EXTRA }

class Match(val lexemeId: String, val conceptId: String, val form: String, val sim: Double, val exact: Boolean)

class Verification(
    /** Transcript after removing function words ("係個蘋果" -> "蘋果"). */
    val cleaned: String,
    val heard: List<Syl>?,
    val target: Match?,
    /** Best match among all other words in the closed set. */
    val bestOther: Match?,
    /** Target similarity minus best other similarity: how clearly the transcript points at the target. */
    val margin: Double,
    /** Per-syllable comparison with the closest target form, when the syllable count allows. */
    val syllables: List<SylCheck>?,
) {
    val targetSim get() = target?.sim ?: 0.0
    val exact get() = target?.exact == true
}

/**
 * Target-word verification: instead of asking "what did they say?" it asks "how close is the transcript to the target, and to each
 * other word we know?" Cantonese is compared as Jyutping (sound and tone), English as spelling and phonemes, over a closed set of words.
 */
class TargetVerifier(private val lex: Lexicon, private val pron: CharPron, private val clf: Classifier) {

    fun verify(transcript: String, task: Task, scope: Set<String>? = null): Verification {
        val cands = clf.candidates(transcript.trim())
        val cleaned = cands.getOrElse(1) { cands.firstOrNull().orEmpty() }
        val lang = task.lang
        val heard: List<Syl>? = if (lang == Lang.YUE) heardSyllables(cleaned) else null
        val pool = lex.lexemesOf(lang).filter { scope == null || it.conceptId in scope || it.conceptId == task.conceptId }
        val matches = pool.mapNotNull { l -> best(l, cleaned, heard, lang) }
        val target = matches.firstOrNull { it.conceptId == task.conceptId }
        val other = matches.filter { it.conceptId != task.conceptId }.maxByOrNull { it.sim }
        val margin = (target?.sim ?: 0.0) - (other?.sim ?: 0.0)
        return Verification(cleaned, heard, target, other, margin, if (target != null && heard != null) syllableChecks(heard, task) else null)
    }

    /** Known bank words keep their own (spoken) Jyutping; unknown text goes character by character. */
    private fun heardSyllables(cleaned: String): List<Syl>? {
        if (cleaned.isEmpty()) return null
        lex.find(cleaned).firstOrNull { it.lang == Lang.YUE }?.let { l ->
            l.forms.firstOrNull { norm(it.text) == norm(cleaned) && it.jyutping != null }?.jyutping?.let { jp -> Jyutping.parse(jp)?.let { return it } }
        }
        return pron.pronounce(cleaned)
    }

    private fun best(l: Lexeme, cleaned: String, heard: List<Syl>?, lang: Lang): Match? {
        if (cleaned.isEmpty()) return null
        var top: Match? = null
        for (f in l.forms) {
            val m = if (lang == Lang.YUE) {
                val ts = f.jyutping?.let { Jyutping.parse(it) }
                when {
                    norm(f.text) == norm(cleaned) -> Match(l.id, l.conceptId, f.text, 1.0, true)
                    heard != null && ts != null -> {
                        val exact = Jyutping.key(heard) == Jyutping.key(ts)
                        Match(l.id, l.conceptId, f.text, if (exact) 1.0 else Jyutping.sim(heard, ts), exact)
                    }
                    else -> null
                }
            } else {
                val a = norm(cleaned); val b = norm(f.text)
                if (a.isEmpty() || b.isEmpty()) null else Match(l.id, l.conceptId, f.text, if (a == b) 1.0 else seqSim(a.toList(), b.toList()) { x, y -> if (x == y) 0.0 else 1.0 }, a == b)
            }
            if (m != null && (top == null || m.sim > top.sim)) top = m
        }
        return top
    }

    private fun syllableChecks(heard: List<Syl>, task: Task): List<SylCheck>? {
        val ts = lex.lexemeFor(task.conceptId, task.lang)?.forms?.mapNotNull { f -> f.jyutping?.let { Jyutping.parse(it) } }.orEmpty()
        val t = ts.maxByOrNull { Jyutping.sim(heard, it) } ?: return null
        return (0 until maxOf(heard.size, t.size)).map { i ->
            val h = heard.getOrNull(i); val x = t.getOrNull(i)
            when {
                h == null -> SylCheck.MISSING
                x == null -> SylCheck.EXTRA
                h == x -> SylCheck.OK
                h.sound == x.sound -> SylCheck.TONE
                else -> SylCheck.SOUND
            }
        }
    }
}
