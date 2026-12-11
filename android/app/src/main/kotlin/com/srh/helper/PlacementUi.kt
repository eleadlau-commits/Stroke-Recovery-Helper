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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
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
    // The text scrolls if it must (carer screen); Start and Not now stay at the bottom, always on screen.
    Column(Modifier.fillMaxSize().padding(20.dp)) {
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text("Placement assessment", fontSize = 22.sp)
        Spacer(Modifier.height(8.dp))
        Text("About 10 to 15 minutes. Sit next to the patient with the phone between you. The patient sees pictures only; you see what to say and tap what happened. Each part stops early when it gets too hard, and you can skip any part.", fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))
        Text("It only decides where practice starts. It is not a diagnosis, and a tired day can lower every score: repeat it on a better day if it looks too low. Re-run it monthly to see change.", fontSize = 16.sp)
        Spacer(Modifier.height(12.dp))
        Text("Naming is tested in (the other parts use the language of the carer's choice, Cantonese first):", fontSize = 16.sp)
      }
        // The language choice stays on screen with Start (at large text it was below the fold, so Start ran with a choice the carer never saw).
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(yue, { yue = it }); Text("Cantonese"); Spacer(Modifier.width(16.dp)); Checkbox(eng, { eng = it }); Text("English") }
        Spacer(Modifier.height(4.dp))
        Button(onClick = { start(listOfNotNull(Lang.YUE.takeIf { yue }, Lang.EN.takeIf { eng }).ifEmpty { listOf(Lang.YUE) }) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Start") }
        TextButton(onClick = onExit) { Text("Not now", fontSize = 16.sp) }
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
    // Patient-facing words follow the language being assessed (not the carer's language): material3 Text, so the carer translation leaves them alone.
    val yue = s.lang == Lang.YUE
    @Composable fun PText(t: String, size: Int, mod: Modifier = Modifier) = androidx.compose.material3.Text(t, fontSize = size.sp, textAlign = TextAlign.Center, modifier = mod)
    // Fixed parts (header, answer buttons, Skip and Stop) always stay on screen; the picture or the choices take what is left and shrink to fit.
    @Composable fun Answer(label: String, m: Modifier, onClick: () -> Unit) = Button(onClick = onClick, modifier = m, contentPadding = PaddingValues(horizontal = 8.dp)) {
        FitText(label, 20f, 16f, Modifier.fillMaxWidth(), maxLines = 2, oneLineFirst = true, lastResortSp = 14f)
    }
    Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("${s.domain.label} · $langName · ${s.number} of ${s.of}", fontSize = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
        Text(s.carerNote, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 6.dp))
        // The target word for the carer, only while the carer holds this line (never left on screen where the patient can read the answer).
        if (s.kind == StepKind.JUDGED && s.domain != Domain.NAMING && s.domain != Domain.READING) {
            var peek by remember(s) { mutableStateOf(false) }
            Box(Modifier.heightIn(min = 48.dp).pointerInput(s) { detectTapGestures(onPress = { peek = true; tryAwaitRelease(); peek = false }) }, contentAlignment = Alignment.Center) {
                Text(if (peek) "Target: ${c.wordOf(s.concept, s.lang)}" else "Hold here to see the word", fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(4.dp))
        @Composable fun ListenAgain(label: String) = OutlinedButton(onClick = { c.say(s.concept, s.lang) }, modifier = Modifier.heightIn(min = 56.dp)) { LineIcon("🔊", 24.dp, MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp)); PText(label, 20) }
        when (s.kind) {
            StepKind.JUDGED -> {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (s.domain == Domain.READING && s.shownWord != null) FitText(s.shownWord, 64f, 28f, Modifier.fillMaxWidth().padding(12.dp), maxLines = 2)
                    else { val side = minOf(maxWidth, maxHeight, 260.dp); if (side >= 48.dp) Pic(c, s.concept, side) }
                }
                if (s.domain == Domain.REPETITION) { Spacer(Modifier.height(6.dp)); ListenAgain(if (yue) "聽" else "Listen") }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Answer("Right", Modifier.weight(1f).heightIn(min = 72.dp)) { e.judge(Verdict.RIGHT); next() }
                    Answer("Close", Modifier.weight(1f).heightIn(min = 72.dp)) { e.judge(Verdict.CLOSE); next() }
                    Answer("Not yet", Modifier.weight(1f).heightIn(min = 72.dp)) { e.judge(Verdict.NOT_YET); next() }
                }
            }
            StepKind.PICK -> {
                if (s.domain == Domain.PATTERN) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        s.sequence.forEach { Pic(c, it, 52.dp, Modifier.padding(2.dp)) }
                        Text(" ?", fontSize = 40.sp)
                    }
                } else ListenAgain(if (yue) "再聽一次" else "Listen again")
                Spacer(Modifier.height(8.dp))
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val cols = if (s.options.size > 6) 3 else 2
                    val rows = (s.options.size + cols - 1) / cols
                    val box = minOf(if (cols == 3) 108.dp else 160.dp, maxWidth / cols, maxHeight / rows.coerceAtLeast(1)) - 8.dp
                    Column(verticalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxHeight()) {
                        s.options.chunked(cols).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                row.forEach { id -> PicTap(c, id, box.coerceAtLeast(40.dp)) { e.pick(id); next() } }
                            }
                        }
                    }
                }
            }
            StepKind.YESNO -> {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val side = minOf(maxWidth, maxHeight, 240.dp); if (side >= 48.dp) Pic(c, s.concept, side)
                }
                PText(s.shownWord ?: "", 40, Modifier.padding(6.dp))
                ListenAgain(if (yue) "聽" else "Listen")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { e.yesNo(true); next() }, modifier = Modifier.weight(1f).heightIn(min = 80.dp)) { PText(if (yue) "係" else "Yes", 28) }
                    Button(onClick = { e.yesNo(false); next() }, modifier = Modifier.weight(1f).heightIn(min = 80.dp)) { PText(if (yue) "唔係" else "No", 28) }
                }
            }
            StepKind.SPAN -> {
                if (showSeq in s.sequence.indices) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Pic(c, s.sequence[showSeq], minOf(maxWidth, maxHeight, 240.dp).coerceAtLeast(48.dp)) }
                    PText(if (yue) "睇住…" else "Watch…", 20)
                } else {
                    PText(if (yue) "跟返同一個次序撳（${tapped.size}／${s.sequence.size}）" else "Tap them in the same order (${tapped.size} of ${s.sequence.size})", 20)
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val rows = (s.options.size + 2) / 3
                        val box = minOf(100.dp, maxWidth / 3 - 8.dp, maxHeight / rows.coerceAtLeast(1) - 8.dp).coerceAtLeast(40.dp)
                        Column(verticalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxHeight()) {
                            s.options.chunked(3).forEach { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                    row.forEach { id -> PicTap(c, id, box, enabled = id !in tapped) {
                                        val t = tapped + id; tapped = t
                                        if (t.size == s.sequence.size) { e.span(t); next() }
                                    } }
                                }
                            }
                        }
                    }
                    TextButton(onClick = { e.span(emptyList()); next() }) { Text("They cannot do this one", fontSize = 16.sp) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = skip, modifier = Modifier.heightIn(min = 48.dp)) { Text("Skip this part", fontSize = 16.sp) }
            TextButton(onClick = stop, modifier = Modifier.heightIn(min = 48.dp)) { Text("Stop for now", fontSize = 16.sp) }
        }
    }
}

