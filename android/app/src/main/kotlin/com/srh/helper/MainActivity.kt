package com.srh.helper

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
    // After every tap: save, and move to the summary when the session has ended (never write state during composition).
    fun after() { save(); tick++; if (engine?.finished == true) screen = Screen.SUMMARY }

    Surface(Modifier.fillMaxSize()) {
        when (screen) {
            Screen.HOME -> HomeScreen(settings, { settings = it }) {
                engine = SessionEngine(clf, lex, DEFAULT_ITEMS, settings, { System.currentTimeMillis() }, UUID.randomUUID().toString())
                feedback = null; screen = Screen.SESSION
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
                SummaryScreen(e, settings, tick, onChange = { id, c -> e.override(id, c, Policy.creditFor(c)); save(); tick++ },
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
private fun HomeScreen(s: Settings, onChange: (Settings) -> Unit, onStart: () -> Unit) {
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
            val photo = remember(p.conceptId) { photoDir?.let { File(it, "${p.conceptId}.jpg") }?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } }
            if (photo != null) Image(photo, p.conceptId, Modifier.height(240.dp).fillMaxWidth())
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
private fun SummaryScreen(e: SessionEngine, s: Settings, @Suppress("UNUSED_PARAMETER") tick: Int, onChange: (Int, ErrorClass) -> Unit, onShare: () -> Unit, onHome: () -> Unit) {
    val sum = e.summary()
    var editing by remember { mutableStateOf<Attempt?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(TextBank.ui("done", s.uiLang), fontSize = 36.sp)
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
