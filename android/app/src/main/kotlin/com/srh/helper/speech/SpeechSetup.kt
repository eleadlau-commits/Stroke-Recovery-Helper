package com.srh.helper.speech

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
// The carer translator (CarerUi.kt): an explicit import wins over the material3 star import, so every Text here follows the carer language.
import com.srh.helper.Text

fun speechStatusText(s: SpeechStatus) = when (s) {
    SpeechStatus.READY -> "On: spoken answers are scored"
    SpeechStatus.NO_ENGINE -> "Off: this build has no speech library (see docs/speech.md)"
    SpeechStatus.NO_MODEL -> "Off: needs the speech model (about 150 MB download, one time)"
    SpeechStatus.NO_CHAR_TABLE -> "Off: character table missing"
}

/** Which recogniser answers now: the online one (Azure, when switched on and reachable) or the one on the phone. */
fun recogniserText(s: SpeechService) = when {
    s.usingCloud && s.offlineAvailable -> "Listening with the online recogniser (Azure); the phone's own model is the fallback"
    s.usingCloud -> "Listening with the online recogniser (Azure) only: no speech model on the phone, so nothing is scored when offline"
    else -> "Listening with the speech model on the phone (works offline)"
}

/** Carer Settings dialog: status, download link, import from the downloaded file or a folder, and the test screen. */
@Composable fun SpeechSetupDialog(app: android.content.Context, lexicon: srh.core.Lexicon, onClose: () -> Unit) {
    val service = remember { SpeechService.shared(app, lexicon) }
    var status by remember { mutableStateOf(service.status()) }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    fun finish(err: String?) { main.post { busy = false; status = service.status(); msg = err ?: "Done. Speech scoring is ready." } }
    val pickArchive = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) { busy = true; msg = "Unpacking the model, about half a minute…"; Thread { finish(ModelStore.importArchive(app, uri)) }.start() }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) { busy = true; msg = "Copying the model…"; Thread { finish(ModelStore.importFrom(app, uri)) }.start() }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Speech recognition") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(speechStatusText(status), fontSize = 16.sp)
                if (status == SpeechStatus.READY) Text(recogniserText(service), fontSize = 16.sp)
                if (status == SpeechStatus.NO_MODEL) {
                    Text("1. Download the model (opens the browser, about 150 MB).\n2. Import it here: pick the .tar.bz2 you downloaded. After that, scoring on the phone works without the internet.", fontSize = 16.sp)
                    OutlinedButton(enabled = !busy, onClick = { try { app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ModelStore.DOWNLOAD_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { msg = "No browser found. Open this address on the phone: " + ModelStore.DOWNLOAD_URL } }) { Text("1. Download model") }
                    Button(enabled = !busy, onClick = { pickArchive.launch(arrayOf("*/*")) }) { Text("2. Import downloaded file") }
                    TextButton(enabled = !busy, onClick = { pickFolder.launch(null) }) { Text("Or import an unpacked folder") }
                }
                if (msg.isNotEmpty()) Text(msg, fontSize = 16.sp)
                if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (status == SpeechStatus.READY) Text("Spoken answers in Say it, and Read aloud, are now scored on the phone. Only the answers it is sure about are marked automatically; the rest the person rates.", fontSize = 16.sp)
                TextButton(onClick = { app.startActivity(Intent(app, SpeechCheckActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Test it (Speech check)") }
            }
        },
        // "Done", not "Close": the carer table reads "Close" as the rating 接近
        confirmButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Done") } },
    )
}
