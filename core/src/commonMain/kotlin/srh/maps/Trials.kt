package srh.maps

import srh.core.Assist
import srh.core.Lang

/** Saying a word (naming) or understanding it (word to picture). Kept apart: the gap between them is itself a clue. */
enum class MapTask { SAY, UNDERSTAND }

/**
 * One scored try at one word, read back from the practice log.
 * [response] is the other word given instead (naming, from the classifier) or the picture picked (understanding); null if right or unknown.
 */
class WordTrial(
    val concept: String, val lang: Lang, val task: MapTask, val correct: Boolean, val options: Int, val day: Double,
    val assist: Assist, val errorClass: String?, val response: String?, val realWord: Boolean?,
    /** The answer's Jyutping when the log has it (naming), to re-check tone mergers. */
    val responseJp: String? = null,
    /** A sound-alike first-sound cue (杯: 好似「背」, the same syllable in another tone) was heard on this try ("hint":"SOUND_ALIKE"). */
    val soundAlike: Boolean = false,
) {
    /**
     * A clean try: no cue, no model, no fewer-options repeat. Carer present is fine. A try after a sound-alike cue is never clean, so a tone
     * slip that copies the cue's tone never reaches the lesion profile's sound errors or the maps.
     */
    val unaided get() = (assist == Assist.NONE || assist == Assist.CARER_PRESENT) && !soundAlike
}

object Trials {
    private const val DAY_MS = 86_400_000.0
    private fun field(l: String, k: String): String? = Regex("\"$k\":(\"((?:[^\"\\\\]|\\\\.)*)\"|[-0-9.a-zA-Z_]+)").find(l)?.let { it.groupValues[2].ifEmpty { it.groupValues[1] }.takeIf { v -> v != "null" } }
    private fun assist(l: String) = field(l, "assist")?.let { runCatching { Assist.valueOf(it) }.getOrNull() } ?: Assist.NONE

    /** Every naming, word-to-picture and placement try in the log. Lines it does not understand are skipped. Older lines (before the v2 fields) count as unaided. */
    fun read(lines: List<String>): List<WordTrial> = lines.mapNotNull { l ->
        runCatching {
            val lang = Lang.valueOf(field(l, "lang") ?: return@runCatching null)
            val concept = field(l, "concept") ?: return@runCatching null
            val day = (field(l, "at")?.toLongOrNull() ?: 0L) / DAY_MS
            when (field(l, "type")) {
                "attempt" -> {
                    if (field(l, "stage") == "ERRORLESS") return@runCatching null
                    val credit = field(l, "credit")
                    val a = if (field(l, "v") == null && (field(l, "cues")?.toIntOrNull() ?: 0) > 0) Assist.PROMPTED else assist(l)
                    WordTrial(concept, lang, MapTask.SAY, credit == "FULL", 0, day, a, field(l, "class"), field(l, "matched"), field(l, "realWord")?.toBooleanStrictOrNull(), field(l, "jyutping"),
                        soundAlike = field(l, "hint") == "SOUND_ALIKE")
                }
                "choice" -> {
                    val ok = field(l, "correct") == "true"
                    val a = if (field(l, "v") == null && field(l, "again") == "true") Assist.MODELLED else assist(l)
                    WordTrial(concept, lang, MapTask.UNDERSTAND, ok, field(l, "options")?.toIntOrNull() ?: 3, day, a, null, if (ok) null else field(l, "picked"), null)
                }
                "placement" -> {
                    if (field(l, "event") != "item") return@runCatching null
                    val ok = field(l, "credit") == "FULL"
                    when (field(l, "domain")) {
                        "NAMING" -> WordTrial(concept, lang, MapTask.SAY, ok, 0, day, Assist.CARER_PRESENT, null, null, null)
                        "COMPREHENSION", "SCANNING" -> WordTrial(concept, lang, MapTask.UNDERSTAND, ok, Regex("\"fc\":").findAll(l).count().let { if (it == 0) 4 else it + 1 },
                            day, Assist.CARER_PRESENT, null, if (ok) null else field(l, "picked"), null)
                        else -> null
                    }
                }
                else -> null
            }
        }.getOrNull()
    }
}
