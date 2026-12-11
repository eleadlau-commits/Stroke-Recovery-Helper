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
        Text(if (lang == Lang.YUE) srh.core.Written.show("我嘅提示卡") else "My card", fontSize = 18.sp, color = Pal.Ink,
            modifier = Modifier.clickable { open = true }.padding(8.dp))
        return
    }
    val words = stage == 0
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEach { (icon, q) ->
            Surface(color = Pal.ClaySoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).clickable { onUse(); c.audio.play(null, q.of(lang), lang) }) {
                Column(Modifier.padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(icon, fontSize = 26.sp)
                    if (words) Text(q.of(lang), fontSize = 16.sp, textAlign = TextAlign.Center, color = Pal.Ink)
                }
            }
        }
    }
}
