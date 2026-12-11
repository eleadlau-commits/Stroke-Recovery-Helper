package com.srh.helper

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.core.*

/**
 * Online settings hold the API key and the switch that sends text to the internet. The carer area is behind the PIN when one is set, but with
 * "Lock to Patient" on and no PIN, one tap on the lock would open it. In that case these screens stay closed until a PIN is set.
 */
internal fun onlineBlocked(c: Ctx) = c.store.lockPatient && c.store.pin.length != 4
@Composable private fun PinNeeded() = Text("Lock to Patient mode is on and there is no carer PIN, so the online settings and API key are closed. Set a 4-digit carer PIN in Settings > Device first.", fontSize = 16.sp, modifier = Modifier.padding(16.dp))

/** Pushed (detail) screens inside the carer area. */
enum class CarerRoute { ADD, CHECKIN, GAMES, BACKUP, CREDITS, HELP, PROFILE, PLACEMENT, ONLINE, GENERATE }
private enum class Tab(val label: String, val icon: String) { HOME("Home", "🏠"), LIBRARY("Library", "📚"), PROGRESS("Progress", "📈"), SETTINGS("Settings", "⚙") }

/**
 * Carer area: standard app layout (top bar, bottom navigation, lists with section headers, settings page, profile).
 * Deliberately plain and information-dense, unlike the calm patient side.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CarerArea(c: Ctx, onExit: () -> Unit, pickPhoto: (String, Boolean, () -> Unit) -> Unit, requestMic: ((Boolean) -> Unit) -> Unit, startCheck: (SessionMode, List<String>, Lang) -> Unit) {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var sub by remember { mutableStateOf<CarerRoute?>(null) }
    var editId by remember { mutableStateOf<String?>(null) }
    BackHandler { if (sub != null) { sub = null; editId = null } else if (tab != Tab.HOME) tab = Tab.HOME else onExit() }
    val title = when (sub) {
        CarerRoute.ADD -> if (editId == null) "Add a word" else "Edit word"; CarerRoute.CHECKIN -> "Check-in"; CarerRoute.GAMES -> "Games"; CarerRoute.BACKUP -> "Backup and restore"
        CarerRoute.CREDITS -> "Credits and licences"; CarerRoute.HELP -> "How to use"; CarerRoute.PROFILE -> "Profile"; CarerRoute.PLACEMENT -> "Placement assessment"; CarerRoute.ONLINE -> "Online features"; CarerRoute.GENERATE -> "Fresh practice sentences"
        null -> when (tab) { Tab.HOME -> "Dashboard"; Tab.LIBRARY -> "Word library"; Tab.PROGRESS -> "Progress"; Tab.SETTINGS -> "Settings" }
    }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(CarerText.tr(title)) },
                navigationIcon = { if (sub != null) IconButton(onClick = { sub = null; editId = null }) { LineIcon("‹", 28.dp, CarerInk, 2f) } },
                actions = { TextButton(onClick = onExit) { Text(CarerText.tr("Patient view")) } })
        },
        bottomBar = {
            if (sub == null) NavigationBar(containerColor = Color(0xFFDDE1E6)) {
                Tab.values().forEach { t ->
                    NavigationBarItem(selected = tab == t, onClick = { tab = t },
                        icon = { LineIcon(t.icon, 26.dp, if (tab == t) CarerInk else Color(0xFF55616C), 1.9f) },
                        label = { Text(CarerText.tr(t.label), fontSize = 16.sp, fontWeight = if (tab == t) FontWeight.SemiBold else FontWeight.Normal) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Color(0xFFC6CCD4), selectedTextColor = CarerInk, unselectedTextColor = Color(0xFF55616C)))
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp).fillMaxSize()) {
            when (sub) {
                CarerRoute.ADD -> AddPane(c, editId) { editId = null; sub = null }
                CarerRoute.CHECKIN -> Column(Modifier.fillMaxSize()) { CheckInPane(c, startCheck) }
                CarerRoute.GAMES -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { GamesCarerPane(c) }
                CarerRoute.BACKUP -> BackupPane(c)
                CarerRoute.CREDITS -> CreditsPane()
                CarerRoute.HELP -> HelpPane()
                CarerRoute.PROFILE -> ProfilePane(c, pickPhoto)
                CarerRoute.PLACEMENT -> PlacementScreen(c) { sub = null }
                CarerRoute.ONLINE -> if (onlineBlocked(c)) PinNeeded() else OnlinePane(c) { sub = CarerRoute.GENERATE }
                CarerRoute.GENERATE -> if (onlineBlocked(c)) PinNeeded() else GeneratePane(c)
                null -> when (tab) {
                    Tab.HOME -> DashboardPane(c, { sub = CarerRoute.PLACEMENT }, { sub = CarerRoute.CHECKIN }, { editId = null; sub = CarerRoute.ADD }, { tab = Tab.PROGRESS }, onExit)
                    Tab.LIBRARY -> Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Button(onClick = { editId = null; sub = CarerRoute.ADD }) { Text("＋ Add word") } }
                        WordsPane(c, pickPhoto, requestMic) { editId = it; sub = CarerRoute.ADD }
                    }
                    Tab.PROGRESS -> Column(Modifier.fillMaxSize()) {
                        OutlinedButton(onClick = { sub = CarerRoute.CHECKIN }, modifier = Modifier.fillMaxWidth()) { Text("Start a check-in") }
                        Spacer(Modifier.height(8.dp))
                        AnalyticsHome(c)
                    }
                    Tab.SETTINGS -> SettingsHome(c) { sub = it }
                }
            }
        }
    }
}

@Composable internal fun SectionHeader(text: String) = Text(CarerText.tr(text).let { if (CarerText.lang == Lang.YUE) it else it.uppercase() }, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp))

@Composable internal fun SettingRow(icon: String, title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(CarerText.tr(title), fontSize = 17.sp) },
        supportingContent = subtitle?.let { { Text(CarerText.tr(it), fontSize = 16.sp) } },
        leadingContent = { if (hasLineIcon(icon)) LineIcon(icon, 24.dp, CarerInk) else Text(icon, fontSize = 22.sp) },
        trailingContent = trailing ?: if (onClick != null) ({ Text("›", fontSize = 22.sp) }) else null,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
    HorizontalDivider()
}

/** Dashboard: what happened lately and what to do next. The full analytics sit in the Progress tab. */
@Composable private fun DashboardPane(c: Ctx, placement: () -> Unit, check: () -> Unit, add: () -> Unit, progress: () -> Unit, patient: () -> Unit) {
    val log = remember { c.log }
    val days = remember { Progress.practiceDays(log) }
    val today = c.now() / 86_400_000L
    val week = days.count { it > today - 7 }
    val words = remember { Progress.words(log) }
    val weak = words.filter { it.needsPractice }
    val checks = remember { Progress.checkIns(log) }
    val last = checks.lastOrNull { it.mode == "BASELINE" }
    val name = c.store.patientName.ifBlank { "the patient" }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Practice with $name", fontSize = 20.sp, modifier = Modifier.padding(vertical = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Days this week", "$week of 7", Modifier.weight(1f)); StatCard("Days in total", "${days.size}", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Words to revisit", "${weak.size}", Modifier.weight(1f))
            StatCard("Last check-in", last?.let { "${it.full}/${it.n} named" } ?: "none yet", Modifier.weight(1f))
        }
        val placed = remember { PlacementLog.runs(log) }
        val due = remember { PlacementLog.due(log, c.now()) }
        if (due) {
            SectionHeader(if (placed.isEmpty()) "Start here" else "Due")
            SettingRow("🧭", if (placed.isEmpty()) "Placement assessment" else "Repeat the placement assessment", if (placed.isEmpty()) "10 to 15 minutes together: sets where practice starts and how the home screen looks" else "More than a month since the last one: see what has changed", placement)
        }
        SectionHeader("Next steps")
        SettingRow("✅", "Run a check-in", "20 words, no hints: the honest measure of progress", check)
        SettingRow("➕", "Add a word, name or photo", "Family names and favourites make practice personal", add)
        SettingRow("📈", "See progress and analytics", null, progress)
        SettingRow("🙂", "Hand over to the patient", "Opens the patient's home", patient)
        if (weak.isNotEmpty()) {
            SectionHeader("Words to revisit")
            weak.take(6).forEach { w -> SettingRow("🔁", c.wordOf(w.conceptId, w.lang), "${if (w.lang == Lang.YUE) "Cantonese" else "English"}: ${w.recentFull} of last ${w.recent} right") }
        }
    }
}

