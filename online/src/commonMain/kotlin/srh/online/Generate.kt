package srh.online

import srh.core.Lang

enum class DraftKind { SENTENCE, STORY, QUESTION }
/** Machine-written practice content. Never used until a carer approves it. */
class Draft(val kind: DraftKind, val lang: Lang, val text: String, val level: Int, val approved: Boolean = false)

class ContentGenerator(private val gw: Gateway) {
    fun make(kind: DraftKind, lang: Lang, level: Int, interests: List<String>, words: List<String>, count: Int = 5): Online<List<Draft>> {
        val language = if (lang == Lang.YUE) "spoken Cantonese in Hong Kong Traditional Chinese (colloquial)" else "plain English"
        val shape = when (kind) { DraftKind.SENTENCE -> "short everyday sentences"; DraftKind.STORY -> "very short stories of 3 to 5 simple sentences"; DraftKind.QUESTION -> "simple open questions to start a conversation" }
        val len = when (level) { 1 -> "3 to 6 words"; 2 -> "6 to 10 words"; else -> "10 to 16 words" }
        val sys = "You write practice material for an adult recovering from a stroke (aphasia). Write $count $shape in $language, each sentence $len, common vocabulary, adult tone, no jargon. " +
            "Prefer these interests: ${interests.joinToString().ifEmpty { "everyday life" }}. Where natural include these words: ${words.joinToString().ifEmpty { "any" }}. " +
            "Reply with one JSON object only: {\"items\":[\"...\"]}"
        return when (val r = gw.ask(Feature.GENERATE, sys, listOf(LlmMessage("user", "Please write the items.")), 900)) {
            is Online.Ok -> { val items = Json.firstObject(r.value)?.strings("items").orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
                if (items.isEmpty()) Online.Failed("Unreadable reply.") else Online.Ok(items.take(count).map { Draft(kind, lang, it, level) }) }
            is Online.Disabled -> r; Online.Offline -> Online.Offline; is Online.Failed -> r
        }
    }
}

/** Rewrites the offline weekly summary lines in plain, kind language. The numbers come from the app, the model only rephrases. */
class SummaryWriter(private val gw: Gateway) {
    fun rewrite(lines: List<String>): Online<String> {
        val sys = "You help a family carer understand a stroke-recovery practice report. Rewrite the lines below as a short, warm, plain-English note of at most 120 words. " +
            "Use only facts in the lines; do not add numbers, diagnoses, advice about medication, or predictions. Say where a figure is only an impression. End with one practical suggestion for next week taken from the lines."
        return gw.ask(Feature.SUMMARY, sys, listOf(LlmMessage("user", lines.joinToString("\n"))), 400)
    }
}
