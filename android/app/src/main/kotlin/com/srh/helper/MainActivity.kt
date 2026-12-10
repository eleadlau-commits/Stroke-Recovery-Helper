package com.srh.helper

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import srh.core.*

/**
 * Two modes in one app. Patient mode is the default: nothing to set up, big tiles, no scores or labels.
 * Carer area sits behind a long press on the small lock. Everything stays on the device (no INTERNET permission).
 */
class MainActivity : ComponentActivity() {
    private lateinit var audio: Audio
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audio = Audio(this)
        val ctx = Ctx(Store(this), audio, applicationContext)
        setContent { App(ctx) }
    }
    override fun onDestroy() { audio.release(); super.onDestroy() }
}

private sealed interface Screen {
    data object Home : Screen
    data class Play(val kind: Kind, val lang: Lang) : Screen
    data object Carer : Screen
    data class Check(val mode: SessionMode, val items: List<String>, val lang: Lang) : Screen
}

@Composable private fun App(c: Ctx) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var confirm by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    // microphone permission, asked only when someone first taps Record
    var micCb by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> micCb?.invoke(ok); micCb = null }
    val requestMic: ((Boolean) -> Unit) -> Unit = { cb ->
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) cb(true)
        else { micCb = cb; micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    }
    // photo picker
    var pickFor by remember { mutableStateOf<String?>(null) }
    var pickDone by remember { mutableStateOf<(() -> Unit)?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val id = pickFor
        if (uri != null && id != null) { c.store.savePhoto(id) { context.contentResolver.openInputStream(uri) }; pickDone?.invoke() }
    }
    val camFile = remember { java.io.File(context.cacheDir, "camera.jpg") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val id = pickFor
        if (ok && id != null) { c.store.savePhoto(id) { camFile.inputStream() }; pickDone?.invoke() }
    }
    val pickPhoto: (String, Boolean, () -> Unit) -> Unit = { id, cam, done ->
        pickFor = id; pickDone = done
        if (cam) { camFile.delete(); camera.launch(androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", camFile)) } else picker.launch("image/*")
    }

    val s = screen
    val inCarer = s is Screen.Carer || s is Screen.Check
    val exit = { screen = Screen.Home }
    val body: @Composable () -> Unit = {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.safeDrawingPadding()) {
                when (s) {
                    Screen.Home -> PatientHome(c, { k, l -> screen = Screen.Play(k, l) }, { confirm = true })
                    is Screen.Play -> when (s.kind) {
                        Kind.MATCH -> MatchScreen(c, s.lang, exit)
                        Kind.SAY -> SayScreen(c, s.lang, exit)
                        Kind.REPEAT -> RepeatScreen(c, s.lang, false, exit, requestMic)
                        Kind.PHRASES -> RepeatScreen(c, s.lang, true, exit, requestMic)
                        Kind.BUILD -> BuildScreen(c, s.lang, exit)
                        Kind.BOARD -> BoardScreen(c, s.lang, exit)
                        Kind.TOGETHER -> SayScreen(c, s.lang, exit, together = true)
                        Kind.CHAT -> ChatScreen(c, s.lang, exit)
                    }
                    Screen.Carer -> CarerArea(c, exit, pickPhoto, requestMic) { m, items, l -> screen = Screen.Check(m, items, l) }
                    is Screen.Check -> CheckSession(c, s.mode, s.items, s.lang) { screen = Screen.Carer }
                }
            }
        }
    }
    if (inCarer) CarerTheme(body) else PatientTheme(body)
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Carer area") }, text = { Text("Open the carer area?") },
        confirmButton = { TextButton(onClick = { confirm = false; screen = Screen.Carer }) { Text("Open") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}