@Composable private fun StatCard(label: String, value: String, modifier: Modifier) {
    Card(modifier) { Column(Modifier.padding(12.dp)) { Text(value, fontSize = 24.sp); Text(CarerText.tr(label), fontSize = 16.sp) } }
}

/** Standard grouped settings page. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun SettingsHome(c: Ctx, open: (CarerRoute) -> Unit) {
    var present by remember { mutableStateOf(c.store.carerPresent) }
    var crossLang by remember { mutableStateOf(c.store.crossLanguageCue) }
    var readRoute by remember { mutableStateOf(c.store.readingRoute) }
    var minutes by remember { mutableIntStateOf(c.store.minutes) }
    var locked by remember { mutableStateOf(c.store.lockPatient) }
    var pin by remember { mutableStateOf(c.store.pin) }
    var lang by remember { mutableStateOf(c.store.lang) }
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SectionHeader("Account")
        SettingRow("🙂", c.store.patientName.ifBlank { "Patient profile" }, "Name, photo, handedness, carer", { open(CarerRoute.PROFILE) })
        var cl by remember { mutableStateOf(c.store.carerLang) }
        // One state change redraws every carer screen at once; also passed to Android's per-app language (Android 13+), which keeps them in step.
        val setCarerLang = { l: Lang -> cl = l; c.store.carerLang = l; CarerText.lang = l; setAppLocale(ctx, l) }
        SettingRow("🌐", "Carer language", "This screen and the carer menus", trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(cl == Lang.EN, { setCarerLang(Lang.EN) }, { Text("English") }); FilterChip(cl == Lang.YUE, { setCarerLang(Lang.YUE) }, { Text("中文") })
            }
        })
        SectionHeader("Practice")
        SettingRow("🗣️", "Main language", if (lang == Lang.YUE) "Cantonese" else "English", trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(lang == Lang.YUE, { lang = Lang.YUE; c.store.lang = lang }, { Text("粵") }); FilterChip(lang == Lang.EN, { lang = Lang.EN; c.store.lang = lang }, { Text("EN") })
            }
        })
        var ws by remember { mutableStateOf(c.store.writtenStyle) }
        SettingRow("✍️", "Written Chinese style", "How Cantonese is written on the patient's screens. Speech, sound and naming stay spoken Cantonese", trailing = {})
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(WrittenStyle.STANDARD to "Written Chinese (書面語)", WrittenStyle.CANTONESE to "Written Cantonese (口語)", WrittenStyle.BOTH to "Both").forEach { (v, t) ->
                FilterChip(ws == v, { ws = v; c.store.writtenStyle = v; srh.core.Written.style = v }, { Text(t) })
            }
        }
        SettingRow("👥", "Carer present in Say it", "On: you tap Right / Close / Not yet. Off: the patient rates themselves", trailing = { Switch(present, { present = it; c.store.carerPresent = it }) })
        SettingRow("🔁", "Other-language hint in Say it", "Offers the word in the other language as one hint (for a stronger language). Logged as its own hint, so scores stay separate", trailing = { Switch(crossLang, { crossLang = it; c.store.crossLanguageCue = it }) })
        SettingRow("📖", "Reading route in Say it", "For someone who reads better than they name: they read the word aloud first (no voice), and can choose Read it when stuck", trailing = { Switch(readRoute, { readRoute = it; c.store.readingRoute = it }) })
        SettingRow("⏱️", "Session length", "$minutes minutes", trailing = {})
        Slider(minutes.toFloat(), { minutes = it.toInt(); c.store.minutes = minutes }, valueRange = 5f..30f, steps = 4, modifier = Modifier.padding(horizontal = 16.dp))
        SettingRow("🧭", "Placement assessment", "Set starting levels and the home layout; repeat monthly", { open(CarerRoute.PLACEMENT) })
        SettingRow("🎮", "Games", "Switch games on or off, see game levels", { open(CarerRoute.GAMES) })
        SectionHeader("Accessibility (patient side)")
        var ts by remember { mutableStateOf(c.store.textScale) }; var tl by remember { mutableStateOf(c.store.tileScale) }
        var hc by remember { mutableStateOf(c.store.highContrast) }; var mm by remember { mutableIntStateOf(c.store.matchMax) }
        SettingRow("🔠", "Text size", null, trailing = {})
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1f to "Normal", 1.25f to "Large", 1.5f to "Extra large").forEach { (v, t) -> FilterChip(ts == v, { ts = v; c.store.textScale = v }, { Text(t) }) }
        }
        SettingRow("🔳", "Button and tile size", null, trailing = {})
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1f to "Normal", 1.25f to "Large", 1.5f to "Extra large").forEach { (v, t) -> FilterChip(tl == v, { tl = v; c.store.tileScale = v }, { Text(t) }) }
        }
        SettingRow("◐", "High contrast", "Black on white, darker buttons", trailing = { Switch(hc, { hc = it; c.store.highContrast = it }) })
        var tg by remember { mutableIntStateOf(c.store.tapGuardMs) }; var ao by remember { mutableStateOf(c.store.audioOnly) }
        var ab by remember { mutableIntStateOf(c.store.anchorBar) }; var ns by remember { mutableStateOf(c.store.noSpeech) }
        SettingRow("◀", "Start-here bar (neglect support)", "A bright bar on one edge of every activity, as a place to begin looking", trailing = {})
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Off", 1 to "Left edge", 2 to "Right edge").forEach { (v, t) -> FilterChip(ab == v, { ab = v; c.store.anchorBar = v }, { Text(t) }) }
        }
        SettingRow("🤐", "No-speech mode in Say it", "Yes / No questions about each picture instead of naming it", trailing = { Switch(ns, { ns = it; c.store.noSpeech = it }) })
        SettingRow("✋", "Ignore repeat taps", "For tremor or spasticity: a second tap within this time is ignored", trailing = {})
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Off", 400 to "Short", 900 to "Long").forEach { (v, t) -> FilterChip(tg == v, { tg = v; c.store.tapGuardMs = v }, { Text(t) }) }
        }
        SettingRow("🔊", "Audio only", "Hides written words in Match and Say it; the word is heard instead (reading difficulty or low vision)", trailing = { Switch(ao, { ao = it; c.store.audioOnly = it }) })
        SettingRow("🖼️", "Most pictures at once in Match", "Use 2 for very limited attention or vision", trailing = {})
        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 3, 4).forEach { n -> FilterChip(mm == n, { mm = n; c.store.matchMax = n }, { Text("$n") }) }
        }
        var still by remember { mutableStateOf(!c.store.driftOn) }
        SettingRow("🌫", "Still background", "Stops the slow background movement on the patient home", trailing = { Switch(still, { still = it; c.store.driftOn = !it }) })
        SectionHeader("Device")
        SettingRow("🔒", "Lock to Patient mode", "Opens straight to the patient's home. Hold the lock to get back here", trailing = { Switch(locked, { locked = it; c.store.lockPatient = it }) })
        OutlinedTextField(pin, { v -> pin = v.filter { it.isDigit() }.take(4); c.store.pin = if (pin.length == 4) pin else "" }, label = { Text("Carer PIN (4 digits, optional)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), supportingText = { Text(if (c.store.pin.length == 4) "PIN is on" else "No PIN. Clear the box to switch it off.") })
        SectionHeader("Online (optional)")
        SettingRow("☁️", "Online features", if (onlineBlocked(c)) "Set a carer PIN first (the API key lives here)" else if (c.online.config.enabled) "On: conversation practice, second opinions, summaries" else "Off. The app works fully offline", { open(CarerRoute.ONLINE) })
        SettingRow("🎙️", "Azure speech checking", if (onlineBlocked(c)) "Set a carer PIN first (the Azure key lives here)" else if (c.online.hasAzureKey && c.online.azureOn) "On: spoken answers are checked by Azure, offline check as backup" else if (c.online.hasAzureKey) "Key saved, switched off" else "Add your Azure Speech key and region", { open(CarerRoute.ONLINE) })
        SettingRow("🔊", "Natural voices", if (onlineBlocked(c)) "Set a carer PIN first (the Azure key lives here)" else if (!c.online.hasAzureKey) "Natural Cantonese and English voices: add your Azure key first" else if (c.online.ttsOn) "On: natural voices, saved on the phone" else "Off: built-in or phone voice", { open(CarerRoute.ONLINE) })
        SectionHeader("Data")
        SettingRow("💾", "Backup and restore", "Words, photos, voices, settings and log in one file", { open(CarerRoute.BACKUP) })
        SettingRow("📤", "Share practice log", "Send the log file by email or chat", { shareLog(c) })
        SectionHeader("Support")
        SettingRow("❓", "How to use", null, { open(CarerRoute.HELP) })
        var speechDlg by remember { mutableStateOf(false) }
        SettingRow("🎙️", "Speech recognition", com.srh.helper.speech.speechStatusText(com.srh.helper.speech.SpeechService.shared(c.appContext, c.lex).status()), { speechDlg = true })
        if (speechDlg) com.srh.helper.speech.SpeechSetupDialog(c.appContext, c.lex) { speechDlg = false }
        SettingRow("ℹ️", "Credits and licences", "App build ${BuildConfig.BUILD_ID}", { open(CarerRoute.CREDITS) })
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun ProfilePane(c: Ctx, pickPhoto: (String, Boolean, () -> Unit) -> Unit) {
    var pname by remember { mutableStateOf(c.store.patientName) }
    var cname by remember { mutableStateOf(c.store.carerName) }
    var hand by remember { mutableStateOf(c.store.hand) }
    var tick by remember { mutableIntStateOf(0) }
    val photo = remember(tick) { c.store.photo("profile_patient") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(84.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                if (photo != null) Image(photo.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) else Text("🙂", fontSize = 40.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                TextButton(onClick = { pickPhoto("profile_patient", false) { tick++ } }) { Text("Choose photo") }
                TextButton(onClick = { pickPhoto("profile_patient", true) { tick++ } }) { Text("Take photo") }
            }
        }
        OutlinedTextField(pname, { pname = it; c.store.patientName = it }, label = { Text("Patient's name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(cname, { cname = it; c.store.carerName = it }, label = { Text("Carer's name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Handedness (for placing controls)", fontSize = 16.sp)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Hand.EITHER to "Either / not sure", Hand.LEFT to "Left", Hand.RIGHT to "Right").forEach { (h, t) -> FilterChip(hand == h, { hand = h; c.store.hand = h }, { Text(t) }) }
        }
        Text("Languages: set the main language in Settings. Both languages are always available to the patient on the home screen.", fontSize = 16.sp)
    }
}

@Composable private fun CreditsPane() = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Pictures: OpenMoji (CC BY-SA 4.0, openmoji.org). Some pictures may be ARASAAC pictograms (CC BY-NC-SA, non-commercial use only, by Gobierno de Aragón / Sergio Palao). Jyutping: ToJyutping, pycantonese, HKCanCor (CC BY 4.0). English sounds: CMU Pronouncing Dictionary. Placeholder voices: eSpeak NG (GPL). Natural voices (optional): Microsoft Azure neural text-to-speech, made with your own Azure resource and saved on this phone. Full list: content/LICENSES.tsv in the project.", fontSize = 16.sp)
    Text("This is a personal, non-commercial prototype. If it is ever sold, the non-commercial pictures must be replaced.", fontSize = 16.sp)
}

@Composable private fun HelpPane() = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text("Who is using it: the start screen asks Patient, Together or Carer. Lock to Patient mode in Settings skips it. Hold the Carer lock on the patient home to come back here.", fontSize = 16.sp)
    Text("Patient activities: Today (a short mixed session), Words (Match, Say it, Repeat, Phrases, Build), Games, People (Together, Photo chat) and the Talk board.", fontSize = 16.sp)
    Text("Library: add photos, record your own voice, add names, switch words or whole groups on or off, star priority words. Your recording is played before the phone's voice or the bundled one.", fontSize = 16.sp)
    Text("Check-in: 20 words with no hints and no teaching. Repeat every couple of weeks. Probe words are never practised, so a rise there shows real carry-over.", fontSize = 16.sp)
    Text("Everything stays on this phone. Back up regularly in Settings.", fontSize = 16.sp)
}

/** Tells Android 13+ which language this app uses (Settings > Apps > Language shows it). The activity handles the change itself, so nothing restarts. */
internal fun setAppLocale(ctx: android.content.Context, l: Lang) {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    val tag = if (l == Lang.YUE) "zh-HK" else "en-GB"
    runCatching { ctx.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales = android.os.LocaleList.forLanguageTags(tag) }
}
