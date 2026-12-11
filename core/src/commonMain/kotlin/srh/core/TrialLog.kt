package srh.core

import kotlin.math.round

/** Trial-line schema. 1 = before these fields existed (old lines still read fine). 2 = adds `v`, `cueLevel`, `assist`, `carerPresent` and, for choice trials, `foils`. */
const val TRIAL_SCHEMA = 2

/**
 * The strongest help on one trial (logged on every trial so later models can tell a clean success from a helped one).
 * NONE: the person alone. CARER_PRESENT: a carer is at the screen but gave no help on this trial.
 * PROMPTED: a hint, a cue-ladder step or fewer options. MODELLED: the answer was shown or said first (errorless copy, or a repeat just after a miss).
 */
enum class Assist { NONE, CARER_PRESENT, PROMPTED, MODELLED }

/**
 * How close one wrong option ("foil") is to the target, each 0..1, so that a later model can weigh a miss on a close foil
 * differently from a miss on a far one. Rule-based and provisional (`src` = "rules-v1"): replace with norms (for example THINGS similarity)
 * by changing `src` and the numbers, not the log layout.
 */
class Closeness(val foil: String, val sem: Double, val snd: Double, val vis: Double, val src: String = "rules-v1")

object TrialLog {
    private fun r2(x: Double) = round(x * 100.0) / 100.0

    /** Semantic closeness from the lexicon: same item 1.0, an explicit relation other than same-category 0.8, same category 0.6, otherwise 0. */
    fun semantic(lex: Lexicon, foil: String, target: String): Double = when {
        foil == target -> 1.0
        else -> when (lex.relation(foil, target)) { null -> 0.0; RelKind.COORDINATE -> 0.6; else -> 0.8 }
    }

    /** Closeness of [foil] to [target] when the word is in [lang]. Sound uses the Jyutping or phoneme similarity; vis is 1 when the written forms look alike. */
    fun closeness(lex: Lexicon, target: String, foil: String, lang: Lang): Closeness {
        val vis = if (lex.lexemeFor(target, lang)?.visualNeighbors?.contains(foil) == true || lex.lexemeFor(foil, lang)?.visualNeighbors?.contains(target) == true) 1.0 else 0.0
        return Closeness(foil, r2(semantic(lex, foil, target)), r2(soundSim(lex, target, foil, lang)), vis)
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    /** JSON array of foil closeness. Keys `fc`, `sem`, `snd`, `vis`, `src` are unique so the log's simple field reader never mixes them up with other fields. */
    fun foilsJson(lex: Lexicon, target: String, foils: List<String>, lang: Lang): String =
        foils.filter { it != target }.joinToString(",", "[", "]") {
            val c = closeness(lex, target, it, lang)
            "{\"fc\":\"${esc(c.foil)}\",\"sem\":${c.sem},\"snd\":${c.snd},\"vis\":${c.vis},\"src\":\"${c.src}\"}"
        }

    /** The fields shared by every trial line, without a leading or trailing comma. */
    fun common(cueLevel: String, assist: Assist, carerPresent: Boolean) =
        "\"v\":$TRIAL_SCHEMA,\"cueLevel\":\"$cueLevel\",\"assist\":\"$assist\",\"carerPresent\":$carerPresent"
}
