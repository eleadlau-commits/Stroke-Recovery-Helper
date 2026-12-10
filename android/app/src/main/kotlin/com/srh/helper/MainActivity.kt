package com.srh.helper

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * PROTOTYPE for informal testing with a carer. Not a medical device, not clinically validated, Cantonese text is a
 * draft awaiting native-speaker review. Rules: one task per screen, 64 dp buttons, full-width controls that work
 * one-handed on either side, no "wrong" message ever shown to the patient, carer always has the final word.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { App(this) } }
    }
}

private enum class Screen { HOME, SESSION, SUMMARY }

/** Decode a photo no larger than ~1024 px on its longest side, so a 12 MP photo cannot exhaust memory. */
private fun decodeScaled(open: () -> java.io.InputStream?): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2
    return open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
}

private val DEFAULT_ITEMS = listOf("apple", "dog", "cat", "bus", "cup", "fork", "kettle", "rice")

@Composable
private fun App(activity: ComponentActivity) {
    val lex = remember { Seed.lexicon() }
    val clf = remember { Classifier(lex) }
    var screen by remember { mutableStateOf(Screen.HOME) }
    var settings by remember { mutableStateOf(Settings()) }
    var engine by remember { mutableStateOf<SessionEngine?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf<String?>(null) }

    // Append-only log in private storage; history from earlier sessions is never overwritten. Stays on the device.
    fun save() { engine?.drainLog()?.takeIf { it.isNotEmpty() }?.let { File(activity.filesDir, "attempts.jsonl").appendText(it.joinToString("\n", postfix = "\n")) } }
    val photoDir = activity.getExternalFilesDir("photos")
    var photoTick by remember { mutableIntStateOf(0) }
    var pickFor by remember { mutableStateOf<String?>(null) }
    var carerShown by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val id = pickFor
        if (uri != null && id != null && photoDir != null) {
            photoDir.mkdirs()
            decodeScaled { activity.contentResolver.openInputStream(uri) }?.let { raw ->
                // Phone photos carry a rotation flag that BitmapFactory ignores: apply it before saving.
                val degrees = activity.contentResolver.openInputStream(uri)?.use {
                    when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
                val bmp = if (degrees == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees) }, true)
                File(photoDir, "$id.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                photoTick++
            }
        }
        pickFor = null
    }
    // After every tap: save, and move to the summary when the session has ended (never write state during composition).
    fun after() { save(); tick++; if (engine?.finished == true) screen = Screen.SUMMARY }

    Surface(Modifier.fillMaxSize()) {
        when (screen) {
            Screen.HOME -> HomeScreen(settings, { settings = it }, photoTick, { id -> File(photoDir, "$id.jpg").exists() }, { id -> pickFor = id; picker.launch("image/*") }) {
                engine = SessionEngine(clf, lex, DEFAULT_ITEMS, settings, { System.currentTimeMillis() }, UUID.randomUUID().toString())
                feedback = null; carerShown = false; screen = Screen.SESSION
            }
            Screen.SESSION -> engine?.let { e ->
                SessionScreen(e, settings, feedback, tick, photoDir,
                    onRecord = { v, sg, t -> feedback = e.record(v, sg, t); after() },
                    onNext = { e.advance(); feedback = null; after() },
                    onHint = { e.giveCue(); tick++ },
                    onTired = { e.tired(); after() },
                    onStop = { e.stop(); after() })
            }
            Screen.SUMMARY -> engine?.let { e ->
                SummaryScreen(e, settings, tick, carerShown, { carerShown = true }, onChange = { id, c -> e.override(id, c, Policy.creditFor(c)); save(); tick++ },
                    onShare = {
                        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, e.exportJsonLines()) }
                        activity.startActivity(Intent.createChooser(send, null))
                    },
                    onHome = { screen = Screen.HOME })
            }
        }
    }
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick, modifier.heightIn(min = 64.dp), enabled = enabled) { Text(text, fontSize = 22.sp) }
}

