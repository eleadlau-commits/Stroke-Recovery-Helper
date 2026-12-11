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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import srh.core.*
import java.util.UUID

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable internal fun WordsPane(c: Ctx, pickPhoto: (String, Boolean, () -> Unit) -> Unit, requestMic: ((Boolean) -> Unit) -> Unit, edit: (String) -> Unit) {
    var recordingFor by remember { mutableStateOf<String?>(null) }
    var off by remember { mutableStateOf(c.store.disabled) }
    var offCats by remember { mutableStateOf(c.store.disabledCats) }
    var fav by remember { mutableStateOf(c.store.favourites) }
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }
    var onlyFav by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var facetsFor by remember { mutableStateOf<String?>(null) }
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
                            TextButton(onClick = { c.store.badVoice = if (w.id in c.store.badVoice) c.store.badVoice - w.id else c.store.badVoice + w.id; tick++ }) { Text(if (w.id in c.store.badVoice) "Robot voice flagged ✓" else "Flag robot voice") }
                            if (c.online.ttsOn) for (l in Lang.values()) { val bad = c.naturalFlagged(w.id, l)
                                TextButton(onClick = { c.flagNatural(w.id, l, !bad); tick++ }) { Text((if (l == Lang.YUE) "粵 " else "EN ") + if (bad) "natural voice flagged ✓" else "Flag natural voice") } }
                            if (mine) { TextButton(onClick = { edit(w.id) }) { Text("Edit") }; TextButton(onClick = { confirmDelete = w.id }) { Text("Delete") } }
                            // personal feature targets: for the carer's own words or any word with their own photo
                            if (mine || c.store.photoFile(w.id).exists()) TextButton(onClick = { facetsFor = w.id }) { Text(if (srh.games.Facets.isPersonal(w.id)) "Features ✓" else "Features") }
                        }
                    }
                }
            }
        }
    }
    facetsFor?.let { id -> PersonalFacetsDialog(c, id) { facetsFor = null; tick++ } }
    confirmDelete?.let { id ->
        AlertDialog(onDismissRequest = { confirmDelete = null }, title = { Text("Delete this word?") }, text = { Text("Its photo and recordings are deleted too.") },
            confirmButton = { TextButton(onClick = { c.store.deleteCustom(id); confirmDelete = null; open = null; c.reload() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } })
    }
}

