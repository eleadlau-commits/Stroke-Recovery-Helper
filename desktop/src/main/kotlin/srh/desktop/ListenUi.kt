package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import srh.core.Lang
import srh.core.Verdict
import srh.desk.Build
import srh.desk.Genre
import srh.desk.LISTEN_MAX_LEVEL
import srh.desk.LQuestion
import srh.desk.Listening
import srh.desk.LogLine
import srh.desk.NamingSession
import srh.desk.Passage
import srh.desk.Rng
import srh.desk.SayTask
import java.io.File
import kotlin.coroutines.resume

// "聽新聞和經文": listen to a short news item, Bible passage or sermon read slowly, sentence by sentence with the sentence shown large,
// then answer questions one at a time, rebuild a sentence from its chunks, and say a key word or read a sentence aloud.
// Logic and content: core srh.desk.Listening (docs/desktop.md).

// ---- Settings and the carer's own texts (kept with the other settings, on this computer only) ----

var Store.listenLevel: Int get() = level("listen", 1).coerceIn(1, LISTEN_MAX_LEVEL); set(v) = setLevel("listen", v)
/** Voice speed for listening, Azure prosody %: slower than the rest of the app by default. */
var Store.listenRate: Int get() = int("listen.rate", -20); set(v) = set("listen.rate", v.toString())
/** Silence between sentences, ms. */
var Store.listenPause: Int get() = int("listen.pause", 1500); set(v) = set("listen.pause", v.toString())
/** "show": the sentence is shown while it is read; "after": once the passage has been heard; "hide": listening only. */
var Store.listenText: String get() = get("listen.text", "show"); set(v) = set("listen.text", v)
var Store.listenRecent: List<String> get() = get("listen.recent").split(',').filter { it.isNotBlank() }; set(v) = set("listen.recent", v.takeLast(20).joinToString(","))

private fun Store.textsDir() = File(dir, "texts").apply { mkdirs() }
/** The carer's texts: one file each, the title on the first line. */
fun Store.carerTexts(vocab: List<Pair<String, String>>): List<Passage> =
    (textsDir().listFiles { f -> f.name.endsWith(".txt") } ?: emptyArray()).sortedBy { it.name }.mapNotNull { f ->
        val lines = runCatching { f.readText(Charsets.UTF_8) }.getOrNull()?.lines() ?: return@mapNotNull null
        val body = lines.drop(1).joinToString("\n")
        if (body.isBlank()) null else Listening.fromText(f.nameWithoutExtension, lines.first(), body, vocab)
    }
fun Store.addCarerText(title: String, text: String) { File(textsDir(), "c" + System.currentTimeMillis().toString(36) + ".txt").writeText(title.trim().replace('\n', ' ') + "\n" + text.trim(), Charsets.UTF_8) }
fun Store.removeCarerText(id: String) { File(textsDir(), "$id.txt").delete() }

/** Pictured things of the bank (no actions, qualities or times: they make poor "which was mentioned" pictures), written form to picture id: distractor pictures, and key words in the carer's texts. */
private var vocabCache: List<Pair<String, String>>? = null
fun listenVocab(app: App): List<Pair<String, String>> = vocabCache ?: app.bank.words.filter { Pack.hasPicture(it.id) && it.category !in setOf("action", "adjective", "time", "feeling", "social") }
    .map { NamingSession.shownWord(it) to it.id }.filter { it.first.isNotBlank() }.also { vocabCache = it }

/** Speak and wait until it has been said. Cancelling (leaving the screen, "hear it again") stops the voice. */
suspend fun Sound.sayAwait(text: String, rate: Int) = suspendCancellableCoroutine<Unit> { c ->
    say(text, { if (c.isActive) runCatching { c.resume(Unit) } }, rate)
    c.invokeOnCancellation { stop() }
}

