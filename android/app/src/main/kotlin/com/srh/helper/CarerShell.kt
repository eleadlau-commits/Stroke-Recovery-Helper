package com.srh.helper

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import srh.core.*

/**
 * Online settings hold the API key and the switch that sends text to the internet. The carer area is behind the PIN when one is set, but with
 * "Lock to Patient" on and no PIN, one tap on the lock would open it. In that case these screens stay closed until a PIN is set.
 */
internal fun onlineBlocked(c: Ctx) = c.store.lockPatient && c.store.pin.length != 4
@Composable private fun PinNeeded() = Text("Lock to Patient mode is on and there is no carer PIN, so the online settings and API keys are closed. Set a carer PIN in Settings > Lock and PIN first.", fontSize = 16.sp, modifier = Modifier.padding(16.dp))

/** Pushed (detail) screens inside the carer area. */
enum class CarerRoute { ADD, CHECKIN, GAMES, BACKUP, CREDITS, HELP, PROFILE, PLACEMENT, ONLINE, GENERATE, SET_PRACTICE, SET_PATIENT, SET_LOCK, SET_DATA }
private enum class CarerTab(val label: String, val icon: String) { HOME("Home", "🏠"), LIBRARY("Library", "📚"), PROGRESS("Progress", "📈"), SETTINGS("Settings", "⚙") }

/** Where the carer area opens next time: after a check-in it comes back to Progress > Check-ins, not the Dashboard. */
internal object CarerResume { var afterCheckIn = false }

/** App version and build, shown at the top of Settings and on the Credits page (the owner checks it against the CI build). */
internal fun buildLine() = "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · ${BuildConfig.BUILD_ID}"

