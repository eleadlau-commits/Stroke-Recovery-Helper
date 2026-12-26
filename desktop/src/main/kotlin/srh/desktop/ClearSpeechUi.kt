package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import srh.core.Lang
import srh.desk.ClearSpeech
import srh.desk.Listening
import srh.desk.LogLine

/** 說清楚: two chains a session, word → phrase → sentence (see srh.desk.ClearSpeech). */
@Composable fun ClearSpeechScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    val lines = remember(round) {
        val start = app.store.int("clear.next", 0)
        app.store.set("clear.next", ((start + ClearSpeech.CHAINS_PER_SESSION) % ClearSpeech.chains.size).toString())
        ClearSpeech.session(start)
    }
    var n by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    if (n >= lines.size) { Done(app.store, "說清楚", "完成了，讀得好！", again = { round++ }, back = back); return }
    key(round, n) {
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, lines.size)) {
            ClearLineView(app, lines[n], back, next = { n++ }) { verdict, heard, ms ->
                app.store.append(listOf(LogLine.of("type" to "desk_clear", "at" to System.currentTimeMillis(), "session" to session,
                    "line" to lines[n], "verdict" to verdict, "right" to (verdict == "RIGHT"), "heard" to heard, "ms" to ms)))
            }
        }
    }
}

private enum class CPhase { MODEL, PACE, CHECK, RESULT }

/**
 * One line: heard slowly first; then the characters light one by one, a steady beat, and he says one syllable per light while the
 * app listens. Clear (most syllables heard as written): praise and on. Otherwise the line slowly again and one more paced try; after
 * that it moves on with the line said once more. Never a self-rating, never marked wrong: unclear speech just gets the model again.
 */
@Composable fun ClearLineView(app: App, line: String, back: () -> Unit, next: () -> Unit = {}, log: (String, String?, Long) -> Unit) {
    var phase by remember { mutableStateOf(CPhase.MODEL) }
    var lit by remember { mutableStateOf(-1) }
    var verdict by remember { mutableStateOf<String?>(null) }
    var heard by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableStateOf(0) }
    var marks by remember { mutableStateOf<List<ClearSpeech.Mark>?>(null) }
    val beats = remember(line) { ClearSpeech.beats(line) }
    val started = remember { System.currentTimeMillis() }
    val scope = rememberCoroutineScope()
    val speech = app.speechReady()
    val slow = minOf(app.store.voiceRate, -30)

    suspend fun model() { phase = CPhase.MODEL; lit = -1; app.sound.sayAwait(line, slow); delay(500) }
    fun pace() {
        scope.launch {
            phase = CPhase.PACE; heard = null; marks = null
            val rec = if (speech) async(Dispatchers.IO) {
                app.recorder.record(endSilenceMs = 2500, noSpeechMs = 8000, maxMs = (beats.size * ClearSpeech.BEAT_MS + 5000).toInt())
            } else null
            for (b in beats.indices) { lit = b; delay(ClearSpeech.BEAT_MS) }
            lit = beats.size
            if (rec == null) { phase = CPhase.RESULT; verdict = null; return@launch }
            delay(600)
            val pcm = rec.await()
            phase = CPhase.CHECK
            val text = pcm?.let { p -> kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { app.scorer.recognise(p, Lang.YUE, listOf(line)).text }.getOrNull() } }.orEmpty()
            tries++
            heard = text.ifBlank { null }
            val v = if (text.isBlank()) null else Listening.verdictOf(Listening.readScore(line, text, app.pron))
            verdict = v
            marks = if (text.isBlank()) null else ClearSpeech.marks(line, text, app.pron)
            val toneOff = marks?.count { it == ClearSpeech.Mark.TONE } ?: 0
            when {
                v == "RIGHT" -> { app.sound.chime(); app.sound.say("讀得好清楚！"); phase = CPhase.RESULT; log("RIGHT", heard, System.currentTimeMillis() - started) }
                tries < 2 -> {
                    phase = CPhase.RESULT
                    app.sound.sayAwait(when { toneOff > 0 -> "差唔多。橙色嘅字，聲調再準啲。再聽一次。"; v == "CLOSE" -> "差唔多，再慢慢讀一次。"; else -> "再聽一次，慢慢讀。" }, app.store.voiceRate)
                    delay(1200); model(); pace()
                }
                else -> { phase = CPhase.RESULT; app.sound.say("聽吓：$line", rate = slow); log(v ?: "UNCLEAR", heard, System.currentTimeMillis() - started) }
            }
        }
    }
    LaunchedEffect(line) { model(); pace() }

    Frame(app.store, "說清楚：慢慢讀", back, width = maxOf(app.store.contentWidth, 0.75f)) {
        T(when (phase) {
            CPhase.MODEL -> "先聽，慢慢讀。"
            CPhase.PACE -> "跟着亮起的字，一個字一個字讀。"
            CPhase.CHECK -> "正在聽……"
            CPhase.RESULT -> if (verdict == "RIGHT") "讀得很清楚！" else "聽一聽，下次再慢慢讀。"
        }, 28.sp, FontWeight.Bold, if (phase == CPhase.PACE) Pal.ink else Pal.muted)
        Spacer(Modifier.height(16.dp))
        // One box per character, in rows of eight; the one to say now is dark, those said are soft.
        val cells = line.toList()
        cells.chunked(8).forEachIndexed { r, row ->
            Row {
                row.forEachIndexed { c, ch ->
                    val i = r * 8 + c
                    val beat = beats.indexOf(i)
                    val now = phase == CPhase.PACE && beat == lit
                    val done = beat in 0 until lit && phase == CPhase.PACE
                    val mark = if (phase == CPhase.RESULT && beat >= 0) marks?.getOrNull(beat) else null
                    Box(Modifier.padding(end = 10.dp, bottom = 12.dp).size(if (beat < 0) 40.dp else 84.dp, 96.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (beat < 0) Pal.paper else if (now) Pal.ink else if (done) Pal.soft else Pal.card)
                        .border(if (beat < 0) 0.dp else if (mark != null) 6.dp else 2.dp,
                            when (mark) { ClearSpeech.Mark.CLEAR -> Pal.good; ClearSpeech.Mark.TONE -> Pal.near; else -> Pal.ink }, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) {
                        T("$ch", 56.sp, FontWeight.Bold, if (now) Pal.paper else Pal.ink)
                    }
                }
            }
        }
        heard?.takeIf { phase == CPhase.RESULT }?.let { Spacer(Modifier.height(8.dp)); T("我聽到：「$it」", 24.sp, FontWeight.SemiBold, Pal.muted) }
        if (phase == CPhase.RESULT && marks != null) T("綠框：讀得清楚　橙框：聲調要再準確　黑框：聽不清楚", 20.sp, color = Pal.muted)
        Actions {
            when (phase) {
                CPhase.RESULT -> {
                    Act("再聽一次") { app.sound.say(line, rate = slow) }
                    Act("再讀一次") { tries = 0; verdict = null; scope.launch { model(); pace() } }
                    val go = { if (!speech) log("SELF", null, System.currentTimeMillis() - started); next() }
                    Act("下一句", primary = true) { go() }
                    KeyAction(Key.Spacebar) { go() }
                }
                CPhase.PACE -> if (speech) { Act("讀完了") { app.recorder.stop() } }
                else -> {}
            }
        }
    }
}
