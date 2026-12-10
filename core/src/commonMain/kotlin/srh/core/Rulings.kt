package srh.core

/**
 * EVERY clinical judgement call lives here, in one place, and every value is PROVISIONAL: the author's best guess,
 * not yet reviewed by a Cantonese-speaking clinician. Change a value here and rerun the case table; nothing else needs editing.
 * Revisit with the clinical partner and a Cantonese-speaking rater (see docs/provisional-rulings.md).
 */
class Rulings(
    /** Tone pairs treated as normal variation (accepted), not TONE_ERROR. Provisional: 3 and 6 left as errors. */
    val mergedTones: Set<Pair<Int, Int>> = setOf(2 to 5, 4 to 6),
    /** Relaxed Cantonese forms accepted when said for the target (one direction only: target -> relaxed). */
    val lazyInitialNtoL: Boolean = true,
    val lazyDropInitialNg: Boolean = true,
    val lazyGwKwToGK: Boolean = true,
    val lazyCodaNgToN: Boolean = true,
    val lazyCodaKToT: Boolean = true,
    /** Sound similarity at or above this counts as a sound-alike error. */
    val phonologicalMin: Double = 0.6,
    /** Sound similarity at or above this, with a meaning link, is a MIXED error. */
    val mixedMin: Double = 0.5,
    /** Sound-alike errors at or above this earn NEAR credit. */
    val nearCreditMin: Double = 0.8,
    /** Perseveration looks back this many attempts (never within the same item). */
    val perseverationWindow: Int = 10,
    /** Top two classes closer than this are flagged for the carer. */
    val ambiguityMargin: Double = 0.1,
    /** Circumlocution earns NEAR credit from this many matched features. */
    val circumlocutionNearHits: Int = 2,
    /** Fast-answer threshold: multiple of the person's own median correct, uncued time. */
    val fastMultiplier: Double = 1.5,
    /** Used until the person has enough answers of their own. */
    val defaultFastMs: Long = 8000L,
    /** Strict training mode (other-language answers earn only NEAR) default. */
    val strictLanguageDefault: Boolean = false,
) {
    companion object { val PROVISIONAL = Rulings() }
}