/**
 * Carer area: standard app layout (top bar, bottom navigation, lists with section headers, settings page, profile).
 * Deliberately plain and information-dense, unlike the calm patient side.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CarerArea(c: Ctx, onExit: () -> Unit, pickPhoto: (String, Boolean, () -> Unit) -> Unit, requestMic: ((Boolean) -> Unit) -> Unit, startCheck: (SessionMode, List<String>, Lang) -> Unit) {
    val resume = remember { CarerResume.afterCheckIn.also { CarerResume.afterCheckIn = false } }
    var tab by rememberSaveable { mutableStateOf(if (resume) CarerTab.PROGRESS else CarerTab.HOME) }
    var sub by rememberSaveable { mutableStateOf<CarerRoute?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var onlineFocus by rememberSaveable { mutableStateOf<String?>(null) }
    var showWord by remember { mutableStateOf<String?>(null) }   // a word to open in the Library (after Add, or from the Dashboard)
    var addDirty by remember { mutableStateOf(false) }
    var askLeaveAdd by remember { mutableStateOf(false) }
    val parentOf = { r: CarerRoute -> if (r == CarerRoute.GENERATE) CarerRoute.ONLINE else null }
    fun back() {
        val s = sub
        if (s == CarerRoute.ADD && addDirty) { askLeaveAdd = true; return }
        if (s != null) { sub = parentOf(s); editId = null; addDirty = false } else if (tab != CarerTab.HOME) tab = CarerTab.HOME else onExit()
    }
    BackHandler { back() }
    val startCheckAndReturn = { m: SessionMode, items: List<String>, l: Lang -> CarerResume.afterCheckIn = true; startCheck(m, items, l) }
    val title = when (sub) {
        CarerRoute.ADD -> if (editId == null) "Add a word" else "Edit word"; CarerRoute.CHECKIN -> "Check-in"; CarerRoute.GAMES -> "Games"; CarerRoute.BACKUP -> "Backup"
        CarerRoute.CREDITS -> "Credits"; CarerRoute.HELP -> "How to use"; CarerRoute.PROFILE -> "Profile"; CarerRoute.PLACEMENT -> "Placement"; CarerRoute.ONLINE -> "Azure and Claude"; CarerRoute.GENERATE -> "Fresh sentences"
        CarerRoute.SET_PRACTICE -> "Practice"; CarerRoute.SET_PATIENT -> "Patient screen"; CarerRoute.SET_LOCK -> "Lock and PIN"; CarerRoute.SET_DATA -> "Data"
        null -> when (tab) { CarerTab.HOME -> "Dashboard"; CarerTab.LIBRARY -> "Word library"; CarerTab.PROGRESS -> "Progress"; CarerTab.SETTINGS -> "Settings" }
    }
    // Bottom-bar labels: one line, never broken mid-word. At large font sizes the label is held at about 1.05x so four tabs still fit 360 dp.
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val navSize = (16f * minOf(1f, 1.05f / fontScale)).sp
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (sub != null) { val d = CarerText.tr("Back"); IconButton(onClick = { back() }, modifier = Modifier.semantics { contentDescription = d }) { LineIcon("‹", 28.dp, CarerInk, 2f) } } },
                actions = {
                    if (sub == null && tab == CarerTab.LIBRARY) TextButton(onClick = { editId = null; sub = CarerRoute.ADD }) { LineIcon("➕", 20.dp, CarerInk); Spacer(Modifier.width(4.dp)); Text("Add word", maxLines = 1) }
                    else if (sub == null) TextButton(onClick = onExit) { Text("Patient view", maxLines = 1) }
                })
        },
        bottomBar = {
            if (sub == null) NavigationBar(containerColor = Color(0xFFDDE1E6)) {
                CarerTab.values().forEach { t ->
                    NavigationBarItem(selected = tab == t, onClick = { tab = t },
                        icon = { LineIcon(t.icon, 26.dp, if (tab == t) CarerInk else Color(0xFF55616C), 1.9f) },
                        label = { Text(t.label, fontSize = navSize, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontWeight = if (tab == t) FontWeight.SemiBold else FontWeight.Normal) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Color(0xFFC6CCD4), selectedTextColor = CarerInk, unselectedTextColor = Color(0xFF55616C)))
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 12.dp).fillMaxSize()) {
            when (sub) {
                CarerRoute.ADD -> AddPane(c, editId, { addDirty = it }) { savedId -> addDirty = false; editId = null; sub = null; if (savedId != null) { tab = CarerTab.LIBRARY; showWord = savedId } }
                CarerRoute.CHECKIN -> Column(Modifier.fillMaxSize()) { CheckInPane(c, startCheckAndReturn) }
                CarerRoute.GAMES -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { GamesCarerPane(c) }
                CarerRoute.BACKUP -> BackupPane(c)
                CarerRoute.CREDITS -> CreditsPane()
                CarerRoute.HELP -> HelpPane()
                CarerRoute.PROFILE -> ProfilePane(c, pickPhoto)
                CarerRoute.PLACEMENT -> PlacementScreen(c) { sub = null }
                CarerRoute.ONLINE -> if (onlineBlocked(c)) PinNeeded() else OnlinePane(c, { sub = CarerRoute.GENERATE }, onlineFocus)
                CarerRoute.GENERATE -> if (onlineBlocked(c)) PinNeeded() else GeneratePane(c)
                CarerRoute.SET_PRACTICE -> PracticeSettings(c) { sub = it }
                CarerRoute.SET_PATIENT -> PatientScreenSettings(c)
                CarerRoute.SET_LOCK -> LockSettings(c)
                CarerRoute.SET_DATA -> DataSettings(c) { sub = it }
                null -> when (tab) {
                    CarerTab.HOME -> DashboardPane(c, { sub = CarerRoute.PLACEMENT }, { sub = CarerRoute.CHECKIN }, { editId = null; sub = CarerRoute.ADD }, { tab = CarerTab.PROGRESS }, onExit,
                        openWord = { id -> showWord = id; tab = CarerTab.LIBRARY }, openOnline = { onlineFocus = "voices"; sub = CarerRoute.ONLINE })
                    CarerTab.LIBRARY -> WordsPane(c, pickPhoto, requestMic, showWord, { showWord = null }) { editId = it; sub = CarerRoute.ADD }
                    CarerTab.PROGRESS -> AnalyticsHome(c, { sub = CarerRoute.CHECKIN }, startTab = if (resume) "checkins" else null)
                    CarerTab.SETTINGS -> SettingsHome(c) { r, focus -> onlineFocus = focus; sub = r }
                }
            }
        }
    }
    if (askLeaveAdd) AlertDialog(onDismissRequest = { askLeaveAdd = false }, title = { Text("Leave without saving?") }, text = { Text("What you typed for this word is not saved.", fontSize = 16.sp) },
        confirmButton = { TextButton(onClick = { askLeaveAdd = false; addDirty = false; sub = null; editId = null }) { Text("Leave", fontSize = 16.sp) } },
        dismissButton = { TextButton(onClick = { askLeaveAdd = false }) { Text("Keep editing", fontSize = 16.sp) } })
}

/** Section header: same case in both languages (no upper-casing). */
@Composable internal fun SectionHeader(text: String) = Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp))

