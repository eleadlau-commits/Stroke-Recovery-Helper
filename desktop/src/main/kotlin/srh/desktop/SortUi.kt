package srh.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.desk.LogLine
import srh.desk.NamingSession
import srh.desk.Rng
import srh.desk.Sort
import srh.desk.SortTask

/**
 * 分類: a short menu (practice, or the teaching), as for numbers. The teaching walks through the everyday groups with pictures
 * (2026-12-24: "可以設立分類教學嗎？"); the first time he comes here it opens by itself.
 */
@Composable fun SortScreen(app: App, back: () -> Unit) {
    var page by remember { mutableStateOf(if (app.store.records().none { it.type == "desk_sort" } && app.store.int("sort.lesson", -1) < 0) "lesson" else "menu") }
    when (page) {
        "practice" -> SortPractice(app) { page = "menu" }
        "lesson" -> SortLesson(app, back = { page = "menu" }) { page = "practice" }
        else -> Frame(app.store, "分類", back) {
            Btn("練習", look = Look.PRIMARY, height = 84.dp, size = 30.sp) { page = "practice" }
            KeyAction(Key.Spacebar) { page = "practice" }
            Spacer(Modifier.height(14.dp))
            Btn("講解：認識分類", height = 84.dp, size = 30.sp) { page = "lesson" }
        }
    }
}