private fun logListen(app: App, p: Passage, session: String, level: Int, kind: String, right: Boolean, hinted: Boolean, ms: Long, vararg extra: Pair<String, Any?>) =
    app.store.append(listOf(LogLine.of("type" to "desk_listen", "session" to session, "at" to System.currentTimeMillis(), "kind" to kind, "level" to level,
        "right" to right, "hinted" to hinted, "ms" to ms, "passage" to p.id, "genre" to p.genre.name, *extra)))

// ---- Screens ----

@Composable fun ListenScreen(app: App, back: () -> Unit) {
    var genres by remember { mutableStateOf<Set<Genre>?>(null) }
    var relax by remember { mutableStateOf<Set<Genre>?>(null) }
    val g = genres; val r = relax
    when {
        r != null -> ListenRelax(app, r) { app.sound.stop(); relax = null }
        g == null -> ListenMenu(app, back, { genres = it }) { relax = it }
        else -> ListenPractice(app, g) { app.sound.stop(); genres = null }
    }
}

@Composable fun ListenMenu(app: App, back: () -> Unit, pick: (Set<Genre>) -> Unit, relax: (Set<Genre>) -> Unit) {
    val hasOwn = remember { app.store.carerTexts(emptyList()).isNotEmpty() }
    Frame(app.store, "聽新聞和經文", back) {
        val lv = app.store.listenLevel
        T("現在每段的長度：${Listening.levelName(lv)}", 24.sp, color = Pal.muted)
        Spacer(Modifier.height(16.dp))
        val items = listOfNotNull<Pair<String, () -> Unit>>(
            "新聞" to { pick(setOf(Genre.NEWS)) },
            // Scripture on its own, never mixed with other teaching (2026-12-30).
            "經文" to { pick(setOf(Genre.BIBLE)) },
            if (hasOwn) "照顧者加的文章" to { pick(setOf(Genre.CARER)) } else null,
            "慢慢聽新聞" to { relax(setOf(Genre.NEWS)) },
            "慢慢聽經文" to { relax(setOf(Genre.BIBLE)) },
            if (hasOwn) "慢慢聽照顧者的文章" to { relax(setOf(Genre.CARER)) } else null,
        )
        items.forEachIndexed { i, (label, go) ->
            Btn(label, height = 66.dp, size = 28.sp) { go() }
            KeyAction(Keys.numbers[i]) { go() }
            Spacer(Modifier.height(10.dp))
        }
    }
}

private enum class LStep { PLAY, ASK, BUILD, SAY, DONE }

/** One passage after another: listen, questions, sentence building, speaking. The level is updated from the log after each passage. */
@Composable fun ListenPractice(app: App, genres: Set<Genre>, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf("") }
    val vocab = remember { listenVocab(app) }
    val level = remember(round) { app.store.listenLevel }
    val p = remember(round) {
        Listening.pick(genres, level, app.store.listenRecent, Rng(System.nanoTime()), if (Genre.CARER in genres) app.store.carerTexts(vocab) else emptyList())
            ?.also { app.store.listenRecent = app.store.listenRecent + it.id }
    }
    if (p == null) { Done(app.store, "聽新聞和經文", "還沒有文章。", again = back, back = back); return }
    val rng = remember(round) { Rng(System.nanoTime()) }
    val questions = remember(round) { Listening.questions(p, level, vocab, rng) }
    val build = remember(round) { Listening.build(p, level, rng) }
    val say = remember(round) { Listening.say(p, level, rng) }
    val session = remember(round) { app.session() }
    var step by remember(round) { mutableStateOf(LStep.PLAY) }
    var qi by remember(round) { mutableStateOf(0) }
    fun finish() {
        val next = Listening.nextLevel(app.store.records(), level)
        app.store.listenLevel = next
        result = when { next > level -> "做得好！下次的文章會長一點。"; next < level -> "完成了。下次的文章會短一點。"; else -> "完成了，做得好！" }
        step = LStep.DONE
    }
    key(round) {
        when (step) {
            LStep.PLAY -> PlayView(app, p, "聽" + p.genre.title, back) { step = if (questions.isNotEmpty()) LStep.ASK else if (build != null) LStep.BUILD else LStep.SAY }
            LStep.ASK -> key(qi) {
                AskView(app, p, questions[qi], qi, questions.size, back, { q, i, looked, replays, ms ->
                    logListen(app, p, session, level, q.kind, q.options[i].correct, looked, ms, "chosen" to q.options[i].shown, "tag" to q.options[i].tag, "replays" to replays)
                }) { if (qi + 1 < questions.size) qi++ else step = if (build != null) LStep.BUILD else LStep.SAY }
            }
            LStep.BUILD -> BuildView(app, build!!, back, { right, hinted, misses, ms ->
                logListen(app, p, session, level, "build", right, hinted, ms, "misses" to misses, "chunks" to build!!.chunks.size)
            }) { step = LStep.SAY }
            LStep.SAY -> SayView(app, say, back, { verdict, hinted, source, heard, score, ms ->
                logListen(app, p, session, level, "say", verdict == "RIGHT", hinted, ms, "verdict" to verdict, "source" to source, "heard" to heard,
                    "score" to score?.let { (it * 100).toInt() }, "target" to say.text)
            }) { finish() }
            LStep.DONE -> Done(app.store, "聽新聞和經文", result, again = { round++ }, back = back)
        }
    }
}

