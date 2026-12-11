package com.srh.helper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import srh.analytics.*
import srh.core.*
import srh.online.*
import srh.online.Feature
import java.util.UUID

/** Small cloud mark shown on every patient screen that is using the internet, so it is always clear when something leaves the phone. */
@Composable internal fun CloudMark(lang: Lang) {
    Row(verticalAlignment = Alignment.CenterVertically) { LineIcon("☁", 18.dp, Pal.Mute); Spacer(Modifier.width(4.dp)); Text(if (lang == Lang.YUE) "網上" else "online", fontSize = 16.sp, color = Pal.Mute) }
}

// ------------------------------------------------------------------ Carer: Settings > Azure and voices, Claude features

/** Body text for the carer online pages: 16 sp, as the design asks for all carer text. */
@Composable private fun Para(t: String, modifier: Modifier = Modifier) = Text(t, fontSize = 16.sp, modifier = modifier)

/** A folded explanation ("What is sent?"): the page stays short, the detail is one tap away. */
@Composable internal fun Expander(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = !open }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            LineIcon(if (open) "−" else "➕", 20.dp, CarerInk); Spacer(Modifier.width(8.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        }
        if (open) Column(Modifier.padding(start = 28.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

/** Confirmation before something that cannot be undone. */
@Composable internal fun ConfirmDialog(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) =
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(body, fontSize = 16.sp) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, fontSize = 16.sp) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", fontSize = 16.sp) } })

/** A plain usage meter (not a slider): a bar and the numbers in words. */
@Composable private fun Meter(used: Float, of: Float, text: String) = Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
    LinearProgressIndicator(progress = { if (of <= 0f) 0f else (used / of).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp), color = CarerInk, trackColor = Color(0xFFCDD3DA), drawStopIndicator = {})
    Para(text, Modifier.padding(top = 4.dp))
}

/** A patient-facing sentence for a feature that cannot be used right now (no key, switched off, monthly limit). */
internal fun disabledLine(lang: Lang): String =
    if (lang == Lang.YUE) "網上練習而家用唔到。我哋做其他練習啦。" else "Online practice isn't available right now. Let's do another activity."

/**
 * The Azure page (Settings > Azure and voices). One block at the top: region, key, Test (result right under it). Then the two switches side by side
 * (speech checking, natural voices), then "Download voices now". Explanations are folded behind "What is sent?".
 * [focus]: "azure", "voices" or "claude" scrolls to that section when the page opens.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun OnlinePane(c: Ctx, openGenerate: () -> Unit = {}, focus: String? = null) {
    val scroll = rememberScrollState()
    var voicesY by remember { mutableIntStateOf(-1) }
    var claudeY by remember { mutableIntStateOf(-1) }
    LaunchedEffect(focus, voicesY, claudeY) {
        val y = when (focus) { "voices" -> voicesY; "claude" -> claudeY; else -> 0 }
        if (y > 0) scroll.scrollTo(y)
    }
    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        AzureBlock(c, { voicesY = it })
        Column(Modifier.onGloballyPositioned { claudeY = it.positionInParent().y.toInt() }) { ClaudeSection(c, openGenerate) }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun AzureBlock(c: Ctx, voicesAt: (Int) -> Unit) {
    val hub = c.online
    val scope = rememberCoroutineScope()
    var hasKey by remember { mutableStateOf(hub.hasAzureKey) }
    var keyText by remember { mutableStateOf("") }
    var region by remember { mutableStateOf(hub.azureRegion.ifEmpty { "eastasia" }) }
    var savedRegion by remember { mutableStateOf(hub.azureRegion) }
    var status by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var check by remember(hasKey) { mutableStateOf(hub.azureOn) }
    var voicesOn by remember(hasKey) { mutableStateOf(hub.ttsOn) }   // on by default once a key exists (OnlineHub.ttsOn)
    var askRemove by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val job = hub.voiceJob
    val regionOk = Regex("[a-z0-9]{3,30}").matches(region)
    val texts by produceState<Map<Lang, List<String>>?>(null, c.version, srh.core.Written.speechTarget, srh.core.Written.style) { value = withContext(Dispatchers.Default) { c.voiceTexts() } }
    val plan by produceState<Pair<Int, Int>?>(null, texts, refresh, job.running, hasKey, voicesOn) { value = texts?.let { t -> withContext(Dispatchers.Default) { hub.voicePlan(t) } } }

    SectionHeader("Azure: speech checking and natural voices")
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Para(if (hasKey) "Azure key saved on this phone, encrypted (${hub.azureKeyHint()}). It is not included in backups." else "Optional. Uses your own Microsoft Azure Speech resource (free F0 tier).")
            OutlinedTextField(region, { region = it.trim().lowercase() }, label = { Text("Region, e.g. eastasia") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { if (!regionOk) Text("Lower-case letters and digits only, e.g. eastasia", fontSize = 16.sp) })
            if (hasKey && region != savedRegion && regionOk) OutlinedButton(onClick = { hub.azureRegion = region; savedRegion = region; testOk = false; status = "Region saved. Press Test." }) { Text("Save region", fontSize = 16.sp) }
            if (!hasKey) {
                OutlinedTextField(keyText, { keyText = it }, label = { Text("Paste Azure Speech key (KEY 1)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                    supportingText = { val k = keyText.trim(); Text(when { k.isEmpty() -> "Copy KEY 1 from the resource's Keys and Endpoint page."; k.length < 20 -> "That looks too short for an Azure key (usually 32 or more characters)."; !regionOk -> "Check the region above."; else -> "Ready to save." }, fontSize = 16.sp) })
                Button(enabled = keyText.trim().length >= 20 && regionOk, onClick = {
                    hub.azureRegion = region; savedRegion = region; hub.saveAzureKey(keyText); keyText = ""; hasKey = hub.hasAzureKey; testOk = false
                    status = "Key saved. Press Test to check it."
                    hub.autoDownload { c.voiceTexts() }
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Save key", fontSize = 16.sp) }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy, onClick = { busy = true; status = "Testing…"; scope.launch {
                        val r = withContext(Dispatchers.IO) { hub.azureTest() }; busy = false; status = r; testOk = r.startsWith("Connected") } }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Test", fontSize = 16.sp) }
                    OutlinedButton(onClick = { askRemove = true }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Remove key", fontSize = 16.sp) }
                }
            }
            status?.let { Text(it, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
    if (askRemove) ConfirmDialog("Remove the Azure key?", "Speech checking and new natural voices stop. Voices already saved on the phone keep playing.", "Remove", { askRemove = false }) {
        hub.clearAzureKey(); hasKey = false; testOk = false; status = "Key removed and Azure switched off."
    }
    if (hasKey) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchCard("Check speech with Azure", check, Modifier.weight(1f)) { check = it; hub.azureOn = it }
            SwitchCard("Natural voices", voicesOn, Modifier.weight(1f)) { voicesOn = it; hub.ttsOn = it; refresh++; if (it) texts?.let { t -> hub.autoDownload { t } } }
        }
        Para(when {
            voicesOn && check -> "Spoken answers are checked by Azure, and words play in natural voices once downloaded."
            voicesOn -> "Words play in natural voices once downloaded. Speech is checked on the phone."
            check -> "Spoken answers are checked by Azure. Words play in the phone's own voice."
            else -> "Both off: nothing is sent to Microsoft."
        }, Modifier.padding(horizontal = 4.dp))
        // Download voices: offered here, right under the switches (and highlighted once Test has passed).
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).onGloballyPositioned { voicesAt(it.positionInParent().y.toInt()) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val p = plan
            if (job.running) {
                Para("Downloading voices: ${job.done + job.failed} of ${job.total}")
                LinearProgressIndicator(progress = { if (job.total == 0) 0f else (job.done + job.failed).toFloat() / job.total }, modifier = Modifier.fillMaxWidth().height(8.dp), color = CarerInk, trackColor = Color(0xFFCDD3DA), drawStopIndicator = {})
                Para("About ${OnlineHub.minutesFor(job.total - job.done - job.failed)} min left. You can leave this page; it carries on.")
                if (job.failed > 0) Para("${job.failed} not answered by Azure.")
                OutlinedButton(onClick = { hub.cancelVoiceDownload() }) { Text("Stop download", fontSize = 16.sp) }
            } else if (voicesOn && p != null && p.first > 0) {
                Button(onClick = { texts?.let { hub.startVoiceDownload(it) }; status = null }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Download voices now", fontSize = 16.sp) }
                Para("${p.first} words and sentences to download: about ${"%.1f".format(p.first * 5 / 1000.0)} MB, ${OnlineHub.minutesFor(p.first)} min.")
                if (p.second > 0) Para("${p.second} more fit after the free allowance resets on the 1st.")
                Para(if (hub.metered()) "The phone is on mobile data now." else "The phone is on Wi-Fi now.")
            } else if (voicesOn && p != null) Para("All library words are downloaded in these voices.")
            else if (voicesOn) Para("Counting the words to download…")
            job.message?.takeIf { !job.running }?.let { Para(it) }
        }
        Expander("How do I know a natural voice is playing?") {
            Para("Press Test Cantonese or Test English below: that is the natural voice. In the Library each word shows where its voice comes from: Your voice, Natural voice, Phone voice or Robot voice. Words not downloaded yet use the phone's voice until they are.")
        }
        Expander("What is sent to Microsoft?") {
            Para("Speech checking: each spoken answer in Say it and Read aloud is recorded as a short clip and sent to your Azure resource to be turned into text. The clip is not kept by this app and no names are attached, but the voice itself is sent and cannot be filtered. With no connection, no key or the month's minutes used up, the phone's own offline check is used.")
            Para("Natural voices: only the written word or sentence is sent, never a recording, and never the names in the profile or your own added words (record those yourself in the Library). Each sound is saved on this phone and plays without internet afterwards. Your own recordings always come first.")
            Para("Microsoft's own data terms apply to your Azure resource.")
        }
        if (voicesOn) NaturalVoiceSection(c, texts) { refresh++ }
        if (check) AzureUsage(c)
    } else {
        Expander("How to get an Azure key") {
            Para("1. Sign in at portal.azure.com and create a Speech resource on the Free F0 tier. Region East Asia is closest for Cantonese.")
            Para("2. Open the resource, then Keys and Endpoint. Copy KEY 1 and the Location/Region (for example eastasia).")
            Para("3. Paste them above, press Save key, then Test.")
        }
    }
}

@Composable private fun SwitchCard(title: String, on: Boolean, modifier: Modifier, set: (Boolean) -> Unit) =
    Card(modifier.clickable { set(!on) }) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) { Switch(on, set); Spacer(Modifier.width(8.dp)); Text(if (on) "On" else "Off", fontSize = 16.sp) }
        }
    }

/** Azure speech minutes this month: a plain bar, the limit as chips. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun AzureUsage(c: Ctx) {
    val hub = c.online
    val secs = remember { hub.azureSecondsThisMonth() }
    var budget by remember { mutableIntStateOf(hub.azureBudgetMin) }
    var calls by remember { mutableStateOf(hub.azureCalls()) }
    SectionHeader("Speech checking this month")
    Column(Modifier.padding(horizontal = 4.dp)) {
        Meter(secs / 60f, budget.toFloat(), "${secs / 60} of $budget minutes used. At the limit the phone's offline check takes over; nothing is billed by this app.")
        Para("Stop at (Azure's free tier is 300 minutes a month):", Modifier.padding(top = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(60, 150, 270, 300).forEach { m -> FilterChip(budget == m, { budget = m; hub.azureBudgetMin = m }, { Text("$m min", fontSize = 16.sp) }) }
        }
        if (calls.isNotEmpty()) Expander("Latest clips sent (time and length only)") {
            calls.take(8).forEach { (at, s, ok) -> Para("${java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(at))}  $s s  ${if (ok) "ok" else "not answered"}") }
            TextButton(onClick = { hub.clearAzureCalls(); calls = emptyList() }) { Text("Clear this list", fontSize = 16.sp) }
        }
    }
}

/**
 * Natural voices from Azure neural text-to-speech, using the same Azure key as speech checking.
 * Only written words and sentences are sent. Each sound is saved on the phone once and played offline from then on.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun NaturalVoiceSection(c: Ctx, texts: Map<Lang, List<String>>?, changed: () -> Unit) {
    val hub = c.online
    var rate by remember { mutableIntStateOf(hub.ttsRate) }
    var voices by remember { mutableStateOf(Lang.values().associateWith { hub.ttsVoice(it) }) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var askDelete by remember { mutableStateOf(false) }
    val job = hub.voiceJob
    val used = remember(refresh, job.running) { hub.ttsCharsThisMonth() }
    val mb by produceState(0.0, refresh, job.running) { value = withContext(Dispatchers.IO) { hub.voiceStorageBytes() / 1_000_000.0 } }
    val scope = rememberCoroutineScope()
    SectionHeader("Natural voices")
    Column(Modifier.padding(horizontal = 4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            for (l in Lang.values()) OutlinedButton(enabled = !busy, onClick = { busy = true; status = "Asking Azure…"
                scope.launch { val (f, msg) = withContext(Dispatchers.IO) { hub.testVoice(l) }; busy = false; status = msg; refresh++; if (f != null) c.audio.playAt(f, hub.playbackSpeed()) } }, modifier = Modifier.heightIn(min = 48.dp)) {
                LineIcon("🔊", 20.dp, CarerInk); Spacer(Modifier.width(6.dp)); Text(if (l == Lang.YUE) "Test Cantonese" else "Test English", fontSize = 16.sp) }
        }
        status?.let { Text(it, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp)) }
        for (l in Lang.values()) {
            Para(if (l == Lang.YUE) "Cantonese voice" else "English voice", Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeuralVoice.forLang(l).forEach { v -> FilterChip(voices[l] == v, { hub.setTtsVoice(v); voices = voices + (l to v); refresh++; changed() }, { Text(v.label, fontSize = 16.sp) }) }
            }
        }
        Para("Speaking speed", Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tts.RATES.forEach { r -> FilterChip(rate == r, { rate = r; hub.ttsRate = r; refresh++ }, { Text(when (r) { 0 -> "Normal"; -10 -> "A little slower"; -20 -> "Slower"; else -> "Slow" }, fontSize = 16.sp) }) }
        }
        Expander("About voices and speed") {
            Para("Speed is applied on the phone, so changing it needs no new download. Changing the voice does (the old sounds stay until you delete them). If a single word sounds wrong (a wrong tone is possible on characters with two readings, such as 行 or 長), flag its natural voice in the Library and the phone voice is used for it.")
        }
        var live by remember { mutableStateOf(hub.ttsLive) }
        var wifi by remember { mutableStateOf(hub.ttsWifiOnly) }
        SettingRow("☁", "Download on Wi-Fi only", if (wifi) "On: automatic downloads wait for Wi-Fi (about 5 KB a word)" else "Off: it may also use mobile data", trailing = { Switch(wifi, { wifi = it; hub.ttsWifiOnly = it }) })
        SettingRow("☁", "Fetch missing voices during practice", if (live) "On: a word not downloaded yet is fetched when first played (the online mark shows)" else "Off: only downloaded voices are used during practice", trailing = { Switch(live, { live = it; hub.ttsLive = it }) })
        Meter(used.toFloat(), hub.ttsBudget.toFloat(), "${"%,d".format(used)} of ${"%,d".format(hub.ttsBudget)} characters used this month on this phone.")
        Para("Saved voices: ${"%.1f".format(mb)} MB.")
        Expander("About the free allowance") {
            Para("Azure's Free (F0) tier gives 500,000 characters a month (a Chinese character counts as two) and is free only on that tier; a paid tier charges for extra use. This counter is for this phone only: two phones using the same key share one allowance. At the limit no more voices are fetched until the 1st of next month (UTC).")
        }
        if (mb > 0 && !job.running) TextButton(onClick = { askDelete = true }) { Text("Delete saved voices", fontSize = 16.sp) }
    }
    if (askDelete) ConfirmDialog("Delete saved voices?", "The natural voices saved on this phone are deleted. They can be downloaded again, which uses the free allowance again.", "Delete", { askDelete = false }) {
        hub.deleteVoices(); refresh++; c.version++
    }
}

/** Claude (Anthropic) features: conversation practice, second opinions, sentences, summaries. Separate from Azure. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun ClaudeSection(c: Ctx, openGenerate: () -> Unit) {
    val hub = c.online
    var cfg by remember { mutableStateOf(hub.config) }
    fun update(n: OnlineConfig) { cfg = n; hub.config = n }
    var hasKey by remember { mutableStateOf(hub.hasKey) }
    var keyText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var audit by remember { mutableStateOf(hub.audit()) }
    var callsUsed by remember { mutableIntStateOf(hub.callsThisMonth()) }
    var level by remember { mutableIntStateOf(hub.talkLevel) }
    var summary by remember { mutableStateOf<String?>(null) }
    var askRemove by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shown = listOf(Feature.CONVERSATION, Feature.DESCRIBE, Feature.JUDGE, Feature.GENERATE, Feature.SUMMARY)
    SectionHeader("Claude features (Anthropic)")
    SettingRow("☁", "Claude features", if (cfg.enabled) "On: the features switched on below send text to Claude" else "Off: nothing is sent to Claude. Azure (above) is separate", trailing = { Switch(cfg.enabled, { update(cfg.copy(enabled = it)) }) })
    Column(Modifier.padding(horizontal = 4.dp)) {
        Expander("What is sent to Claude?") {
            Para("Claude features use Claude, an AI model from Anthropic, over the internet, billed to your own Anthropic account. Nothing is sent until you switch a feature on and add your own API key. Each feature says what it sends, and every call is listed at the bottom of this page.")
            Para("Before sending, the app filters out the names in the profile, your own words, phone numbers, e-mails and addresses. That is a filter, not a guarantee: whatever the person says or types in a conversation (a relative's name, for instance) is sent as it is. Photos and voice recordings are never sent to Claude. The offline results always stay the main record.")
        }
        if (hasKey) {
            Para("Key saved on this phone, encrypted (${hub.keyHint()}). It is not included in backups.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                Button(enabled = !busy, onClick = { busy = true; status = "Testing…"; scope.launch { val r = withContext(Dispatchers.IO) { hub.test() }; busy = false; audit = hub.audit(); callsUsed = hub.callsThisMonth()
                    status = when (r) { is Online.Ok -> "Connected."; is Online.Offline -> "No internet connection."; is Online.Failed -> r.message; is Online.Disabled -> r.why } } }) { Text("Test", fontSize = 16.sp) }
                OutlinedButton(onClick = { askRemove = true }) { Text("Remove key", fontSize = 16.sp) }
            }
        } else {
            OutlinedTextField(keyText, { keyText = it }, label = { Text("Paste key (starts with sk-ant-)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(if (keyText.isBlank() || keyText.trim().startsWith("sk-")) "Create a key at console.anthropic.com (separate from a claude.ai subscription). Set a spending limit there." else "An Anthropic key starts with sk-", fontSize = 16.sp) })
            Button(enabled = keyText.trim().startsWith("sk-"), onClick = { hub.saveKey(keyText); keyText = ""; hasKey = hub.hasKey; status = "Key saved. Press Test." }, modifier = Modifier.padding(top = 6.dp)) { Text("Save key", fontSize = 16.sp) }
        }
        status?.let { Text(it, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp)) }
    }
    if (askRemove) ConfirmDialog("Remove the Anthropic key?", "Claude features stop until a key is added again.", "Remove", { askRemove = false }) { hub.clearKey(); hasKey = false; status = "Key removed." }
    SectionHeader("Features")
    Para("Model: Haiku is fastest and cheapest, Sonnet is the best balance (recommended for conversation), Opus is the most capable.", Modifier.padding(horizontal = 4.dp))
    shown.forEach { f ->
        SettingRow(when (f) { Feature.CONVERSATION -> "💬"; Feature.DESCRIBE -> "🖼"; Feature.JUDGE -> "⚖"; Feature.GENERATE -> "✨"; else -> "📝" }, f.title, f.leaves,
            trailing = { Switch(f in cfg.features, { on -> update(cfg.copy(features = if (on) cfg.features + f else cfg.features - f)) }, enabled = cfg.enabled) })
        FlowRow(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Model.values().forEach { m -> FilterChip(cfg.model(f) == m, { update(cfg.copy(models = cfg.models + (f to m))) }, { Text(m.short, fontSize = 16.sp) }) }
        }
    }
    SettingRow("✨", "Fresh practice sentences", "Generate sentences, stories and questions at the right level. You approve each one before it is used", { openGenerate() })
    SectionHeader("Conversation difficulty")
    FlowRow(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1 to "1 Short", 2 to "2 Medium", 3 to "3 Open").forEach { (v, t) -> FilterChip(level == v, { level = v; hub.talkLevel = v }, { Text(t, fontSize = 16.sp) }) }
    }
    SectionHeader("Monthly limit")
    Column(Modifier.padding(horizontal = 4.dp)) {
        Meter(callsUsed.toFloat(), cfg.monthlyCallCap.toFloat(), "$callsUsed of ${cfg.monthlyCallCap} calls used in the last 30 days (Test counts). Claude features stop at the limit.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(100, 300, 600, 1000, 2000).forEach { n -> FilterChip(cfg.monthlyCallCap == n, { update(cfg.copy(monthlyCallCap = n)) }, { Text("$n", fontSize = 16.sp) }) }
        }
    }
    SectionHeader("Plain-language summary of this week")
    Column(Modifier.padding(horizontal = 4.dp)) {
        val why = hub.notReadyReason(Feature.SUMMARY)
        Button(enabled = !busy && why == null, onClick = { busy = true; summary = "Writing…"; scope.launch {
            val lines = withContext(Dispatchers.Default) { val tz = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
                Summary.weekly(Analytics.build(c.log, AnalyticsEnv(c.now(), tz, { id -> c.bank.find(id)?.category ?: "other" }, { id, l -> c.wordOf(id, l) }, c.bank.probes.toSet(), c.practiceIds(), tzAt = { java.util.TimeZone.getDefault().getOffset(it).toLong() }))) }
            val r = withContext(Dispatchers.IO) { SummaryWriter(hub.gateway()).rewrite(lines) }; busy = false; audit = hub.audit(); callsUsed = hub.callsThisMonth()
            summary = when (r) { is Online.Ok -> r.value; is Online.Offline -> "No internet connection."; is Online.Failed -> r.message; is Online.Disabled -> r.why } } }) { Text("Write summary", fontSize = 16.sp) }
        if (why != null) Para(why)
        summary?.let { Para(it, Modifier.padding(top = 8.dp)) }
    }
    SectionHeader("Conversation practice so far (estimate)")
    val ts = remember(c.version) { TalkStats.read(c.log) }
    Para(if (ts.turns == 0) "None yet." else "${ts.turns} turns in ${ts.sessions} conversations. Estimate by the AI partner of how much got across (0 to 3): average ${"%.1f".format(ts.meanMeaning ?: 0.0)}. It is a rough guide, not a measured score, and is not part of the accuracy figures.", Modifier.padding(horizontal = 4.dp))
    SectionHeader("What was sent to Claude (latest first)")
    if (audit.isEmpty()) Para("Nothing has been sent from this phone.", Modifier.padding(horizontal = 4.dp))
    audit.take(30).forEach { e ->
        ListItem(headlineContent = { Text("${java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(e.at))}  ${CarerText.tr(e.feature.title)}", fontSize = 16.sp) },
            supportingContent = { Text("${e.model}, ${e.chars} characters, ${e.outcome}\n“${e.preview}”", fontSize = 16.sp) })
        HorizontalDivider()
    }
    if (audit.isNotEmpty()) TextButton(onClick = { hub.clearAudit(); audit = emptyList() }) { Text("Clear this list", fontSize = 16.sp) }
}

// ------------------------------------------------------------------ Patient: conversation

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun TalkScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val hub = c.online
    var scenario by remember { mutableStateOf<Scenario?>(null) }
    BackHandler { onExit() }
    val s = scenario
    if (s == null) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("back", lang), onExit)
            Text(c.uiText("m.talk", lang), fontSize = 30.sp)
            Spacer(Modifier.height(12.dp))
            // Six topics as 2 x 3 tiles, icon above a label that wraps between words only (fits 360 x 640 dp at large text).
            Scenarios.all.chunked(2).forEach { row ->
                HandRow(10.dp) { row.forEach { sc -> TopicTile(sc.title[lang].orEmpty(), sc.icon, Modifier.weight(1f)) { scenario = sc } } }
                Spacer(Modifier.height(10.dp))
            }
        }
        return
    }
    val e = remember(s) { ConversationEngine(hub.gateway(), s, lang, hub.talkLevel, UUID.randomUUID().toString(), { c.now() }) }
    var line by remember { mutableStateOf(e.opening) }
    var gist by remember { mutableStateOf("") }
    var choices by remember { mutableStateOf(emptyList<String>()) }
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(line) { c.audio.play(null, line, lang) }
    fun send(text: String, source: String) {
        if (busy || text.isBlank()) return
        busy = true; problem = null; typed = ""
        scope.launch {
            val r = withContext(Dispatchers.IO) { e.say(text, source) }
            busy = false; c.store.append(e.drainLog())
            when (r) {
                is Online.Ok -> { line = r.value.reply; gist = r.value.gist; choices = r.value.choices }
                is Online.Offline -> problem = if (lang == Lang.YUE) "冇網絡。我哋做其他練習啦。" else "No internet right now. Let's do another activity."
                is Online.Failed -> problem = if (lang == Lang.YUE) "而家用唔到，試下其他練習。" else "That isn't working right now. Let's try another activity."
                is Online.Disabled -> problem = disabledLine(lang)
            }
        }
    }
    if (e.finished) { DoneScreen(c, lang, onExit); return }
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("stop", lang), { c.store.append(e.drainLog()); onExit() })
        CloudMark(lang)
        Dots(e.turns, 12)
        Spacer(Modifier.height(10.dp))
        LineIcon(s.icon, 44.dp, Pal.Ink)
        Text(line, fontSize = 34.sp, textAlign = TextAlign.Center)
        SpeakButton(c, lang, c.uiText("listen", lang), Modifier) { c.audio.play(null, line, lang) }
        if (c.store.carerPresent && gist.isNotBlank()) Text("Carer: understood as “$gist”", fontSize = 16.sp, color = CarerInk, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.weight(1f))
        if (problem != null) {
            Text(problem!!, fontSize = 22.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            BigButton(c.uiText("back", lang), modifier = Modifier.fillMaxWidth()) { onExit() }
        } else if (busy) {
            Text("…", fontSize = 40.sp)
        } else {
            choices.forEach { ch -> BigButton(ch, soft = true, modifier = Modifier.fillMaxWidth()) { send(ch, "CHOICE") }; Spacer(Modifier.height(8.dp)) }
            OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 26.sp),
                placeholder = { Text(if (lang == Lang.YUE) "打字，或者請人幫你打" else "Type, or ask someone to type for you") })
            Spacer(Modifier.height(8.dp))
            BigButton(if (lang == Lang.YUE) "傳送" else "Send", "➡", modifier = Modifier.fillMaxWidth(), enabled = typed.isNotBlank()) { send(typed, "TYPED") }
        }
    }
}

// ------------------------------------------------------------------ Patient: describe a picture

@Composable fun DescribeScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val hub = c.online
    val items = remember { c.pick(8, lang) }
    val session = remember { UUID.randomUUID().toString() }
    var i by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Description?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    BackHandler { onExit() }
    if (i >= items.size) { DoneScreen(c, lang, onExit); return }
    val id = items[i]
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("stop", lang), onExit)
        CloudMark(lang)
        Dots(i, items.size)
        Pic(c, id, 240.dp)
        Spacer(Modifier.height(8.dp))
        Text(if (lang == Lang.YUE) "講吓呢樣嘢" else "Tell me about this", fontSize = 28.sp, textAlign = TextAlign.Center)
        result?.let { d ->
            Spacer(Modifier.height(8.dp))
            if (d.feedback.isNotBlank()) Text(d.feedback, fontSize = 24.sp, textAlign = TextAlign.Center)
            if (c.store.carerPresent) Text("Carer: ideas expressed ${d.found.size}: " + d.found.joinToString(", "), fontSize = 16.sp, color = CarerInk)
            if (d.prompt.isNotBlank()) Text(d.prompt, fontSize = 22.sp, textAlign = TextAlign.Center)
        }
        problem?.let { Text(it, fontSize = 20.sp, textAlign = TextAlign.Center) }
        Spacer(Modifier.weight(1f))
        if (busy) Text("…", fontSize = 40.sp) else {
            OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 26.sp),
                placeholder = { Text(if (lang == Lang.YUE) "打字，或者請人幫你打" else "Type, or ask someone to type for you") })
            Spacer(Modifier.height(8.dp))
            HandRow(10.dp) {
                BigButton(c.uiText("next", lang), modifier = Modifier.weight(1f), soft = true) {
                    // Moving on without sending is logged too, so the carer can tell skipped pictures from unanswered ones.
                    if (result == null) c.store.append(listOf(Json.write(linkedMapOf("type" to "describe", "session" to session, "picture" to id, "lang" to lang.name, "at" to c.now(), "skipped" to true))))
                    i++; typed = ""; result = null; problem = null }
                BigButton(if (lang == Lang.YUE) "傳送" else "Send", "➡", modifier = Modifier.weight(1f), enabled = typed.isNotBlank()) {
                    val said = typed; busy = true; problem = null
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { DescribeEngine(hub.gateway()).score(c.wordOf(id, Lang.EN), said, lang) }
                        busy = false; typed = ""
                        when (r) {
                            is Online.Ok -> { result = r.value; c.store.append(listOf(Json.write(linkedMapOf("type" to "describe", "session" to session, "picture" to id, "lang" to lang.name, "at" to c.now(), "score" to r.value.score)))) }
                            is Online.Offline -> problem = if (lang == Lang.YUE) "冇網絡。㩒「下一個」繼續。" else "No internet. Tap Next to carry on."
                            is Online.Failed -> problem = if (lang == Lang.YUE) "而家用唔到。㩒「下一個」繼續。" else "That isn't working right now. Tap Next to carry on."
                            is Online.Disabled -> problem = disabledLine(lang)
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Carer note under an unclear spoken answer

/** One advisory line for the carer under the self-rating buttons. Never changes the recorded result; the carer or patient still decides. */
/** [carerPresent]: a carer is with the patient (Together mode or the carer-present setting). */
@Composable fun AdvisoryLine(c: Ctx, conceptId: String, lang: Lang, transcript: String, offline: Result?, carerPresent: Boolean = false) {
    val hub = c.online
    if (!(carerPresent || c.store.carerPresent) || transcript.isBlank()) return
    var text by remember(transcript) { mutableStateOf<String?>(null) }
    LaunchedEffect(transcript) {
        val judge = SemanticJudge(hub.gateway())
        if (offline == null || !judge.worthAsking(offline) || !hub.ready(Feature.JUDGE)) return@LaunchedEffect
        val gloss = c.wordOf(conceptId, Lang.EN) + " / " + c.wordOf(conceptId, Lang.YUE)
        val r = withContext(Dispatchers.IO) { judge.judge(gloss, transcript, lang) }
        if (r is Online.Ok) text = "Online second opinion (advisory): " + when (r.value.meaning) {
            Meaning.SAME -> "same meaning"; Meaning.CLOSE -> "close in meaning"; Meaning.RELATED -> "related word"; Meaning.UNRELATED -> "unrelated"; Meaning.UNSURE -> "unsure" } +
            (r.value.note.takeIf { it.isNotBlank() }?.let { ". $it" } ?: "") + (r.value.suggestion?.let { " Consider \"" + (if (it == Credit.FULL) "I got it" else "Nearly") + "\"." } ?: "")
    }
    text?.let { Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) { LineIcon("☁", 18.dp, CarerInk); Spacer(Modifier.width(4.dp)); Text(it, fontSize = 16.sp, color = CarerInk) } }
}

