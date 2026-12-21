package srh.desktop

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
        Spacer(Modifier.height(18.dp))
        if (!asked) {
            Btn("再聽一次", "1") { app.sound.say(Orientation.spoken(t)) }
            KeyAction(Key.One) { app.sound.say(Orientation.spoken(t)) }
            Spacer(Modifier.height(10.dp))
            Btn("好，問我一題", "空白鍵", Look.PRIMARY) { asked = true; app.sound.say(q.spoken) }
            KeyAction(Key.Spacebar) { asked = true; app.sound.say(q.spoken) }
        } else {
            T(q.prompt, 30.sp, FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Options(q.options.map { it.shown }, picked, if (picked != null) right else null) { i ->
                picked = i
                val ok = q.options[i].correct
                if (ok) app.sound.chime()
                val r = q.options[right]
                app.sound.say(if (ok) "啱喇，係${r.spoken}。" else "係${r.spoken}。")
                app.store.append(listOf(LogLine.of("type" to "desk_today", "at" to System.currentTimeMillis(), "kind" to q.kind,
                    "right" to ok, "chosen" to q.options[i].shown, "tag" to q.options[i].tag, "ms" to (System.currentTimeMillis() - started))))
            }
            if (picked != null) {
                Btn("完成", "空白鍵", Look.PRIMARY) { back() }
                KeyAction(Key.Spacebar) { back() }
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

    Frame(app.store, "找字：說出名稱", back) {
        Row(verticalAlignment = Alignment.Top) {
            Picture(item.id, 260.dp)
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f)) {
                when {
                    phase == Phase.FEEDBACK || phase == Phase.RATE || modelShown -> {
                        if (verdict == Verdict.RIGHT) Check(Modifier.size(56.dp), animate = true)
                        T(item.shown, 54.sp, FontWeight.Bold)
                        T(when (phase) { Phase.FEEDBACK -> when (verdict) { Verdict.RIGHT -> "對了！"; Verdict.CLOSE -> "差不多！再聽一次。"; else -> "跟着說一次。" }
                            Phase.RATE -> "和你說的一樣嗎？"; else -> "跟着說一次。" }, 26.sp, color = Pal.muted)
                    }
                    else -> { T("這是甚麼？", 40.sp, FontWeight.Bold); T("慢慢說，說清楚每個字。", 22.sp, color = Pal.muted) }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        hint?.takeIf { !it.model && phase == Phase.ASK }?.let { Note(it.shown); Spacer(Modifier.height(10.dp)) }
        message?.let { T(it, 22.sp, color = Pal.muted); Spacer(Modifier.height(8.dp)) }
        when (phase) {
            Phase.ASK -> {
                Btn(if (modelShown) "跟着說一次" else if (speech) "按一下，然後說出來" else "我說了", "空白鍵", Look.PRIMARY) { primary() }
                KeyAction(Key.Spacebar) { primary() }
                Spacer(Modifier.height(10.dp))
                if (!modelShown) {
                    Btn("給我一個提示", "1") { nextHint() }
                    KeyAction(Key.One) { nextHint() }
                    Spacer(Modifier.height(10.dp))
                    Btn("聽答案", "2") { model() }
                    KeyAction(Key.Two) { model() }
                } else {
                    Btn("再聽一次", "1") { app.sound.say(item.spoken) }
                    KeyAction(Key.One) { app.sound.say(item.spoken) }
                }
            }
            Phase.LISTEN -> {
                T("正在聽……說完後停一停。", 28.sp, FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Btn("說完了", "空白鍵", Look.PRIMARY) { app.recorder.stop() }
                KeyAction(Key.Spacebar) { app.recorder.stop() }
            }
            Phase.CHECK -> T("正在檢查……", 28.sp, FontWeight.Bold)
            Phase.RATE -> {
                Options(listOf("一樣", "差不多", "不一樣／說不出"), null, null) { i ->
                    feedback(listOf(Verdict.RIGHT, Verdict.CLOSE, Verdict.NOT_YET)[i], "self")
                }
                Btn("再聽一次", "空白鍵") { app.sound.say(item.spoken) }
                KeyAction(Key.Spacebar) { app.sound.say(item.spoken) }
            }
            Phase.FEEDBACK -> {
                Btn("下一個", "空白鍵", Look.PRIMARY) { s.answer(verdict!!, source, heard); next() }
                KeyAction(Key.Spacebar) { s.answer(verdict!!, source, heard); next() }
                Spacer(Modifier.height(10.dp))
                Btn("再聽一次", "1") { app.sound.say(item.spoken) }
                KeyAction(Key.One) { app.sound.say(item.spoken) }
            }
        }
    }
}
