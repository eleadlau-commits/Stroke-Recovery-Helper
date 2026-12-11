package com.srh.helper

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import srh.core.*

/**
 * Two modes in one app. Patient mode is the default: nothing to set up, big tiles, no scores or labels.
 * Carer area sits behind a long press on the small lock. Everything stays on the device unless the carer switches on an online feature (docs/online.md).
 */
class MainActivity : ComponentActivity() {
    private lateinit var audio: Audio
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audio = Audio(this)
        val ctx = Ctx(Store(this), audio, applicationContext)
        store = ctx.store
        CarerText.load(this)
        CarerText.lang = carerLangFromSystem() ?: ctx.store.carerLang
        srh.core.Written.style = ctx.store.writtenStyle
        setContent { App(ctx) }
    }
    private lateinit var store: Store

    /** Android 13+ per-app language (Settings > Apps > this app > Language): Chinese or English there sets the carer language. */
    private fun carerLangFromSystem(): Lang? {
        if (android.os.Build.VERSION.SDK_INT < 33) return null
        val l = getSystemService(android.app.LocaleManager::class.java)?.applicationLocales?.takeIf { !it.isEmpty }?.get(0) ?: return null
        return when (l.language) { "zh", "yue" -> Lang.YUE; "en" -> Lang.EN; else -> null }?.also { store.carerLang = it }
    }

    // The manifest keeps locale changes in this activity, so a per-app language change lands here without restarting the app.
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        carerLangFromSystem()?.let { CarerText.lang = it }
    }
    // Leaving the app (home button, phone call, screen off): nothing keeps playing or recording in the background.
    override fun onStop() { audio.stop(); audio.stopRecord(); com.srh.helper.speech.SpeechService.cancelShared(); super.onStop() }
    override fun onDestroy() { audio.release(); super.onDestroy() }
}

private sealed interface Screen {
    data object Who : Screen
    data object Home : Screen
    /** [from]: the group it was started from (back there when it ends), null for Home and Today. */
    data class Play(val module: String, val lang: Lang, val rest: List<String> = emptyList(), val from: String? = null) : Screen
    data class Group(val name: String, val lang: Lang) : Screen
    data class Between(val rest: List<String>, val lang: Lang) : Screen
    data object Carer : Screen
    data class Check(val mode: SessionMode, val items: List<String>, val lang: Lang) : Screen
}

