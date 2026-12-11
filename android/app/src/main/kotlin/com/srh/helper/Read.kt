package com.srh.helper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.srh.helper.speech.SpeechService
import com.srh.helper.speech.SpeechStatus
import srh.core.*
import srh.speech.*
import srh.speech.ReadRating as ReadRating
import java.util.UUID

/** Items to read: everyday words and phrases from the bank (spoken Cantonese characters with Jyutping, or English). */
private fun readPool(c: Ctx, lang: Lang): List<ReadItem> {
    val words = c.practiceIds().mapNotNull { c.bank.find(it) }
    val phrases = c.bank.phrases
    val own = c.online.approved().filter { it.lang == lang }.map { ReadItem("g_" + it.text.hashCode().toUInt().toString(16), lang, it.text, if (lang == Lang.YUE) c.suggestJyutping(it.text).ifBlank { null } else null) }
    return (words + phrases).filter { if (lang == Lang.YUE) it.yue.isNotBlank() else it.english.isNotBlank() }
        .map { if (lang == Lang.YUE) writtenItem(c, it) else ReadItem(it.id, Lang.EN, Gloss.strip(it.english)) } + own
}

/**
 * In Standard Written Chinese the person reads the written form (看電視) with its own Jyutping (hon3 din6 si6); the spoken Cantonese (睇電視)
 * rides along, and reading either counts. Read aloud is a reading task: the model voice reads the written text unless the carer chose
 * "Spoken form" (Written.readsWritten, Written.speechTarget).
 */
private fun writtenItem(c: Ctx, b: BankItem): ReadItem {
    val spoken = ReadItem(b.id, Lang.YUE, b.yue, b.jyutping.ifBlank { null })
    val f = c.shownFormOf(b.id, Lang.YUE, reading = true)
    return if (f.text == b.yue) spoken else ReadItem(b.id, Lang.YUE, f.text, f.jyutping, spoken)
}

/** The text with the words that were read well shaded. Nothing is ever marked as wrong. */
private fun marked(item: ReadItem, score: ReadScore?): AnnotatedString = buildAnnotatedString {
    fun good(i: Int) = score?.units?.getOrNull(i)?.status.let { it == UnitStatus.OK || it == UnitStatus.SLIP }
    val shade = SpanStyle(background = Gold.copy(alpha = 0.45f))
    if (score == null) { append(item.text); return@buildAnnotatedString }
    if (item.lang == Lang.YUE) {
        var k = 0
        for (ch in item.text) if (isHan(ch)) { if (good(k++)) withStyle(shade) { append(ch) } else append(ch) } else append(ch)
    } else {
        var k = 0; var last = 0
        for (m in Regex("[A-Za-z]+(?:'[A-Za-z]+)?").findAll(item.text)) {
            append(item.text.substring(last, m.range.first)); val w = m.value
            if (good(k++)) withStyle(shade) { append(w) } else append(w); last = m.range.last + 1
        }
        append(item.text.substring(last))
    }
}

/**
 * Read aloud: a word, phrase or short sentence is shown; the person reads it; the phone listens (offline) and shades the words read well.
 * Never marks anything wrong: the unshaded words are just played back. If the phone cannot judge (no speech model yet, unsure, or the
 * microphone is off), the person or carer says how it went. The model voice is not played first (that would turn reading into repeating):
 * only on Listen, or after a weak reading.
 * [together]: carer-led; the phone's judgement is still logged as ASR (with carerPresent), ratings as carer-rated, and a detail panel is shown.
 */
