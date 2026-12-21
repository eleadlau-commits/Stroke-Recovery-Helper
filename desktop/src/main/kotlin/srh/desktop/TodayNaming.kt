package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import srh.core.Lang
import srh.core.Task
import srh.core.Verdict
import srh.desk.LogLine
import srh.desk.NamingItem
import srh.desk.NamingSession
import srh.desk.Orientation
import srh.desk.Rng
import srh.speech.Route
import srh.speech.audioOfPcm16

/** The Today board: date, weekday and part of the day, read aloud, then one question. Opens first on every start. */
@Composable fun TodayScreen(app: App, back: () -> Unit) {
    val t = remember { now() }
    val q = remember { Orientation.question(t, Rng(System.nanoTime())) }
    val note = app.store.todayNote
    var asked by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Int?>(null) }
    val started = remember { System.currentTimeMillis() }
    val right = q.options.indexOfFirst { it.correct }
    LaunchedEffect(Unit) {
        val extra = if (note.isNotBlank()) "今日嘅安排：$note。" else ""
        app.sound.say(Orientation.spoken(t) + extra)
    }
    Frame(app.store, "今天", back) {
        val l = Orientation.lines(t)
        T(l[0], 40.sp, FontWeight.Bold)
        T(l[1], 52.sp, FontWeight.Bold)
        T(l[2], 34.sp, FontWeight.SemiBold, Pal.muted)
        if (note.isNotBlank()) { Spacer(Modifier.height(10.dp)); Note("今天的安排：$note", 24.sp) }
        Spacer(Modifier.height(16.dp))
        if (asked) {
            Question(q.prompt) { app.sound.say(q.spoken) }
            Spacer(Modifier.height(12.dp))
            Options(q.options.map { it.shown }, picked, if (picked != null) right else null, height = 60.dp) { i ->
                picked = i
                val ok = q.options[i].correct
                if (ok) app.sound.chime()
                val r = q.options[right]
                app.sound.say(if (ok) "啱喇，係${r.spoken}。" else "係${r.spoken}。")
                app.store.append(listOf(LogLine.of("type" to "desk_today", "at" to System.currentTimeMillis(), "kind" to q.kind,
                    "right" to ok, "chosen" to q.options[i].shown, "tag" to q.options[i].tag, "ms" to (System.currentTimeMillis() - started))))
            }
        }
        Actions {
            Act("再聽一次") { app.sound.say(Orientation.spoken(t)) }
            when {
                !asked -> { Act("問我一題", primary = true) { asked = true; app.sound.say(q.spoken) }; KeyAction(Key.Spacebar) { asked = true; app.sound.say(q.spoken) } }
                picked != null -> { Act("完成", primary = true) { back() }; KeyAction(Key.Spacebar) { back() } }
            }
        }
    }
}

private enum class Phase { ASK, LISTEN, CHECK, RATE, FEEDBACK }

/**
 * Picture naming with the hint ladder. He says the word; with an Azure key the speech check decides, otherwise (or when it cannot
 * tell) he hears the word and says whether his matched. Eight words a session; a word missed comes back once at the end.
 */
@Composable fun NamingScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    val session = remember(round) {
        val rng = Rng(System.nanoTime())
        val level = app.store.level("naming", 2)
        val picks = NamingSession.pick(app.bank, Pack::hasPicture, level, app.store.recentWords.toSet(), 8, rng)
        app.store.recentWords = app.store.recentWords + picks.map { it.id }
        app.sound.prefetch(picks.flatMap { b -> NamingSession.hintsFor(b).map { it.spoken } + b.yue })
        NamingSession(picks.map { NamingSession.item(it) }, app.session()) { System.currentTimeMillis() }
    }
    var step by remember(round) { mutableStateOf(0) }
    val item = session.current
    if (item == null) { Done(app.store, "找字", "完成了，做得好！", again = { round++ }, back = back); return }
    key(round, step) { NamingItemView(app, session, item, back) { app.store.append(session.drainLog()); step++ } }
}

