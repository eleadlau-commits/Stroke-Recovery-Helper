package com.srh.helper

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import srh.core.*
import java.util.UUID

enum class CarerRoute { HOME, SETTINGS, WORDS, ADD, CHECKIN, PROGRESS, GAMES, BACKUP, CREDITS, HELP }

/** Carer area: efficient lists and plain controls. Separate colours so it is obvious whose side you are on. */
@Composable fun CarerArea(c: Ctx, onExit: () -> Unit, pickPhoto: (String, Boolean, () -> Unit) -> Unit, requestMic: ((Boolean) -> Unit) -> Unit, startCheck: (SessionMode, List<String>, Lang) -> Unit) {
    var route by remember { mutableStateOf(CarerRoute.HOME) }
    var editId by remember { mutableStateOf<String?>(null) }
    BackHandler { if (route == CarerRoute.HOME) onExit() else route = CarerRoute.HOME }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Carer area", fontSize = 26.sp)
            TextButton(onClick = { if (route == CarerRoute.HOME) onExit() else route = CarerRoute.HOME }) { Text(if (route == CarerRoute.HOME) "Back to patient" else "Carer home", fontSize = 18.sp) }
        }
        HorizontalDivider()
        Spacer(Modifier.height(8.dp))
        when (route) {
            CarerRoute.HOME -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fun section(title: String, vararg rows: Pair<String, CarerRoute>) {
                    Text(title, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                    rows.forEach { (t, r) -> Button(onClick = { editId = null; route = r }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(t, fontSize = 18.sp) } }
                }
                section("SET UP", "Word library (search, photos, voices, on/off)" to CarerRoute.WORDS, "Add a word or name" to CarerRoute.ADD, "Games (on/off)" to CarerRoute.GAMES)
                section("CHECK AND PROGRESS", "Check-in (measure, no hints)" to CarerRoute.CHECKIN, "Progress" to CarerRoute.PROGRESS)
                section("SETTINGS", "Settings and PIN" to CarerRoute.SETTINGS, "Backup and restore" to CarerRoute.BACKUP, "Credits and licences" to CarerRoute.CREDITS, "How to use" to CarerRoute.HELP)
                OutlinedButton(onClick = { shareLog(c) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Share practice log", fontSize = 18.sp) }
            }
            CarerRoute.SETTINGS -> SettingsPane(c)
            CarerRoute.WORDS -> WordsPane(c, pickPhoto, requestMic) { editId = it; route = CarerRoute.ADD }
            CarerRoute.ADD -> AddPane(c, editId) { editId = null; route = CarerRoute.WORDS }
            CarerRoute.BACKUP -> BackupPane(c)
            CarerRoute.CREDITS -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pictures: OpenMoji (CC BY-SA 4.0, openmoji.org). Some pictures may be ARASAAC pictograms (CC BY-NC-SA, non-commercial use only, by Gobierno de Aragón / Sergio Palao). Jyutping: ToJyutping, pycantonese, HKCanCor (CC BY 4.0). English sounds: CMU Pronouncing Dictionary. Placeholder voices: eSpeak NG (GPL). Full list: content/LICENSES.tsv in the project.", fontSize = 15.sp)
                Text("This is a personal, non-commercial prototype. If it is ever sold, the non-commercial pictures must be replaced.", fontSize = 15.sp)
                val ctx = LocalContext.current
                OutlinedButton(onClick = { ctx.startActivity(Intent(ctx, com.srh.helper.speech.SpeechCheckActivity::class.java)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Speech check (setup and test)", fontSize = 18.sp) }
            }
            CarerRoute.CHECKIN -> CheckInPane(c, startCheck)
            CarerRoute.PROGRESS -> ProgressPane(c)
            CarerRoute.GAMES -> GamesCarerPane(c)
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
        var locked by remember { mutableStateOf(c.store.lockPatient) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(locked, { locked = it; c.store.lockPatient = it }); Spacer(Modifier.width(12.dp))
            Column { Text("Lock to Patient mode", fontSize = 18.sp); Text("On: the app opens straight to the patient's home and skips \"Who is using it?\". You still get in by holding the lock (and the PIN, if set).", fontSize = 14.sp) }
        }
        var pin by remember { mutableStateOf(c.store.pin) }
        OutlinedTextField(pin, { v -> pin = v.filter { it.isDigit() }.take(4); c.store.pin = if (pin.length == 4) pin else "" }, label = { Text("Carer PIN (4 digits, optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            supportingText = { Text(if (c.store.pin.length == 4) "PIN is on. The patient cannot open this area without it." else "Leave empty for no PIN. Clear the box to switch it off.") })
        Text("Cantonese text in this app is a draft; please tell us anything that sounds wrong.", fontSize = 14.sp)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun WordsPane(c: Ctx, pickPhoto: (String, Boolean, () -> Unit) -> Unit, requestMic: ((Boolean) -> Unit) -> Unit, edit: (String) -> Unit) {
    var recordingFor by remember { mutableStateOf<String?>(null) }
    var off by remember { mutableStateOf(c.store.disabled) }
    var offCats by remember { mutableStateOf(c.store.disabledCats) }
    var fav by remember { mutableStateOf(c.store.favourites) }
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }
    var onlyFav by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val all = remember(c.version) { c.bank.words }
    val cats = remember(c.version) { all.map { it.category }.distinct().sorted() }
    val q = query.trim().lowercase()
    val words = remember(c.version, q, cat, onlyFav, fav) {
        all.filter { (cat == null || it.category == cat) && (!onlyFav || it.id in fav) && (q.isEmpty() || it.english.lowercase().contains(q) || it.yue.contains(q) || it.jyutping.contains(q)) }
    }
    val silent = remember(c.version, tick) { all.count { w -> Lang.values().any { l -> !c.hasVoice(w.id, l) } } }
    OutlinedTextField(query, { query = it }, label = { Text("Search English, 中文 or Jyutping") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(cat == null && !onlyFav, { cat = null; onlyFav = false }, { Text("All") })
        FilterChip(onlyFav, { onlyFav = !onlyFav }, { Text("★ Priority") })
        cats.forEach { k -> FilterChip(cat == k, { cat = if (cat == k) null else k }, { Text(k + if (k in offCats) " (off)" else "") }) }
    }
    if (cat != null) Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(cat!! !in offCats, { on -> offCats = if (on) offCats - cat!! else offCats + cat!!; c.store.disabledCats = offCats }); Spacer(Modifier.width(8.dp))
        Text("Practise the whole \"$cat\" group", fontSize = 15.sp)
    }
    Text("${words.size} shown of ${all.size}. Probe words (◇) are only used in check-ins." + if (silent > 0) " $silent words have no voice in some language: record your own." else "", fontSize = 13.sp)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(words, key = { it.id }) { w ->
            val probe = w.id in c.bank.probes
            val mine = w.id.startsWith("c_")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pic(c, w.id, 48.dp); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f).clickable { open = if (open == w.id) null else w.id }) {
                            Text("${w.yue}  ·  ${w.english}${if (probe) "  ◇" else ""}", fontSize = 18.sp); Text(w.jyutping + "  ·  " + w.category, fontSize = 13.sp)
                        }
                        TextButton(onClick = { fav = if (w.id in fav) fav - w.id else fav + w.id; c.store.favourites = fav }) { Text(if (w.id in fav) "★" else "☆", fontSize = 24.sp) }
                        if (!probe) Switch(w.id !in off, { on -> off = if (on) off - w.id else off + w.id; c.store.disabled = off })
                    }
                    if (open == w.id) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { pickPhoto(w.id, false) { c.reload() } }) { Text(if (c.store.photoFile(w.id).exists()) "Gallery ✓" else "Gallery") }
                            TextButton(onClick = { pickPhoto(w.id, true) { c.reload() } }) { Text("Camera") }
                            if (c.store.photoFile(w.id).exists()) TextButton(onClick = { c.store.photoFile(w.id).delete(); c.store.forgetPhoto(w.id); c.reload() }) { Text("Remove photo") }
                            for (l in Lang.values()) {
                                val own = c.store.audioFile(w.id, l).exists()
                                val rec = recordingFor == "${w.id}.$l"
                                TextButton(onClick = {
                                    if (rec) { c.audio.stopRecord(); recordingFor = null; tick++ }
                                    else requestMic { ok -> if (ok && c.audio.startRecord(c.store.audioFile(w.id, l))) recordingFor = "${w.id}.$l" }
                                }) { Text(if (rec) "Stop" else (if (l == Lang.YUE) "廣東話" else "English") + (if (own) " ✓" else " 🎙")) }
                                TextButton(onClick = { c.say(w.id, l) }) { Text("▶ " + if (l == Lang.YUE) "粵" else "EN") }
                            }
                            TextButton(onClick = { c.store.badVoice = if (w.id in c.store.badVoice) c.store.badVoice - w.id else c.store.badVoice + w.id; tick++ }) { Text(if (w.id in c.store.badVoice) "Voice flagged ✓" else "Flag bad voice") }
                            if (mine) { TextButton(onClick = { edit(w.id) }) { Text("Edit") }; TextButton(onClick = { confirmDelete = w.id }) { Text("Delete") } }
                        }
                    }
                }
            }
        }
    }
    confirmDelete?.let { id ->
        AlertDialog(onDismissRequest = { confirmDelete = null }, title = { Text("Delete this word?") }, text = { Text("Its photo and recordings are deleted too.") },
            confirmButton = { TextButton(onClick = { c.store.deleteCustom(id); confirmDelete = null; open = null; c.reload() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } })
    }
}