// ------------------------------------------------------------------ Carer: fresh sentences, stories and questions, with approval

/** Generated text is only a draft. Nothing reaches the patient until the carer taps Use; approved items join the Read aloud list. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun GeneratePane(c: Ctx) {
    val hub = c.online
    var lang by remember { mutableStateOf(c.store.lang) }
    var kind by remember { mutableStateOf(DraftKind.SENTENCE) }
    var level by remember { mutableIntStateOf(hub.talkLevel) }
    var interests by remember { mutableStateOf(hub.interests) }
    var drafts by remember { mutableStateOf(emptyList<Draft>()) }
    var approved by remember { mutableStateOf(hub.approved()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Sends only the level, the interests you type and a few practised words. Nothing the patient said. Items you approve appear in Read aloud.", fontSize = 16.sp, modifier = Modifier.padding(vertical = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(lang == Lang.YUE, { lang = Lang.YUE }, { Text("粵") }); FilterChip(lang == Lang.EN, { lang = Lang.EN }, { Text("EN") })
            DraftKind.values().forEach { k -> FilterChip(kind == k, { kind = k }, { Text(when (k) { DraftKind.SENTENCE -> "Sentences"; DraftKind.STORY -> "Short stories"; DraftKind.QUESTION -> "Questions" }) }) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1 to "Level 1", 2 to "Level 2", 3 to "Level 3").forEach { (v, t) -> FilterChip(level == v, { level = v }, { Text(t) }) } }
        OutlinedTextField(interests, { interests = it; hub.interests = it }, label = { Text("Interests (e.g. cooking, football, grandchildren)") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && hub.ready(Feature.GENERATE), onClick = {
            busy = true; status = "Writing…"
            val words = c.pick(5, lang).map { c.wordOf(it, lang) }
            scope.launch {
                val r = withContext(Dispatchers.IO) { ContentGenerator(hub.gateway()).make(kind, lang, level, interests.split(',', '，', '、').map { it.trim() }.filter { it.isNotEmpty() }, words) }
                busy = false
                when (r) { is Online.Ok -> { drafts = r.value; status = null }; is Online.Offline -> status = "No internet connection."; is Online.Failed -> status = r.message; is Online.Disabled -> status = r.why }
            }
        }, modifier = Modifier.padding(top = 8.dp)) { Text("Generate") }
        hub.notReadyReason(Feature.GENERATE)?.let { Text(it, fontSize = 16.sp) }
        status?.let { Text(it, fontSize = 16.sp) }
        if (drafts.isNotEmpty()) SectionHeader("Drafts: check each one")
        drafts.forEach { d ->
            ListItem(headlineContent = { Text(d.text, fontSize = 18.sp) }, supportingContent = { if (d.lang == Lang.YUE) Text("Check the wording is natural Cantonese.", fontSize = 16.sp) },
                trailingContent = { Row { TextButton({ approved = approved + JhApproved(d); hub.setApproved(approved); drafts = drafts - d }) { Text("Use") }; TextButton({ drafts = drafts - d }) { Text("Discard") } } })
            HorizontalDivider()
        }
        SectionHeader("Approved (${approved.size})")
        approved.forEach { a ->
            ListItem(headlineContent = { Text(a.text, fontSize = 16.sp) }, supportingContent = { Text((if (a.lang == Lang.YUE) "Cantonese" else "English") + " · " + when (a.kind) { "STORY" -> "Short stories"; "QUESTION" -> "Questions"; else -> "Sentences" }, fontSize = 16.sp) },
                trailingContent = { TextButton({ approved = approved - a; hub.setApproved(approved) }) { Text("Remove") } })
            HorizontalDivider()
        }
        Spacer(Modifier.height(24.dp))
    }
}
private fun JhApproved(d: Draft) = OnlineHub.Approved(d.lang, d.kind.name, d.text)


/** Patient topic tile for Talk: line icon above the label; the label wraps only between words. */
@Composable private fun TopicTile(label: String, icon: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 104.dp).clip(RoundedCornerShape(22.dp)).background(Pal.TealSoft).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        LineIcon(icon, 30.dp, Pal.TealDeep)
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Pal.TealDeep, textAlign = TextAlign.Center, lineHeight = 24.sp)
    }
}