/** The teaching: [Sort.LESSON_STEPS] steps a time, carrying on where the last one stopped. Each step: the group, four of its pictures, a sentence. */
@Composable fun SortLesson(app: App, back: () -> Unit, practise: () -> Unit) {
    val start = remember { app.store.int("sort.lesson", 0).coerceAtLeast(0).also { app.store.set("sort.lesson", ((it + Sort.LESSON_STEPS) % Sort.steps.size).toString()) } }
    val steps = remember { Sort.lesson(start) }
    val pool = remember { Sort.pool(app.bank, Pack::hasPicture) }
    var i by remember { mutableStateOf(0) }
    val st = steps[i]
    val pics = remember(i) { st.groups.associateWith { g -> Rng(System.nanoTime()).shuffle(pool[g].orEmpty()).take(if (st.groups.size > 1) 3 else 4) } }
    LaunchedEffect(i) {
        app.sound.sayAwait(st.spoken + "。" + st.groups.joinToString("") { g -> pics.getValue(g).joinToString("、") { it.yue } + "都係" + Sort.groups.getValue(g).second + "。" }, app.store.voiceRate)
    }
    CompositionLocalProvider(LocalProgress provides "第 ${i + 1} 步／共 ${steps.size} 步") {
        Frame(app.store, "講解：分類", back, width = maxOf(app.store.contentWidth, 0.72f)) {
            T(st.shown, 30.sp, FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            for (g in st.groups) {
                T(Sort.groups.getValue(g).first, 34.sp, FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row {
                    pics.getValue(g).forEach { b ->
                        Column(Modifier.padding(end = 16.dp)) { Picture(b.id, if (st.groups.size > 1) 150.dp else 190.dp); T(NamingSession.shownWord(b), 26.sp, FontWeight.SemiBold) }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            Actions {
                Replay { app.sound.say(st.spoken) }
                if (i > 0) Act("上一步") { i-- }
                if (i < steps.size - 1) { Act("下一步", primary = true) { i++ }; KeyAction(Key.Spacebar) { i++ } }
                else { Act("做練習", primary = true) { practise() }; KeyAction(Key.Spacebar) { practise() } }
            }
        }
    }
}

/** Eight questions on which words belong together, each with four pictures and names in one column (see srh.desk.Sort). */
@Composable internal fun SortPractice(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    var right by remember(round) { mutableStateOf(0) }
    val times = remember(round) { mutableListOf<Long>() }
    val session = remember(round) { app.session() }
    val pool = remember { Sort.pool(app.bank, Pack::hasPicture) }
    val level = remember(round) { app.store.level("sort", 1) }
    val fresh = remember(round) { NoRepeat() }
    if (n >= Sort.PER_SESSION) {
        LaunchedEffect(round) { app.store.setLevel("sort", Sort.nextLevel(level, right, n, times.sorted().getOrElse(times.size / 2) { 0L })) }
        Done(app.store, "分類", "$n 題都完成了！", again = { round++ }, back = back,
            harder = if (level < Sort.MAX_LEVEL) ({ app.store.setLevel("sort", level + 1) }) else null)
        return
    }
    key(round, n) {
        val task = remember { fresh.next({ t -> t.category + "|" + t.items.map { it.id }.sorted() }) { Sort.make(level, pool, Rng(System.nanoTime())) } }
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, Sort.PER_SESSION)) { SortTaskView(app, task, back, next = { n++ }) { ok, chosen, ms ->
            if (ok) right++
            times += ms
            app.store.append(listOf(LogLine.of("type" to "desk_sort", "at" to System.currentTimeMillis(), "session" to session, "level" to task.level,
                "category" to task.category, "right" to ok, "chosen" to chosen, "ms" to ms)))
        } }
    }
}

@Composable private fun SortTaskView(app: App, t: SortTask, back: () -> Unit, next: () -> Unit, record: (Boolean, String, Long) -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    // Level 5: after the pick (or straight away for "what is the same"), he says why; "ask" → "listen" → "done"
    var why by remember { mutableStateOf(if (t.same) "ask" else "") }
    var heard by remember { mutableStateOf<String?>(null) }
    var whyRight by remember { mutableStateOf<Boolean?>(null) }
    val started = remember { System.currentTimeMillis() }
    val scope = rememberCoroutineScope()
    val speech = app.speechReady()
    /** The reason: said as praise when he gave it, otherwise said for him (never marked wrong: he cannot judge it himself). */
    fun reason(ok: Boolean?) {
        whyRight = ok; why = "done"
        if (t.same) record(ok == true, "why", System.currentTimeMillis() - started)
        if (ok == true) app.sound.chime()
        app.sound.say((if (ok == true) "啱喇！" else "") + t.afterSpoken)
        app.store.append(listOf(LogLine.of("type" to "desk_sort_why", "at" to System.currentTimeMillis(), "category" to t.category,
            "same" to t.same, "right" to (ok == true), "heard" to heard)))
    }
    // 2027-01-01: he needs time to think of the reason, and a hint before he is told it. So: a long wait for him to start and long
    // pauses while he talks; if no reason is heard, a hint (the group word's first character) and a second try; then the reason.
    var hint by remember { mutableStateOf<String?>(null) }
    suspend fun listenWhy(): Boolean? {
        why = "listen"
        val pcm = withContext(Dispatchers.IO) { app.recorder.record(endSilenceMs = 4000, noSpeechMs = 20000, maxMs = 25000) } ?: return null
        why = "check"
        val text = withContext(Dispatchers.IO) { runCatching { app.scorer.recognise(pcm, srh.core.Lang.YUE, emptyList()).text }.getOrNull() }.orEmpty()
        if (text.isNotBlank()) heard = text
        return if (text.isBlank()) null else Sort.reasonHeard(t.reasonGroups, text)
    }
    fun askWhy() {
        why = "ask"
        scope.launch {
            app.sound.sayAwait(t.whySpoken, app.store.voiceRate)
            if (!speech) return@launch
            var ok = listenWhy()
            if (ok != true) {
                val h = Sort.whyHint(t)
                if (h != null) {
                    hint = h.first; why = "ask"
                    app.sound.sayAwait(h.second, app.store.voiceRate)
                    ok = listenWhy() ?: ok
                }
            }
            reason(ok)
        }
    }
    LaunchedEffect(Unit) { if (t.same) askWhy() else app.sound.say(t.spoken) }
    Frame(app.store, "分類", back) {
        when {
            why == "done" -> Note((if (whyRight == true) "對了！" else "原因：") + t.after, 26.sp, bold = true)
            why != "" -> Question(t.whyShown) { app.sound.say(t.whySpoken) }
            else -> Question(t.shown, if (picked != null) t.after else null) { app.sound.say(t.spoken) }
        }
        hint?.takeIf { why != "done" }?.let { Spacer(Modifier.height(8.dp)); Note(it, 26.sp, bold = true) }
        if (why == "listen") { Spacer(Modifier.height(8.dp)); ListenBadge(app); T("慢慢想，想好才說。", 22.sp, FontWeight.SemiBold, Pal.muted) }
        if (why == "check") { Spacer(Modifier.height(8.dp)); T("正在聽……", 28.sp, FontWeight.Bold) }
        heard?.takeIf { why == "done" }?.let { Spacer(Modifier.height(6.dp)); T("我聽到：「$it」", 22.sp, FontWeight.SemiBold, Pal.muted) }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(12.dp)) {
            if (!t.same) { T("請選擇答案（共 ${t.items.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted); Spacer(Modifier.height(8.dp)) }
            t.items.forEachIndexed { i, b ->
                val look = when { t.same -> Look.NORMAL; picked == null -> Look.NORMAL; i == t.answer -> Look.RIGHT; i == picked -> Look.CHOSEN; else -> Look.DIM }
                val pick = {
                    picked = i
                    val ok = i == t.answer
                    record(ok, b.id, System.currentTimeMillis() - started)
                    if (t.why) { if (ok) app.sound.chime(); askWhy() }
                    else {
                        if (ok) app.sound.chime()
                        app.sound.say((if (ok) "啱喇。" else "") + t.afterSpoken)
                    }
                }
                Btn(NamingSession.shownWord(b), look = look, enabled = picked == null && !t.same, height = 112.dp, size = 30.sp, leading = { Picture(b.id, 100.dp) }) { pick() }
                if (!t.same) KeyAction(Keys.numbers[i], picked == null) { pick() }
                if (i < t.items.lastIndex) Spacer(Modifier.height(8.dp))
            }
        }
        Actions {
            when {
                why == "ask" && !speech -> { Act("我說了", primary = true) { reason(null) }; KeyAction(Key.Spacebar) { reason(null) } }
                why == "ask" || why == "check" -> {}
                why == "listen" -> { Act("說完了", primary = true) { app.recorder.stop() }; KeyAction(Key.Spacebar) { app.recorder.stop() } }
                (picked != null && !t.why) || why == "done" -> {
                    Act("下一題", primary = true) { next() }
                    KeyAction(Key.Spacebar) { next() }
                }
                else -> Act("再聽一次") { app.sound.say(t.spoken) }
            }
        }
    }
}