/**
 * Listening: the passage is read sentence by sentence at the listening speed, with a pause after each. The sentence being read is
 * shown large on its own card at the left, the one before it small above (so the eye never has to search to the right).
 */
@Composable fun PlayView(app: App, p: Passage, header: String, back: () -> Unit, primary: String = "回答問題", done: Pair<Int, Int>? = null, onDone: () -> Unit) {
    var cur by remember { mutableStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var rate by remember { mutableStateOf(app.store.listenRate) }
    var token by remember { mutableStateOf(0) }
    var from by remember { mutableStateOf(0) }
    var only by remember { mutableStateOf(false) }
    val mode = app.store.listenText
    LaunchedEffect(token) {
        if (token == 0) { app.sound.sayAwait("請聽。${p.title}。", rate); delay(700) }
        playing = true
        val end = if (only) from else p.lines.lastIndex
        for (i in from..end) {
            cur = i
            val t0 = System.currentTimeMillis()
            app.sound.sayAwait(p.lines[i], rate)
            // Without any voice, still leave time to read the sentence.
            val min = p.lines[i].length * 250L - (System.currentTimeMillis() - t0)
            if (min > 0) delay(min)
            if (i < end) delay(app.store.listenPause.toLong())
        }
        playing = false; finished = true
    }
    Frame(app.store, header, back) {
        T(p.title + if (p.genre == Genre.BIBLE) "　" + p.source else "", 26.sp, FontWeight.Bold)
        // How much is left, in blocks as well as in words (2026-12-30): one block per sentence, then, in 慢慢聽, one per passage.
        val left = p.lines.size - cur - 1
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(if (finished && !playing) "這段聽完了" else if (left == 0) "最後一句" else "這段還有 $left 句", 22.sp, FontWeight.SemiBold, Pal.muted)
            Spacer(Modifier.width(16.dp)); Blocks(if (finished) p.lines.size else cur + 1, p.lines.size)
        }
        done?.let { (k, of) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(if (of - k - 1 == 0) "這是最後一段" else "之後還有 ${of - k - 1} 段", 22.sp, FontWeight.SemiBold, Pal.muted)
                Spacer(Modifier.width(16.dp)); Blocks(k + if (finished) 1 else 0, of)
            }
        }
        Spacer(Modifier.height(14.dp))
        if (mode == "show" || (mode == "after" && finished)) {
            if (cur > 0) { T(p.lines[cur - 1], 24.sp, color = Pal.muted); Spacer(Modifier.height(10.dp)) }
            val line = p.lines[cur]
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Pal.card).border(2.dp, Pal.ink, RoundedCornerShape(14.dp))) {
                Box(Modifier.width(10.dp).heightIn(min = 80.dp).background(if (playing) Pal.ink else Pal.hairline))
                T(line, when { line.length <= 24 -> 42.sp; line.length <= 45 -> 36.sp; else -> 30.sp }, FontWeight.Bold, modifier = Modifier.padding(18.dp))
            }
        } else {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Pal.soft).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Speaker(Modifier.size(48.dp)); Spacer(Modifier.width(16.dp))
                T(if (playing) "正在讀，請留心聽。" else "聽完了。", 34.sp, FontWeight.Bold)
            }
        }
        Actions {
            Act("再聽這句") { only = true; from = cur; finished = false; token++ }
            Act("從頭再聽") { only = false; from = 0; finished = false; token++ }
            Act(if (rate > -40) "慢一點" else "回復速度") { rate = if (rate > -40) rate - 10 else -20; app.store.listenRate = rate }
            Act(primary, primary = true) { app.sound.stop(); onDone() }
            KeyAction(Key.Spacebar) { app.sound.stop(); onDone() }
        }
    }
}

