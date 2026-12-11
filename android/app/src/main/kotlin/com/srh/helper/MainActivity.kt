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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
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
    val context = androidx.compose.ui.platform.LocalContext.current

    // microphone permission, asked only when someone first taps Record
    var micCb by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> micCb?.invoke(ok); micCb = null }
    val requestMic: ((Boolean) -> Unit) -> Unit = { cb ->
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) cb(true)
        else { micCb = cb; micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    }
    // photo picker. [pickFor] survives the camera app killing this one (rememberSaveable); the photo is saved off the main thread and any failure is said.
    var pickFor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pickDone by remember { mutableStateOf<(() -> Unit)?>(null) }
    val scope = rememberCoroutineScope()
    fun say(msg: String) = android.widget.Toast.makeText(context, CarerText.tr(msg), android.widget.Toast.LENGTH_LONG).show()
    fun savePicked(id: String, open: () -> java.io.InputStream?) = scope.launch {
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { c.store.savePhoto(id, open) }.getOrDefault(false) }
        if (ok) { pickDone?.invoke() ?: c.reload(); say("Photo saved.") } else say("The photo could not be saved. Try another picture.")
        pickFor = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val id = pickFor
        if (uri != null && id != null) savePicked(id) { context.contentResolver.openInputStream(uri) }
    }
    val camFile = remember { java.io.File(context.cacheDir, "camera.jpg") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val id = pickFor
        if (ok && id != null) savePicked(id) { camFile.inputStream() }
    }
    val pickPhoto: (String, Boolean, () -> Unit) -> Unit = { id, cam, done ->
        pickFor = id; pickDone = done
        try {
            if (cam) { camFile.delete(); camera.launch(androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", camFile)) } else picker.launch("image/*")
        } catch (e: android.content.ActivityNotFoundException) { say(if (cam) "No camera app was found on this phone." else "No gallery app was found on this phone.") }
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
    // Carer dialogs: carer language and the carer's grey theme (not Material's default lilac).
    CompositionLocalProvider(LocalCarerUi provides true) { CarerTheme {
    if (pinAsk) PinAskDialog(c, { pinAsk = false }) { pinAsk = false; screen = Screen.Carer }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Carer area") }, text = { Text("Open the carer area?", fontSize = 16.sp) },
        confirmButton = { TextButton(onClick = { confirm = false; screen = Screen.Carer }) { Text("Open", fontSize = 16.sp) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", fontSize = 16.sp) } })
    } }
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

/**
 * Asks for the carer PIN. A wrong PIN keeps the dialog open and says so. "Forgot PIN?" offers a reset: hold the button for 10 seconds, which removes
 * the PIN and the lock, deletes the saved API keys and switches online features off. Only someone who knows this (it is in How to use) and can hold the phone that long gets in.
 */
@Composable private fun PinAskDialog(c: Ctx, onClose: () -> Unit, onOpen: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var forgot by remember { mutableStateOf(false) }
    var held by remember { mutableFloatStateOf(0f) }
    var pressing by remember { mutableStateOf(false) }
    val tryOpen: () -> Unit = { if (pin == c.store.pin) onOpen() else { wrong = true; pin = "" } }
    AlertDialog(onDismissRequest = onClose, title = { Text(if (forgot) "Reset the PIN" else "Carer PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!forgot) {
                    PinField(pin, "4 digits") { pin = it; wrong = false; if (it.length == 4 && it == c.store.pin) onOpen() }
                    if (wrong) Text("Wrong PIN. Try again.", fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    TextButton(onClick = { forgot = true }) { Text("Forgot PIN?", fontSize = 16.sp) }
                } else {
                    Text("Hold the button below for 10 seconds. This removes the PIN, turns off Lock to Patient mode, deletes the saved Azure and Claude keys and switches online features off. Enter the keys again afterwards. Words, photos, saved voices and the practice log are kept.", fontSize = 16.sp)
                    LinearProgressIndicator(progress = { held }, modifier = Modifier.fillMaxWidth())
                    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).background(MaterialTheme.colorScheme.secondaryContainer, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .pointerInput(Unit) { detectTapGestures(onPress = { pressing = true; tryAwaitRelease(); pressing = false }) }, contentAlignment = Alignment.Center) { Text("Hold to reset", fontSize = 18.sp) }
                    // Counts only while the finger stays down; letting go early starts again from zero.
                    LaunchedEffect(pressing) {
                        if (!pressing) { if (held < 1f) held = 0f; return@LaunchedEffect }
                        val t0 = System.currentTimeMillis()
                        while (held < 1f) { held = ((System.currentTimeMillis() - t0) / 10_000f).coerceAtMost(1f); kotlinx.coroutines.delay(50) }
                    }
                    if (held >= 1f) LaunchedEffect(Unit) { c.store.pin = ""; c.store.lockPatient = false; c.online.forgetKeysAndSwitchOff(); onOpen() }
                }
            }
        },
        confirmButton = { if (!forgot) TextButton(enabled = pin.length == 4, onClick = tryOpen) { Text("Open", fontSize = 16.sp) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", fontSize = 16.sp) } })
}
