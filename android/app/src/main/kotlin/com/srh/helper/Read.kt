package com.srh.helper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
        .map { if (lang == Lang.YUE) writtenItem(ReadItem(it.id, Lang.YUE, it.yue, it.jyutping.ifBlank { null })) else ReadItem(it.id, Lang.EN, it.english) } + own
}

/** In Standard Written Chinese the person reads the written form (看電視); the spoken Cantonese (睇電視) rides along, and reading either counts. */
private fun writtenItem(spoken: ReadItem): ReadItem {
    val shown = Written.show(spoken.text)
    return if (shown == spoken.text) spoken else ReadItem(spoken.id, Lang.YUE, shown, null, spoken)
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
 * Never marks anything wrong: the unshaded words are just played back. If the phone cannot judge (no speech model yet, or unsure), the person or
 * carer says how it went. [together]: carer-led, ratings logged as carer-rated, and a detail panel (accuracy, speed, pauses) is shown.
 */
@Composable fun ReadScreen(c: Ctx, lang: Lang, together: Boolean, onExit: () -> Unit, requestMic: ((Boolean) -> Unit) -> Unit) {
    val prefs = remember { c.appContext.getSharedPreferences("read", 0) }
    val speech = remember { SpeechService.shared(c.appContext, c.lex) }
    val ready = remember { speech.status() == SpeechStatus.READY }
    val e = remember { ReadEngine(readPool(c, lang), lang, prefs.getInt("level_$lang", 0), 8, (System.nanoTime() % 100000).toInt(), { c.now() }, UUID.randomUUID().toString()) }
    var tick by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("idle") }          // idle, listening, thinking, scored, rate, retry
    var outcome by remember { mutableStateOf<ReadOutcome?>(null) }
    var level by remember { mutableDoubleStateOf(-90.0) }
    fun save() { c.store.append(e.drainLog()); prefs.edit().putInt("level_$lang", e.level).apply() }
    BackHandler { speech.cancel(); e.stop(); save(); onExit() }
    LaunchedEffect(Unit) { speech.warmUp() }
    if (e.finished) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val item = remember(tick) { e.current()!! }
    fun play() = if (item.id.startsWith("g_")) c.audio.play(null, item.text, lang) else c.say(item.id, lang)
    fun next() { save(); outcome = null; phase = "idle"; tick++ }
    fun listen() = requestMic { ok ->
        if (ok) {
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
    key(tick) {
        LaunchedEffect(tick) { play() }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { speech.cancel(); e.stop(); save(); onExit() })
            Dots(e.done, e.total)
            Spacer(Modifier.height(18.dp))
            val len = item.text.length
            Text(marked(item, outcome?.score.takeIf { phase == "scored" }), fontSize = when { len <= 3 -> 64.sp; len <= 8 -> 44.sp; else -> 32.sp }, textAlign = TextAlign.Center, lineHeight = 1.3.em)
            if (lang == Lang.YUE) item.jyutping?.let { Text(it, fontSize = 20.sp, textAlign = TextAlign.Center) }
            // Both: the spoken Cantonese under the written line, with its Jyutping
            if (lang == Lang.YUE && Written.style == WrittenStyle.BOTH) item.spoken?.let { sp ->
                Text(sp.text, fontSize = 24.sp, textAlign = TextAlign.Center, color = Pal.Mute)
                sp.jyutping?.let { Text(it, fontSize = 18.sp, textAlign = TextAlign.Center, color = Pal.Mute) }
            }
            Spacer(Modifier.height(14.dp))
            BigButton(c.uiText("listen", lang), "🔊", soft = true, modifier = Modifier.fillMaxWidth()) { play() }
            Spacer(Modifier.height(12.dp))
            when (phase) {
                "idle" -> if (ready) BigButton(c.uiText("read.go", lang), "🎙️", modifier = Modifier.fillMaxWidth()) { listen() }
                          else {
                              // no speech model on this phone yet: read, then say how it went
                              Text(c.uiText("read.how", lang), fontSize = 24.sp)
                              Spacer(Modifier.height(8.dp)); Rating(c, lang) { r -> e.recordRated(null, r, if (together) InputSource.CARER else InputSource.SELF); next() }
                          }
                "listening" -> {
                    LinearProgressIndicator(progress = { ((level + 70) / 60).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp))
                    Spacer(Modifier.height(12.dp))
                    BigButton(c.uiText("read.done", lang), "⏹", modifier = Modifier.fillMaxWidth()) { speech.stop(); phase = "thinking" }
                }
                "thinking" -> Text("…", fontSize = 40.sp)
                "scored" -> {
                    val s = outcome!!.score!!
                    Text(c.uiText(if (s.accuracy >= 0.9) "praise" else "encourage", lang), fontSize = 34.sp, textAlign = TextAlign.Center)
                    if (together) CarerDetail(outcome!!)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (s.accuracy < 0.9) BigButton(c.uiText("read.again", lang), "🎙️", Modifier.weight(1f), soft = true) { outcome = null; phase = "idle" }  // the last reading is the one that counts
                        BigButton(c.uiText("next", lang), modifier = Modifier.weight(1f)) { e.record(outcome!!, if (together) InputSource.CARER else InputSource.ASR); next() }
                    }
                }
                "rate" -> {
                    Text(c.uiText("read.how", lang), fontSize = 24.sp)
                    if (together && outcome != null) CarerDetail(outcome!!)
                    Spacer(Modifier.height(8.dp))
                    Rating(c, lang) { r -> e.recordRated(outcome, r, if (together) InputSource.CARER else InputSource.SELF); next() }
                }
                "retry" -> {
                    Text(c.uiText("read.again", lang), fontSize = 28.sp)
                    Spacer(Modifier.height(8.dp))
                    BigButton(c.uiText("read.go", lang), "🎙️", modifier = Modifier.fillMaxWidth()) { listen() }
                    Spacer(Modifier.height(8.dp))
                    BigButton(c.uiText("skip", lang), soft = true, modifier = Modifier.fillMaxWidth()) { e.skip(); next() }
                }
            }
        }
    }
}

@Composable private fun Rating(c: Ctx, lang: Lang, pick: (ReadRating) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton(c.uiText("self.got", lang), "😀", Modifier.fillMaxWidth(), soft = true) { pick(ReadRating.EASY) }
        BigButton(c.uiText("self.near", lang), "🙂", Modifier.fillMaxWidth(), soft = true) { pick(ReadRating.OK) }
        BigButton(c.uiText("self.not", lang), "😐", Modifier.fillMaxWidth(), soft = true) { pick(ReadRating.HARD) }
    }
}

/** Carer's panel: numbers and per-character detail. Only shown in the together version. */
@Composable private fun CarerDetail(o: ReadOutcome) {
    val s = o.score; val f = o.fluency
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (s != null) Text("Accuracy ${(s.accuracy * 100).toInt()}%  (read ${s.ok}, slip ${s.slip}, other ${s.sub}, missed ${s.omitted}, extra ${s.insertions})", fontSize = 16.sp)
        o.unitsPerMin?.let { Text("Speed ${it.toInt()} per minute", fontSize = 16.sp) }
        Text("Pauses ${f.pauses} (longest ${f.longestPauseMs / 100 / 10.0} s), started after ${f.onsetMs / 100 / 10.0} s", fontSize = 16.sp)
        Text("Heard: ${o.transcript}  (confidence ${(o.confidence * 100).toInt()}%)", fontSize = 16.sp)
    }
}
