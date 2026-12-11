package com.srh.helper

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import srh.core.Lang

/**
 * Carer-side text in Standard Written Chinese (書面語, Traditional, Hong Kong). The table is assets/carer_zh.tsv (English, tab, Chinese; {} = a
 * number or word the app fills in). DRAFT by Claude: needs a native check. Anything not in the table stays in English.
 *
 * [lang] is Compose state: every carer Text reads it through the package-level [Text] in CarerUi.kt, so switching language redraws the
 * whole carer screen at once (before, the value was a plain field and each element only changed when it was next redrawn, e.g. when tapped).
 */
object CarerText {
    var lang: Lang by mutableStateOf(Lang.EN)
    private var exact: Map<String, String> = emptyMap()
    /** A template, and whether its fixed text is so short ("{} of {}") that it may only fill in short values: without that limit
     *  "{} of {}" turned any long sentence containing " of " into "…／…". */
    private class Tmpl(val re: Regex, val zh: String, val shortOnly: Boolean)
    private var templates: List<Tmpl> = emptyList()
    private val cache = HashMap<String, String>()

    /** Reads the table once. Safe to call again. */
    fun load(ctx: Context) {
        if (exact.isNotEmpty()) return
        val rows = runCatching { ctx.assets.open("carer_zh.tsv").bufferedReader().use { it.readLines() } }.getOrDefault(emptyList())
            .filter { it.isNotBlank() && !it.startsWith("#") && '\t' in it }
            .map { l -> l.substringBefore('\t').replace("\\n", "\n") to l.substringAfter('\t').replace("\\n", "\n") }
        exact = rows.filter { "{}" !in it.first }.toMap()
        templates = rows.filter { "{}" in it.first }.sortedByDescending { it.first.length }.map { (en, zh) ->
            Tmpl(Regex("^" + en.split("{}").joinToString("(.+?)") { Regex.escape(it) } + "$", RegexOption.DOT_MATCHES_ALL), zh,
                shortOnly = en.replace("{}", "").count { !it.isWhitespace() } < 5)
        }
    }

    /** [s] in the carer language. Reading [lang] here is what makes a composable redraw when the language changes. */
    fun tr(s: String): String = if (lang == Lang.YUE) zh(s) else s

    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val dateRe = Regex("\\b(\\d{1,2}) (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\\b")
    /** "3 Dec" (dates from the analytics and the date formats) becomes 12月3日. */
    private fun dates(s: String): String = if (!dateRe.containsMatchIn(s)) s else dateRe.replace(s) { m -> "${months.indexOf(m.groupValues[2]) + 1}月${m.groupValues[1]}日" }

    private fun zh(s: String): String {
        if (s.isBlank()) return s
        exact[s]?.let { return it }
        cache[s]?.let { return it }
        var out = s
        for (t in templates) {
            val m = t.re.matchEntire(s) ?: continue
            if (t.shortOnly && m.groupValues.drop(1).any { it.length > 24 }) continue
            val zh = t.zh
            val parts = m.groupValues.drop(1).map { exact[it] ?: exact[it.trim()] ?: dates(it) }
            var i = 0
            out = Regex("\\{\\}").replace(zh) { parts.getOrElse(i++) { "" } }
            break
        }
        out = dates(out)
        if (cache.size > 5000) cache.clear()
        cache[s] = out
        return out
    }
}

/** True inside the carer area: plain [Text] calls there are translated into the carer language. */
val LocalCarerUi = staticCompositionLocalOf { false }
