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
import kotlinx.coroutines.delay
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
 * Picture naming with the hint ladder. With a speech check it runs by itself (2026-12-23): the picture and the question, then about
 * three seconds later it listens, with no button to press. Silence brings a hint and another listen; a second silence, or a wrong
 * answer, brings the word itself, said once and calmly (no "唔係呀", no "say it again"): the word comes back later in the session.
 * A broader word ("花" for a rose) is met with "yes, a kind of flower: which one?" and a hint. Without a speech check he says the
 * word and rates it against the model. Eight words a session; the level follows how many came unaided and how quickly.
 */
@Composable fun NamingScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    val level = remember(round) { app.store.level("naming", 2) }
    val session = remember(round) {
        val rng = Rng(System.nanoTime())
        val picks = NamingSession.pick(app.bank, Pack::hasPicture, level, app.store.recentWords.toSet(), 8, rng)
        app.store.recentWords = app.store.recentWords + picks.map { it.id }
        app.sound.prefetch(picks.flatMap { b -> NamingSession.hintsFor(b).map { it.spoken } + b.yue })
        NamingSession(picks.map { NamingSession.item(it) }, app.session()) { System.currentTimeMillis() }
    }
    var step by remember(round) { mutableStateOf(0) }
    val item = session.current
    if (item == null) {
        val next = remember(round) { session.nextLevel(level).also { app.store.setLevel("naming", it) } }
        Done(app.store, "找字", if (next > level) "完成了，做得好！下次會難一點。" else "完成了，做得好！", again = { round++ }, back = back,
            harder = if (next < 3) ({ app.store.setLevel("naming", next + 1) }) else null); return
    }
    key(round, step) {
        CompositionLocalProvider(LocalProgress provides progressText(session.total + 1, session.total + session.left)) {
            NamingItemView(app, session, item, back) { app.store.append(session.drainLog()); step++ }
        }
    }
}

