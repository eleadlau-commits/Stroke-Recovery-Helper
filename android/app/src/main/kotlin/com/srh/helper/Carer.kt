package com.srh.helper

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import srh.core.*
import java.util.UUID

enum class CarerRoute { HOME, SETTINGS, WORDS, ADD, CHECKIN, PROGRESS, HELP }

/** Carer area: efficient lists and plain controls. Separate colours so it is obvious whose side you are on. */
@Composable fun CarerArea(c: Ctx, onExit: () -> Unit, pickPhoto: (String, () -> Unit) -> Unit, requestMic: ((Boolean) -> Unit) -> Unit, startCheck: (SessionMode, List<String>, Lang) -> Unit) {
    var route by remember { mutableStateOf(CarerRoute.HOME) }
    BackHandler { if (route == CarerRoute.HOME) onExit() else route = CarerRoute.HOME }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Carer area", fontSize = 26.sp)
            TextButton(onClick = { if (route == CarerRoute.HOME) onExit() else route = CarerRoute.HOME }) { Text(if (route == CarerRoute.HOME) "Back to patient" else "Carer home", fontSize = 18.sp) }
        }
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))
        when (route) {
            CarerRoute.HOME -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Settings" to CarerRoute.SETTINGS, "My words (photos, voices, on/off)" to CarerRoute.WORDS, "Add a word" to CarerRoute.ADD, "Check-in (measure, no hints)" to CarerRoute.CHECKIN, "Progress" to CarerRoute.PROGRESS, "How to use" to CarerRoute.HELP)
                    .forEach { (t, r) -> Button(onClick = { route = r }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(t, fontSize = 18.sp) } }
                OutlinedButton(onClick = { shareLog(c) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Share practice log", fontSize = 18.sp) }
            }
            CarerRoute.SETTINGS -> SettingsPane(c)
            CarerRoute.WORDS -> WordsPane(c, pickPhoto, requestMic)
            CarerRoute.ADD -> AddPane(c) { route = CarerRoute.WORDS }
            CarerRoute.CHECKIN -> CheckInPane(c, startCheck)
            CarerRoute.PROGRESS -> ProgressPane(c)
            CarerRoute.HELP -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The patient side has five activities: Match (hear a word, tap the picture, scored automatically), Say it (name a picture; they use Show me and rate themselves, or switch on Carer present and you judge), Repeat, Build (word tiles) and Phrases.", fontSize = 16.sp)
                Text("Use My words to put real photos and your own voice on the words that matter (family, favourite food). A recorded voice always beats the phone's voice.", fontSize = 16.sp)
                Text("Check-in tests 20 words at a time with no hints and no teaching. Do one now and again every couple of weeks; Progress compares them. Probe words are never practised, so a rise there shows real carry-over.", fontSize = 16.sp)
                Text("Everything stays on this phone. Share practice log sends the log only when you choose.", fontSize = 16.sp)
            }
        }
    }
}

@Composable private fun SettingsPane(c: Ctx) {
    var present by remember { mutableStateOf(c.store.carerPresent) }
    var minutes by remember { mutableIntStateOf(c.store.minutes) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(present, { present = it; c.store.carerPresent = it }); Spacer(Modifier.width(12.dp))
            Column { Text("Carer present", fontSize = 18.sp); Text("On: you tap Right / Close / Not yet in Say it. Off: the patient uses Show me and rates themselves.", fontSize = 14.sp) }
        }
        Text("Session length: $minutes minutes", fontSize = 18.sp)
        Slider(minutes.toFloat(), { minutes = it.toInt(); c.store.minutes = minutes }, valueRange = 5f..30f, steps = 4)
        Text("Cantonese text in this app is a draft; please tell us anything that sounds wrong.", fontSize = 14.sp)
    }
}

