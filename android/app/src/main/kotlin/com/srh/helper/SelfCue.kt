package com.srh.helper

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.core.Lang
import srh.games.T

/*
 * Self-cueing card (referee item 2): the naming cue ladder turned into questions the person asks themselves. Tapping a step reads
 * the question aloud and is logged as a self-cue (not an app cue, so it never moves the ladder). The card fades as the person
 * names words with it and no app hint: full card, then icons only after 5 such words, then hidden behind a small button after 15.
 */
private val steps = listOf(
    "🗂️" to T("係邊一類？", "What group?"), "✋" to T("用嚟做乜？", "What is it for?"),
    "📍" to T("喺邊度？", "Where is it?"), "👄" to T("第一個音？", "First sound?"))

@Composable fun SelfCueCard(c: Ctx, lang: Lang, stage: Int, onUse: () -> Unit) {
    var open by remember { mutableStateOf(stage < 2) }
    if (!open) {
        ChipButton(if (lang == Lang.YUE) srh.core.Written.show("我嘅提示卡") else "My card", "🗂️", false, Modifier.heightIn(min = 56.dp)) { open = true }
        return
    }
    // The question is read aloud when the phone has a voice for it; when it has none, the words always show (never icons alone and silence).
    val voiced = remember(lang) { c.audio.ttsHas(lang) || steps.all { (_, q) -> c.audio.natural?.let { n -> n.cached(q.of(lang), lang) != null || n.canFetch(q.of(lang)) } == true } }
    var spoken by remember { mutableStateOf<String?>(null) }
    val words = stage == 0 || !voiced
    // All four steps the same height (room for an icon and two lines of 16 sp at the phone's text size), so none looks shorter than its neighbours.
    val big = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
    val h = if (!words) 72.dp else if (big) 104.dp else 90.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEach { (icon, q) ->
            Surface(color = Pal.ClaySoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).height(h).clickable { onUse(); spoken = if (c.sayText(q.of(lang), lang)) null else q.of(lang) }) {
                Column(Modifier.padding(vertical = 6.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    LineIcon(icon, 28.dp, Pal.Ink)
                    if (words) FitText(q.of(lang), 16f, 16f, Modifier.fillMaxWidth().weight(1f), color = Pal.Ink, maxLines = 2)
                }
            }
        }
    }
    // No voice for the question: it is shown large instead, so the step still works.
    spoken?.let { Text(it, fontSize = 24.sp, textAlign = TextAlign.Center, color = Pal.Ink, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }
}
