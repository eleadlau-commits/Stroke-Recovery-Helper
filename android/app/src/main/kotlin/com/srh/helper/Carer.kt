package com.srh.helper

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

/** Library filter: one choice from the Group menu. */
private sealed class WordGroup(val label: String) {
    data object All : WordGroup("All words")
    data object Priority : WordGroup("Priority (starred)")
    data object Mine : WordGroup("My words")
    data object Off : WordGroup("Switched off")
    data object HasPhoto : WordGroup("Has my photo")
    data object HasVoice : WordGroup("Has my voice")
    data class Cat(val k: String) : WordGroup(k)
}

/** Jyutping for searching: letters only, so "maa5 lai6", "maalai" and "maa lai" all match. */
private fun jpKey(s: String) = s.lowercase().filter { it in 'a'..'z' }

private fun voiceLabel(v: VoiceSource) = when (v) { VoiceSource.OWN -> "Your voice"; VoiceSource.NATURAL -> "Natural voice"; VoiceSource.PHONE -> "Phone voice"; VoiceSource.PLACEHOLDER -> "Robot voice"; VoiceSource.NONE -> "No voice" }

/** Library thumbnail: decoded off the main thread at list size (a full picture is never decoded for a 48 dp tile). */
@Composable private fun Thumb(c: Ctx, id: String, emoji: String, word: String, size: androidx.compose.ui.unit.Dp) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val bmp by produceState<android.graphics.Bitmap?>(null, id, c.version) { value = withContext(Dispatchers.IO) { c.store.thumb(id, px) } }
    Box(Modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(Color.White).semantics { contentDescription = word }, contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) androidx.compose.foundation.Image(b.asImageBitmap(), null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(2.dp))
        else Text(emoji, fontSize = (size.value * 0.5f).sp)
    }
}

