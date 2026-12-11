package srh.core

fun norm(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

/**
 * English labels may carry a bracketed gloss for the carer ("put on (hat, glasses)", "short (height)", "father-in-law (husband's father)").
 * The patient never sees or hears it: matching, every voice (phone, Azure, placeholder) and patient screens use [strip]; carer screens may keep it.
 */
object Gloss {
    private val bracket = Regex("""\s*[(（][^()（）]*[)）]""")
    /** [s] without bracketed glosses (unchanged if nothing would be left). */
    fun strip(s: String): String = if ('(' !in s && '（' !in s) s else bracket.replace(s, "").replace(Regex("""\s{2,}"""), " ").trim().ifEmpty { s }
}

fun isHan(c: Char) = c in '一'..'鿿' || c in '㐀'..'䶿'
fun isLatin(c: Char) = c in 'a'..'z' || c in 'A'..'Z'

class Lexicon(
    concepts: List<Concept>, lexemes: List<Lexeme>, relations: List<Relation>,
    val fillers: Fillers = Fillers.DEFAULT,
    /** Normalised real words (both languages) beyond the item bank. Empty = unknown: then non-words are never asserted. */
    val realWords: Set<String> = emptySet(),
) {
    private val concepts = concepts.associateBy { it.id }
    private val lexemes = lexemes.associateBy { it.id }
    private val byConcept = lexemes.groupBy { it.conceptId }
    private val index = HashMap<String, MutableList<Lexeme>>()
    private val rel = HashMap<Pair<String, String>, RelKind>()

    init {
        for (l in lexemes) for (f in l.forms) {
            index.getOrPut(norm(f.text)) { mutableListOf() }.let { if (l !in it) it.add(l) }
            f.jyutping?.let { jp -> Jyutping.parse(jp)?.let { index.getOrPut(Jyutping.key(it)) { mutableListOf() }.let { list -> if (l !in list) list.add(l) } } }
        }
        for (r in relations) { rel[r.a to r.b] = r.kind; rel[r.b to r.a] = inverse(r.kind) }
    }

    private fun inverse(k: RelKind) = when (k) {
        RelKind.SUPERORDINATE -> RelKind.SUBORDINATE
        RelKind.SUBORDINATE -> RelKind.SUPERORDINATE
        RelKind.PART_OF -> RelKind.HAS_PART
        RelKind.HAS_PART -> RelKind.PART_OF
        else -> k
    }

    fun concept(id: String) = concepts.getValue(id)
    fun lexeme(id: String) = lexemes[id]
    fun find(text: String): List<Lexeme> = index[norm(text)] ?: emptyList()
    fun findJyutping(syls: List<Syl>): List<Lexeme> = index[Jyutping.key(syls)] ?: emptyList()
    private val byLang = lexemes.groupBy { it.lang }
    /** Every lexeme of a language: the closed set that speech is checked against. */
    fun lexemesOf(lang: Lang): List<Lexeme> = byLang[lang].orEmpty()
    fun lexemeFor(conceptId: String, lang: Lang): Lexeme? = byConcept[conceptId]?.firstOrNull { it.lang == lang }

    /** Relation of the response concept to the target concept ("response is the <kind> of target"). Same category = coordinate. */
    fun relation(responseConcept: String, targetConcept: String): RelKind? {
        if (responseConcept == targetConcept) return null
        rel[responseConcept to targetConcept]?.let { return it }
        val a = concepts[responseConcept] ?: return null
        val b = concepts[targetConcept] ?: return null
        return if (a.category == b.category) RelKind.COORDINATE else null
    }
}