/** Add a word, or edit one the carer added. Jyutping can be suggested from the characters. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable internal fun AddPane(c: Ctx, editId: String?, done: () -> Unit) {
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
@Composable internal fun BackupPane(c: Ctx) {
    var msg by remember { mutableStateOf("") }
    val ctx = c.appContext
    val export = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) msg = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { c.store.exportZip(it) }; "Backup saved." }.getOrElse { "Backup failed: ${it.message}" }
    }
    val import = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) msg = runCatching { val n = ctx.contentResolver.openInputStream(uri)!!.use { c.store.importZip(it) }; c.reload(); "Restored ($n files)." }.getOrElse { "Restore failed: ${it.message}" }
    }
    var folder by remember { mutableStateOf(c.store.syncUri) }
    val pickFolder = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION); folder = uri.toString(); c.store.syncUri = folder }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Backup saves your own words, photos, recordings, settings and the practice log in one file. This file is NOT encrypted: it holds names, photos and voice recordings, so keep it somewhere private. (Sync, below, is encrypted.) Restoring merges into what is already on this phone.", fontSize = 15.sp)
        Button(onClick = { export.launch("stroke-helper-backup.zip") }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Save backup", fontSize = 18.sp) }
        OutlinedButton(onClick = { import.launch(arrayOf("application/zip", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Restore from backup", fontSize = 18.sp) }
        HorizontalDivider()
        Text("Sync between two phones", fontSize = 18.sp)
        Text("Pick a folder in Google Drive, OneDrive or on the phone. \"Save to folder\" writes one encrypted file there; on the other phone pick the same folder, enter the same passphrase and press \"Restore from folder\". No account with us and no server. Settings and your own words are merged item by item (the most recently edited version of each wins, nothing is wiped); photos and voices are replaced only by newer ones; practice logs from both phones are merged without duplicates.", fontSize = 14.sp)
        var pass by remember { mutableStateOf("") }; var hasPass by remember { mutableStateOf(c.online.hasSyncPass) }
        if (hasPass) {
            Text("Sync passphrase is set on this phone. Use the same one on the other phone.", fontSize = 14.sp)
            TextButton(onClick = { c.online.clearSyncPass(); hasPass = false }) { Text("Change passphrase") }
        } else {
            OutlinedTextField(pass, { pass = it }, label = { Text("Sync passphrase (at least ${srh.online.SyncCrypto.MIN_PASSPHRASE} characters)") }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Not your PIN: a 4-digit PIN is too easy to guess. If you forget the passphrase the sync file cannot be opened; your phone still has everything.") })
            Button(enabled = pass.length >= srh.online.SyncCrypto.MIN_PASSPHRASE, onClick = { c.online.saveSyncPass(pass); pass = ""; hasPass = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Save passphrase", fontSize = 16.sp) }
        }
        OutlinedButton(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { LineIcon("📁", 22.dp, CarerInk); Spacer(Modifier.width(8.dp)); Text(if (folder.isEmpty()) "Choose sync folder" else "Folder: " + (android.net.Uri.parse(folder).lastPathSegment ?: folder).substringAfterLast(':'), fontSize = 16.sp) }
        val scope = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }
        if (folder.isNotEmpty() && hasPass) {
            Button(enabled = !busy, onClick = { busy = true; msg = "Saving…"; scope.launch { msg = withContext(Dispatchers.IO) { runCatching { syncSave(ctx, c.store, folder, c.online.syncPass() ?: error("Passphrase missing")) }.getOrElse { "Save failed: ${it.message}" } }; busy = false } }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Save to folder", fontSize = 17.sp) }
            OutlinedButton(enabled = !busy, onClick = { busy = true; msg = "Restoring…"; scope.launch { msg = withContext(Dispatchers.IO) { runCatching { syncRestore(ctx, c, folder, c.online.syncPass() ?: error("Passphrase missing")) }.getOrElse { "Restore failed: ${it.message}" } }; c.reload(); busy = false } }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Restore from folder", fontSize = 17.sp) }
        }
        if (msg.isNotEmpty()) Text(msg, fontSize = 16.sp)
    }
}

private const val SYNC_FILE = "stroke-helper-sync.zip"

private fun syncDir(ctx: android.content.Context, folder: String) = androidx.documentfile.provider.DocumentFile.fromTreeUri(ctx, android.net.Uri.parse(folder)) ?: error("Folder not available")

/** Writes the whole backup into the chosen folder as an encrypted file (passphrase), replacing the previous sync file. */
private fun syncSave(ctx: android.content.Context, store: Store, folder: String, pass: String): String {
    val dir = syncDir(ctx, folder)
    val zip = java.io.ByteArrayOutputStream().also { store.exportZip(it) }.toByteArray()
    val f = dir.findFile(SYNC_FILE) ?: dir.createFile("application/octet-stream", SYNC_FILE.removeSuffix(".zip")) ?: error("Could not create the file in that folder")
    ctx.contentResolver.openOutputStream(f.uri, "wt")!!.use { srh.online.SyncCrypto.encrypt(pass, zip, it) }
    return "Saved (encrypted) to the folder at " + java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date()) + "."
}

/** Decrypts the sync file completely first (a wrong passphrase changes nothing), then merges it in. */
private fun syncRestore(ctx: android.content.Context, c: Ctx, folder: String, pass: String): String {
    val f = syncDir(ctx, folder).findFile(SYNC_FILE) ?: return "No sync file in that folder yet. Press Save to folder on the other phone first."
    val raw = ctx.contentResolver.openInputStream(f.uri)!!.use { it.readBytes() }
    val zip = if (srh.online.SyncCrypto.isEncrypted(raw)) try { srh.online.SyncCrypto.decrypt(pass, raw.inputStream()) } catch (e: srh.online.WrongPassphrase) { return "Wrong passphrase for this file. Nothing was changed." }
              else return "That file is not encrypted (it was saved by an older version). Press Save to folder on the other phone again, then restore."
    val n = zip.inputStream().use { c.store.importZip(it) }
    return "Merged ($n photos/voices updated), file from " + java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(f.lastModified())) + "."
}

@Composable internal fun CheckInPane(c: Ctx, start: (SessionMode, List<String>, Lang) -> Unit) {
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

@Composable internal fun ProgressPane(c: Ctx) {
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

internal fun shareLog(c: Ctx) {
    val ctx = c.appContext
    val f = c.store.logFile()
    if (!f.exists()) return
    val out = java.io.File(ctx.cacheDir, "practice-log.jsonl").also { f.copyTo(it, overwrite = true) }
    val uri: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", out)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Check-in session (baseline or probe): carer taps what happened. No hints, no model, nothing taught. */
@Composable fun CheckSession(c: Ctx, mode: SessionMode, items: List<String>, lang: Lang, onExit: () -> Unit) {
    val e = remember { SessionEngine(c.clf, c.lex, items, Settings(lang, lang, lang, Hand.EITHER, 60), { c.now() }, UUID.randomUUID().toString(), mode, carerPresent = true) }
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