@Composable private fun NamingItemView(app: App, s: NamingSession, item: NamingItem, back: () -> Unit, next: () -> Unit) {
    var phase by remember { mutableStateOf(Phase.ASK) }
    var hint by remember { mutableStateOf<srh.desk.Hint?>(null) }
    var verdict by remember { mutableStateOf<Verdict?>(null) }
    var source by remember { mutableStateOf("self") }
    var heard by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var silences by remember { mutableStateOf(0) }
    var broaderUsed by remember { mutableStateOf(false) }
    var closeUsed by remember { mutableStateOf(false) }
    var hintAsked by remember { mutableStateOf(false) }
    var replayAsked by remember { mutableStateOf(false) }
    var wrongUsed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val speech = app.speechReady()
    val modelShown = hint?.model == true

    val answerLine = answerLine(item)
    // One voice for the whole question: the carer's only when everything this question can say is recorded (2026-12-30).
    DisposableEffect(item) { app.sound.beginGroup(namingSays(item)); onDispose { app.sound.endGroup() } }
    /** [v] null: nothing could be judged (unclear, or no speech check); the answer is said and shown without right or wrong. */
    fun feedback(v: Verdict?, src: String) {
        verdict = v; source = src; phase = Phase.FEEDBACK
        when (v) {
            Verdict.RIGHT -> { app.sound.chime(); app.sound.say(item.spoken) }
            Verdict.CLOSE -> { app.sound.chime(near = true); app.sound.say("差唔多。", then = { app.sound.say(answerLine) }) }
            else -> app.sound.say(answerLine)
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
        // of the recogniser, so the loose setting counts it as right. Words of two or more syllables only: one toneless syllable
        // matches far too much.
        fun bare(jp: String?) = jp.orEmpty().split(' ').map { it.trim().trimEnd { c -> c.isDigit() } }.filter { it.isNotEmpty() }
        val want = bare(item.jyutping); val got = bare(out.jyutping)
        val sameSounds = want.size >= 2 && got.windowed(want.size).any { it == want }
        return when { heardIt || sameSounds || out.targetSim >= 0.8 -> Verdict.RIGHT; out.targetSim >= 0.45 -> Verdict.CLOSE; else -> null }
    }
    /** Nothing to judge by: the answer, said and shown, neither right nor wrong (he cannot rate himself: 2026-12-24). */
    fun rate() = feedback(null, if (speech) "unclear" else "self")
    /** Show and say the next hint, then (with a speech check) listen again. False when the ladder is used up. */
    suspend fun hintThenListen(lead: String = ""): Boolean {
        val h = s.nextHint() ?: return false
        if (h.model) { hint = h; feedback(Verdict.NOT_YET, "asr"); return true }
        hint = h; phase = Phase.ASK
        // Two parts, each said whole, so each can be one recording ("再諗吓。" once for every word).
        if (lead.isNotEmpty()) app.sound.sayAwait(lead, app.store.voiceRate)
        app.sound.sayAwait(h.spoken, app.store.voiceRate)
        delay(800)
        return true
    }
    lateinit var listen: () -> Unit
    listen = {
        scope.launch {
            hintAsked = false; replayAsked = false
            app.sound.stop(); phase = Phase.LISTEN
            // 2.5 s of quiet ends an answer: he pauses mid-word, and a 2 s gap cut him off (2026-12-24 "收音不清楚")
            val pcm = withContext(Dispatchers.IO) { app.recorder.record(endSilenceMs = 2500, noSpeechMs = 10000, maxMs = 15000) }
            if (pcm == null) { message = "用不到咪高峰。請照顧者在「照顧者設定」→「咪高峰」選另一個。"; rate(); return@launch }
            if (hintAsked) { if (hintThenListen()) { if (phase != Phase.FEEDBACK) listen() }; return@launch }
            if (replayAsked) { app.sound.sayAwait(item.question.second, app.store.voiceRate); delay(300); listen(); return@launch }
            phase = Phase.CHECK
            val out = withContext(Dispatchers.IO) { runCatching { app.judge().judge(audioOfPcm16(pcm), Task(item.id, Lang.YUE)) }.getOrNull() }
            heard = out?.transcript; message = null
            if (out == null) { message = "檢查不到。"; rate(); return@launch }
            // what he said for a known word, for his pronunciation record (srh.desk.PronTrack)
            if (out.transcript.isNotBlank()) app.store.append(listOf(srh.desk.LogLine.of("type" to "desk_pron", "at" to System.currentTimeMillis(), "target" to item.spoken, "heard" to out.transcript)))
            val v = when {
                out.route == Route.NO_SPEECH || out.route == Route.RETRY -> null
                out.verdict == Verdict.RIGHT -> Verdict.RIGHT
                else -> loose(out) ?: out.verdict
            }
            val broader = if (v != Verdict.RIGHT && !broaderUsed) srh.desk.Broader.said(item.id, item.spoken, out.transcript) else null
            when {
                v == Verdict.RIGHT -> feedback(v, "asr")
                // Near: say so, give the next hint and let him think again, once (2026-12-24: "系統可以說接近並給予指引").
                v == Verdict.CLOSE && !closeUsed -> {
                    closeUsed = true
                    message = "接近了！再想一想。"
                    if (hintThenListen(NEAR)) { if (phase != Phase.FEEDBACK) listen() } else feedback(Verdict.CLOSE, "asr")
                }
                v == Verdict.CLOSE -> feedback(v, "asr")
                broader != null -> {
                    broaderUsed = true
                    message = "接近了！是一種${broader.written}。是甚麼${broader.written}？"
                    // in the carer's voice, only what was recorded: the general "near" line
                    val lead = if (app.sound.inOwnGroup) NEAR else "接近喇，係一種${broader.spoken}。係乜嘢${broader.spoken}呢？"
                    if (hintThenListen(lead)) { if (phase != Phase.FEEDBACK) listen() } else feedback(Verdict.NOT_YET, "asr")
                }
                out.route == Route.NO_SPEECH || out.route == Route.RETRY -> {
                    silences++
                    // he spoke, but too softly to be sure: say so (on screen), as that is not a wrong answer
                    if (app.recorder.lastPeak in 0.01f..0.05f) message = "聲音有點細，可以大聲一點。"
                    if (silences == 1 && hintThenListen()) { if (phase != Phase.FEEDBACK) listen() } else feedback(Verdict.NOT_YET, "asr")
                }
                v == null -> rate()
                // Not the word: the first time, a hint and another try instead of the answer (2026-12-24: "盡量讓使用者思考再作答").
                // When he said another word of the same everyday group (梨 for 蘋果), the hint says so: he is near.
                !wrongUsed -> {
                    wrongUsed = true
                    val same = sameGroup(app, item.id, out.transcript)
                    message = if (same != null) "接近了，都是${same.first}。再想一想。" else "再想一想。"
                    val lead = if (same != null) (if (app.sound.inOwnGroup) NEAR else "接近喇，都係${same.second}。再諗吓。") else THINK
                    if (hintThenListen(lead)) { if (phase != Phase.FEEDBACK) listen() } else feedback(Verdict.NOT_YET, "asr")
                }
                else -> feedback(Verdict.NOT_YET, "asr")
            }
        }
    }
    // The question is read, and listening starts the moment it ends (2026-12-24: "讀完問題才立即收音"), so the computer's own voice
    // is never recorded as his answer; the replay button pauses listening to read it again.
    LaunchedEffect(Unit) {
        app.sound.sayAwait(item.question.second, app.store.voiceRate)
        if (speech) listen()
    }
    fun replay() { if (phase == Phase.LISTEN) { replayAsked = true; app.recorder.stop() } else app.sound.say(item.question.second) }
    fun finish() { s.answer(verdict ?: Verdict.NOT_YET, source, heard); next() }
    fun askHint() {
        if (phase == Phase.LISTEN) { hintAsked = true; app.recorder.stop(); return }
        scope.launch { if (hintThenListen() && speech && phase != Phase.FEEDBACK) listen() }
    }
    fun model() { app.recorder.stop(); while (hint?.model != true) { val h = s.nextHint() ?: break; hint = h }; feedback(Verdict.NOT_YET, if (speech) "asr" else "self") }

    val showWord = phase == Phase.FEEDBACK || phase == Phase.RATE
    Frame(app.store, "找字：說出名稱", back, width = maxOf(app.store.contentWidth, 0.75f)) {
        Row(verticalAlignment = Alignment.Top) {
            Picture(item.id, 360.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                if (phase == Phase.FEEDBACK) VerdictPanel(verdict, item.shown, heard, source == "asr", gentle = true)
                else if (showWord) {
                    T(item.shown, 56.sp, FontWeight.Bold)
                    T("聽一聽，和你說的一樣嗎？", 26.sp, FontWeight.SemiBold, Pal.muted)
                } else Question(item.question.first, if (item.category == "adjective") "說出樣子，不是物件的名稱。" else null) { replay() }
                Spacer(Modifier.height(10.dp))
                message?.takeIf { phase != Phase.FEEDBACK }?.let { T(it, 26.sp, FontWeight.Bold); Spacer(Modifier.height(6.dp)) }
                hint?.takeIf { !it.model && phase != Phase.FEEDBACK && phase != Phase.RATE }?.let { Note("提示：" + it.shown, 26.sp, bold = true) }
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
                Phase.ASK, Phase.LISTEN -> {
                    Act("提示") { askHint() }; KeyAction(Key.One) { askHint() }
                    Act("聽答案") { model() }; KeyAction(Key.Two) { model() }
                    if (phase == Phase.LISTEN) { Act("說完了", primary = true) { app.recorder.stop() }; KeyAction(Key.Spacebar) { app.recorder.stop() } }
                    else if (speech) { Act("開始說", primary = true) { listen() }; KeyAction(Key.Spacebar) { listen() } }
                    else { Act("我說了", primary = true) { rate() }; KeyAction(Key.Spacebar) { rate() } }
                }
                Phase.CHECK -> {}
                Phase.RATE -> { Act("再聽一次") { app.sound.say(item.spoken) } }
                Phase.FEEDBACK -> {
                    Act("再聽一次") { app.sound.say(item.spoken) }
                    Act("下一個", primary = true) { finish() }
                    KeyAction(Key.Spacebar) { finish() }
                }
            }
        }
    }
}



/**
 * The verdict, in its own coloured panel: green with a tick (right), amber (close), red with a cross (not right). When the speech
 * check heard a different word, it says what it heard and what the word should be, so the correction is explicit.
 */
@Composable internal fun VerdictPanel(v: Verdict?, word: String, heard: String?, checked: Boolean, gentle: Boolean = false) {
    val right = v == Verdict.RIGHT; val close = v == Verdict.CLOSE
    // null: nothing was judged (unclear): the answer alone, in plain colours, never a cross
    val plain = v == null
    val bg = if (!Pal.colours || plain) Pal.soft else if (right) Pal.good else if (close) Pal.near else Pal.bad
    val fg = if (Pal.colours && !plain) Color.White else Pal.ink
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (right) Check(Modifier.size(56.dp), fg) else if (!close && !plain) Cross(Modifier.size(48.dp), fg)
            Spacer(Modifier.width(12.dp))
            T(if (right) "對了！" else if (close) "差不多！" else if (gentle || plain) "答案是：" else "不對。", 40.sp, FontWeight.Bold, fg)
        }
        Spacer(Modifier.height(8.dp))
        if (!right && checked && !heard.isNullOrBlank()) T("我聽到：「${heard.trim().trimEnd('。', '，', '.', ',')}」", 26.sp, FontWeight.SemiBold, fg)
        T(if (right || plain || (gentle && !close)) word else "應該是：$word", 52.sp, FontWeight.Bold, fg)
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

/** A bank word of the same everyday group as [id] said in [transcript] (another fruit for an apple): the group's written and spoken name. */
internal fun sameGroup(app: App, id: String, transcript: String): Pair<String, String>? {
    val target = app.bank.words.firstOrNull { it.id == id } ?: return null
    val g = srh.desk.Sort.groupOf(target) ?: return null
    val t = transcript.trim().trimEnd('。', '？', '！', '，')
    if (t.isEmpty()) return null
    val said = app.bank.words.filter { it.id != id && srh.desk.Sort.groupOf(it) == g && (it.yue == t || (it.yue.length >= 2 && t.contains(it.yue))) }
    return if (said.isEmpty()) null else srh.desk.Sort.groups[g]
}

private const val NEAR = "接近喇，再諗吓。"
private const val THINK = "再諗吓。"

/** The answer in a whole sentence (2026-12-24: "說出，呢個係乜乜，呢個表示乜乜"): an action, a look or a feeling is "表示". */
fun answerLine(item: NamingItem) =
    if (item.category in setOf("action", "adjective", "feeling", "social", "time")) "呢個表示${item.spoken}。" else "呢個係${item.spoken}。"

/** Said in every naming question that needs it, whatever the word. */
val NAMING_SHARED = listOf("差唔多。", NEAR, THINK)

/** Everything one naming question can say: its question, the word, the answer line, its hints, and the shared lines. */
fun namingSays(item: NamingItem): List<String> =
    (listOf(item.question.second, item.spoken, answerLine(item)) + item.hints.filter { !it.model }.map { it.spoken } + NAMING_SHARED).distinct()