@Composable fun ReadScreen(c: Ctx, lang: Lang, together: Boolean, onExit: () -> Unit, requestMic: ((Boolean) -> Unit) -> Unit) {
    val prefs = remember { c.appContext.getSharedPreferences("read", 0) }
    val speech = remember { SpeechService.shared(c.appContext, c.lex) }
    val ready = remember { speech.status() == SpeechStatus.READY }
    var micDenied by remember { mutableStateOf(false) }
    val e = remember { ReadEngine(readPool(c, lang), lang, prefs.getInt("level_$lang", 0), 8, (System.nanoTime() % 100000).toInt(), { c.now() }, UUID.randomUUID().toString(), carerPresent = together || c.store.carerPresent) }
    var tick by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("idle") }          // idle, listening, thinking, scored, rate, retry
    var outcome by remember { mutableStateOf<ReadOutcome?>(null) }
    var level by remember { mutableDoubleStateOf(-90.0) }
    QuietOnExit(c)
    fun save() { c.store.append(e.drainLog()); prefs.edit().putInt("level_$lang", e.level).apply() }
    /** Leaving: a reading that was already measured is kept (not thrown away because Stop came before Next). */
    fun stop() {
        speech.cancel(); c.audio.stop()
        val o = outcome
        if (phase == "scored" && o != null) e.record(o, InputSource.ASR)
        e.stop(); save(); onExit()
    }
    BackHandler { stop() }
    LaunchedEffect(Unit) { if (ready) speech.warmUp() }
    if (e.finished) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val item = remember(tick) { e.current()!! }
    // a reading task: under 書面語 the model reads the written text on screen (看電視 hon3 din6 si6)
    fun play() { if (item.id.startsWith("g_")) c.sayText(item.text, lang, reading = true) else c.say(item.id, lang, reading = true) }
    fun next() { save(); outcome = null; phase = "idle"; tick++ }
    // A rating is acknowledged on the item just read (a calm check and "Thank you", about a second) before the next item comes up.
    var noted by remember { mutableStateOf(false) }
    LaunchedEffect(noted) { if (noted) { kotlinx.coroutines.delay(900); noted = false; next() } }
    fun rated(o: ReadOutcome?, r: ReadRating) {
        if (noted) return
        e.recordRated(o, r, if (together) InputSource.CARER else InputSource.SELF); noted = true
        // "I got it" is a right answer (the chime); "Nearly" the softer tone; "Not yet" is silent
        if (r == ReadRating.EASY) c.cheer(lang) else if (r == ReadRating.OK) c.cheer(lang, near = true)
    }
    val rater = if (together) InputSource.CARER else InputSource.SELF
    fun listen() = requestMic { ok ->
        if (!ok) { micDenied = true }
        else {
            c.audio.stop()
            phase = "listening"; level = -90.0
            speech.read(item, object : SpeechService.ReadCallback {
                override fun onLevel(db: Double) { level = db }
                override fun onRead(o: ReadOutcome, clip: srh.speech.Audio) {
                    outcome = o
                    phase = when (o.route) { ReadRoute.SCORED -> "scored"; ReadRoute.SELF_RATE -> "rate"; else -> "retry" }
                    if (o.route == ReadRoute.SCORED && o.score!!.accuracy < 0.9 || o.route == ReadRoute.SELF_RATE) play()
                }
            })
        }
    }
    val canListen = ready && !micDenied
    val micBusy = c.audio.micShut  // playing, or within 300 ms of the end
    key(tick) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { stop() })
            Dots(e.done, e.total)
            Spacer(Modifier.height(12.dp))
            // The text takes the room left and sizes itself to fit (no hidden scrolling): long sentences get smaller type, never under 26 sp.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val len = item.text.length
                val roomy = maxHeight > 260.dp
                val big = when { len <= 3 -> 64; len <= 8 -> 44; len <= 16 -> 34; else -> 28 }.let { if (roomy) it else (it * 0.8f).toInt().coerceAtLeast(26) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(marked(item, outcome?.score.takeIf { phase == "scored" }), fontSize = big.sp, textAlign = TextAlign.Center, lineHeight = 1.3.em, maxLines = 5)
                    if (lang == Lang.YUE) item.jyutping?.let { Text(it, fontSize = 20.sp, textAlign = TextAlign.Center, color = Pal.Mute, maxLines = 2) }
                    // Both, and 書面語 when the voice says the spoken word ("Spoken form"): the spoken Cantonese under the written line, with its Jyutping
                    if (lang == Lang.YUE && Written.showsSpokenLine(reading = true)) item.spoken?.let { sp ->
                        Text(sp.text, fontSize = 22.sp, textAlign = TextAlign.Center, color = Pal.Mute, maxLines = 2)
                        sp.jyutping?.let { Text(it, fontSize = 18.sp, textAlign = TextAlign.Center, color = Pal.Mute, maxLines = 2) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (item.id.startsWith("g_")) SpeakButton(c, lang, c.uiText("listen", lang), Modifier.fillMaxWidth(), compact = true) { play() }
            else ListenButton(c, item.id, lang, Modifier.fillMaxWidth(), compact = true, reading = true)
            Spacer(Modifier.height(10.dp))
            if (micDenied && phase == "idle") Text(c.uiText("mic.off", lang), fontSize = 16.sp, color = Pal.Mute, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
            if (noted) Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                CalmCheck(48.dp); Spacer(Modifier.width(12.dp)); Text(c.uiText("noted", lang), fontSize = 28.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
            else when (phase) {
                "idle" -> if (canListen) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                              BigButton(c.uiText("read.go", lang), "🎙️", modifier = Modifier.fillMaxWidth(), enabled = !micBusy) { listen() }
                              BigButton(c.uiText("skip", lang), soft = true, compact = true, modifier = Modifier.fillMaxWidth()) { e.skip(); next() }
                          }
                          else {
                              // no speech model on this phone, or the microphone is off: read, then say how it went
                              Text(c.uiText("read.how", lang), fontSize = 22.sp)
                              Spacer(Modifier.height(6.dp)); Rating(c, lang) { r -> rated(null, r) }
                          }
                "listening" -> {
                    LinearProgressIndicator(progress = { ((level + 70) / 60).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp))
                    Spacer(Modifier.height(12.dp))
                    BigButton(c.uiText("read.done", lang), "⏹", modifier = Modifier.fillMaxWidth()) { speech.stop(); phase = "thinking" }
                }
                "thinking" -> ReadThinking(c, lang) { speech.cancel(); outcome = null; phase = "rate" }
                "scored" -> {
                    val s = outcome!!.score!!
                    // read well: a clear tick and the chime; nearly: the softer tone; below that, no sound
                    if (s.accuracy >= 0.9) RightMark(c, lang, outcome!!, null, c.uiText("praise", lang), size = 64.dp)
                    else {
                        if (s.accuracy >= 0.6) LaunchedEffect(outcome) { c.cheerOnce(outcome!!, lang, near = true) }
                        Text(c.uiText("encourage", lang), fontSize = 30.sp, textAlign = TextAlign.Center)
                    }
                    if (together) CarerDetail(outcome!!, lang)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (s.accuracy < 0.9) BigButton(c.uiText("read.again", lang), "🎙️", Modifier.weight(1f), soft = true, compact = true, enabled = !micBusy) { outcome = null; phase = "idle" }  // the last reading is the one that counts
                        BigButton(c.uiText("next", lang), modifier = Modifier.weight(1f)) { e.record(outcome!!, InputSource.ASR); next() }
                    }
                }
                "rate" -> {
                    Text(c.uiText("read.how", lang), fontSize = 22.sp)
                    if (together && outcome != null) CarerDetail(outcome!!, lang)
                    Spacer(Modifier.height(6.dp))
                    Rating(c, lang) { r -> rated(outcome, r) }
                }
                "retry" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(c.uiText("read.again", lang), fontSize = 26.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    BigButton(c.uiText("read.go", lang), "🎙️", modifier = Modifier.fillMaxWidth(), enabled = !micBusy) { listen() }
                    BigButton(c.uiText("skip", lang), soft = true, compact = true, modifier = Modifier.fillMaxWidth()) { e.skip(); next() }
                }
            }
        }
    }
}