/** Add a word, or edit one the carer added. Jyutping can be suggested from the characters. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun AddPane(c: Ctx, editId: String?, done: () -> Unit) {
    val existing = remember(editId) { editId?.let { id -> c.store.custom.firstOrNull { it.id == id } } }
    var eng by remember { mutableStateOf(existing?.english ?: "") }; var yue by remember { mutableStateOf(existing?.yue ?: "") }; var jp by remember { mutableStateOf(existing?.jyutping ?: "") }
    var emoji by remember { mutableStateOf(existing?.emoji ?: "⭐") }; var cat by remember { mutableStateOf(existing?.category ?: "people") }
    val cats = remember(c.version) { (c.bank.words.map { it.category } + listOf("people", "food", "household", "places", "actions", "feelings")).distinct().sorted() }
    val bad = jp.isNotBlank() && Jyutping.parse(jp.trim()) == null
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (existing == null) "Add a word or name (for example a family member). Add a photo and your voice afterwards in My words." else "Edit word", fontSize = 14.sp)
        OutlinedTextField(eng, { eng = it }, label = { Text("English") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(yue, { yue = it; if (jp.isBlank()) jp = c.suggestJyutping(it) }, label = { Text("Cantonese (characters)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(jp, { jp = it }, label = { Text("Jyutping, e.g. maa5 lai6") }, modifier = Modifier.fillMaxWidth(), singleLine = true, isError = bad,
            supportingText = { if (bad) Text("Not valid Jyutping: use sounds with a tone number, e.g. gau2") else Text("Suggested from the characters (one reading each): please check it.") })
        TextButton(onClick = { jp = c.suggestJyutping(yue) }, enabled = yue.isNotBlank()) { Text("Suggest Jyutping again") }
        OutlinedTextField(emoji, { emoji = it }, label = { Text("Picture (emoji, until you add a photo)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Text("Group", fontSize = 14.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { cats.forEach { k -> FilterChip(cat == k, { cat = k }, { Text(k) }) } }
        Button(enabled = eng.isNotBlank() && yue.isNotBlank() && !bad, onClick = {
            val id = existing?.id ?: ("c_" + UUID.randomUUID().toString().take(8))
            c.store.upsertCustom(BankItem(id, cat, eng.trim(), yue.trim(), jp.trim(), emoji = emoji.ifBlank { "⭐" }))
            c.reload(); done()
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Save word", fontSize = 18.sp) }
    }
}

/** Back up or restore everything: own words, photos, voices, settings and the practice log. */
@Composable private fun BackupPane(c: Ctx) {
    var msg by remember { mutableStateOf("") }
    val ctx = c.appContext
    val export = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) msg = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { c.store.exportZip(it) }; "Backup saved." }.getOrElse { "Backup failed: ${it.message}" }
    }
    val import = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) msg = runCatching { val n = ctx.contentResolver.openInputStream(uri)!!.use { c.store.importZip(it) }; c.reload(); "Restored ($n files)." }.getOrElse { "Restore failed: ${it.message}" }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Backup saves your own words, photos, recordings, settings and the practice log in one file. Keep it somewhere safe (a cloud drive, email to yourself). Restoring on a new phone puts everything back.", fontSize = 15.sp)
        Button(onClick = { export.launch("stroke-helper-backup.zip") }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Save backup", fontSize = 18.sp) }
        OutlinedButton(onClick = { import.launch(arrayOf("application/zip", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Restore from backup", fontSize = 18.sp) }
        if (msg.isNotEmpty()) Text(msg, fontSize = 16.sp)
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