/** The passage as text, for a look back while answering ("看文字"); counted as help in the log. */
@Composable private fun PassageText(p: Passage) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Pal.card).border(1.dp, Pal.hairline, RoundedCornerShape(14.dp)).padding(18.dp)) {
        p.lines.forEach { T(it, if (p.text.length > 120) 22.sp else 26.sp); Spacer(Modifier.height(4.dp)) }
    }
}

/** One question, its options in one column (with a picture when the question is about things mentioned). */
@Composable fun AskView(app: App, p: Passage, q: LQuestion, index: Int, total: Int, back: () -> Unit,
                        log: (LQuestion, Int, Boolean, Int, Long) -> Unit, next: () -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    var looked by remember { mutableStateOf(false) }
    var showText by remember { mutableStateOf(false) }
    var replays by remember { mutableStateOf(0) }
    val started = remember { System.currentTimeMillis() }
    val spoken = q.prompt + (q.lead?.let { "　$it" } ?: "")
    val rate = app.store.listenRate
    LaunchedEffect(Unit) { app.sound.say(spoken, rate = rate) }
    fun pick(i: Int) {
        if (picked != null) return
        picked = i
        val ok = q.options[i].correct
        if (ok) app.sound.chime()
        app.sound.say(if (ok) "啱喇。" else "答案係：${q.options[q.rightIndex].spoken}。", rate = rate)
        log(q, i, looked, replays, System.currentTimeMillis() - started)
    }
    Frame(app.store, "問題 ${index + 1}／$total", back) {
        if (showText) {
            PassageText(p)
            Actions { Act("返回問題", primary = true) { showText = false }; KeyAction(Key.Spacebar) { showText = false } }
        } else {
            Question(q.prompt, lead = q.lead) { app.sound.say(spoken, rate = rate) }
            Spacer(Modifier.height(12.dp))
            PicOptions(q, picked) { pick(it) }
            Actions {
                if (picked == null) {
                    Act("看文字") { looked = true; showText = true }
                    Act("再聽全段") { replays++; app.sound.say(p.lines.joinToString("　"), rate = rate) }
                } else {
                    Act("看文字") { showText = true }
                    Act(if (index + 1 < total) "下一題" else "下一步", primary = true) { app.sound.stop(); next() }
                    KeyAction(Key.Spacebar) { app.sound.stop(); next() }
                }
            }
        }
    }
}

@Composable private fun PicOptions(q: LQuestion, answered: Int?, onPick: (Int) -> Unit) {
    val pics = q.pictures.any { it != null }
    val h = if (pics) 112.dp else 72.dp
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(16.dp)) {
        T("請選擇答案（共 ${q.options.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted)
        Spacer(Modifier.height(10.dp))
        q.options.forEachIndexed { i, o ->
            val look = when { answered == null -> Look.NORMAL; i == q.rightIndex -> Look.RIGHT; i == answered -> Look.CHOSEN; else -> Look.DIM }
            val pic = q.pictures.getOrNull(i)
            Btn(o.shown, null, look, enabled = answered == null, height = h, size = 28.sp, leading = if (pic != null) ({ Picture(pic, 100.dp) }) else null) { onPick(i) }
            KeyAction(Keys.numbers[i], answered == null) { onPick(i) }
            if (i < q.options.lastIndex) Spacer(Modifier.height(10.dp))
        }
    }
}