@Composable private fun PlacementResultScreen(c: Ctx, e: PlacementEngine, saved: Boolean, save: () -> Unit, onExit: () -> Unit) {
    val r = remember { e.result() }
    val prev = remember { PlacementLog.runs(c.store.readLog()).lastOrNull() }
    var applied by remember { mutableStateOf(false) }
    // Back here keeps the result (it used to be lost when the carer left with Back instead of Save and close).
    BackHandler { if (!saved) save(); onExit() }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Assessment finished", fontSize = 22.sp)
        Spacer(Modifier.height(4.dp))
        Text("Well done to both of you.", fontSize = 16.sp)
        Spacer(Modifier.height(10.dp))
        r.summary.forEach { Text(it, fontSize = 16.sp, modifier = Modifier.padding(vertical = 3.dp)) }
        if (prev != null) {
            Spacer(Modifier.height(10.dp)); Text("Compared with last time", fontSize = 16.sp)
            r.scores.filter { !it.skipped }.forEach { sc ->
                val key = "${sc.domain}${sc.lang?.let { "_$it" } ?: ""}"; val old = prev.levels[key]
                if (old != null && old >= 0) Text("${sc.domain.label}${sc.lang?.let { " (${if (it == Lang.YUE) "Cantonese" else "English"})" } ?: ""}: $old → ${sc.level}" + when { sc.level > old -> "  ▲"; sc.level < old -> "  ▼"; else -> "" }, fontSize = 16.sp)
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
        Text("You can change every one of these in Settings.", fontSize = 16.sp)
        OutlinedButton(onClick = { if (!saved) save(); onExit() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Save and close") }
    }
}
