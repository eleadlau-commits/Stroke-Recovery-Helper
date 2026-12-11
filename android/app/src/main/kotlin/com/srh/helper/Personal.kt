package com.srh.helper

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.games.Facet
import srh.games.Facets
import srh.games.T

/*
 * Personal items as feature targets (referee priority 9): the carer picks, for a word with their own photo, what group it is in and
 * which features are true, from the built-in term list (both languages shown, so the carer's choice counts as the check). Wrong options
 * are inherited only where every built-in item of that group has them verified false (see Facets.setPersonal). Stored as log lines.
 */

/** Load the carer's feature picks from the log into the feature set. Called when the app starts and whenever the word list reloads. */
fun loadPersonalFacets(c: Ctx) {
    val bank = c.bank
    Facets.setPersonal(Facets.personalFromLog(c.store.readLog()) { id -> bank.find(id)?.let { T(it.yue, srh.core.Gloss.strip(it.english)) to it.emoji } })
}

private val editable = listOf(Facet.TYPE, Facet.USE, Facet.PLACE, Facet.LOOK, Facet.WITH, Facet.PART)
private fun heading(f: Facet) = when (f) {
    Facet.TYPE -> "What group is it in? / 邊一類"; Facet.USE -> "What is it used for? / 用途"; Facet.PLACE -> "Where is it found? / 喺邊度"
    Facet.LOOK -> "What is it like? / 樣子"; Facet.WITH -> "What goes with it? / 同乜嘢一齊"; Facet.PART -> "What parts does it have? / 部分"; else -> f.name
}

/** Carer: pick the features of one of their own words. Only true features are picked; anything not picked is never shown as wrong. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun PersonalFacetsDialog(c: Ctx, id: String, onDone: () -> Unit) {
    val item = remember(id) { c.bank.find(id) }
    val existing = remember(id) { Facets.personalFromLog(c.store.readLog()) { if (it == id) T("", "") to "" else null }.firstOrNull()?.picks.orEmpty() }
    var picks by remember(id) { mutableStateOf(existing) }
    val groups = picks[Facet.TYPE].orEmpty()
    fun toggle(f: Facet, k: String) { val cur = picks[f].orEmpty(); picks = picks + (f to (if (k in cur) cur - k else cur + k)) }
    AlertDialog(onDismissRequest = onDone,
        title = { Text("Features of \"${item?.english ?: id} / ${item?.yue ?: ""}\"") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tap what is TRUE for this thing. It is then used in Tell me about it, Which words fit, Which word and the naming hints. Pick the group first: the other lists follow it.", fontSize = 16.sp)
                editable.forEach { f ->
                    Text(heading(f), fontSize = 16.sp)
                    val options = if (f == Facet.TYPE) Facets.terms.values.filter { it.facet == Facet.TYPE } else Facets.suggestions(f, groups)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEach { t -> FilterChip(t.key in picks[f].orEmpty(), { toggle(f, t.key) }, { Text("${t.text.en} / ${t.text.yue}", fontSize = 16.sp) }) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            c.store.append(listOf(Facets.personalLine(id, c.now(), picks.filterValues { it.isNotEmpty() })))
            loadPersonalFacets(c); onDone()
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } })
}