/**
 * Sentence building ("寫"): the chunks of one sentence, in one column, shuffled; he presses them in order and the sentence grows
 * in the line above. A wrong chunk is not placed (no erasing needed); after two misses at the same place the next chunk is marked.
 */
@Composable fun BuildView(app: App, b: Build, back: () -> Unit, log: (Boolean, Boolean, Int, Long) -> Unit, next: () -> Unit) {
    var placed by remember { mutableStateOf(listOf<Int>()) }
    var misses by remember { mutableStateOf(0) }
    var slotMisses by remember { mutableStateOf(0) }
    var wrong by remember { mutableStateOf<Int?>(null) }
    var hinted by remember { mutableStateOf(false) }
    val started = remember { System.currentTimeMillis() }
    val rate = app.store.listenRate
    val done = placed.size == b.chunks.size
    // The sentence is not read first, only once he has built it (2026-12-24): he works it out from the words.
    LaunchedEffect(Unit) { app.sound.say("請將啲詞語砌成一句句子。", rate = rate) }
    fun tap(t: Int) {
        if (done || t in placed) return
        if (b.accepts(placed, t)) {
            placed = placed + t; slotMisses = 0; wrong = null
            if (placed.size == b.chunks.size) {
                app.sound.chime(); app.sound.say(b.text(placed), rate = rate)
                log(misses == 0, hinted, misses, System.currentTimeMillis() - started)
            } else app.sound.say(b.label(t), rate = rate)
        } else {
            misses++; slotMisses++; wrong = t
            if (slotMisses >= 2) hinted = true
            app.sound.say("唔係呢個，再睇吓。")
        }
    }
    Frame(app.store, "砌句", back) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T(if (done) "砌好了！" else "把詞語砌成句子：按次序按下面的詞語。", 30.sp, FontWeight.Bold, modifier = Modifier.weight(1f))
            if (done) { Spacer(Modifier.width(12.dp)); Replay { app.sound.say(b.text(placed), rate = rate) } }
        }
        Spacer(Modifier.height(12.dp))
        val built = b.text(placed) + " ＿＿".repeat(b.chunks.size - placed.size)
        val good = done && Pal.colours
        Box(Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(14.dp)).background(if (good) Pal.good else Pal.card)
            .border(2.dp, Pal.ink, RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
            T(built, 32.sp, FontWeight.Bold, if (good) Color.White else Pal.ink)
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(12.dp)) {
            b.tiles.forEachIndexed { k, t ->
                val look = when { t in placed -> Look.DIM; hinted && t == b.next(placed) -> Look.PRIMARY; t == wrong -> Look.CHOSEN; else -> Look.NORMAL }
                Btn(b.label(t), look = look, enabled = !done && t !in placed, height = 64.dp, size = 30.sp) { tap(t) }
                KeyAction(Keys.numbers[k], !done && t !in placed) { tap(t) }
                if (k < b.tiles.lastIndex) Spacer(Modifier.height(8.dp))
            }
        }
        Actions {
            if (done) Act("聽這句") { app.sound.say(b.text(placed), rate = rate) }
            if (done) { Act("下一步", primary = true) { app.sound.stop(); next() }; KeyAction(Key.Spacebar) { app.sound.stop(); next() } }
        }
    }
}

private enum class SPhase { READY, LISTEN, CHECK, RATE, RESULT }

/**
 * Speaking: say the key word after hearing it (levels 1-2, with its picture), or read a sentence aloud (level 3 up). The speech check
 * compares by sound; without it he hears the model and says whether his matched.
 */