/**
 * One settings row. [below]: chips or a choice shown under the title (never squeezed to the right of it, which broke the title one word per line
 * at large text). [trailing]: a switch or nothing.
 */
@Composable internal fun SettingRow(icon: String, title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, below: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(title, fontSize = 17.sp) },
        supportingContent = if (subtitle == null && below == null) null else ({
            Column {
                subtitle?.let { Text(it, fontSize = 16.sp) }
                below?.let { Box(Modifier.padding(top = 4.dp)) { it() } }
            }
        }),
        leadingContent = { if (hasLineIcon(icon)) LineIcon(icon, 24.dp, CarerInk) else Spacer(Modifier.width(24.dp)) },
        trailingContent = trailing ?: if (onClick != null) ({ LineIcon("›", 22.dp, CarerInk) }) else null,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
    HorizontalDivider()
}

/** Chips in a wrapping row (used under a setting's title). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable internal fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { (v, t) -> FilterChip(selected == v, { onPick(v) }, { Text(t, fontSize = 16.sp) }) } }

/** Local day number (time zone offset taken per timestamp, so daylight saving changes are respected). */
internal fun localDay(at: Long): Long = (at + java.util.TimeZone.getDefault().getOffset(at)).floorDiv(86_400_000L)

/** Dashboard: what happened lately and what to do next. The full analytics sit in the Progress tab. */
@Composable private fun DashboardPane(c: Ctx, placement: () -> Unit, check: () -> Unit, add: () -> Unit, progress: () -> Unit, patient: () -> Unit, openWord: (String) -> Unit, openOnline: () -> Unit) {
    class Dash(val days: List<Long>, val weak: List<WordStat>, val last: CheckIn?, val placed: Boolean, val due: Boolean, val robot: Int)
    val d by rememberLogReport<Dash>(c, "dashboard") {
        withContext(Dispatchers.Default) {
            val log = c.log
            val words = Progress.words(log)
            val checks = Progress.checkIns(log)
            // Words whose only voice is the bundled placeholder ("robot") voice in some language.
            val robot = runCatching { c.bank.words.count { w -> Lang.values().any { l -> c.voiceSource(w.id, l) == VoiceSource.PLACEHOLDER } } }.getOrDefault(0)
            Dash(Progress.practiceDaysLocal(log) { java.util.TimeZone.getDefault().getOffset(it).toLong() }, words.filter { it.needsPractice }, checks.lastOrNull(),
                PlacementLog.runs(log).isNotEmpty(), PlacementLog.due(log, c.now()), robot)
        }
    }
    val name = c.store.patientName.ifBlank { null }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (c.store.bankFailed) Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) { Text("The built-in word list could not be read, so a small fallback list is in use. Reinstall the app or tell the developer.", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp)) }
        Text(if (name != null) "Practice with $name" else "Practice with the patient", fontSize = 20.sp, modifier = Modifier.padding(vertical = 8.dp))
        val x = d
        if (x == null) { Text("Reading the practice log…", fontSize = 16.sp); return@Column }
        val today = localDay(c.now())
        val week = x.days.count { it > today - 7 }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Last 7 days", "$week of 7", Modifier.weight(1f)); StatCard("Days in total", "${x.days.size}", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Words to revisit", "${x.weak.size}", Modifier.weight(1f))
            val last = x.last
            StatCard("Last check-in", last?.let { "${it.full}/${it.n}" } ?: "–", Modifier.weight(1f), sub = last?.let { ci ->
                val sizes = (if (ci.mode == "BASELINE") c.bank.baseline else c.bank.probes).chunked(20).map { it.size }.toSet()
                listOfNotNull(if (ci.lang == Lang.YUE) "Cantonese" else "English", java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(ci.at)), if (ci.n !in sizes) "stopped early" else null).joinToString(" · ") { CarerText.tr(it) }
            } ?: CarerText.tr("none yet"))
        }
        if (x.due) {
            SectionHeader(if (!x.placed) "Start here" else "Due")
            SettingRow("🧭", if (!x.placed) "Placement assessment" else "Repeat the placement assessment", if (!x.placed) "10 to 15 minutes together: sets where practice starts and how the home screen looks" else "More than a month since the last one: see what has changed", placement)
        }
        SectionHeader("Next steps")
        SettingRow("✅", "Run a check-in", "20 words, no hints: the honest measure of progress", check)
        SettingRow("➕", "Add a word, name or photo", "Family names and favourites make practice personal", add)
        SettingRow("📈", "See progress and analytics", null, progress)
        SettingRow("🙂", "Hand over to the patient", "Opens the patient's home", patient)
        if (x.robot > 0) SettingRow("🔊", "${x.robot} words use the robot voice", "Record them in the Library, or turn on natural voices", openOnline)
        if (x.weak.isNotEmpty()) {
            SectionHeader("Words to revisit")
            x.weak.take(6).forEach { w -> SettingRow("🔁", c.wordOf(w.conceptId, w.lang), "${if (w.lang == Lang.YUE) "Cantonese" else "English"}: ${w.recentFull} of last ${w.recent} right", { openWord(w.conceptId) }) }
        }
    }
}