@Composable private fun App(c: Ctx) {
    var screen by remember { mutableStateOf<Screen>(if (c.store.lockPatient) Screen.Home else Screen.Who) }
    var confirm by remember { mutableStateOf(false) }
    var pinAsk by remember { mutableStateOf(false) }
    var pinTry by remember { mutableStateOf("") }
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
                if (s is Screen.Play && c.store.anchorBar != 0) Box(Modifier.align(if (c.store.anchorBar == 1) Alignment.CenterStart else Alignment.CenterEnd).fillMaxHeight().width(10.dp).background(Gold))
                when (s) {
                    Screen.Who -> WhoScreen(c, { screen = Screen.Home }, { screen = Screen.Group("together", c.store.lang) }, { if (c.store.pin.length == 4) pinAsk = true else screen = Screen.Carer })
                    Screen.Home -> PatientHome(c, { k, l -> screen = Screen.Play(k, l) }, { g, l -> screen = Screen.Group(g, l) },
                        // Today starts at the first activity not finished yet today (all finished: from the start again).
                        { l -> val left = todayLeft(c); screen = Screen.Play(left.first(), l, left.drop(1)) }, { if (c.store.pin.length == 4) pinAsk = true else confirm = true },
                        onBack = if (c.store.lockPatient) null else ({ screen = Screen.Who }))
                    is Screen.Group -> GroupScreen(c, s.name, s.lang, { k, l -> screen = Screen.Play(k, l, emptyList(), from = s.name) }, { screen = if (s.name == "together") Screen.Who else Screen.Home })
                    is Screen.Between -> BetweenScreen(c, s.lang, s.rest.isNotEmpty(), { screen = Screen.Play(s.rest.first(), s.lang, s.rest.drop(1)) }, exit)
                    is Screen.Play -> key(s) {
                        SessionMark(c, s.module, s.lang) {
                            // "I'm tired" (and any module that wants to leave the whole plan) goes straight Home, also from inside Today.
                            CompositionLocalProvider(LocalExitHome provides { screen = Screen.Home }) {
                                Modules.byId(s.module).Run(Env(c, requestMic, together = s.from == "together"), s.lang) { screen = if (s.rest.isNotEmpty()) Screen.Between(s.rest, s.lang) else if (s.from != null) Screen.Group(s.from, s.lang) else Screen.Home }
                            }
                        }
                    }
                    Screen.Carer -> CarerArea(c, exit, pickPhoto, requestMic) { m, items, l -> screen = Screen.Check(m, items, l) }
                    is Screen.Check -> CheckSession(c, s.mode, s.items, s.lang) { screen = Screen.Carer }
                }
                // A natural voice is being fetched over the internet: show the online mark, as on every patient screen that uses the internet.
                if (!inCarer && (c.audio.fetching > 0 || com.srh.helper.speech.SpeechService.cloudListening)) Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 12.dp)) { CloudMark(c.store.lang) }
            }
        }
    }
    TapGuard.ms = c.store.tapGuardMs
    val access = Access(c.store.textScale, c.store.tileScale, c.store.highContrast, c.store.tapGuardMs, c.store.audioOnly, c.store.hand)
    CompositionLocalProvider(LocalAccess provides access, LocalCarerUi provides inCarer) { if (inCarer) CarerTheme(body) else PatientTheme(body) }
    CompositionLocalProvider(LocalCarerUi provides true) {
    if (pinAsk) AlertDialog(onDismissRequest = { pinAsk = false; pinTry = "" }, title = { Text("Carer PIN") },
        text = { OutlinedTextField(pinTry, { pinTry = it.filter { ch -> ch.isDigit() }.take(4) }, singleLine = true, label = { Text("4 digits") }) },
        confirmButton = { TextButton(onClick = { if (pinTry == c.store.pin) { screen = Screen.Carer }; pinAsk = false; pinTry = "" }) { Text("Open") } },
        dismissButton = { TextButton(onClick = { pinAsk = false; pinTry = "" }) { Text("Cancel") } })
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Carer area") }, text = { Text("Open the carer area?") },
        confirmButton = { TextButton(onClick = { confirm = false; screen = Screen.Carer }) { Text("Open") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    }
}

/**
 * Writes a start and an end line to the log around every activity, so time on task can be shown. Format:
 * {"type":"sessionmark","event":"start|end","id":..,"module":..,"lang":..,"at":..,"durationMs":..,"completed":true|false}.
 * "completed" is true only when the activity reached its finish screen (DoneScreen): opening it and pressing Stop does not fill a Today stop.
 */
@Composable private fun SessionMark(c: Ctx, module: String, lang: Lang, content: @Composable () -> Unit) {
    val done = remember(module) { booleanArrayOf(false) }
    DisposableEffect(module) {
        val id = java.util.UUID.randomUUID().toString().take(8); val t0 = c.now()
        c.store.append(listOf("{\"type\":\"sessionmark\",\"event\":\"start\",\"id\":\"$id\",\"module\":\"$module\",\"lang\":\"$lang\",\"at\":$t0}"))
        onDispose { val t1 = c.now(); c.store.append(listOf("{\"type\":\"sessionmark\",\"event\":\"end\",\"id\":\"$id\",\"module\":\"$module\",\"lang\":\"$lang\",\"at\":$t1,\"durationMs\":${t1 - t0},\"completed\":${done[0]}}"))
            // Whatever the activity was playing, recording or listening to stops with it (a late voice must not play on the next screen).
            c.audio.stop(); c.audio.stopRecord(); com.srh.helper.speech.SpeechService.cancelShared() }
    }
    CompositionLocalProvider(LocalSessionDone provides { done[0] = true }, content = content)
}
