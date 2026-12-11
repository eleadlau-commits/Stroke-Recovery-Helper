package com.srh.helper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import srh.core.*
import srh.placement.*
import java.util.UUID

/** Reads the saved placement results (one per run) from the log, newest last. */
object PlacementLog {
    class Run(val at: Long, val levels: Map<String, Int>, val focus: String)
    fun runs(log: List<String>): List<Run> = log.filter { "\"placementresult\"" in it }.mapNotNull { l ->
        val at = Regex("\"at\":(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
        val lv = Regex("\"levels\":\\{([^}]*)\\}").find(l)?.groupValues?.get(1).orEmpty()
        val map = Regex("\"([A-Z_]+)\":(-?\\d+)").findAll(lv).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        val focus = Regex("\"focus\":\"(\\w+)\"").find(l)?.groupValues?.get(1) ?: "words"
        Run(at, map, focus)
    }
    fun due(log: List<String>, now: Long): Boolean = runs(log).lastOrNull()?.let { now - it.at > 30L * 86_400_000L } ?: true
}

/**
 * Carer-run placement assessment. The carer sits with the patient (Together): the patient sees only big pictures and calm words,
 * the carer sees the instruction and taps what happened. Nothing on screen says right or wrong to the patient.
 */
@Composable fun PlacementScreen(c: Ctx, onExit: () -> Unit) {
    var langs by remember { mutableStateOf<List<Lang>?>(null) }
    BackHandler { onExit() }
    val chosen = langs
    if (chosen == null) { PlacementIntro(c, onExit) { langs = it }; return }
    val e = remember {
        val ok = c.practiceIds().toSet()
        PlacementEngine(c.bank, c.lex, chosen, { id -> id in ok }, (c.now() % 100000).toInt(), { c.now() }, UUID.randomUUID().toString())
    }
    var tick by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf(false) }
    fun save() { c.store.append(e.drainLog()) }
    val step = remember(tick) { e.current() }
    if (step == null) { PlacementResultScreen(c, e, saved, { c.store.append(e.drainLog() + e.resultLine()); saved = true }, onExit); return }
    key(tick) {
        PlacementStep(c, e, step, { save(); tick++ }, { e.skipPart(); save(); tick++ }, { save(); onExit() })
    }
}

@Composable private fun PlacementIntro(c: Ctx, onExit: () -> Unit, start: (List<Lang>) -> Unit) {
    var yue by remember { mutableStateOf(true) }; var eng by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
        Text("Placement assessment", fontSize = 22.sp)
        Spacer(Modifier.height(8.dp))
        Text("About 10 to 15 minutes. Sit next to the patient with the phone between you. The patient sees pictures only; you see what to say and tap what happened. Each part stops early when it gets too hard, and you can skip any part.", fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        Text("It only decides where practice starts. It is not a diagnosis, and a tired day can lower every score: repeat it on a better day if it looks too low. Re-run it monthly to see change.", fontSize = 14.sp)
        Spacer(Modifier.height(12.dp))
        Text("Naming is tested in (the other parts use the language of the carer's choice, Cantonese first):", fontSize = 15.sp)
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(yue, { yue = it }); Text("Cantonese"); Spacer(Modifier.width(16.dp)); Checkbox(eng, { eng = it }); Text("English") }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { start(listOfNotNull(Lang.YUE.takeIf { yue }, Lang.EN.takeIf { eng }).ifEmpty { listOf(Lang.YUE) }) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Start") }
        TextButton(onClick = onExit) { Text("Not now") }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun PlacementStep(c: Ctx, e: PlacementEngine, s: Step, next: () -> Unit, skip: () -> Unit, stop: () -> Unit) {
    var showSeq by remember { mutableIntStateOf(if (s.kind == StepKind.SPAN) 0 else -1) }
    var tapped by remember { mutableStateOf(listOf<String>()) }
    val langName = if (s.lang == Lang.YUE) "Cantonese" else "English"
    // Spoken prompt: words in comprehension and repetition are spoken by the app or the carer.
    LaunchedEffect(s) { if (s.kind == StepKind.PICK && s.domain != Domain.PATTERN) c.say(s.concept, s.lang) }
    LaunchedEffect(s) {
        if (s.kind == StepKind.SPAN) { for (i in s.sequence.indices) { showSeq = i; delay(900) }; showSeq = -1 }
    }
    Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${s.domain.label} · $langName · ${s.number} of ${s.of}", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        Text(s.carerNote, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 6.dp))
        Spacer(Modifier.height(4.dp))
        when (s.kind) {
            StepKind.JUDGED -> {
                if (s.domain == Domain.READING && s.shownWord != null) Text(s.shownWord, fontSize = 64.sp, modifier = Modifier.padding(24.dp))
                else Pic(c, s.concept, 260.dp)
                if (s.domain != Domain.NAMING && s.domain != Domain.READING) Text("Target: ${c.wordOf(s.concept, s.lang)}", fontSize = 18.sp)
                if (s.domain == Domain.REPETITION) OutlinedButton(onClick = { c.say(s.concept, s.lang) }) { Text("🔊 Play the word") }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { e.judge(Verdict.RIGHT); next() }, modifier = Modifier.weight(1f).heightIn(min = 72.dp)) { Text("Right") }
                    Button(onClick = { e.judge(Verdict.CLOSE); next() }, modifier = Modifier.weight(1f).heightIn(min = 72.dp)) { Text("Close") }
                    Button(onClick = { e.judge(Verdict.NOT_YET); next() }, modifier = Modifier.weight(1f).heightIn(min = 72.dp)) { Text("Not yet") }
                }
            }
            StepKind.PICK -> {
                if (s.domain == Domain.PATTERN) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        s.sequence.forEach { Pic(c, it, 52.dp, Modifier.padding(2.dp)) }
                        Text(" ?", fontSize = 40.sp)
                    }
                } else OutlinedButton(onClick = { c.say(s.concept, s.lang) }) { Text("🔊 Say the word again") }
                Spacer(Modifier.height(8.dp))
                val cols = if (s.options.size > 6) 3 else 2; val box = if (cols == 3) 108.dp else 160.dp
                s.options.chunked(cols).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { id -> OutlinedButton(onClick = { e.pick(id); next() }, modifier = Modifier.padding(4.dp).size(width = box, height = box + 10.dp)) { Pic(c, id, box - 30.dp) } }
                    }
                }
            }
            StepKind.YESNO -> {
                Pic(c, s.concept, 240.dp)
                Text(s.shownWord ?: "", fontSize = 40.sp, modifier = Modifier.padding(12.dp))
                OutlinedButton(onClick = { c.say(s.concept, s.lang) }) { Text("🔊") }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { e.yesNo(true); next() }, modifier = Modifier.weight(1f).heightIn(min = 96.dp)) { Text("Yes", fontSize = 28.sp) }
                    Button(onClick = { e.yesNo(false); next() }, modifier = Modifier.weight(1f).heightIn(min = 96.dp)) { Text("No", fontSize = 28.sp) }
                }
            }
            StepKind.SPAN -> {
                if (showSeq in s.sequence.indices) { Pic(c, s.sequence[showSeq], 240.dp); Text("Watch…", fontSize = 18.sp) }
                else {
                    Text("Tap them in the same order (${tapped.size} of ${s.sequence.size})", fontSize = 15.sp)
                    s.options.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { id -> OutlinedButton(onClick = {
                                val t = tapped + id; tapped = t
                                if (t.size == s.sequence.size) { e.span(t); next() }
                            }, enabled = id !in tapped, modifier = Modifier.padding(4.dp).size(width = 104.dp, height = 112.dp)) { Pic(c, id, 80.dp) } }
                        }
                    }
                    TextButton(onClick = { e.span(emptyList()); next() }) { Text("They cannot do this one") }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = skip) { Text("Skip this part") }
            TextButton(onClick = stop) { Text("Stop for now") }
        }
    }
}