@Composable private fun StatCard(label: String, value: String, modifier: Modifier, sub: String? = null) {
    Card(modifier) { Column(Modifier.padding(12.dp)) { Text(value, fontSize = 24.sp); Text(label, fontSize = 16.sp); sub?.let { Text(it, fontSize = 16.sp, color = CarerInk.copy(alpha = 0.8f)) } } }
}

/** Settings: a short list of pages. Version and build at the top (the owner checks it against the CI build). */
@Composable private fun SettingsHome(c: Ctx, open: (CarerRoute, String?) -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SettingRow("ℹ", "About this app", buildLine(), { open(CarerRoute.CREDITS, null) })
        SettingRow("🙂", c.store.patientName.ifBlank { "Patient profile" }, "Name, photo, handedness, carer", { open(CarerRoute.PROFILE, null) })
        var cl by remember { mutableStateOf(c.store.carerLang) }
        // One state change redraws every carer screen at once; also passed to Android's per-app language (Android 13+), which keeps them in step.
        val setCarerLang = { l: Lang -> cl = l; c.store.carerLang = l; CarerText.lang = l; setAppLocale(ctx, l) }
        SettingRow("🌐", "Carer language", "This screen and the carer menus", below = { ChoiceChips(listOf(Lang.YUE to "中文", Lang.EN to "English"), cl) { setCarerLang(it) } })
        SectionHeader("Settings")
        SettingRow("🗣", "Practice", "Language, written style, Say it options, session length, games", { open(CarerRoute.SET_PRACTICE, null) })
        SettingRow("🔠", "Patient screen", "Text and button size, contrast, start-here bar, tremor, audio only", { open(CarerRoute.SET_PATIENT, null) })
        SettingRow("🔒", "Lock and PIN", CarerText.tr(if (c.store.lockPatient) "Locked to patient mode" else "Not locked") + " · " + CarerText.tr(if (c.store.pin.length == 4) "PIN is on" else "No PIN"), { open(CarerRoute.SET_LOCK, null) })
        SectionHeader("Azure and Claude (optional)")
        val hub = c.online
        val blocked = onlineBlocked(c)
        SettingRow("🎙", "Azure speech checking", if (blocked) "Set a carer PIN first (the Azure key lives here)" else if (!hub.hasAzureKey) "Add your Azure Speech key and region" else if (hub.azureOn) "On: spoken answers are checked by Azure" else "Key saved, switched off", { open(CarerRoute.ONLINE, "azure") })
        SettingRow("🔊", "Natural voices", if (blocked) "Set a carer PIN first (the Azure key lives here)" else if (!hub.hasAzureKey) "Natural Cantonese and English voices: add your Azure key first" else if (hub.ttsOn) "On: natural voices, saved on the phone" else "Off: built-in or phone voice", { open(CarerRoute.ONLINE, "voices") })
        SettingRow("☁", "Claude features", if (blocked) "Set a carer PIN first (the API key lives here)" else if (hub.config.enabled) "On: conversation practice, second opinions, summaries" else "Off: nothing is sent to Claude", { open(CarerRoute.ONLINE, "claude") })
        SectionHeader("Data and help")
        SettingRow("💾", "Data", "Backup, sync, practice log, speech recognition", { open(CarerRoute.SET_DATA, null) })
        SettingRow("❓", "How to use", null, { open(CarerRoute.HELP, null) })
        SettingRow("ℹ", "Credits and licences", null, { open(CarerRoute.CREDITS, null) })
        Spacer(Modifier.height(24.dp))
    }
}