/** "Checking…" after 4 s, with a way out to rating it yourself. */
@Composable private fun ReadThinking(c: Ctx, lang: Lang, onSkip: () -> Unit) {
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(4000); long = true }
    if (!long) Text("…", fontSize = 40.sp)
    else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(c.uiText("say.checking", lang), fontSize = 24.sp)
        BigButton(c.uiText("skip", lang), modifier = Modifier.fillMaxWidth(), soft = true, compact = true, onClick = onSkip)
    }
}

/** The same three answer buttons as every other rating screen (no faces: words only, one row when they fit, else stacked). */
@Composable private fun Rating(c: Ctx, lang: Lang, pick: (ReadRating) -> Unit) {
    RatingButtons(listOf(RateOption(c.uiText("self.got", lang), primary = true) { pick(ReadRating.EASY) }, RateOption(c.uiText("self.near", lang)) { pick(ReadRating.OK) },
        RateOption(c.uiText("self.not", lang)) { pick(ReadRating.HARD) }))
}

/** Carer's panel: numbers and per-character detail, in the patient's language (it sits on the patient screen). Only shown in the together version. */
@Composable private fun CarerDetail(o: ReadOutcome, lang: Lang) {
    val s = o.score; val f = o.fluency
    val yue = lang == Lang.YUE
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        if (s != null) Text(if (yue) "準確 ${(s.accuracy * 100).toInt()}%（讀啱 ${s.ok}，差少少 ${s.slip}，讀錯字 ${s.sub}，漏咗 ${s.omitted}，多咗 ${s.insertions}）"
            else "Accuracy ${(s.accuracy * 100).toInt()}%  (read ${s.ok}, slip ${s.slip}, other ${s.sub}, missed ${s.omitted}, extra ${s.insertions})", fontSize = 16.sp, maxLines = 2)
        o.unitsPerMin?.let { Text(if (yue) "速度：每分鐘 ${it.toInt()} 個" else "Speed ${it.toInt()} per minute", fontSize = 16.sp) }
        Text(if (yue) "停頓 ${f.pauses} 次（最長 ${f.longestPauseMs / 100 / 10.0} 秒），${f.onsetMs / 100 / 10.0} 秒後開始" else "Pauses ${f.pauses} (longest ${f.longestPauseMs / 100 / 10.0} s), started after ${f.onsetMs / 100 / 10.0} s", fontSize = 16.sp, maxLines = 2)
        Text((if (yue) "聽到：" else "Heard: ") + o.transcript, fontSize = 16.sp, maxLines = 2)
    }
}