@Composable private fun PlacementResultScreen(c: Ctx, e: PlacementEngine, saved: Boolean, save: () -> Unit, onExit: () -> Unit) {
    val r = remember { e.result() }
    val prev = remember { PlacementLog.runs(c.store.readLog()).lastOrNull() }
    var applied by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Assessment finished", fontSize = 22.sp)
        Spacer(Modifier.height(4.dp))
        Text("Well done to both of you.", fontSize = 15.sp)
        Spacer(Modifier.height(10.dp))
        r.summary.forEach { Text(it, fontSize = 15.sp, modifier = Modifier.padding(vertical = 3.dp)) }
        if (prev != null) {
            Spacer(Modifier.height(10.dp)); Text("Compared with last time", fontSize = 16.sp)
            r.scores.filter { !it.skipped }.forEach { sc ->
                val key = "${sc.domain}${sc.lang?.let { "_$it" } ?: ""}"; val old = prev.levels[key]
                if (old != null && old >= 0) Text("${sc.domain.label}${sc.lang?.let { " (${if (it == Lang.YUE) "Cantonese" else "English"})" } ?: ""}: $old → ${sc.level}" + when { sc.level > old -> "  ▲"; sc.level < old -> "  ▼"; else -> "" }, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(enabled = !applied, onClick = {
            if (!saved) save()
            for (l in e.langs) c.store.setMatchSize(l, r.matchStart.coerceIn(2, 4))
            c.store.matchMax = r.matchMax
            c.store.noSpeech = r.noSpeech
            c.store.audioOnly = r.audioOnly
            c.store.homeFocus = r.homeFocus
            GameSettings(c.appContext).gentle = r.gentle
            c.store.append(r.gameLevels.map { (g, lv) -> "{\"type\":\"gamelevel\",\"session\":\"placement\",\"at\":${c.now()},\"concept\":\"${g.name}\",\"lang\":\"${c.store.lang}\",\"game\":\"${g.name}\",\"level\":$lv,\"asked\":0,\"correct\":0}" })
            applied = true
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(if (applied) "Applied" else "Apply these starting settings") }
        Text("You can change every one of these in Settings.", fontSize = 13.sp)
        OutlinedButton(onClick = { if (!saved) save(); onExit() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Save and close") }
    }
}