@Composable private fun WordsPane(c: Ctx, pickPhoto: (String, () -> Unit) -> Unit, requestMic: ((Boolean) -> Unit) -> Unit) {
    var recordingFor by remember { mutableStateOf<String?>(null) }
    var off by remember { mutableStateOf(c.store.disabled) }
    val words = remember(c.version) { c.bank.words }
    val silent = remember(c.version) { words.count { w -> Lang.values().any { l -> !c.audio.canSpeak(c.store.audioFile(w.id, l), l) } } }
    Text("${words.size} words. Probe words (marked ◇) are only used in check-ins.", fontSize = 14.sp)
    if (silent > 0) Text("$silent words have no voice on this phone yet (a language shows no ✓ and the phone has no voice for it). Record your own voice for them, or install the phone's Cantonese voice.", fontSize = 13.sp)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(words, key = { it.id }) { w ->
            val probe = w.id in c.bank.probes
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(w.emoji, fontSize = 28.sp); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text("${w.yue}  ·  ${w.english}${if (probe) "  ◇" else ""}", fontSize = 18.sp); Text(w.jyutping, fontSize = 13.sp) }
                        if (!probe) Switch(w.id !in off, { on -> off = if (on) off - w.id else off + w.id; c.store.disabled = off })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { pickPhoto(w.id) { c.reload() } }) { Text(if (c.store.photoFile(w.id).exists()) "Photo ✓" else "Photo") }
                        for (l in Lang.values()) {
                            val has = c.store.audioFile(w.id, l).exists()
                            val rec = recordingFor == "${w.id}.$l"
                            TextButton(onClick = {
                                if (rec) { c.audio.stopRecord(); recordingFor = null; c.version++ }
                                else requestMic { ok -> if (ok && c.audio.startRecord(c.store.audioFile(w.id, l))) recordingFor = "${w.id}.$l" }
                            }) { Text(if (rec) "Stop" else (if (l == Lang.YUE) "廣東話" else "English") + (if (has) " ✓" else " 🎙")) }
                            if (has && !rec) TextButton(onClick = { c.say(w.id, l) }) { Text("▶") }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun AddPane(c: Ctx, done: () -> Unit) {
    var eng by remember { mutableStateOf("") }; var yue by remember { mutableStateOf("") }; var jp by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf("⭐") }; var cat by remember { mutableStateOf("people") }
    val bad = jp.isNotBlank() && Jyutping.parse(jp.trim()) == null
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Add a word or name (for example a family member). Add a photo and voice afterwards in My words.", fontSize = 14.sp)
        OutlinedTextField(eng, { eng = it }, label = { Text("English") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(yue, { yue = it }, label = { Text("Cantonese (characters)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(jp, { jp = it }, label = { Text("Jyutping, e.g. maa5 lai6 (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, isError = bad,
            supportingText = { if (bad) Text("Not valid Jyutping: use sounds with a tone number, e.g. gau2") })
        OutlinedTextField(emoji, { emoji = it }, label = { Text("Picture (emoji, until you add a photo)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(enabled = eng.isNotBlank() && yue.isNotBlank() && !bad, onClick = {
            val id = "c_" + UUID.randomUUID().toString().take(8)
            c.store.custom = c.store.custom + BankItem(id, cat, eng.trim(), yue.trim(), jp.trim(), emoji = emoji.ifBlank { "⭐" })
            c.reload(); done()
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Save word", fontSize = 18.sp) }
    }
}

@Composable private fun CheckInPane(c: Ctx, start: (SessionMode, List<String>, Lang) -> Unit) {
    var lang by remember { mutableStateOf(c.store.lang) }
    val base = c.bank.baseline; val probes = c.bank.probes
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Show each picture, wait about ten seconds, and tap what happened. No hints, no teaching, no second tries.", fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(lang == Lang.YUE, { lang = Lang.YUE }, { Text("廣東話") }); FilterChip(lang == Lang.EN, { lang = Lang.EN }, { Text("English") })
        }
        Text("Practised words (${base.size})", fontSize = 18.sp)
        base.chunked(20).forEachIndexed { i, ch -> OutlinedButton(onClick = { start(SessionMode.BASELINE, ch, lang) }, modifier = Modifier.fillMaxWidth()) { Text("Words ${i * 20 + 1}–${i * 20 + ch.size}") } }
        Text("Probe words, never practised (${probes.size})", fontSize = 18.sp)
        probes.chunked(20).forEachIndexed { i, ch -> OutlinedButton(onClick = { start(SessionMode.PROBE, ch, lang) }, modifier = Modifier.fillMaxWidth()) { Text("Words ${i * 20 + 1}–${i * 20 + ch.size}") } }
    }
}

@Composable private fun ProgressPane(c: Ctx) {
    val log = remember { c.log }
    val checks = remember { Progress.checkIns(log) }
    val words = remember { Progress.words(log) }
    val (mr, mt) = remember { Progress.matching(log) }
    val days = remember { Progress.practiceDays(log) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text("Days practised: ${days.size}", fontSize = 18.sp); Text("Picture matching: $mr of $mt right", fontSize = 18.sp) }
        item { Text("Check-ins", fontSize = 20.sp) }
        if (checks.isEmpty()) item { Text("None yet. Do a check-in for a starting point.", fontSize = 14.sp) }
        for ((k, grp) in checks.groupBy { it.mode to it.lang }) {
            item { Text("${if (k.first == "BASELINE") "Practised words" else "Probe words"} · ${if (k.second == Lang.YUE) "Cantonese" else "English"}", fontSize = 16.sp) }
            items(grp.withIndex().toList()) { (i, ci) ->
                Text("  ${java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(ci.at))}: ${ci.full} of ${ci.n} named, ${ci.near} nearly" + (if (i > 0) "  —  " + Progress.change(grp[i - 1], ci) else ""), fontSize = 14.sp)
            }
        }
        item { Spacer(Modifier.height(6.dp)); Text("Words to practise more", fontSize = 20.sp) }
        val weak = words.filter { it.needsPractice }
        if (weak.isEmpty()) item { Text("None flagged.", fontSize = 14.sp) }
        items(weak) { w -> Text("${c.wordOf(w.conceptId, w.lang)} (${if (w.lang == Lang.YUE) "Cantonese" else "English"}): ${w.recentFull} of last ${w.recent}", fontSize = 15.sp) }
    }
}

private fun shareLog(c: Ctx) {
    val ctx = c.appContext
    val f = c.store.logFile()
    if (!f.exists()) return
    val out = java.io.File(ctx.cacheDir, "practice-log.jsonl").also { f.copyTo(it, overwrite = true) }
    val uri: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", out)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Check-in session (baseline or probe): carer taps what happened. No hints, no model, nothing taught. */
@Composable fun CheckSession(c: Ctx, mode: SessionMode, items: List<String>, lang: Lang, onExit: () -> Unit) {
    val e = remember { SessionEngine(c.clf, c.lex, items, Settings(lang, lang, lang, Hand.EITHER, 60), { c.now() }, UUID.randomUUID().toString(), mode) }
    var tick by remember { mutableIntStateOf(0) }
    fun save() = c.store.append(e.drainLog())
    BackHandler { save(); onExit() }
    if (e.finished) { LaunchedEffect(Unit) { save() }; Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { Text("Check-in saved. See Progress.", fontSize = 22.sp); Spacer(Modifier.height(20.dp)); Button(onClick = onExit) { Text("Done") } }; return }
    val p = e.current()!!
    key(tick) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Check-in ${e.attempts.size + 1} of ${items.size}", fontSize = 16.sp)
            Pic(c, p.conceptId, 300.dp)
            Spacer(Modifier.height(10.dp))
            Text("Target: ${c.wordOf(p.conceptId, lang)}", fontSize = 18.sp)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { e.record(Verdict.RIGHT); save(); tick++ }, modifier = Modifier.weight(1f).heightIn(min = 72.dp)) { Text("Right") }
                Button(onClick = { e.record(Verdict.CLOSE); save(); tick++ }, modifier = Modifier.weight(1f).heightIn(min = 72.dp)) { Text("Close") }
                Button(onClick = { e.record(Verdict.NOT_YET); save(); tick++ }, modifier = Modifier.weight(1f).heightIn(min = 72.dp)) { Text("Not yet") }
            }
            TextButton(onClick = { save(); onExit() }) { Text("Stop check-in") }
        }
    }
}