@Composable fun SayView(app: App, t: SayTask, back: () -> Unit, log: (String, Boolean, String, String?, Double?, Long) -> Unit, next: () -> Unit) {
    var phase by remember { mutableStateOf(SPhase.READY) }
    var verdict by remember { mutableStateOf<String?>(null) }
    var heard by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var modelHeard by remember { mutableStateOf(t.isWord) }
    var tries by remember { mutableStateOf(0) }
    var checked by remember { mutableStateOf(false) }
    val started = remember { System.currentTimeMillis() }
    val scope = rememberCoroutineScope()
    val speech = app.speechReady()
    val rate = app.store.listenRate
    LaunchedEffect(Unit) { app.sound.say(if (t.isWord) "跟住講：${t.text}" else "請讀出呢一句。", rate = rate) }
    fun result(v: String, source: String, score: Double?) {
        verdict = v; phase = SPhase.RESULT; checked = source == "asr"
        if (v == "RIGHT") app.sound.chime() else if (v == "CLOSE") app.sound.chime(near = true)
        app.sound.say(if (v == "RIGHT") "啱喇。" else "再聽一次：${t.text}", rate = rate)
        log(v, modelHeard && !t.isWord, source, heard, score, System.currentTimeMillis() - started)
    }
    /** Nothing to judge by: say it once more and show it, neither right nor wrong (he cannot rate himself: 2026-12-24). */
    fun rateSelf() {
        verdict = "UNCLEAR"; phase = SPhase.RESULT; checked = false
        app.sound.say("聽吓：${t.text}", rate = rate)
        log("UNCLEAR", modelHeard && !t.isWord, if (speech) "unclear" else "self", heard, null, System.currentTimeMillis() - started)
    }
    fun speak() {
        if (!speech) { rateSelf(); return }
        app.sound.stop(); phase = SPhase.LISTEN; message = null
        scope.launch {
            val pcm = withContext(Dispatchers.IO) { app.recorder.record(maxMs = if (t.isWord) 12000 else 25000) }
            if (pcm == null) { message = "用不到咪高峰。"; rateSelf(); return@launch }
            phase = SPhase.CHECK
            val hyp = withContext(Dispatchers.IO) { runCatching { app.scorer.recognise(pcm, Lang.YUE, listOf(t.text)) }.getOrNull() }
            tries++
            when {
                hyp == null -> { message = "檢查不到。"; rateSelf() }
                hyp.text.isBlank() -> if (tries < 2) { phase = SPhase.READY; message = "聽不清楚，請再說一次，大聲一點。"; app.sound.say("聽唔清楚，再講一次，大聲少少。") } else rateSelf()
                else -> { heard = hyp.text; val s = Listening.readScore(t.text, hyp.text, app.pron); result(Listening.verdictOf(s), "asr", s) }
            }
        }
    }
    Frame(app.store, if (t.isWord) "說出來" else "讀出來", back) {
        if (t.isWord && t.picture != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Picture(t.picture!!, 300.dp); Spacer(Modifier.width(20.dp))
                Column { T(t.text, 56.sp, FontWeight.Bold); T("聽清楚，跟着說。", 26.sp, FontWeight.SemiBold, Pal.muted) }
            }
        } else {
            T("請讀出這一句：", 26.sp, FontWeight.SemiBold, Pal.muted)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Pal.card).border(2.dp, Pal.ink, RoundedCornerShape(14.dp)).padding(18.dp)) {
                T(t.text, if (t.text.length <= 20) 40.sp else 34.sp, FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
        message?.let { T(it, 22.sp, FontWeight.SemiBold, Pal.muted); Spacer(Modifier.height(6.dp)) }
        when (phase) {
            SPhase.LISTEN -> ListenBadge(app)
            SPhase.CHECK -> T("正在檢查……", 28.sp, FontWeight.Bold)
            SPhase.RATE -> Options(listOf("一樣", "差不多", "不一樣／說不出"), null, null, height = 60.dp) { i -> result(listOf("RIGHT", "CLOSE", "NOT_YET")[i], "self", null) }
            SPhase.RESULT -> if (verdict == "UNCLEAR") Note("聽一聽，再跟着說一次。", 26.sp, bold = true)
                else if (t.isWord) VerdictPanel(Verdict.valueOf(verdict!!), t.text, heard, checked) else ReadVerdict(verdict!!, heard, checked)
            SPhase.READY -> {}
        }
        Actions {
            when (phase) {
                SPhase.READY -> {
                    Act(if (t.isWord) "再聽一次" else "先聽一次") { modelHeard = true; app.sound.say(t.text, rate = rate) }
                    Act(if (speech) "開始說" else "我說了", primary = true) { speak() }
                    KeyAction(Key.Spacebar) { speak() }
                }
                SPhase.LISTEN -> { Act("說完了", primary = true) { app.recorder.stop() }; KeyAction(Key.Spacebar) { app.recorder.stop() } }
                SPhase.CHECK -> {}
                SPhase.RATE -> Act("再聽一次") { app.sound.say(t.text, rate = rate) }
                SPhase.RESULT -> {
                    Act("再聽一次") { app.sound.say(t.text, rate = rate) }
                    if (verdict != "RIGHT" && tries < 3 && speech) Act("再試一次") { phase = SPhase.READY; heard = null; message = null }
                    Act("完成", primary = true) { app.sound.stop(); next() }
                    KeyAction(Key.Spacebar) { app.sound.stop(); next() }
                }
            }
        }
    }
}