/**
 * Word library ("dictionary"). The list takes the screen: one compact row on top (search with a clear button, and one Group menu), a one-line count,
 * and the "practise this group" switch only when a category is chosen. The header sticks to the top while the list scrolls.
 * Tap a word for its photo, recordings, voice flags and edit.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable internal fun WordsPane(c: Ctx, pickPhoto: (String, Boolean, () -> Unit) -> Unit, requestMic: ((Boolean) -> Unit) -> Unit, showWord: String? = null, shown: () -> Unit = {}, edit: (String) -> Unit) {
    var recordingFor by remember { mutableStateOf<Pair<String, Lang>?>(null) }
    var recStart by remember { mutableLongStateOf(0L) }
    var off by remember { mutableStateOf(c.store.disabled) }
    var offCats by remember { mutableStateOf(c.store.disabledCats) }
    var fav by remember { mutableStateOf(c.store.favourites) }
    var query by rememberSaveable { mutableStateOf("") }
    var group by remember { mutableStateOf<WordGroup>(WordGroup.All) }
    var menu by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var confirmPhoto by remember { mutableStateOf<String?>(null) }
    var confirmReplace by remember { mutableStateOf<Pair<String, Lang>?>(null) }
    var facetsFor by remember { mutableStateOf<String?>(null) }
    var micDenied by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val list = rememberLazyListState()

    // Recording goes to a temporary file and replaces the old one only when it is long enough (a slip of the finger never wipes a recording).
    fun partFile(id: String, l: Lang) = java.io.File(c.store.audioFile(id, l).path + ".part")
    fun stopRecording() {
        val r = recordingFor ?: return
        c.audio.stopRecord(); recordingFor = null
        val part = partFile(r.first, r.second); val dest = c.store.audioFile(r.first, r.second)
        if (System.currentTimeMillis() - recStart >= 500 && part.length() > 0) { dest.delete(); if (part.renameTo(dest)) note = "Recording saved." else note = "Could not save the recording." }
        else { part.delete(); note = "Too short, nothing was changed. Hold on a moment longer before tapping Stop." }
        tick++
    }
    fun startRecording(id: String, l: Lang) = requestMic { ok ->
        if (!ok) micDenied = true
        else if (c.audio.startRecord(partFile(id, l))) { recordingFor = id to l; recStart = System.currentTimeMillis(); note = null; micDenied = false }
        else note = "The microphone could not start."
    }
    // Leaving the Library, or closing a word, never leaves the microphone on.
    DisposableEffect(Unit) { onDispose { if (recordingFor != null) stopRecording() } }
    LaunchedEffect(open) { if (recordingFor != null && recordingFor?.first != open) stopRecording() }

    val all = remember(c.version) { c.bank.words }
    val cats = remember(c.version) { all.map { it.category }.distinct().sorted() }
    // Which words have the carer's own photo or voice: file checks off the main thread.
    val own by produceState(Pair(emptySet<String>(), emptySet<String>()), c.version, tick) {
        value = withContext(Dispatchers.IO) {
            all.filter { c.store.photoFile(it.id).exists() }.map { it.id }.toSet() to all.filter { w -> Lang.values().any { l -> c.store.audioFile(w.id, l).let { f -> f.exists() && f.length() > 0 } } }.map { it.id }.toSet()
        }
    }
    val q = query.trim().lowercase(); val qj = jpKey(q)
    val words = remember(c.version, q, group, fav, off, own) {
        all.filter { w ->
            when (val g = group) {
                WordGroup.All -> true; WordGroup.Priority -> w.id in fav; WordGroup.Mine -> w.id.startsWith("c_"); WordGroup.Off -> w.id in off || w.category in offCats
                WordGroup.HasPhoto -> w.id in own.first; WordGroup.HasVoice -> w.id in own.second; is WordGroup.Cat -> w.category == g.k
            } && (q.isEmpty() || w.english.lowercase().contains(q) || w.yue.contains(q) || (qj.isNotEmpty() && jpKey(w.jyutping).contains(qj)))
        }
    }
    val onCount = remember(c.version, off, offCats) { all.count { it.id !in off && it.category !in offCats && it.id !in c.bank.probes } }
    // Open a word asked for from elsewhere (just added, or a word to revisit on the Dashboard).
    LaunchedEffect(showWord, words) {
        val id = showWord ?: return@LaunchedEffect
        val i = words.indexOfFirst { it.id == id }
        if (i < 0 && (group != WordGroup.All || query.isNotEmpty())) { group = WordGroup.All; query = ""; return@LaunchedEffect }
        if (i >= 0) { open = id; list.scrollToItem(i + 1); shown() }
    }

    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
        stickyHeader {
            Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(bottom = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(query, { query = it }, placeholder = { Text("Search", maxLines = 1) }, singleLine = true, modifier = Modifier.weight(1f),
                            leadingIcon = { LineIcon("🔍", 20.dp, CarerInk) },
                            trailingIcon = { if (query.isNotEmpty()) { val d = CarerText.tr("Clear search"); IconButton(onClick = { query = "" }, modifier = Modifier.semantics { contentDescription = d }) { LineIcon("✗", 20.dp, CarerInk) } } })
                        Box {
                            OutlinedButton(onClick = { menu = true }, modifier = Modifier.widthIn(max = 150.dp).heightIn(min = 56.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
                                Text(if (group == WordGroup.All) "All" else group.label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, modifier = Modifier.weight(1f, fill = false))
                                Text(" ▾", fontSize = 16.sp)
                            }
                            DropdownMenu(menu, { menu = false }) {
                                listOf(WordGroup.All, WordGroup.Priority, WordGroup.Mine, WordGroup.Off, WordGroup.HasPhoto, WordGroup.HasVoice).forEach { g ->
                                    DropdownMenuItem(text = { Text(g.label, fontSize = 16.sp) }, onClick = { group = g; menu = false }, leadingIcon = { if (group == g) LineIcon("✓", 18.dp, CarerInk) })
                                }
                                HorizontalDivider()
                                cats.forEach { k -> DropdownMenuItem(text = { Text(if (k in offCats) "$k (off)" else k, fontSize = 16.sp) }, onClick = { group = WordGroup.Cat(k); menu = false }, leadingIcon = { if (group == WordGroup.Cat(k)) LineIcon("✓", 18.dp, CarerInk) }) }
                            }
                        }
                    }
                    (group as? WordGroup.Cat)?.let { g -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        Text("Practise this group", fontSize = 16.sp, modifier = Modifier.weight(1f))
                        val d = CarerText.tr("Practise this group")
                        Switch(g.k !in offCats, { on -> offCats = if (on) offCats - g.k else offCats + g.k; c.store.disabledCats = offCats }, modifier = Modifier.semantics { contentDescription = d })
                    } }
                    Text("${words.size} of ${all.size} words", fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
                    if (onCount < 10) Text("Only $onCount words are switched on. Practice needs at least 10: switch more on.", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    if (micDenied) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("The microphone is not allowed for this app.", fontSize = 16.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { Text("App settings", fontSize = 16.sp) }
                    }
                    note?.let { Text(it, fontSize = 16.sp) }
                }
            }
        }
        items(words, key = { it.id }) { w ->
            val probe = w.id in c.bank.probes
            val mine = w.id.startsWith("c_")
            val isOpen = open == w.id
            val wordName = "${w.yue} ${w.english}"
            val sources by produceState<Map<Lang, VoiceSource>?>(null, w.id, tick, c.version) { value = withContext(Dispatchers.IO) { runCatching { Lang.values().associateWith { l -> c.voiceSource(w.id, l) } }.getOrNull() } }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Thumb(c, w.id, srh.core.TextBank.picture(w.id).takeIf { it != "❓" } ?: w.emoji, wordName, 48.dp); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f).clickable(onClickLabel = CarerText.tr("Photo, voice and edit")) { open = if (isOpen) null else w.id }) {
                            Text("${w.yue}  ·  ${w.english}${if (probe) "  ◇" else ""}", fontSize = 18.sp)
                            Text(w.jyutping + "  ·  " + CarerText.tr(w.category), fontSize = 16.sp)
                            sources?.let { m -> Lang.values().forEach { l -> Text((if (l == Lang.YUE) "粵 " else "EN ") + CarerText.tr(voiceLabel(m.getValue(l))), fontSize = 16.sp, color = CarerInk, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) } }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (isOpen) "Hide" else "Photo · Voice", fontSize = 16.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                LineIcon(if (isOpen) "−" else "›", 18.dp, MaterialTheme.colorScheme.primary)
                            }
                        }
                        val starD = CarerText.tr(if (w.id in fav) "Priority word, tap to remove the star" else "Mark as priority") + ": " + wordName
                        IconButton(onClick = { fav = if (w.id in fav) fav - w.id else fav + w.id; c.store.favourites = fav }, modifier = Modifier.semantics { contentDescription = starD }) {
                            LineIcon(if (w.id in fav) "★" else "☆", 26.dp, if (w.id in fav) Color(0xFF9A6700) else CarerInk) }
                        if (!probe) { val swD = CarerText.tr("Practise") + ": " + wordName
                            Switch(w.id !in off, { on -> off = if (on) off - w.id else off + w.id; c.store.disabled = off }, modifier = Modifier.semantics { contentDescription = swD }) }
                    }
                    if (isOpen) {
                        if (probe) Text("Probe word (◇): used only in check-ins, never practised.", fontSize = 16.sp)
                        val hasPhoto = w.id in own.first
                        val busyRec = recordingFor != null
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { pickPhoto(w.id, false) { c.reload() } }) { Text(if (hasPhoto) "Gallery ✓" else "Gallery", fontSize = 16.sp) }
                            TextButton(onClick = { pickPhoto(w.id, true) { c.reload() } }) { Text("Camera", fontSize = 16.sp) }
                            if (hasPhoto) TextButton(onClick = { confirmPhoto = w.id }) { Text("Remove photo", fontSize = 16.sp) }
                        }
                        for (l in Lang.values()) {
                            val ownRec = c.store.audioFile(w.id, l).let { it.exists() && it.length() > 0 }
                            val rec = recordingFor == (w.id to l)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (l == Lang.YUE) "廣東話" else "English", fontSize = 16.sp, modifier = Modifier.width(72.dp))
                                TextButton(enabled = rec || !busyRec, onClick = { if (rec) stopRecording() else if (ownRec) confirmReplace = w.id to l else startRecording(w.id, l) }) {
                                    LineIcon(if (rec) "⏹" else "🎙", 18.dp, CarerInk); Spacer(Modifier.width(4.dp))
                                    Text(if (rec) "Stop" else if (ownRec) "Record again" else "Record", fontSize = 16.sp) }
                                TextButton(enabled = !busyRec, onClick = { c.say(w.id, l) }) { LineIcon("▶", 18.dp, CarerInk); Spacer(Modifier.width(4.dp)); Text("Play", fontSize = 16.sp) }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { c.store.badVoice = if (w.id in c.store.badVoice) c.store.badVoice - w.id else c.store.badVoice + w.id; tick++ }) { Text(if (w.id in c.store.badVoice) "Robot voice flagged ✓" else "Flag robot voice", fontSize = 16.sp) }
                            if (c.online.ttsOn) for (l in Lang.values()) { val bad = c.naturalFlagged(w.id, l)
                                TextButton(onClick = { c.flagNatural(w.id, l, !bad); tick++ }) { Text((if (l == Lang.YUE) "粵 " else "EN ") + CarerText.tr(if (bad) "natural voice flagged ✓" else "Flag natural voice"), fontSize = 16.sp) } }
                            if (mine) { TextButton(onClick = { edit(w.id) }) { Text("Edit", fontSize = 16.sp) }; TextButton(onClick = { confirmDelete = w.id }) { Text("Delete", fontSize = 16.sp) } }
                            // personal feature targets: for the carer's own words or any word with their own photo
                            if (mine || hasPhoto) TextButton(onClick = { facetsFor = w.id }) { Text(if (srh.games.Facets.isPersonal(w.id)) "Features ✓" else "Features", fontSize = 16.sp) }
                        }
                    }
                }
            }
        }
    }
    facetsFor?.let { id -> PersonalFacetsDialog(c, id) { facetsFor = null; tick++ } }
    confirmDelete?.let { id -> ConfirmDialog("Delete this word?", "Its photo and recordings are deleted too.", "Delete", { confirmDelete = null }) { c.store.deleteCustom(id); open = null; c.reload() } }
    confirmPhoto?.let { id -> ConfirmDialog("Remove this photo?", "The picture goes back to the built-in one.", "Remove", { confirmPhoto = null }) { c.store.photoFile(id).delete(); c.store.forgetPhoto(id); c.reload() } }
    confirmReplace?.let { (id, l) -> ConfirmDialog("Replace your recording?", "The new recording replaces the old one when you tap Stop.", "Record", { confirmReplace = null }) { startRecording(id, l) } }
}

/** Add a word, or edit one the carer added. Jyutping can be suggested from the characters. [done] gets the saved word's id (null when cancelled). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable internal fun AddPane(c: Ctx, editId: String?, onDirty: (Boolean) -> Unit = {}, done: (String?) -> Unit) {
    val existing = remember(editId) { editId?.let { id -> c.store.custom.firstOrNull { it.id == id } } }
    var eng by rememberSaveable { mutableStateOf(existing?.english ?: "") }; var yue by rememberSaveable { mutableStateOf(existing?.yue ?: "") }; var jp by rememberSaveable { mutableStateOf(existing?.jyutping ?: "") }
    var emoji by rememberSaveable { mutableStateOf(existing?.emoji ?: "⭐") }; var cat by rememberSaveable { mutableStateOf(existing?.category ?: "people") }
    val cats = remember(c.version) { (c.bank.words.map { it.category } + listOf("people", "food", "household", "place", "action", "feeling")).distinct().sorted() }
    val bad = jp.isNotBlank() && Jyutping.parse(jp.trim()) == null
    LaunchedEffect(eng, yue, jp, emoji, cat) {
        onDirty(if (existing == null) eng.isNotBlank() || yue.isNotBlank() else eng != existing.english || yue != existing.yue || jp != existing.jyutping || emoji != existing.emoji || cat != existing.category)
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (existing == null) "Add a word or name (for example a family member). After saving, it opens in the Library, where you can add a photo and your voice." else "Edit word", fontSize = 16.sp)
        OutlinedTextField(eng, { eng = it }, label = { Text("English") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(yue, { yue = it; if (jp.isBlank()) jp = c.suggestJyutping(it) }, label = { Text("Cantonese (characters)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(jp, { jp = it }, label = { Text("Jyutping, e.g. maa5 lai6") }, modifier = Modifier.fillMaxWidth(), singleLine = true, isError = bad,
            supportingText = { if (bad) Text("Not valid Jyutping: use sounds with a tone number, e.g. gau2", fontSize = 16.sp) else Text("Suggested from the characters (one reading each): please check it.", fontSize = 16.sp) })
        OutlinedButton(onClick = { jp = c.suggestJyutping(yue) }, enabled = yue.isNotBlank()) { Text("Suggest Jyutping again", fontSize = 16.sp) }
        OutlinedTextField(emoji, { emoji = it }, label = { Text("Picture (emoji, until you add a photo)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Text("Group", fontSize = 16.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { cats.forEach { k -> FilterChip(cat == k, { cat = k }, { Text(k, fontSize = 16.sp) }) } }
        Button(enabled = eng.isNotBlank() && yue.isNotBlank() && !bad, onClick = {
            val id = existing?.id ?: ("c_" + UUID.randomUUID().toString().take(8))
            c.store.upsertCustom(BankItem(id, cat, eng.trim(), yue.trim(), jp.trim(), emoji = emoji.ifBlank { "⭐" }))
            c.reload(); onDirty(false); done(id)
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Save word", fontSize = 18.sp) }
        if (eng.isBlank() || yue.isBlank()) Text("Fill in the English and the Cantonese to save.", fontSize = 16.sp)
    }
}

/** Back up or restore everything: own words, photos, voices, settings and the practice log. Files are read and written off the main thread. */
@Composable internal fun BackupPane(c: Ctx) {
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ctx = c.appContext
    val scope = rememberCoroutineScope()
    val export = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) { busy = true; msg = "Saving…"; scope.launch {
            msg = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { c.store.exportZip(it) }; "Backup saved." }.getOrElse { "Backup failed: ${it.message}" } }; busy = false } }
    }
    val import = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { busy = true; msg = "Restoring…"; scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { c.store.importZip(it) } } }
            msg = r.fold({ n -> "Restored: $n photos and recordings, settings and the practice log merged." }, { "Restore failed: ${it.message}" })
            if (r.isSuccess) c.reload(); busy = false } }
    }
    var folder by remember { mutableStateOf(c.store.syncUri) }
    val pickFolder = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onSuccess { folder = uri.toString(); c.store.syncUri = folder }.onFailure { msg = "That folder cannot be kept for later use. Choose a folder on the phone, or another app's folder." }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Backup saves your own words, photos, recordings, settings (profile, accessibility, lock and PIN) and the practice log in one file. API keys are never included. This file is NOT encrypted: it holds names, photos and voice recordings, so keep it somewhere private. (Sync, below, is encrypted.) Restoring merges into what is already on this phone.", fontSize = 16.sp)
        Button(enabled = !busy, onClick = { export.launch("stroke-helper-backup.zip") }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Save backup", fontSize = 18.sp) }
        OutlinedButton(enabled = !busy, onClick = { import.launch(arrayOf("application/zip", "application/octet-stream")) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Restore from backup", fontSize = 18.sp) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (msg.isNotEmpty()) Text(msg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        HorizontalDivider()
        Text("Sync between two phones", fontSize = 18.sp)
        Text("Pick a folder both phones can reach: a folder on the phone, or a cloud folder if your phone offers one in the folder picker (for example Google Drive or OneDrive, when that app is installed and allows it). \"Save to folder\" writes one encrypted file there; on the other phone pick the same folder, enter the same passphrase and press \"Restore from folder\". No account with us and no server. Settings and your own words are merged item by item (the most recently edited version of each wins, nothing is wiped); photos and voices are replaced only by newer ones; practice logs from both phones are merged without duplicates.", fontSize = 16.sp)
        var pass by remember { mutableStateOf("") }; var hasPass by remember { mutableStateOf(c.online.hasSyncPass) }
        if (hasPass) {
            Text("Sync passphrase is set on this phone. Use the same one on the other phone.", fontSize = 16.sp)
            TextButton(onClick = { c.online.clearSyncPass(); hasPass = false }) { Text("Change passphrase", fontSize = 16.sp) }
        } else {
            OutlinedTextField(pass, { pass = it }, label = { Text("Sync passphrase (at least ${srh.online.SyncCrypto.MIN_PASSPHRASE} characters)") }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Not your PIN: a 4-digit PIN is too easy to guess. If you forget the passphrase the sync file cannot be opened; your phone still has everything.", fontSize = 16.sp) })
            Button(enabled = pass.length >= srh.online.SyncCrypto.MIN_PASSPHRASE, onClick = { c.online.saveSyncPass(pass); pass = ""; hasPass = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Save passphrase", fontSize = 16.sp) }
        }
        OutlinedButton(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { LineIcon("📁", 22.dp, CarerInk); Spacer(Modifier.width(8.dp)); Text(if (folder.isEmpty()) "Choose sync folder" else "Folder: " + (android.net.Uri.parse(folder).lastPathSegment ?: folder).substringAfterLast(':'), fontSize = 16.sp) }
        if (folder.isNotEmpty() && hasPass) {
            Button(enabled = !busy, onClick = { busy = true; msg = "Saving…"; scope.launch { msg = withContext(Dispatchers.IO) { runCatching { syncSave(ctx, c.store, folder, c.online.syncPass() ?: error("Passphrase missing")) }.getOrElse { "Save failed: ${it.message}" } }; busy = false } }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Save to folder", fontSize = 17.sp) }
            OutlinedButton(enabled = !busy, onClick = { busy = true; msg = "Restoring…"; scope.launch { msg = withContext(Dispatchers.IO) { runCatching { syncRestore(ctx, c, folder, c.online.syncPass() ?: error("Passphrase missing")) }.getOrElse { "Restore failed: ${it.message}" } }; c.reload(); busy = false } }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Restore from folder", fontSize = 17.sp) }
        }
    }
}

private const val SYNC_FILE = "stroke-helper-sync.zip"

private fun syncDir(ctx: android.content.Context, folder: String) = androidx.documentfile.provider.DocumentFile.fromTreeUri(ctx, android.net.Uri.parse(folder)) ?: error("Folder not available")

/**
 * The sync file in the folder. Older versions created it with a generic type and no extension, so some folders hold "stroke-helper-sync" (or both):
 * both names are accepted, newest first.
 */
private fun findSync(dir: androidx.documentfile.provider.DocumentFile) = dir.listFiles().filter { it.isFile && (it.name == SYNC_FILE || it.name == SYNC_FILE.removeSuffix(".zip") || it.name?.startsWith("stroke-helper-sync") == true && it.name?.endsWith(".zip") == true) }.sortedByDescending { it.lastModified() }

/** Writes the whole backup into the chosen folder as an encrypted file (passphrase), replacing the previous sync file. */
private fun syncSave(ctx: android.content.Context, store: Store, folder: String, pass: String): String {
    val dir = syncDir(ctx, folder)
    val zip = java.io.ByteArrayOutputStream().also { store.exportZip(it) }.toByteArray()
    val old = findSync(dir)
    val f = old.firstOrNull { it.name == SYNC_FILE } ?: dir.createFile("application/zip", SYNC_FILE.removeSuffix(".zip")) ?: error("Could not create the file in that folder")
    ctx.contentResolver.openOutputStream(f.uri, "wt")!!.use { srh.online.SyncCrypto.encrypt(pass, zip, it) }
    // Remove older copies (the old extension-less name, or duplicates the folder app numbered) so the other phone finds just one file.
    old.filter { it.uri != f.uri }.forEach { runCatching { it.delete() } }
    return "Saved (encrypted) to the folder at " + java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date()) + "."
}

/** Decrypts the sync file completely first (a wrong passphrase changes nothing), then merges it in. */
private fun syncRestore(ctx: android.content.Context, c: Ctx, folder: String, pass: String): String {
    val f = findSync(syncDir(ctx, folder)).firstOrNull() ?: return "No sync file in that folder yet. Press Save to folder on the other phone first."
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
        Text("Show each picture, wait about ten seconds, and tap what happened. No hints, no teaching, no second tries.", fontSize = 16.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(lang == Lang.YUE, { lang = Lang.YUE }, { Text("廣東話", fontSize = 16.sp) }); FilterChip(lang == Lang.EN, { lang = Lang.EN }, { Text("English", fontSize = 16.sp) })
        }
        Text("Practised words (${base.size})", fontSize = 18.sp)
        base.chunked(20).forEachIndexed { i, ch -> OutlinedButton(onClick = { start(SessionMode.BASELINE, ch, lang) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Words ${i * 20 + 1}–${i * 20 + ch.size}", fontSize = 16.sp) } }
        Text("Probe words, never practised (${probes.size})", fontSize = 18.sp)
        probes.chunked(20).forEachIndexed { i, ch -> OutlinedButton(onClick = { start(SessionMode.PROBE, ch, lang) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Words ${i * 20 + 1}–${i * 20 + ch.size}", fontSize = 16.sp) } }
    }
}

/** Shares the practice log. False when nothing has been recorded yet (the caller says so). */
internal fun shareLog(c: Ctx): Boolean {
    val ctx = c.appContext
    val f = c.store.logFile()
    if (!f.exists() || f.length() == 0L) return false
    val out = java.io.File(ctx.cacheDir, "practice-log.jsonl").also { f.copyTo(it, overwrite = true) }
    val uri: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", out)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    return true
}

/** Check-in session (baseline or probe): carer taps what happened. No hints, no model, nothing taught. The target word is shown only while the carer holds the line under the picture. */
@Composable fun CheckSession(c: Ctx, mode: SessionMode, items: List<String>, lang: Lang, onExit: () -> Unit) {
    // The word-list version goes into the log with every answer, so a later list change (a word swapped in a content fix) is compared on the shared words only.
    val e = remember { SessionEngine(c.clf, c.lex, items, Settings(lang, lang, lang, Hand.EITHER, 60), { c.now() }, UUID.randomUUID().toString(), mode, carerPresent = true,
        checkSet = CheckSets.version(mode.name, items, if (mode == SessionMode.PROBE) c.bank.probes else c.bank.baseline)) }
    var tick by remember { mutableIntStateOf(0) }
    fun save() = c.store.append(e.drainLog())
    BackHandler { save(); onExit() }
    if (e.finished) { LaunchedEffect(Unit) { save() }; Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { Text("Check-in saved. See Progress.", fontSize = 22.sp); Spacer(Modifier.height(20.dp)); Button(onClick = onExit, modifier = Modifier.heightIn(min = 56.dp)) { Text("Done", fontSize = 20.sp) } }; return }
    val p = e.current()!!
    key(tick) {
        var reveal by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Check-in ${e.attempts.size + 1} of ${items.size}", fontSize = 16.sp)
            Pic(c, p.conceptId, 280.dp)
            Spacer(Modifier.height(10.dp))
            // Hold to see the target: the patient never reads the answer off the screen.
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).pointerInput(tick) { detectTapGestures(onPress = { reveal = true; tryAwaitRelease(); reveal = false }) }, contentAlignment = Alignment.Center) {
                Text(if (reveal) "Target: ${c.wordOf(p.conceptId, lang)}" else "Carer: hold here to see the word", fontSize = if (reveal) 20.sp else 16.sp, color = CarerInk)
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { e.record(Verdict.RIGHT); save(); tick++ }, modifier = Modifier.weight(1f).heightIn(min = 72.dp), contentPadding = PaddingValues(4.dp)) { Text("Right", fontSize = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                Button(onClick = { e.record(Verdict.CLOSE); save(); tick++ }, modifier = Modifier.weight(1f).heightIn(min = 72.dp), contentPadding = PaddingValues(4.dp)) { Text("Close", fontSize = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                Button(onClick = { e.record(Verdict.NOT_YET); save(); tick++ }, modifier = Modifier.weight(1f).heightIn(min = 72.dp), contentPadding = PaddingValues(4.dp)) { Text("Not yet", fontSize = 18.sp, maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            }
            TextButton(onClick = { save(); onExit() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Stop check-in", fontSize = 18.sp) }
        }
    }
}