@Composable
private fun HomeScreen(s: Settings, onChange: (Settings) -> Unit, @Suppress("UNUSED_PARAMETER") photoTick: Int, hasPhoto: (String) -> Boolean, onPick: (String) -> Unit, onStart: () -> Unit) {
    val ui = s.uiLang
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(TextBank.ui("title", ui), fontSize = 36.sp)
        Text("Prototype for informal use with a carer. Not a medical device.", fontSize = 16.sp)
        Text("Language to practise", fontSize = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("廣東話", { onChange(Settings(Lang.YUE, Lang.YUE, Lang.YUE, s.hand, s.sessionMinutes, s.strictLanguage)) }, Modifier.weight(1f), s.targetLang != Lang.YUE)
            BigButton("English", { onChange(Settings(Lang.EN, Lang.EN, Lang.EN, s.hand, s.sessionMinutes, s.strictLanguage)) }, Modifier.weight(1f), s.targetLang != Lang.EN)
        }
        Text("Hand for controls (Either works one-handed on both sides)", fontSize = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (h in Hand.entries) BigButton(h.name.lowercase().replaceFirstChar { it.uppercase() }, { onChange(Settings(s.targetLang, s.cueLang, s.uiLang, h, s.sessionMinutes, s.strictLanguage)) }, Modifier.weight(1f), s.hand != h)
        }
        Text("Session length: ${s.sessionMinutes} minutes", fontSize = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (m in listOf(5, 10, 15, 20)) BigButton("$m", { onChange(Settings(s.targetLang, s.cueLang, s.uiLang, s.hand, m, s.strictLanguage)) }, Modifier.weight(1f), s.sessionMinutes != m)
        }
        Text("Photos (use the person's own things where possible)", fontSize = 18.sp)
        val missing = DEFAULT_ITEMS.count { !hasPhoto(it) }
        if (missing > 0) Text("$missing of ${DEFAULT_ITEMS.size} words still show a placeholder picture. Add real photos before the first session.", fontSize = 16.sp)
        for (id in DEFAULT_ITEMS) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${TextBank.picture(id)}  $id" + if (hasPhoto(id)) "  ✓ photo" else "  (placeholder)", fontSize = 18.sp, modifier = Modifier.weight(1f))
            TextButton({ onPick(id) }, Modifier.heightIn(min = 48.dp)) { Text(if (hasPhoto(id)) "Replace photo" else "Add photo") }
        }
        BigButton(TextBank.ui("start", ui), onStart, Modifier.fillMaxWidth())
    }
}

@Composable
private fun SessionScreen(
    e: SessionEngine, s: Settings, feedback: String?, @Suppress("UNUSED_PARAMETER") tick: Int, photoDir: File?,
    onRecord: (Verdict, Result?, String?) -> Unit, onNext: () -> Unit, onHint: () -> Unit, onTired: () -> Unit, onStop: () -> Unit,
) {
    val p = e.current() ?: return
    val ui = s.uiLang
    var typed by remember(p.conceptId, p.stage) { mutableStateOf("") }
    var suggestion by remember(p.conceptId, p.stage) { mutableStateOf<Result?>(null) }
    var carerOpen by remember { mutableStateOf(false) }
    // LEFT/RIGHT keep the carer controls within thumb reach of that side; EITHER uses the full width.
    val align = when (s.hand) { Hand.LEFT -> Alignment.Start; Hand.RIGHT -> Alignment.End; Hand.EITHER -> Alignment.CenterHorizontally }
    val width = if (s.hand == Hand.EITHER) 1f else 0.85f

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            feedback?.let { Text(TextBank.ui(it, ui), fontSize = 28.sp, textAlign = TextAlign.Center) }
            // A real photo (ideally the patient's own) at <app files>/photos/<concept>.jpg replaces the placeholder emoji.
            val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, p.conceptId) {
                val f = photoDir?.let { File(it, "${p.conceptId}.jpg") }
                value = if (f != null && f.exists()) withContext(Dispatchers.IO) { decodeScaled { f.inputStream() }?.asImageBitmap() } else null
            }
            val shownPhoto = photo
            if (shownPhoto != null) Image(shownPhoto, p.conceptId, Modifier.height(240.dp).fillMaxWidth())
            else Text(p.picture, fontSize = 110.sp, modifier = Modifier.semantics { contentDescription = p.conceptId })
            Text(p.title, fontSize = 30.sp, textAlign = TextAlign.Center)
            for (line in p.lines) Text(line, fontSize = 44.sp, textAlign = TextAlign.Center)
        }
        Column(Modifier.fillMaxWidth(fraction = width).align(align), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (carerOpen) {
                OutlinedTextField(typed, { typed = it; suggestion = null }, Modifier.fillMaxWidth(), label = { Text("Carer: what was said (optional)") })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Check", { suggestion = e.suggest(typed, null) }, Modifier.weight(1f), typed.isNotBlank())
                    suggestion?.let { Text("Suggests: ${TextBank.plain(it.primary)}" + if (it.needsConfirmation) " (please confirm)" else "", fontSize = 16.sp, modifier = Modifier.weight(2f)) }
                }
            }
            if (p.stage == SupportStage.ERRORLESS || p.modelOnly) {
                BigButton(TextBank.ui("next", ui), onNext, Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton(TextBank.ui("carer.right", ui), { onRecord(Verdict.RIGHT, suggestion, typed.ifBlank { null }) }, Modifier.weight(1f))
                    BigButton(TextBank.ui("carer.close", ui), { onRecord(Verdict.CLOSE, suggestion, typed.ifBlank { null }) }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton(TextBank.ui("carer.notyet", ui), { onRecord(Verdict.NOT_YET, suggestion, typed.ifBlank { null }) }, Modifier.weight(1f))
                    BigButton(TextBank.ui("hint", ui), onHint, Modifier.weight(1f))
                }
                TextButton({ carerOpen = !carerOpen }, Modifier.heightIn(min = 48.dp)) { Text(if (carerOpen) "Hide carer check" else "Carer check", fontSize = 16.sp) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onStop, Modifier.weight(1f).heightIn(min = 64.dp)) { Text(TextBank.ui("stop", ui), fontSize = 20.sp) }
            OutlinedButton(onTired, Modifier.weight(1f).heightIn(min = 64.dp)) { Text(TextBank.ui("tired", ui), fontSize = 20.sp) }
        }
    }
}