/** Result of reading a sentence aloud: the colour panel, and what was heard (the sentence itself is still shown above). */
@Composable private fun ReadVerdict(v: String, heard: String?, checked: Boolean) {
    val right = v == "RIGHT"; val close = v == "CLOSE"
    val bg = if (!Pal.colours) Pal.soft else if (right) Pal.good else if (close) Pal.near else Pal.bad
    val fg = if (Pal.colours) Color.White else Pal.ink
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (right) Check(Modifier.size(48.dp), fg) else if (!close) Cross(Modifier.size(40.dp), fg)
            Spacer(Modifier.width(12.dp))
            T(if (right) "讀得好！" else if (close) "差不多！再聽一次。" else "再試試。", 34.sp, FontWeight.Bold, fg)
        }
        if (checked && !heard.isNullOrBlank()) T("我聽到：「${heard.trim()}」", 24.sp, FontWeight.SemiBold, fg)
    }
}

/** Passages in one 慢慢聽 sitting: a set length, so he can see how many are left (2026-12-30: he kept asking "完未？"). */
const val RELAX_PASSAGES = 4

/**
 * "慢慢聽": [RELAX_PASSAGES] passages of one kind (news, or scripture, never mixed) read slowly with the text, as he used to listen.
 * After each one a single easy question about what was said (2 choices): asking "did you understand?" told us nothing, since he
 * answers 明白 when he has not (2026-12-30). How far through he is shows as 第 n 段／共 N 段 and as a row of blocks.
 */