/** Settings > Practice. */
@Composable private fun PracticeSettings(c: Ctx, open: (CarerRoute) -> Unit) {
    var present by remember { mutableStateOf(c.store.carerPresent) }
    var crossLang by remember { mutableStateOf(c.store.crossLanguageCue) }
    var readRoute by remember { mutableStateOf(c.store.readingRoute) }
    var minutes by remember { mutableIntStateOf(c.store.minutes) }
    var lang by remember { mutableStateOf(c.store.lang) }
    var ws by remember { mutableStateOf(c.store.writtenStyle) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SettingRow("🗣", "Main language", "The patient's first language for practice", below = { ChoiceChips(listOf(Lang.YUE to "廣東話", Lang.EN to "English"), lang) { lang = it; c.store.lang = it } })
        SettingRow("✍", "Written Chinese style", "How Cantonese is written on the patient's screens",
            below = { ChoiceChips(listOf(WrittenStyle.STANDARD to "Written Chinese (書面語)", WrittenStyle.CANTONESE to "Written Cantonese (口語)", WrittenStyle.BOTH to "Both"), ws) { ws = it; c.store.writtenStyle = it; srh.core.Written.style = it } })
        SpeechTargetSetting(c, active = ws != WrittenStyle.CANTONESE)
        SettingRow("👥", "Carer present in Say it", "On: you tap Right / Close / Not yet. Off: the patient rates themselves", trailing = { Switch(present, { present = it; c.store.carerPresent = it }) })
        SettingRow("🔁", "Other-language hint in Say it", "Offers the word in the other language as one hint (for a stronger language). Logged as its own hint, so scores stay separate", trailing = { Switch(crossLang, { crossLang = it; c.store.crossLanguageCue = it }) })
        SettingRow("📖", "Reading route in Say it", "For someone who reads better than they name: they read the word aloud first (no voice), and can choose Read it when stuck", trailing = { Switch(readRoute, { readRoute = it; c.store.readingRoute = it }) })
        SettingRow("⏱", "Session length", "$minutes minutes", below = { ChoiceChips(listOf(5, 10, 15, 20, 25, 30).map { it to "$it" }, minutes) { minutes = it; c.store.minutes = it } })
        SettingRow("🧭", "Placement assessment", "Set starting levels and the home layout; repeat monthly", { open(CarerRoute.PLACEMENT) })
        SettingRow("🎮", "Games", "Switch games on or off, see game levels", { open(CarerRoute.GAMES) })
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * "Voice under written Chinese" (srh.core.Written.speechTarget): what the voice says where the written form and the spoken word differ.
 * Owner's decision (E, 2026-12-11): default "Written form". Only used under 書面語 and Both; greyed out, with a note, under 口語.
 * Options are full-width rows (a radio mark, the name, one line of explanation), so nothing is squeezed at large text.
 */
@Composable private fun SpeechTargetSetting(c: Ctx, active: Boolean) {
    val target = srh.core.Written.speechTarget   // Compose state (Ctx.setSpeechTarget): the patient screens follow at once
    val options = listOf(
        srh.core.SpeechTarget.SHOWN to ("Written form" to "Written words are said as written everywhere: 站 zaam6, 吃 hek3"),
        srh.core.SpeechTarget.SPLIT to ("Split by task" to "Naming and repeating say the spoken word (食); reading tasks read the written form"),
        srh.core.SpeechTarget.ALWAYS_SPOKEN to ("Spoken form" to "The voice always says the spoken word, in reading tasks too; written text is only a label"),
    )
    SettingRow("🔊", "Voice under written Chinese", if (active) "What the voice says when the written word differs from the spoken one" else "Only used with Written Chinese (書面語) or Both",
        below = {
            Column(Modifier.fillMaxWidth().alpha(if (active) 1f else 0.45f)) {
                options.forEach { (v, t) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = target == v, enabled = active, role = androidx.compose.ui.semantics.Role.RadioButton) { c.setSpeechTarget(v) }
                        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = target == v, onClick = null, enabled = active)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.first, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(t.second, fontSize = 16.sp)
                        }
                    }
                }
            }
        })
}