@Composable
private fun SummaryScreen(
    e: SessionEngine, s: Settings, @Suppress("UNUSED_PARAMETER") tick: Int, carerShown: Boolean, onShowCarer: () -> Unit,
    onChange: (Int, ErrorClass) -> Unit, onShare: () -> Unit, onHome: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Attempt?>(null) }
    if (!carerShown) {
        // The patient only ever sees this neutral screen: no counts, no labels.
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
            Spacer(Modifier.height(1.dp))
            Text(if (s.uiLang == Lang.YUE) "完成\n多謝你" else "Finished\nThank you", fontSize = 44.sp, textAlign = TextAlign.Center)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                BigButton(TextBank.ui("start", s.uiLang), onHome, Modifier.fillMaxWidth())
                TextButton({ confirm = true }, Modifier.heightIn(min = 48.dp).align(Alignment.CenterHorizontally)) { Text("Carer summary", fontSize = 16.sp) }
            }
        }
        if (confirm) AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Carer only") }, text = { Text("The results and labels are for the carer and therapist. Show them now?") },
            confirmButton = { TextButton({ confirm = false; onShowCarer() }) { Text("Show") } },
            dismissButton = { TextButton({ confirm = false }) { Text("Not now") } },
        )
        return
    }
    val sum = e.summary()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Carer summary", fontSize = 32.sp)
        Text("Words practised: ${sum.total}. Named well: ${sum.full}. Nearly: ${sum.near}.", fontSize = 20.sp)
        if (sum.tiredPressed) Text("Stopped when tired. That is fine.", fontSize = 18.sp)
        Text("For the therapist and carer. The carer can change any label.", fontSize = 16.sp)
        for (a in e.attempts.filter { it.stage != SupportStage.ERRORLESS }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${TextBank.picture(a.conceptId)}  ${a.conceptId} — ${TextBank.plain(a.errorClass)}" + if (a.carerOverrode) " (carer)" else "", fontSize = 18.sp, modifier = Modifier.weight(1f))
                TextButton({ editing = a }, Modifier.heightIn(min = 48.dp)) { Text("Change") }
            }
        }
        BigButton("Share log", onShare, Modifier.fillMaxWidth())
        BigButton(TextBank.ui("start", s.uiLang), onHome, Modifier.fillMaxWidth())
    }
    editing?.let { a ->
        AlertDialog(
            onDismissRequest = { editing = null }, confirmButton = { TextButton({ editing = null }) { Text("Close") } },
            title = { Text("Change label") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                for (c in ErrorClass.entries) TextButton({ onChange(a.id, c); editing = null }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(TextBank.plain(c), fontSize = 16.sp) }
            } },
        )
    }
}