@Composable fun ListenRelax(app: App, genres: Set<Genre>, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var sitting by remember { mutableStateOf(0) }
    var asked by remember(round) { mutableStateOf(false) }
    val vocab = remember { listenVocab(app) }
    val level = remember { minOf(app.store.listenLevel + 1, LISTEN_MAX_LEVEL) }
    val p = remember(round) {
        Listening.pick(genres, level, app.store.listenRecent, Rng(System.nanoTime()), if (Genre.CARER in genres) app.store.carerTexts(vocab) else emptyList())
            ?.also { app.store.listenRecent = app.store.listenRecent + it.id }
    }
    if (p == null) { Done(app.store, "慢慢聽", "還沒有文章。", again = back, back = back); return }
    val q = remember(round) {
        val all = Listening.questions(p, 1, vocab, Rng(System.nanoTime()))
        all.firstOrNull { it.kind == "wh" } ?: all.firstOrNull { it.kind == "pic" } ?: all.firstOrNull()
    }
    val session = remember { app.session() }
    val n = round - sitting * RELAX_PASSAGES
    if (n >= RELAX_PASSAGES) {
        Done(app.store, "慢慢聽", "聽完了 $RELAX_PASSAGES 段！", again = { sitting++ }, back = back)
        return
    }
    CompositionLocalProvider(LocalProgress provides "第 ${n + 1} 段／共 $RELAX_PASSAGES 段") {
        key(round, asked) {
            Column {
                if (!asked) PlayView(app, p, "慢慢聽", back, primary = if (q != null) "聽完了" else "下一段", done = n to RELAX_PASSAGES) {
                    if (q != null) asked = true else round++
                }
                else AskView(app, p, q!!, 0, 1, back, { qq, i, looked, replays, ms ->
                    logListen(app, p, session, level, "relax_" + qq.kind, qq.options[i].correct, looked, ms, "chosen" to qq.options[i].shown, "replays" to replays)
                }) { round++ }
            }
        }
    }
}

// ---- Carer settings for this activity (shown in the carer screen) ----

@Composable fun ListenCarer(app: App) {
    val st = app.store
    var level by remember { mutableStateOf(st.listenLevel) }
    var pause by remember { mutableStateOf(st.listenPause) }
    var mode by remember { mutableStateOf(st.listenText) }
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var texts by remember { mutableStateOf(st.carerTexts(emptyList())) }
    Spacer(Modifier.height(20.dp)); T("聽新聞和經文", 22.sp, FontWeight.Bold); Spacer(Modifier.height(6.dp))
    T("每段的長度（會按他答題的表現自動調整）：", 18.sp)
    ChoiceRow((1..LISTEN_MAX_LEVEL).map { it to "${it}：" + Listening.levelName(it).take(4) }, level) { level = it; st.listenLevel = it }
    Spacer(Modifier.height(6.dp)); T("句子之間的停頓：", 18.sp)
    ChoiceRow(listOf(800 to "短", 1500 to "中", 3000 to "長"), pause) { pause = it; st.listenPause = it }
    Spacer(Modifier.height(6.dp)); T("聽的時候：", 18.sp)
    ChoiceRow(listOf("show" to "顯示文字", "after" to "聽完才顯示", "hide" to "不顯示"), mode) { mode = it; st.listenText = it }
    Spacer(Modifier.height(10.dp))
    T("加入你自己的文章：例如今天的新聞，或主日講道的經文和重點。貼上文字即可；程式會分句、慢慢讀出，並自動出「有沒有提到」題和砌句題。文字只存在這部電腦。", 18.sp, color = Pal.muted)
    OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { T("標題", 16.sp) }, textStyle = txt(18.sp), singleLine = true)
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 140.dp), label = { T("文章", 16.sp) }, textStyle = txt(18.sp))
    Spacer(Modifier.height(6.dp))
    Box(Modifier.width(360.dp)) {
        Btn("加入", height = 52.dp, size = 20.sp, enabled = text.isNotBlank()) { st.addCarerText(title, text); title = ""; text = ""; texts = st.carerTexts(emptyList()) }
    }
    texts.forEach { p ->
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("・${p.title}（${p.lines.size} 句）", 18.sp, modifier = Modifier.weight(1f))
            Box(Modifier.width(140.dp)) { Btn("刪除", height = 48.dp, size = 18.sp) { st.removeCarerText(p.id); texts = st.carerTexts(emptyList()) } }
        }
    }
}

@Composable private fun <V> ChoiceRow(opts: List<Pair<V, String>>, cur: V, pick: (V) -> Unit) {
    Row { opts.forEach { (v, l) -> Box(Modifier.width(170.dp).padding(end = 10.dp)) { Btn(l, look = if (v == cur) Look.PRIMARY else Look.NORMAL, height = 52.dp, size = 20.sp) { pick(v) } } } }
}
