package com.srh.helper.speech

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.srh.helper.Store
import srh.core.Lang
import srh.core.Task
import srh.speech.Audio
import srh.speech.Route
import srh.speech.SpeechOutcome
import java.io.File

/**
 * Stand-alone "Speech check" screen (second launcher icon). For setting up and measuring speech scoring on the real phone, in the real room,
 * with the real voice, before any patient relies on it. Pick a word, say it, see exactly what the engine heard and what it decided, then tap
 * whether you really said it right. Each tap saves the clip and a row in clips.tsv under Android/data/com.srh.helper/files/clips/ so
 * tools/score_clips.py can compute accuracy and error rates from the pulled folder. Not for the patient.
 */
class SpeechCheckActivity : ComponentActivity() {
    private lateinit var service: SpeechService
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bank = Store(this).bank()
        service = SpeechService.shared(applicationContext, bank.lexicon())
        val words = bank.words
        setContent { MaterialTheme { Surface { Screen(service, words.map { it.id to (it.yue to it.english) }) } } }
    }
    override fun onDestroy() { service.cancel(); super.onDestroy() }

    @Composable private fun Screen(s: SpeechService, words: List<Pair<String, Pair<String, String>>>) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var status by remember { mutableStateOf(s.status()) }
        var lang by remember { mutableStateOf(Lang.YUE) }
        var idx by remember { mutableIntStateOf(0) }
        var listening by remember { mutableStateOf(false) }
        var level by remember { mutableDoubleStateOf(-90.0) }
        var outcome by remember { mutableStateOf<SpeechOutcome?>(null) }
        var clip by remember { mutableStateOf<Audio?>(null) }
        var msg by remember { mutableStateOf("") }
        var saved by remember { mutableIntStateOf(0) }
        // The word and language the clip was scored against, captured when listening starts (the label must never follow a later change).
        var scored by remember { mutableStateOf<Pair<String, Lang>?>(null) }
        val (id, names) = words[idx % words.size]
        val shown = if (lang == Lang.YUE) names.first else names.second

        val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) { msg = "Copying model, wait…"; Thread { val e = ModelStore.importFrom(ctx, uri); runOnUiThread { msg = e ?: "Model imported."; status = s.status() } }.start() }
        }
        fun go() {
            outcome = null; listening = true; level = -90.0
            val task = id to lang; scored = task
            s.listen(Task(task.first, task.second), cb = object : SpeechService.Callback {
                override fun onLevel(db: Double) { level = db }
                override fun onOutcome(o: SpeechOutcome, clip0: Audio) { listening = false; outcome = o; clip = clip0 }
            })
        }
        val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) go() else msg = "Microphone permission is needed." }
        fun record(truth: String) {
            val o = outcome ?: return; val c = clip ?: return; val (sid, slang) = scored ?: return
            val dir = File(getExternalFilesDir(null), "clips"); dir.mkdirs()
            val name = "clip_${System.currentTimeMillis()}.wav"
            SpeechService.writeWav(File(dir, name), c)
            File(dir, "clips.tsv").appendText(listOf(name, sid, slang, truth, o.route, o.transcript, o.jyutping.orEmpty(), "%.2f".format(o.confidence), "%.2f".format(o.targetSim), o.reason).joinToString("\t") + "\n")
            saved++; outcome = null; idx++
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Speech check", fontSize = 26.sp)
            Text(when (status) {
                SpeechStatus.READY -> "Ready. " + recogniserText(s) + "."
                SpeechStatus.NO_ENGINE -> "The sherpa-onnx library is not in this build. Put the .aar in android/app/libs and sync (docs/speech.md)."
                SpeechStatus.NO_MODEL -> "No speech model on this phone yet. Push it with adb or tap Import model (docs/speech.md)."
                SpeechStatus.NO_CHAR_TABLE -> "Character table missing."
            })
            if (msg.isNotEmpty()) Text(msg)
            OutlinedButton(onClick = { importer.launch(null) }) { Text("Import model from a folder") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = lang == Lang.YUE, enabled = !listening, onClick = { lang = Lang.YUE; outcome = null }, label = { Text("Cantonese") })
                FilterChip(selected = lang == Lang.EN, enabled = !listening, onClick = { lang = Lang.EN; outcome = null }, label = { Text("English") })
                OutlinedButton(enabled = !listening, onClick = { idx++; outcome = null }) { Text("Next word") }
            }
            Text(shown, fontSize = 48.sp)
            if (status == SpeechStatus.READY) {
                if (!listening) Button(onClick = {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) go() else mic.launch(Manifest.permission.RECORD_AUDIO)
                }, modifier = Modifier.fillMaxWidth().height(72.dp)) { Text("Say it", fontSize = 22.sp) }
                else {
                    LinearProgressIndicator(progress = { ((level + 70) / 60).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { s.stop() }, modifier = Modifier.fillMaxWidth().height(72.dp)) { Text("Done", fontSize = 22.sp) }
                }
            }
            outcome?.let { o ->
                Text("Decision: ${o.route}  (confidence ${"%.2f".format(o.confidence)})", fontSize = 20.sp)
                Text("Heard: \"${o.transcript}\"   ${o.jyutping.orEmpty()}")
                Text("Closeness to target ${"%.2f".format(o.targetSim)}   passes: ${o.agreement}   audio: ${o.audio.issue} (quality ${"%.2f".format(o.audio.quality)}, speech ${o.audio.speechMs} ms, SNR ${"%.0f".format(o.audio.snrDb)} dB)")
                o.classifier?.let { Text("Classifier: ${it.primary}, credit ${it.credit}") }
                o.syllables?.let { Text("Syllables: $it") }
                Text("Why: ${o.reason}")
                if (o.route != Route.RETRY && o.route != Route.NO_SPEECH) {
                    Text("What did you really do?")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { record("said_target") }) { Text("Said it right") }
                        Button(onClick = { record("said_close") }) { Text("Said it close") }
                        Button(onClick = { record("said_other") }) { Text("Said other") }
                    }
                } else OutlinedButton(onClick = { outcome = null }) { Text("Try again") }
            }
            Text("Saved clips: $saved")
        }
    }
}
