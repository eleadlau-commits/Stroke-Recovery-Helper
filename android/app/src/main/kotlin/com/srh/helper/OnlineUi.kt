package com.srh.helper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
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
    Row(verticalAlignment = Alignment.CenterVertically) { LineIcon("☁", 18.dp, Pal.Mute); Spacer(Modifier.width(4.dp)); Text(if (lang == Lang.YUE) "網上" else "online", fontSize = 14.sp, color = Pal.Mute) }
}

// ------------------------------------------------------------------ Carer: Settings > Online features

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun OnlinePane(c: Ctx, openGenerate: () -> Unit = {}) {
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
    val scope = rememberCoroutineScope()
    val shown = listOf(Feature.CONVERSATION, Feature.DESCRIBE, Feature.JUDGE, Feature.GENERATE, Feature.SUMMARY)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text("Optional. The app works fully without it.", fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                Text("Online features use Claude, an AI model from Anthropic, over the internet. Nothing is sent until you switch a feature on below and add your own API key. Calls are billed to your own Anthropic account. Each feature says exactly what it sends, and every call is listed at the bottom of this page. Before sending, the app filters out the names in the profile, your own custom words, phone numbers, e-mails and addresses. That is a filter, not a guarantee: whatever the person says or types in a conversation (a relative's name, for instance) is sent as it is. Photos are never sent, and voice recordings are never sent to Claude. Voice clips go anywhere only if you switch on the separate Azure speech section below. The offline results always stay the main record.", fontSize = 13.sp)
            }
        }
        AzureSection(c)
        NaturalVoiceSection(c)
        SettingRow("☁️", "Use online features", if (cfg.enabled) "On" else "Off (nothing is sent)", trailing = { Switch(cfg.enabled, { update(cfg.copy(enabled = it)) }) })
        SectionHeader("Claude features: Anthropic API key")
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (hasKey) {
                Text("Key saved on this phone, encrypted (${hub.keyHint()}). It is not included in backups.", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Button(enabled = !busy, onClick = { busy = true; status = "Testing…"; scope.launch { val r = withContext(Dispatchers.IO) { hub.test() }; busy = false; audit = hub.audit(); callsUsed = hub.callsThisMonth()
                        status = when (r) { is Online.Ok -> "Connected."; is Online.Offline -> "No internet connection."; is Online.Failed -> r.message; is Online.Disabled -> r.why } } }) { Text("Test") }
                    OutlinedButton(onClick = { hub.clearKey(); hasKey = false; status = "Key removed." }) { Text("Remove key") }
                }
            } else {
                OutlinedTextField(keyText, { keyText = it }, label = { Text("Paste key (starts with sk-ant-)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button(enabled = keyText.trim().startsWith("sk-"), onClick = { hub.saveKey(keyText); keyText = ""; hasKey = hub.hasKey; status = "Key saved. Press Test." }, modifier = Modifier.padding(top = 6.dp)) { Text("Save key") }
                Text("Create a key at console.anthropic.com (separate from a claude.ai chat subscription). Set a spending limit there.", fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            status?.let { Text(it, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        }
        SectionHeader("Features")
        Text("Model: Haiku is fastest and cheapest, Sonnet is the best balance (recommended for conversation), Opus is the most capable.", fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        shown.forEach { f ->
            SettingRow(when (f) { Feature.CONVERSATION -> "💬"; Feature.DESCRIBE -> "🖼️"; Feature.JUDGE -> "⚖️"; Feature.GENERATE -> "✨"; else -> "📝" }, f.title, f.leaves,
                trailing = { Switch(f in cfg.features, { on -> update(cfg.copy(features = if (on) cfg.features + f else cfg.features - f)) }, enabled = cfg.enabled) })
            FlowRow(Modifier.padding(start = 56.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Model.values().forEach { m -> FilterChip(cfg.model(f) == m, { update(cfg.copy(models = cfg.models + (f to m))) }, { Text(m.short, fontSize = 13.sp) }) }
            }
        }
        SettingRow("✨", "Fresh practice sentences", "Generate sentences, stories and questions at the right level. You approve each one before it is used", { openGenerate() })
        SectionHeader("Conversation difficulty")
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to "1 Short", 2 to "2 Medium", 3 to "3 Open").forEach { (v, t) -> FilterChip(level == v, { level = v; hub.talkLevel = v }, { Text(t) }) }
        }
        SectionHeader("Limit")
        SettingRow("🔢", "Calls per month: ${cfg.monthlyCallCap}", "Used in the last 30 days: $callsUsed of ${cfg.monthlyCallCap} (the Test button counts). Online features stop at the limit", trailing = {})
        Slider(cfg.monthlyCallCap.toFloat(), { update(cfg.copy(monthlyCallCap = (it / 50).toInt() * 50)) }, valueRange = 50f..2000f, modifier = Modifier.padding(horizontal = 16.dp))
        SectionHeader("Plain-language summary of this week")
        Column(Modifier.padding(horizontal = 16.dp)) {
            Button(enabled = !busy && hub.ready(Feature.SUMMARY), onClick = { busy = true; summary = "Writing…"; scope.launch {
                val lines = withContext(Dispatchers.Default) { val tz = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
                    Summary.weekly(Analytics.build(c.log, AnalyticsEnv(c.now(), tz, { id -> c.bank.find(id)?.category ?: "other" }, { id, l -> c.wordOf(id, l) }, c.bank.probes.toSet(), c.practiceIds()))) }
                val r = withContext(Dispatchers.IO) { SummaryWriter(hub.gateway()).rewrite(lines) }; busy = false; audit = hub.audit(); callsUsed = hub.callsThisMonth()
                summary = when (r) { is Online.Ok -> r.value; is Online.Offline -> "No internet connection."; is Online.Failed -> r.message; is Online.Disabled -> r.why } } }) { Text("Write summary") }
            summary?.let { Text(it, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp)) }
        }
        SectionHeader("Conversation practice so far (estimate)")
        val ts = remember(c.version) { TalkStats.read(c.log) }
        Text(if (ts.turns == 0) "None yet." else "${ts.turns} turns in ${ts.sessions} conversations. Estimate by the AI partner of how much got across (0 to 3): average ${"%.1f".format(ts.meanMeaning ?: 0.0)}. It is a rough guide, not a measured score, and is not part of the accuracy figures.", fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp))
        SectionHeader("What was sent (latest first)")
        if (audit.isEmpty()) Text("Nothing has been sent from this phone.", fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp))
        audit.take(30).forEach { e ->
            ListItem(headlineContent = { Text("${java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(e.at))}  ${e.feature.title}", fontSize = 14.sp) },
                supportingContent = { Text("${e.model}, ${e.chars} characters, ${e.outcome}\n“${e.preview}”", fontSize = 12.sp) })
            HorizontalDivider()
        }
        if (audit.isNotEmpty()) TextButton(onClick = { hub.clearAudit(); audit = emptyList() }) { Text("Clear this list") }
        Spacer(Modifier.height(24.dp))
    }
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
            Scenarios.all.chunked(2).forEach { row ->
                HandRow(10.dp) { row.forEach { sc -> BigButton(sc.title[lang].orEmpty(), sc.icon, Modifier.weight(1f).heightIn(min = 92.dp)) { scenario = sc } } }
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
                is Online.Disabled -> problem = r.why
            }
        }
    }
    if (e.finished) { DoneScreen(c, lang, onExit); return }
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("stop", lang), { c.store.append(e.drainLog()); onExit() })
        CloudMark(lang)
        Dots(e.turns, 12)
        Spacer(Modifier.height(10.dp))
        Text(s.icon, fontSize = 48.sp)
        Text(line, fontSize = 34.sp, textAlign = TextAlign.Center)
        BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.audio.play(null, line, lang) }
        if (c.store.carerPresent && gist.isNotBlank()) Text("Carer: understood as “$gist”", fontSize = 13.sp, color = CarerInk, modifier = Modifier.padding(top = 6.dp))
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
            BigButton(if (lang == Lang.YUE) "傳送" else "Send", "➡️", modifier = Modifier.fillMaxWidth(), enabled = typed.isNotBlank()) { send(typed, "TYPED") }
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
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("stop", lang), onExit)
        CloudMark(lang)
        Dots(i, items.size)
        Pic(c, id, 240.dp)
        Spacer(Modifier.height(8.dp))
        Text(if (lang == Lang.YUE) "講多啲關於呢樣嘢" else "Tell me about this", fontSize = 28.sp, textAlign = TextAlign.Center)
        result?.let { d ->
            Spacer(Modifier.height(8.dp))
            if (d.feedback.isNotBlank()) Text(d.feedback, fontSize = 24.sp, textAlign = TextAlign.Center)
            if (c.store.carerPresent) Text("Carer: ideas expressed ${d.found.size}: " + d.found.joinToString(", "), fontSize = 13.sp, color = CarerInk)
            if (d.prompt.isNotBlank()) Text(d.prompt, fontSize = 22.sp, textAlign = TextAlign.Center)
        }
        problem?.let { Text(it, fontSize = 20.sp, textAlign = TextAlign.Center) }
        Spacer(Modifier.weight(1f))
        if (busy) Text("…", fontSize = 40.sp) else {
            OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 26.sp),
                placeholder = { Text(if (lang == Lang.YUE) "打字，或者請人幫你打" else "Type, or ask someone to type for you") })
            Spacer(Modifier.height(8.dp))
            HandRow(10.dp) {
                BigButton(c.uiText("next", lang), modifier = Modifier.weight(1f), soft = true) { i++; typed = ""; result = null; problem = null }
                BigButton(if (lang == Lang.YUE) "傳送" else "Send", "➡️", modifier = Modifier.weight(1f), enabled = typed.isNotBlank()) {
                    val said = typed; busy = true; problem = null
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { DescribeEngine(hub.gateway()).score(c.wordOf(id, Lang.EN), said, lang) }
                        busy = false; typed = ""
                        when (r) {
                            is Online.Ok -> { result = r.value; c.store.append(listOf(Json.write(linkedMapOf("type" to "describe", "session" to session, "picture" to id, "lang" to lang.name, "at" to c.now(), "score" to r.value.score)))) }
                            is Online.Offline -> problem = if (lang == Lang.YUE) "冇網絡。㩒「下一個」繼續。" else "No internet. Tap Next to carry on."
                            is Online.Failed -> problem = if (lang == Lang.YUE) "而家用唔到。㩒「下一個」繼續。" else "That isn't working right now. Tap Next to carry on."
                            is Online.Disabled -> problem = r.why
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Carer note under an unclear spoken answer

/** One advisory line for the carer under the self-rating buttons. Never changes the recorded result; the carer or patient still decides. */
@Composable fun AdvisoryLine(c: Ctx, conceptId: String, lang: Lang, transcript: String, offline: Result?) {
    val hub = c.online
    if (!c.store.carerPresent || transcript.isBlank()) return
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
    text?.let { Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) { LineIcon("☁", 16.dp, CarerInk); Spacer(Modifier.width(4.dp)); Text(it, fontSize = 13.sp, color = CarerInk) } }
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
        Text("Sends only the level, the interests you type and a few practised words. Nothing the patient said. Items you approve appear in Read aloud.", fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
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
        if (!hub.ready(Feature.GENERATE)) Text("Switch on Online features and \"Fresh sentences and questions\", add a key and connect to the internet.", fontSize = 12.sp)
        status?.let { Text(it, fontSize = 13.sp) }
        if (drafts.isNotEmpty()) SectionHeader("Drafts: check each one")
        drafts.forEach { d ->
            ListItem(headlineContent = { Text(d.text, fontSize = 18.sp) }, supportingContent = { if (d.lang == Lang.YUE) Text("Check the wording is natural Cantonese.", fontSize = 12.sp) },
                trailingContent = { Row { TextButton({ approved = approved + JhApproved(d); hub.setApproved(approved); drafts = drafts - d }) { Text("Use") }; TextButton({ drafts = drafts - d }) { Text("Discard") } } })
            HorizontalDivider()
        }
        SectionHeader("Approved (${approved.size})")
        approved.forEach { a ->
            ListItem(headlineContent = { Text(a.text, fontSize = 16.sp) }, supportingContent = { Text((if (a.lang == Lang.YUE) "Cantonese" else "English") + ", " + a.kind.lowercase(), fontSize = 12.sp) },
                trailingContent = { TextButton({ approved = approved - a; hub.setApproved(approved) }) { Text("Remove") } })
            HorizontalDivider()
        }
        Spacer(Modifier.height(24.dp))
    }
}
private fun JhApproved(d: Draft) = OnlineHub.Approved(d.lang, d.kind.name, d.text)

/** Carer: Microsoft Azure Speech, the optional online recogniser for Say it and Read aloud (Cantonese zh-HK, English en-GB). */
@Composable private fun AzureSection(c: Ctx) {
    val hub = c.online
    var on by remember { mutableStateOf(hub.azureOn) }
    var hasKey by remember { mutableStateOf(hub.hasAzureKey) }
    var keyText by remember { mutableStateOf("") }
    var region by remember { mutableStateOf(hub.azureRegion.ifEmpty { "eastasia" }) }
    var secs by remember { mutableIntStateOf(hub.azureSecondsThisMonth()) }
    var budget by remember { mutableIntStateOf(hub.azureBudgetMin) }
    var calls by remember { mutableStateOf(hub.azureCalls()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    SectionHeader("Azure speech checking: Microsoft key (voice clips are sent)")
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text("Optional, and separate from the Claude features above. When on, each spoken answer in Say it and Read aloud is recorded as a short audio clip and sent to Microsoft Azure Speech to be turned into text, using your own Azure resource. The clip is not kept by this app, and no names or other details are attached, but the voice itself is what is sent, and it cannot be filtered. Microsoft's own data terms apply to your resource. The text then goes through the same offline check as before. With no connection, no key, or the month's free hours used up, the phone uses its own offline speech check (or the person rates their own answer).", fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        if (hasKey) {
            Text("Key saved on this phone, encrypted (${hub.azureKeyHint()}), region $region. It is not included in backups.", fontSize = 13.sp)
            SettingRow("🎙️", "Use Azure for speech", if (on) "On: voice clips are sent to Azure" else "Off (nothing is sent)", trailing = { Switch(on, { on = it; hub.azureOn = it }) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                Button(enabled = !busy, onClick = { busy = true; status = "Testing…"; scope.launch { val r = withContext(Dispatchers.IO) { hub.azureTest() }; busy = false; secs = hub.azureSecondsThisMonth(); calls = hub.azureCalls(); status = r } }) { Text("Test") }
                OutlinedButton(onClick = { hub.clearAzureKey(); hasKey = false; on = false; status = "Key removed and Azure switched off." }) { Text("Remove key") }
            }
            Text("Free hours used this month: ${secs / 60} min of ${budget} min allowed here (Azure's free tier is 300 min). At the limit the phone switches to the offline check by itself; nothing is billed by this app.", fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            Slider(budget.toFloat(), { budget = (it / 10).toInt() * 10; hub.azureBudgetMin = budget }, valueRange = 10f..300f)
        } else {
            OutlinedTextField(region, { region = it.trim().lowercase() }, label = { Text("Region, e.g. eastasia") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(keyText, { keyText = it }, label = { Text("Paste Azure Speech key (KEY 1)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            Button(enabled = keyText.trim().length >= 20 && Regex("[a-z0-9]{3,30}").matches(region), onClick = { hub.azureRegion = region; hub.saveAzureKey(keyText); keyText = ""; hasKey = hub.hasAzureKey; status = "Saved. Natural voices are downloading in the background; switch on speech checking below if you want it."; hub.autoDownload { c.voiceTexts() } }, modifier = Modifier.padding(top = 6.dp)) { Text("Save key") }
            Text("Make a Speech resource in the Azure portal on the Free F0 tier (region East Asia is closest for Cantonese), then copy KEY 1 and the region from its Keys and Endpoint page.", fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
        status?.let { Text(it, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        if (calls.isNotEmpty()) {
            Text("Latest clips sent (time and length only):", fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            calls.take(8).forEach { (at, s, ok) -> Text("${java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(at))}  ${s} s  ${if (ok) "ok" else "not answered"}", fontSize = 12.sp) }
            TextButton(onClick = { hub.clearAzureCalls(); calls = emptyList() }) { Text("Clear this list") }
        }
    }
}

/**
 * Carer: natural voices from Azure neural text-to-speech, using the same Azure key as speech checking.
 * Only written words and sentences are sent. Each sound is saved on the phone once and played offline from then on.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun NaturalVoiceSection(c: Ctx) {
    val hub = c.online
    var on by remember { mutableStateOf(hub.ttsOn) }
    var rate by remember { mutableIntStateOf(hub.ttsRate) }
    var voices by remember { mutableStateOf(Lang.values().associateWith { hub.ttsVoice(it) }) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val job = hub.voiceJob
    val texts = remember(c.version) { c.voiceTexts() }
    val plan = remember(refresh, voices, rate, job.running) { hub.voicePlan(texts) }
    val used = remember(refresh, job.running) { hub.ttsCharsThisMonth() }
    val mb = remember(refresh, job.running) { hub.voiceStorageBytes() / 1_000_000.0 }
    val scope = rememberCoroutineScope()
    SectionHeader("Natural voices: Microsoft Azure (text is sent, never voice)")
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text("Replaces the robotic built-in voice with natural Hong Kong Cantonese and British English voices from your own Azure Speech resource (the same key as above). " +
            "Only the written word or sentence is sent to Microsoft, never any recording or voice, and never the names in the profile or your own added words (record those in your own voice in My words). " +
            "Each sound is saved on this phone and plays without internet from then on. Your own recordings always come first. " +
            "Anything not downloaded uses the phone's own voice, unless you switch on fetching during practice below.", fontSize = 16.sp)
        if (!hub.hasAzureKey) { Text("Add the Azure key and region above first.", fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp)); return@Column }
        SettingRow("🔊", "Use natural voices", if (on) "On: words are sent as text to Azure to make the voice" else "Off (nothing is sent)", trailing = { Switch(on, { on = it; hub.ttsOn = it; refresh++; if (it) hub.autoDownload { texts } }) })
        var live by remember { mutableStateOf(hub.ttsLive) }
        var wifi by remember { mutableStateOf(hub.ttsWifiOnly) }
        if (on) SettingRow("☁", "Download automatically on Wi-Fi only", if (wifi) "On: the library downloads by itself only on Wi-Fi (about 5 KB a word)" else "Off: it may also use mobile data", trailing = { Switch(wifi, { wifi = it; hub.ttsWifiOnly = it }) })
        if (on) SettingRow("☁", "Fetch missing voices during practice", if (live) "On: a word not downloaded yet is fetched when first played (the online mark shows); the phone voice speaks if it takes over 2 s" else "Off: only downloaded voices are used during practice (others use the phone or built-in voice)", trailing = { Switch(live, { live = it; hub.ttsLive = it }) })
        for (l in Lang.values()) {
            Text(if (l == Lang.YUE) "Cantonese voice" else "English voice", fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeuralVoice.forLang(l).forEach { v -> FilterChip(voices[l] == v, { hub.setTtsVoice(v); voices = voices + (l to v); refresh++ }, { Text(v.label) }) }
            }
        }
        Text("Speaking speed", fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tts.RATES.forEach { r -> FilterChip(rate == r, { rate = r; hub.ttsRate = r; refresh++ }, { Text(when (r) { 0 -> "Normal"; -10 -> "A little slower"; -20 -> "Slower"; else -> "Slow" }) }) }
        }
        Text("Speed is applied on the phone, so changing it needs no new download. Changing the voice does (the old sounds stay until you delete them). If a single word sounds wrong (a wrong tone is possible on characters with two readings, such as 行 or 長), flag its natural voice in My words and the phone voice is used for it.", fontSize = 16.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            for (l in Lang.values()) OutlinedButton(enabled = !busy, onClick = { busy = true; status = "Asking Azure…"
                scope.launch { val (f, msg) = withContext(Dispatchers.IO) { hub.testVoice(l) }; busy = false; status = msg; refresh++; if (f != null) c.audio.playAt(f, hub.playbackSpeed()) } }) { Text(if (l == Lang.YUE) "Test Cantonese" else "Test English") }
        }
        Spacer(Modifier.height(8.dp))
        val (now, later) = plan
        Text(if (now + later == 0) "All ${texts.values.sumOf { it.size }} library words and sentences are downloaded in these voices." else
            "$now clips to download now (both languages), about ${"%.1f".format(now * 5 / 1000.0)} MB and ${OnlineHub.minutesFor(now)} min" + (if (later > 0) ", $later more next month (free allowance)" else "") + ". " +
            (if (hub.metered()) "The phone is on mobile data now." else "The phone is on Wi-Fi now."), fontSize = 16.sp)
        if (job.running) {
            LinearProgressIndicator(progress = { if (job.total == 0) 0f else (job.done + job.failed).toFloat() / job.total }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            Text("${job.done + job.failed} of ${job.total}, about ${OnlineHub.minutesFor(job.total - job.done - job.failed)} min left" + if (job.failed > 0) " (${job.failed} not answered)" else "", fontSize = 16.sp)
            OutlinedButton(onClick = { hub.cancelVoiceDownload() }) { Text("Stop download") }
        } else {
            Button(enabled = on && now > 0, onClick = { hub.startVoiceDownload(texts); status = null }, modifier = Modifier.padding(top = 4.dp)) { Text("Download voices") }
            if (!on && now > 0) Text("Switch on natural voices to download.", fontSize = 16.sp)
            job.message?.let { Text(it, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
        }
        Text("Used this month on this phone: ${"%,d".format(used)} of ${"%,d".format(hub.ttsBudget)} characters allowed here. Azure's Free (F0) tier gives 500,000 a month (a Chinese character counts as two) and is free only on that tier; a paid tier charges for extra use. " +
            "This counter is for this phone only: two phones using the same key share one allowance. At the limit no more voices are fetched until the 1st of next month (UTC). Saved voices: ${"%.1f".format(mb)} MB.", fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
        if (mb > 0 && !job.running) TextButton(onClick = { hub.deleteVoices(); refresh++; c.version++ }) { Text("Delete saved voices") }
        status?.let { Text(it, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
    }
}