/**
 * "How strict is the speech check" (pref "speechstrict", srh.speech.SpeechStrictness). Gentle is the default: a soft or slow word that the
 * recogniser understood counts as right, and a near miss (a sound or tone off) as close, never as wrong.
 */
@Composable private fun SpeechStrictSetting(c: Ctx) {
    val prefs = remember { c.appContext.getSharedPreferences("srh", android.content.Context.MODE_PRIVATE) }
    var level by remember { mutableStateOf(srh.speech.SpeechStrictness.of(prefs.getString("speechstrict", null))) }
    val options = listOf(
        srh.speech.SpeechStrictness.GENTLE to "Soft or slow speech is accepted; a sound or tone off counts as close. Waits up to 15 s to start",
        srh.speech.SpeechStrictness.STANDARD to "Needs a clearer recording; near misses still count as close",
        srh.speech.SpeechStrictness.STRICT to "Clean recording and the exact word only; anything unsure is rated by hand",
    )
    SettingRow("🎙", "How strict is the speech check", "How closely a spoken answer must match to count as right",
        below = {
            Column(Modifier.fillMaxWidth()) {
                options.forEach { (v, t) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = level == v, role = androidx.compose.ui.semantics.Role.RadioButton) { level = v; prefs.edit().putString("speechstrict", v.name).apply() }
                        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = level == v, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(v.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(t, fontSize = 16.sp)
                        }
                    }
                }
            }
        })
}

/** Settings > Patient screen (accessibility). */
@Composable private fun PatientScreenSettings(c: Ctx) {
    var ts by remember { mutableStateOf(c.store.textScale) }; var tl by remember { mutableStateOf(c.store.tileScale) }
    var hc by remember { mutableStateOf(c.store.highContrast) }; var mm by remember { mutableIntStateOf(c.store.matchMax) }
    var tg by remember { mutableIntStateOf(c.store.tapGuardMs) }; var ao by remember { mutableStateOf(c.store.audioOnly) }
    var ab by remember { mutableIntStateOf(c.store.anchorBar) }; var ns by remember { mutableStateOf(c.store.noSpeech) }
    var still by remember { mutableStateOf(!c.store.driftOn) }
    var ding by remember { mutableStateOf(c.store.dingOn) }; var praiseVoice by remember { mutableStateOf(c.store.spokenPraise) }
    val sizes = listOf(1f to "Normal", 1.25f to "Large", 1.5f to "Extra large")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SettingRow("🔠", "Text size", null, below = { ChoiceChips(sizes, ts) { ts = it; c.store.textScale = it } })
        SettingRow("🔳", "Button and tile size", null, below = { ChoiceChips(sizes, tl) { tl = it; c.store.tileScale = it } })
        SettingRow("◐", "High contrast", "Black on white, darker buttons", trailing = { Switch(hc, { hc = it; c.store.highContrast = it }) })
        SettingRow("◀", "Start-here bar (neglect support)", "A bright bar on one edge of every activity, as a place to begin looking", below = { ChoiceChips(listOf(0 to "Off", 1 to "Left edge", 2 to "Right edge"), ab) { ab = it; c.store.anchorBar = it } })
        SettingRow("🤐", "No-speech mode in Say it", "Yes / No questions about each picture instead of naming it", trailing = { Switch(ns, { ns = it; c.store.noSpeech = it }) })
        SettingRow("✋", "Ignore repeat taps", "For tremor or spasticity: a second tap within this time is ignored", below = { ChoiceChips(listOf(0 to "Off", 400 to "Short", 900 to "Long"), tg) { tg = it; c.store.tapGuardMs = it } })
        SettingRow("🔊", "Audio only", "Hides written words in Match and Say it; the word is heard instead (reading difficulty or low vision)", trailing = { Switch(ao, { ao = it; c.store.audioOnly = it }) })
        SettingRow("🖼", "Most pictures at once in Match", "Use 2 for very limited attention or vision", below = { ChoiceChips(listOf(2, 3, 4).map { it to "$it" }, mm) { mm = it; c.store.matchMax = it } })
        SettingRow("🌫", "Still background", "Stops the slow background movement on the patient home", trailing = { Switch(still, { still = it; c.store.driftOn = !it }) })
        SettingRow("🔊", "Sounds: ding on right answers", "A soft, short chime when an answer is right; a quieter tone for nearly; nothing on a miss", trailing = { Switch(ding, { ding = it; c.store.dingOn = it; if (it) c.audio.chime() }) })
        SettingRow("💬", "Spoken praise", "After a right answer the voice says “Well done” (好叻)", trailing = { Switch(praiseVoice, { praiseVoice = it; c.store.spokenPraise = it }) })
        Spacer(Modifier.height(24.dp))
    }
}