@Composable private fun NamingItemView(app: App, s: NamingSession, item: NamingItem, back: () -> Unit, next: () -> Unit) {
    var phase by remember { mutableStateOf(Phase.ASK) }
    var hint by remember { mutableStateOf<srh.desk.Hint?>(null) }
    var verdict by remember { mutableStateOf<Verdict?>(null) }
    var source by remember { mutableStateOf("self") }
    var heard by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val speech = app.speechReady()
    val modelShown = hint?.model == true

    LaunchedEffect(Unit) { app.sound.say(if (s.total == 0) "呢個係乜嘢？慢慢講，講清楚每個字。" else "呢個係乜嘢？") }

    fun feedback(v: Verdict, src: String) {
        verdict = v; source = src; phase = Phase.FEEDBACK
        when (v) {
            Verdict.RIGHT -> { app.sound.chime(); app.sound.say(item.spoken) }
            Verdict.CLOSE -> { app.sound.chime(near = true); app.sound.say("差唔多。再聽一次：${item.spoken}") }
            else -> app.sound.say("呢個係${item.spoken}。跟住講一次：${item.spoken}")
        }
    }
    fun rate() { phase = Phase.RATE; app.sound.say("聽吓：${item.spoken}。同你講嘅一唔一樣？") }
    fun speak() {
        if (!speech) { rate(); return }
        app.sound.stop(); phase = Phase.LISTEN; message = null
        scope.launch {
            val pcm = withContext(Dispatchers.IO) { app.recorder.record() }
            if (pcm == null) { message = "用不到咪高峰。"; rate(); return@launch }
            phase = Phase.CHECK
            val out = withContext(Dispatchers.IO) { runCatching { app.judge().judge(audioOfPcm16(pcm), Task(item.id, Lang.YUE)) }.getOrNull() }
            heard = out?.transcript
            tries++
            when {
                out == null -> { message = "檢查不到（可能沒有上網）。"; rate() }
                out.route == Route.NO_SPEECH || out.route == Route.RETRY -> if (tries < 2) { phase = Phase.ASK; message = "聽不清楚，請再說一次，大聲一點。"; app.sound.say("聽唔清楚，再講一次，大聲少少。") } else rate()
                out.verdict == null -> rate()
                else -> feedback(out.verdict!!, "asr")
            }
        }
    }
    fun primary() { if (speech) speak() else if (modelShown) { s.answer(Verdict.NOT_YET, "self"); next() } else rate() }
    fun nextHint() { val h = s.nextHint() ?: return; hint = h; message = null; app.sound.say(h.spoken) }
    fun model() { while (hint?.model != true) { val h = s.nextHint() ?: break; hint = h }; hint?.let { app.sound.say("呢個係${it.spoken}。跟住講一次。") } }

    val showWord = phase == Phase.FEEDBACK || phase == Phase.RATE || modelShown
    Frame(app.store, "找字：說出名稱", back) {
        Row(verticalAlignment = Alignment.Top) {
            Picture(item.id, 250.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                if (showWord) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (verdict == Verdict.RIGHT) { Check(Modifier.size(52.dp), animate = true); Spacer(Modifier.width(8.dp)) }
                        T(item.shown, 56.sp, FontWeight.Bold)
                    }
                    T(when (phase) { Phase.FEEDBACK -> when (verdict) { Verdict.RIGHT -> "對了！"; Verdict.CLOSE -> "差不多！再聽一次。"; else -> "跟着說一次。" }
                        Phase.RATE -> "聽一聽，和你說的一樣嗎？"; else -> "跟着說一次。" }, 26.sp, FontWeight.SemiBold, Pal.muted)
                } else Question("這是甚麼？", "慢慢說，說清楚每個字。") { app.sound.say("呢個係乜嘢？") }
                Spacer(Modifier.height(10.dp))
                hint?.takeIf { !it.model && phase == Phase.ASK }?.let { Note("提示：" + it.shown, 26.sp, bold = true) }
                message?.let { Spacer(Modifier.height(6.dp)); T(it, 22.sp, FontWeight.SemiBold, Pal.muted) }
                when (phase) {
                    Phase.LISTEN -> { Spacer(Modifier.height(8.dp)); ListenBadge(app) }
                    Phase.CHECK -> { Spacer(Modifier.height(8.dp)); T("正在檢查……", 28.sp, FontWeight.Bold) }
                    else -> {}
                }
            }
        }
        if (phase == Phase.RATE) {
            Spacer(Modifier.height(14.dp))
            Options(listOf("一樣", "差不多", "不一樣／說不出"), null, null, height = 60.dp) { i ->
                feedback(listOf(Verdict.RIGHT, Verdict.CLOSE, Verdict.NOT_YET)[i], "self")
            }
        }
        Actions {
            when (phase) {
                Phase.ASK -> {
                    if (!modelShown) { Act("提示") { nextHint() }; KeyAction(Key.One) { nextHint() }
                        Act("聽答案") { model() }; KeyAction(Key.Two) { model() } }
                    else { Act("再聽一次") { app.sound.say(item.spoken) } }
                    Act(if (modelShown) "跟着說" else if (speech) "開始說" else "我說了", primary = true) { primary() }
                    KeyAction(Key.Spacebar) { primary() }
                }
                Phase.LISTEN -> { Act("說完了", primary = true) { app.recorder.stop() }; KeyAction(Key.Spacebar) { app.recorder.stop() } }
                Phase.CHECK -> {}
                Phase.RATE -> { Act("再聽一次") { app.sound.say(item.spoken) } }
                Phase.FEEDBACK -> {
                    Act("再聽一次") { app.sound.say(item.spoken) }
                    Act("下一個", primary = true) { s.answer(verdict!!, source, heard); next() }
                    KeyAction(Key.Spacebar) { s.answer(verdict!!, source, heard); next() }
                }
            }
        }
    }
}

/** While recording: a microphone level bar so he can see that he is being heard. */
@Composable private fun ListenBadge(app: App) {
    var lv by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) { while (true) { lv = app.recorder.level; kotlinx.coroutines.delay(60) } }
    Column(Modifier.fillMaxWidth().background(Pal.soft, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(14.dp)) {
        T("正在聽……說完後停一停。", 28.sp, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(14.dp).background(Pal.card, androidx.compose.foundation.shape.RoundedCornerShape(7.dp))) {
            Box(Modifier.fillMaxWidth(lv.coerceIn(0.02f, 1f)).fillMaxHeight().background(Pal.ink, androidx.compose.foundation.shape.RoundedCornerShape(7.dp)))
        }
    }
}
