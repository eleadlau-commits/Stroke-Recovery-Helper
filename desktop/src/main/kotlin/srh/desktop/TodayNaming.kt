package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    if (item == null) { Done(app.store, "找字", "完成了，做得好！", again = { round++ }, back = back,
        harder = if (app.store.level("naming", 2) < 3) ({ app.store.setLevel("naming", app.store.level("naming", 2) + 1) }) else null); return }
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
    /** The first verdict is the one logged; after a correction he can say the word again (up to [RETRIES] times) and be checked again. */
    var first by remember { mutableStateOf<Verdict?>(null) }
    var firstSource by remember { mutableStateOf("self") }
    var retries by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val speech = app.speechReady()
    val modelShown = hint?.model == true

    LaunchedEffect(Unit) { app.sound.say(item.question.second) }

    fun feedback(v: Verdict, src: String) {
        verdict = v; source = src; phase = Phase.FEEDBACK
        if (first == null) { first = v; firstSource = src }
        val again = src == "asr" && retries < RETRIES
        when (v) {
            Verdict.RIGHT -> { app.sound.chime(); app.sound.say((if (retries > 0) "啱喇！" else "") + item.spoken) }
            Verdict.CLOSE -> { app.sound.chime(near = true); app.sound.say("差唔多。應該係：${item.spoken}。" + if (again) "再講一次。" else "") }
            else -> app.sound.say("唔係呀。呢個係${item.spoken}。" + if (again) "跟住再講一次：${item.spoken}" else "跟住講一次：${item.spoken}")
        }
    }
    /**
     * The loose setting (the default) decides most "not sure" cases itself instead of asking him to rate: the word was heard (low
     * confidence) counts as right, a near transcript as close. Unclear audio with nothing recognised still goes to self-rating.
     */
    fun loose(out: srh.speech.SpeechOutcome): Verdict? {
        if (app.store.speechStrict != "loose" || out.transcript.isBlank()) return null
        val heardIt = out.transcript.contains(item.spoken) || out.transcript.contains(item.shown)
        // The same sounds with another tone (耳筒 ji5 tung2 heard as 二筒 ji6 tung2): tones are the least reliable part of his speech and
        // of the recogniser, so the loose setting counts it as right.
        // Words of two or more syllables only: one toneless syllable matches far too much.
        fun bare(jp: String?) = jp.orEmpty().split(' ').map { it.trim().trimEnd { c -> c.isDigit() } }.filter { it.isNotEmpty() }
        val want = bare(item.jyutping); val got = bare(out.jyutping)
        val sameSounds = want.size >= 2 && got.windowed(want.size).any { it == want }
        return when { heardIt || sameSounds || out.targetSim >= 0.8 -> Verdict.RIGHT; out.targetSim >= 0.45 -> Verdict.CLOSE; else -> null }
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
                out.verdict == null -> loose(out)?.let { feedback(it, "asr") } ?: rate()
                out.verdict == Verdict.NOT_YET -> feedback(loose(out) ?: Verdict.NOT_YET, "asr")
                else -> feedback(out.verdict!!, "asr")
            }
        }
    }
    fun retry() { retries++; tries = 0; heard = null; speak() }
    fun finish() { s.answer(first ?: verdict!!, firstSource, heard); next() }
    fun primary() { if (speech) speak() else if (modelShown) { s.answer(Verdict.NOT_YET, "self"); next() } else rate() }
    fun nextHint() { val h = s.nextHint() ?: return; hint = h; message = null; app.sound.say(h.spoken) }
    fun model() { while (hint?.model != true) { val h = s.nextHint() ?: break; hint = h }; hint?.let { app.sound.say("呢個係${it.spoken}。跟住講一次。") } }

    val showWord = phase == Phase.FEEDBACK || phase == Phase.RATE || modelShown
    Frame(app.store, "找字：說出名稱", back) {
        Row(verticalAlignment = Alignment.Top) {
            Picture(item.id, 250.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                if (phase == Phase.FEEDBACK) VerdictPanel(verdict, item.shown, heard, source == "asr")
                else if (showWord) {
                    T(item.shown, 56.sp, FontWeight.Bold)
                    T(if (phase == Phase.RATE) "聽一聽，和你說的一樣嗎？" else "跟着說一次。", 26.sp, FontWeight.SemiBold, Pal.muted)
                } else Question(item.question.first, if (item.category == "adjective") "說出樣子，不是物件的名稱。" else null) { app.sound.say(item.question.second) }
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
                    if (verdict != Verdict.RIGHT && source == "asr" && retries < RETRIES) {
                        Act("下一個") { finish() }
                        Act("再試一次", primary = true) { retry() }
                        KeyAction(Key.Spacebar) { retry() }
                    } else {
                        Act("下一個", primary = true) { finish() }
                        KeyAction(Key.Spacebar) { finish() }
                    }
                }
            }
        }
    }
}

private const val RETRIES = 2

/**
 * The verdict, in its own coloured panel: green with a tick (right), amber (close), red with a cross (not right). When the speech
 * check heard a different word, it says what it heard and what the word should be, so the correction is explicit.
 */
@Composable internal fun VerdictPanel(v: Verdict?, word: String, heard: String?, checked: Boolean) {
    val right = v == Verdict.RIGHT; val close = v == Verdict.CLOSE
    val bg = if (!Pal.colours) Pal.soft else if (right) Pal.good else if (close) Pal.near else Pal.bad
    val fg = if (Pal.colours) Color.White else Pal.ink
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (right) Check(Modifier.size(56.dp), fg) else if (!close) Cross(Modifier.size(48.dp), fg)
            Spacer(Modifier.width(12.dp))
            T(if (right) "對了！" else if (close) "差不多！" else "不對。", 40.sp, FontWeight.Bold, fg)
        }
        Spacer(Modifier.height(8.dp))
        if (!right && checked && !heard.isNullOrBlank()) T("我聽到：「${heard.trim().trimEnd('。', '，', '.', ',')}」", 26.sp, FontWeight.SemiBold, fg)
        T(if (right) word else "應該是：$word", 52.sp, FontWeight.Bold, fg)
    }
}

/** While recording: a microphone level bar so he can see that he is being heard. */
@Composable internal fun ListenBadge(app: App) {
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