/** Settings > Lock and PIN. The PIN is set in a dialog (new + confirm), never saved key by key. */
@Composable private fun LockSettings(c: Ctx) {
    var locked by remember { mutableStateOf(c.store.lockPatient) }
    var hasPin by remember { mutableStateOf(c.store.pin.length == 4) }
    var setPin by remember { mutableStateOf(false) }
    var askRemove by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SettingRow("🔒", "Lock to Patient mode", "Opens straight to the patient's home. Hold the lock to get back here", trailing = { Switch(locked, { locked = it; c.store.lockPatient = it }) })
        SettingRow("🔢", "Carer PIN", if (hasPin) "PIN is on: asked before the carer area opens" else "No PIN. Anyone can open the carer area")
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { setPin = true }, modifier = Modifier.heightIn(min = 52.dp)) { Text(if (hasPin) "Change PIN" else "Set PIN", fontSize = 16.sp) }
            if (hasPin) OutlinedButton(onClick = { askRemove = true }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Remove PIN", fontSize = 16.sp) }
        }
        Text("Forgot the PIN? On the PIN screen, tap Forgot PIN? and hold the button for 10 seconds. That removes the PIN and the lock, deletes the saved Azure and Claude keys and switches online features off; enter the keys again afterwards.", fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp))
        if (locked && !hasPin) Text("With the lock on and no PIN, one long press opens the carer area, and the online settings stay closed. Set a PIN to protect them.", fontSize = 16.sp, modifier = Modifier.padding(16.dp))
    }
    if (setPin) SetPinDialog({ setPin = false }) { p -> c.store.pin = p; hasPin = true }
    if (askRemove) ConfirmDialog("Remove the PIN?", "The carer area will open without a PIN.", "Remove", { askRemove = false }) { c.store.pin = ""; hasPin = false }
}

/** New PIN twice, hidden, number keyboard. Saved only when both match. */
@Composable internal fun SetPinDialog(onClose: () -> Unit, onSet: (String) -> Unit) {
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }
    val mismatch = b.length == 4 && a != b
    AlertDialog(onDismissRequest = onClose, title = { Text("Set a carer PIN") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PinField(a, "New PIN (4 digits)") { a = it }
            PinField(b, "Type it again") { b = it }
            if (mismatch) Text("The two PINs are different.", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        } },
        confirmButton = { TextButton(enabled = a.length == 4 && a == b, onClick = { onSet(a); onClose() }) { Text("Save", fontSize = 16.sp) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", fontSize = 16.sp) } })
}

@Composable internal fun PinField(v: String, label: String, onChange: (String) -> Unit) = OutlinedTextField(v, { onChange(it.filter { ch -> ch.isDigit() }.take(4)) }, label = { Text(label) }, singleLine = true,
    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword))

/** Settings > Data. */
@Composable private fun DataSettings(c: Ctx, open: (CarerRoute) -> Unit) {
    var msg by remember { mutableStateOf<String?>(null) }
    var speechDlg by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SettingRow("💾", "Backup and restore", "Words, photos, voices, settings and log in one file; sync between two phones", { open(CarerRoute.BACKUP) })
        SettingRow("📤", "Share practice log", "Send the log file by email or chat", { msg = if (shareLog(c)) null else "Nothing recorded yet." })
        msg?.let { Text(it, fontSize = 16.sp, modifier = Modifier.padding(16.dp)) }
        SettingRow("🎙", "Speech recognition", com.srh.helper.speech.speechStatusText(com.srh.helper.speech.SpeechService.shared(c.appContext, c.lex).status()), { speechDlg = true })
        if (speechDlg) com.srh.helper.speech.SpeechSetupDialog(c.appContext, c.lex) { speechDlg = false }
        SpeechStrictSetting(c)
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
            listOf(Hand.EITHER to "Either / not sure", Hand.LEFT to "Left hand", Hand.RIGHT to "Right hand").forEach { (h, t) -> FilterChip(hand == h, { hand = h; c.store.hand = h }, { Text(t) }) }
        }
        Text("Languages: set the main language in Settings. Both languages are always available to the patient on the home screen.", fontSize = 16.sp)
    }
}

