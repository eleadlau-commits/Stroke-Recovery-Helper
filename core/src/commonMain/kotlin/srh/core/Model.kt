package srh.core

// Concept-level content model. Pure Kotlin, no platform imports, so it runs on Android, iOS and JVM tests.

enum class Lang { YUE, EN }
enum class Modality { SPEECH, READING, WRITING }
enum class InputSource { TYPED, ASR, CARER, CANDIDATE, HANDWRITING, SELF }
enum class FormKind { SPOKEN, WRITTEN_SWC, WRITTEN_YUE, TEXT }
enum class FeatureKind { CATEGORY, USE, ACTION, PROPERTY, LOCATION, ASSOCIATION }

/** "a is the <kind> of b". */
enum class RelKind { COORDINATE, SUPERORDINATE, SUBORDINATE, ASSOCIATE, PART_OF, HAS_PART, FUNCTION }

class Feature(val kind: FeatureKind, val cues: Map<Lang, List<String>>)

class Concept(val id: String, val category: String, val features: List<Feature> = emptyList())

/** One surface form of a lexeme. Spoken and written Cantonese differ (雪櫃 vs 冰箱), so each carries its own Jyutping. */
class Form(val text: String, val kind: FormKind, val jyutping: String? = null, val phonemes: List<String>? = null)

class Lexeme(
    val id: String,
    val conceptId: String,
    val lang: Lang,
    val forms: List<Form>,
    val isLoanword: Boolean = false,
    /** Concept ids that look alike in writing (reading and writing modalities). */
    val visualNeighbors: List<String> = emptyList(),
) {
    val canonical: String get() = forms.first().text
}

class Relation(val a: String, val b: String, val kind: RelKind)

class Response(
    val text: String? = null,
    /** Explicit pronunciation (carer entered or IME): Jyutping with tone digits. */
    val jyutping: String? = null,
    /** Set when the person picked a candidate from the target-verification list. */
    val selectedLexemeId: String? = null,
    val source: InputSource,
    val modality: Modality,
    val timedOut: Boolean = false,
    /** A carer or the person confirmed what ASR proposed. */
    val confirmed: Boolean = false,
)

class Task(val conceptId: String, val lang: Lang)

/** An earlier attempt this session: the response key and the item it was for. */
class Prior(val key: String, val conceptId: String)

/** Function words stripped before lookup. Data, so an SLT can extend it per language. */
class Fillers(
    val copulas: List<String>, val numerals: List<String>, val classifiers: List<String>,
    val particles: List<String>, val english: Set<String>,
) {
    companion object {
        val DEFAULT = Fillers(
            copulas = listOf("就係", "係", "是"),
            numerals = listOf("一", "二", "兩", "三", "呢", "嗰", "哩", "幾"),
            classifiers = listOf("個", "隻", "條", "張", "架", "件", "把", "本", "支", "枝", "粒", "碗", "杯", "對", "雙", "部", "間", "座", "輛", "朵", "塊", "片", "堆", "啲"),
            particles = listOf("嘅", "啊", "呀", "喇", "囉", "咯", "啦", "㗎", "啩"),
            english = setOf("a", "an", "the", "it", "its", "that", "thats", "this", "is", "are", "i", "think", "maybe", "um", "uh", "er", "its", "oh", "yes"),
        )
    }
}

class Context(
    /** Earlier attempts this session (most recent last). Perseveration looks across the last 10, never within the same item. */
    val previous: List<Prior> = emptyList(),
    /** A correct answer in the other language earns only NEAR credit (training mode). */
    val strictLanguage: Boolean = Rulings.PROVISIONAL.strictLanguageDefault,
)

enum class ErrorClass {
    CORRECT, TRANSLATION_EQUIVALENT, ACCEPTED_VARIANT, TONE_ERROR, PHONOLOGICAL, SEMANTIC, MIXED,
    SHARED_MORPHEME, PARTIAL_WORD, HOMOPHONE_CHARACTER, VISUAL, ORTHOGRAPHIC, CIRCUMLOCUTION, PERSEVERATION, NEOLOGISM, UNRELATED,
    UNRESOLVED, NO_RESPONSE,
}

enum class Credit { FULL, NEAR, NONE }

class Flags(
    val codeMixed: Boolean = false,
    val languageSwitch: Boolean = false,
    val homophone: Boolean = false,
    val realWord: Boolean = false,
    val perseveration: Boolean = false,
    /** The matched word is a Cantonese/English loanword (bus, taxi): the two languages share the word. */
    val loanword: Boolean = false,
    /** A real word that is not in the item bank: a carer must confirm it is a real, unrelated word. */
    val unlistedWord: Boolean = false,
)

class Result(
    val primary: ErrorClass,
    val credit: Credit,
    val score: Double,
    val relation: RelKind? = null,
    val matchedLexemeId: String? = null,
    val matchedConceptId: String? = null,
    val matchedForm: FormKind? = null,
    /** 0..1 phonological similarity to the target when computable. */
    val phonSim: Double? = null,
    val featuresHit: List<FeatureKind> = emptyList(),
    val flags: Flags = Flags(),
    /** ASR hides phonological errors: a human must confirm. Also true for UNRESOLVED. */
    val needsConfirmation: Boolean = false,
    /** The top two classes scored within 0.1: a carer should confirm. */
    val ambiguous: Boolean = false,
    /** Key of this response, for perseveration tracking next attempt. */
    val key: String = "",
    /** All candidate classes with their evidence scores, strongest first (for audit and tuning). */
    val evidence: List<Pair<ErrorClass, Double>> = emptyList(),
)