@Composable private fun CreditsPane() = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    SectionHeader("About this app")
    Text(buildLine(), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    SectionHeader("Credits and licences")
    Text("Pictures: real photos from Open Images (Flickr photographers, CC BY 2.0, cut out on white) the Amazon Berkeley Objects set (CC BY 4.0) and Wikimedia Commons (CC0, CC BY or CC BY-SA); the rest are OpenMoji (CC BY-SA 4.0, openmoji.org) and ARASAAC pictograms (CC BY-NC-SA, non-commercial use only, by Gobierno de Aragón / Sergio Palao). Each picture's photographer is listed in content/LICENSES.tsv. Jyutping: ToJyutping, pycantonese, HKCanCor (CC BY 4.0). English sounds: CMU Pronouncing Dictionary. Placeholder voices: eSpeak NG (GPL). Natural voices (optional): Microsoft Azure neural text-to-speech, made with your own Azure resource and saved on this phone. Full list: content/LICENSES.tsv in the project.", fontSize = 16.sp)
    Text("This is a personal, non-commercial prototype. If it is ever sold, the non-commercial pictures must be replaced.", fontSize = 16.sp)
}

@Composable private fun HelpPane() = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text("Who is using it: the start screen asks Patient, Together or Carer. Lock to Patient mode in Settings skips it. Hold the Carer lock on the patient home to come back here.", fontSize = 16.sp)
    Text("Patient activities: Today (a short mixed session); Words (Match, Say it, Repeat and Phrases, then Read aloud and Build on the next page); Games; People (Together, Photo chat, and Conversation and Describe when Claude features are on); and Say something (the talk board).", fontSize = 16.sp)
    Text("Library: tap a word to add a photo, record your own voice, flag a voice or edit it. Use Group to show one category, starred priority words, your own words, switched-off words, or words with your photo or voice. Each word shows where its voice comes from (Your voice, Natural voice, Phone voice, Robot voice). Your recording is played first.", fontSize = 16.sp)
    Text("Natural voices: Settings > Natural voices. Paste the Azure key and region, press Test, then Download voices now. A word in the Library marked Natural voice plays the downloaded voice.", fontSize = 16.sp)
    Text("PIN: Settings > Lock and PIN. If the PIN is forgotten, tap Forgot PIN? on the PIN screen and hold the button for 10 seconds: the PIN, the lock and the saved online keys are removed, and online features switch off.", fontSize = 16.sp)
    Text("Check-in: 20 words with no hints and no teaching. Repeat every couple of weeks. Probe words are never practised, so a rise there shows real carry-over.", fontSize = 16.sp)
    Text("Everything stays on this phone unless you switch on Azure or Claude features. Back up regularly in Settings > Data.", fontSize = 16.sp)
}

/** Tells Android 13+ which language this app uses (Settings > Apps > Language shows it). The activity handles the change itself, so nothing restarts. */
internal fun setAppLocale(ctx: android.content.Context, l: Lang) {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    val tag = if (l == Lang.YUE) "zh-HK" else "en-GB"
    runCatching { ctx.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales = android.os.LocaleList.forLanguageTags(tag) }
}
