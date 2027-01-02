package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import srh.desk.LogLine
import srh.desk.Memory
import srh.desk.NamingSession
import srh.desk.Rng
import srh.desk.Sort
import srh.desk.Timing
import srh.desk.Zh

/**
 * 記憶遊戲 (2026-12-26: "可否加入幫助記憶遊戲？"): remember pictures and pick them out, or turn cards to find pairs. Pictures always
 * come with their names, said and shown, so both games are naming practice too. See srh.desk.Memory.
 */
@Composable fun MemoryScreen(app: App, back: () -> Unit) {
    var page by remember { mutableStateOf("menu") }
    when (page) {
        "recall" -> RecallGame(app) { page = "menu" }
        "pairs" -> PairsGame(app) { page = "menu" }
        "number" -> NumberGame(app) { page = "menu" }
        "said" -> SaidGame(app) { page = "menu" }
        "wordsearch" -> WordSearchScreen(app) { page = "menu" }
        "gapring" -> GapRingScreen(app) { page = "menu" }
        "find" -> FindItemsScreen(app) { page = "menu" }
        else -> Frame(app.store, "遊戲", back) {
            // what he forgets most (2026-12-26): numbers, new things, what was just said
            Btn("記數字：看完再輸入", look = Look.PRIMARY, height = 64.dp, size = 26.sp) { page = "number" }
            KeyAction(Key.Spacebar) { page = "number" }
            Spacer(Modifier.height(8.dp))
            Btn("剛才說了甚麼：聽完再答", height = 64.dp, size = 26.sp) { page = "said" }
            Spacer(Modifier.height(8.dp))
            Btn("記住圖片：看完再找出來", height = 64.dp, size = 26.sp) { page = "recall" }
            Spacer(Modifier.height(8.dp))
            Btn("翻牌配對：找出兩張一樣的", height = 64.dp, size = 26.sp) { page = "pairs" }
            Spacer(Modifier.height(8.dp))
            Btn("找字遊戲：在字格裏找詞語", height = 64.dp, size = 26.sp) { page = "wordsearch" }
            Spacer(Modifier.height(8.dp))
            Btn("缺口向哪邊：眼睛跟着圓圈向右看", height = 64.dp, size = 26.sp) { page = "gapring" }
            Spacer(Modifier.height(8.dp))
            Btn("找日常用品：在圖片中找出東西", height = 64.dp, size = 26.sp) { page = "find" }
        }
    }
}

private fun memoryLog(app: App, session: String, game: String, level: Int, right: Boolean, extra: Map<String, Any?>) =
    app.store.append(listOf(LogLine.of(*(listOf("type" to "desk_memory", "at" to System.currentTimeMillis(), "session" to session, "game" to game,
        "level" to level, "right" to right) + extra.toList()).toTypedArray())))

// ---- 記住圖片 ----

/** [Memory.RECALL_ROUNDS] rounds; the level moves after the session by the share of right picks. */
@Composable private fun RecallGame(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    var hits by remember(round) { mutableStateOf(0) }
    var tries by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    val pool = remember { Sort.pool(app.bank, Pack::hasPicture) }
    val level = remember(round) { app.store.level("memory.recall", 1) }
    val fresh = remember(round) { NoRepeat() }
    if (n >= Memory.RECALL_ROUNDS) {
        LaunchedEffect(round) { app.store.setLevel("memory.recall", Memory.nextLevel(level, if (tries == 0) 0.0 else hits.toDouble() / tries)) }
        Done(app.store, "記住圖片", "完成了，做得好！", again = { round++ }, back = back,
            harder = if (level < Memory.MAX_LEVEL) ({ app.store.setLevel("memory.recall", level + 1) }) else null)
        return
    }
    key(round, n) {
        val r = remember { fresh.next({ it.targets.joinToString { t -> t.id } }) { Memory.recall(level, pool, Rng(System.nanoTime())) } }
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, Memory.RECALL_ROUNDS)) {
            RecallRound(app, r, back, next = { n++ }) { h, wrong ->
                hits += h; tries += r.targets.size + wrong
                memoryLog(app, session, "recall", r.level, wrong == 0 && h == r.targets.size, mapOf("found" to h, "wrong" to wrong, "items" to r.targets.size))
            }
        }
    }
}

/**
 * One round: the pictures one at a time, each large with its name said (he can say it too); then, after a short wait at the higher
 * levels, all the options in one column and he picks the ones he saw. A picked picture that was there turns to a tick; one that was
 * not is greyed and the game goes on. After two such picks the rest are shown, so a round never drags on.
 */
@Composable internal fun RecallRound(app: App, r: Memory.Recall, back: () -> Unit, next: () -> Unit, startPhase: String = "show", done: (Int, Int) -> Unit) {
    var phase by remember { mutableStateOf(startPhase) }   // show → wait → pick → over
    var k by remember { mutableStateOf(0) }
    var shows by remember { mutableStateOf(0) }
    val found = remember { mutableStateListOf<String>().apply { if (startPhase == "pick") add(r.targets[0].id) } }
    val wrong = remember { mutableStateListOf<String>() }
    fun finish() {
        if (phase == "over") return
        phase = "over"
        done(found.size, wrong.size)
        val missed = r.targets.filter { it.id !in found }
        if (missed.isEmpty()) { app.sound.chime(); app.sound.say("全部都搵到喇！") }
        else app.sound.say("仲有：" + missed.joinToString("、") { it.yue } + "。")
    }
    LaunchedEffect(shows) {
        if (phase != "show") return@LaunchedEffect
        app.sound.sayAwait(if (shows == 0) "記住呢${Memory.recallSize(r.level).first}樣嘢。" else "再睇一次。", app.store.voiceRate)
        for (i in r.targets.indices) { k = i; app.sound.sayAwait(r.targets[i].yue, app.store.voiceRate); delay(1600) }
        k = r.targets.size
        if (r.delayMs > 0) { phase = "wait"; app.sound.say("記住佢哋。"); delay(r.delayMs) }
        phase = "pick"
        app.sound.say("頭先見過邊幾樣？揀${Memory.recallSize(r.level).first}樣出嚟。")
    }
    Frame(app.store, "記住圖片", back) {
        when (phase) {
            "show" -> {
                Question(if (k < r.targets.size) "記住這${r.targets.size}樣東西（第 ${k + 1} 樣）" else "記住了嗎？")
                Spacer(Modifier.height(12.dp))
                r.targets.getOrNull(k)?.let { b ->
                    Picture(b.id, 300.dp)
                    Spacer(Modifier.height(8.dp))
                    T(NamingSession.shownWord(b), 44.sp, FontWeight.Bold)
                }
            }
            "wait" -> {
                Question("記住它們……")
                Spacer(Modifier.height(20.dp))
                T("等一等，然後找出來。", 30.sp, FontWeight.SemiBold, Pal.muted)
            }
            else -> {
                Question("剛才見過哪些？選出 ${r.targets.size} 樣。", sub = "已找到 ${found.size} 樣") {
                    app.sound.say("頭先見過邊幾樣？揀${r.targets.size}樣出嚟。") }
                Spacer(Modifier.height(10.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(12.dp)) {
                    T("請選擇（共 ${r.options.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted); Spacer(Modifier.height(8.dp))
                    r.options.forEachIndexed { i, b ->
                        val hit = b.id in found; val miss = b.id in wrong
                        val shown = phase == "over" && r.isTarget(b) && !hit
                        val look = when { hit || shown -> Look.RIGHT; miss -> Look.DIM; phase == "over" -> Look.DIM; else -> Look.NORMAL }
                        val pick = {
                            if (r.isTarget(b)) { found += b.id; app.sound.say(b.yue); if (found.size == r.targets.size) finish() }
                            else { wrong += b.id; app.sound.say("${b.yue}冇出現過。"); if (wrong.size >= 2) finish() }
                        }
                        Btn(NamingSession.shownWord(b) + if (miss) "（沒有出現）" else "", look = look, enabled = phase == "pick" && !hit && !miss,
                            height = 84.dp, size = 28.sp, leading = { Picture(b.id, 72.dp) }) { pick() }
                        if (i < Keys.numbers.size) KeyAction(Keys.numbers[i], phase == "pick" && !hit && !miss) { pick() }
                        if (i < r.options.lastIndex) Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        Actions {
            when (phase) {
                "pick" -> Act("再看一次") { wrong.clear(); phase = "show"; k = 0; shows++ }
                "over" -> { Act("下一題", primary = true) { next() }; KeyAction(Key.Spacebar) { next() } }
                else -> {}
            }
        }
    }
}

// ---- 翻牌配對 ----

/** [Memory.PAIRS_ROUNDS] boards; the level moves after the session by how many turns the boards took. */
@Composable private fun PairsGame(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    val scores = remember(round) { mutableListOf<Double>() }
    val session = remember(round) { app.session() }
    val pool = remember { Sort.pool(app.bank, Pack::hasPicture) }
    val level = remember(round) { app.store.level("memory.pairs", 1) }
    if (n >= Memory.PAIRS_ROUNDS) {
        LaunchedEffect(round) { app.store.setLevel("memory.pairs", Memory.nextLevel(level, scores.average())) }
        Done(app.store, "翻牌配對", "完成了，做得好！", again = { round++ }, back = back,
            harder = if (level < Memory.MAX_LEVEL) ({ app.store.setLevel("memory.pairs", level + 1) }) else null)
        return
    }
    key(round, n) {
        val p = remember { Memory.pairs(level, pool, Rng(System.nanoTime())) }
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, Memory.PAIRS_ROUNDS)) {
            PairsBoard(app, p, back, next = { n++ }) { turns, ms ->
                val s = Memory.pairsScore(p.pairs, turns); scores += s
                memoryLog(app, session, "pairs", p.level, s >= 0.9, mapOf("turns" to turns, "pairs" to p.pairs, "ms" to ms))
            }
        }
    }
}

/**
 * All the cards face up first, with their names (2026-12-26: "先讓使用者閲覽圖片才反轉"); he looks as long as he likes (clicking a
 * card says its name) and turns them over with "記住了，反轉". Then a click turns a card over and says its name; two that match stay
 * up with a tick, two that do not turn back after a moment. The board is centred and as large as the window allows. No count of
 * turns is shown.
 */
@Composable internal fun PairsBoard(app: App, p: Memory.Pairs, back: () -> Unit, next: () -> Unit, done: (Int, Long) -> Unit) {
    val up = remember { mutableStateListOf<Int>() }
    val matched = remember { mutableStateListOf<Int>() }
    var turns by remember { mutableStateOf(0) }
    var over by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(true) }
    // the look is timed (2026-12-28: "限定時間看，然後自動反轉"): 3 seconds a pair, counted down, then the cards turn by themselves
    var left by remember { mutableStateOf(Memory.previewMs(p.pairs) / 1000) }
    var started by remember { mutableStateOf(0L) }
    var elapsed by remember { mutableStateOf(0L) }
    var result by remember { mutableStateOf<String?>(null) }
    val before = remember { Timing.earlier(app.store.records(), "desk_memory", "pairs", p.level) }
    fun turn() { if (!preview) return; preview = false; started = System.currentTimeMillis(); app.sound.say("反轉喇。一次翻兩張，搵出一對一對。") }
    LaunchedEffect(Unit) {
        app.sound.say("先睇清楚啲卡，記住佢哋喺邊。${Zh.num(left.toInt())}秒之後會自動反轉。")
        while (preview && left > 0) { delay(1000); left-- }
        turn()
    }
    LaunchedEffect(preview, over) { while (!preview && !over) { elapsed = System.currentTimeMillis() - started; delay(1000) } }
    /** Two cards up: a pair stays open, two different ones turn back. */
    fun settle() {
        if (up.size < 2) return
        val (a, b) = up[0] to up[1]
        if (p.cards[a].id == p.cards[b].id) {
            matched += a; matched += b; up.clear(); app.sound.chime()
            if (matched.size == p.cards.size) {
                val ms = System.currentTimeMillis() - started; elapsed = ms; over = true; done(turns, ms)
                val (shown, said) = Timing.compare(ms, before); result = shown
                app.sound.say("全部配對好喇！$said")
            }
        } else up.clear()
    }
    LaunchedEffect(up.size) {
        if (up.size == 2) {
            turns++
            delay(if (p.cards[up[0]].id == p.cards[up[1]].id) 700 else 1800)
            settle()
        }
    }
    // 2027-01-01: some clicks did nothing. A click while two cards were still showing was ignored, and so was a second card clicked
    // within 0.4 s of the first. Now a click always acts: two cards still showing are settled at once, then the new card opens.
    fun open(i: Int) {
        if (over || i in matched || i in up) return
        settle()
        up += i
    }
    val cols = Memory.pairsColumns(p.cards.size)
    val rows = (p.cards.size + cols - 1) / cols
    val screen = LocalScreen.current
    val card = minOf((screen.height - 300.dp) / rows, (screen.width - 200.dp) / (cols * 1.25f), 190.dp) - 12.dp
    val fontSize = with(LocalDensity.current) { (card * 0.17f).toSp() }
    Frame(app.store, "翻牌配對", back, width = 1f) {
        if (preview) Question("先看清楚，記住每張卡在哪裏。", sub = "還有 $left 秒自動反轉") { app.sound.say("先睇清楚啲卡，記住佢哋喺邊。") }
        else Question("找出兩張一樣的卡。", sub = "一次翻兩張　　時間：" + Timing.say(elapsed)) { app.sound.say("每張卡都有另一張一樣嘅。一次翻兩張，搵出一對一對。") }
        result?.let { Spacer(Modifier.height(8.dp)); Note(it, 26.sp, bold = true) }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Column {
                    for (r in 0 until rows) {
                        Row {
                            for (c in 0 until cols) {
                                val i = r * cols + c
                                if (i >= p.cards.size) continue
                                val b = p.cards[i]
                                val open = preview || i in up || i in matched
                                Box(Modifier.padding(end = 12.dp, bottom = 12.dp).size(card * 1.25f, card).clip(RoundedCornerShape(14.dp))
                                    .background(if (open) Pal.card else Pal.soft)
                                    .border(if (i in matched) 4.dp else 2.dp, if (i in matched) Pal.good else Pal.ink, RoundedCornerShape(14.dp))
                                    .clickable(enabled = preview || (i !in matched && i !in up && !over)) {
                                        if (!preview) open(i); app.sound.say(b.yue) },
                                    contentAlignment = Alignment.Center) {
                                    if (open) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Picture(b.id, card * 0.68f)
                                        T(NamingSession.shownWord(b), fontSize, FontWeight.Bold)
                                    } else T("?", 48.sp, FontWeight.Bold, Pal.muted)
                                }
                            }
                        }
                    }
                }
                // the orange line: the board ends here
                Box(Modifier.width(6.dp).fillMaxHeight().padding(bottom = 12.dp).background(Pal.anchor))
            }
        }
        Actions {
            when {
                preview -> { Act("記住了，現在反轉", primary = true) { turn() }; KeyAction(Key.Spacebar) { turn() } }
                over -> { Act("下一題", primary = true) { next() }; KeyAction(Key.Spacebar) { next() } }
            }
        }
    }
}

// ---- 記數字 ----

/** Digits spaced apart, for his double vision: 2917 → "2 9 1 7". */
private fun spaced(v: String) = v.toList().joinToString(" ")

@Composable private fun NumberGame(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    var right by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    val level = remember(round) { app.store.level("memory.number", 1) }
    val fresh = remember(round) { NoRepeat() }
    if (n >= Memory.NUMBER_ROUNDS) {
        LaunchedEffect(round) { app.store.setLevel("memory.number", Memory.nextLevel(level, right.toDouble() / n)) }
        Done(app.store, "記數字", "完成了，做得好！", again = { round++ }, back = back,
            harder = if (level < Memory.MAX_LEVEL) ({ app.store.setLevel("memory.number", level + 1) }) else null)
        return
    }
    key(round, n) {
        val r = remember { fresh.next({ it.value }) { Memory.number(level, Rng(System.nanoTime())) } }
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, Memory.NUMBER_ROUNDS)) {
            NumberRoundView(app, r, back, next = { n++ }) { ok ->
                if (ok) right++
                memoryLog(app, session, "number", r.level, ok, mapOf("value" to r.value))
            }
        }
    }
}

/**
 * The number large and spaced, said aloud; he says it back (saying it helps it stay). Then it is hidden, after a wait at the higher
 * levels, and he types it on a large keypad (or the number keys): what he has typed stands in boxes, he can rub out and change it,
 * and only "核對" checks it (he sometimes says a number right and presses the wrong key). Each box turns green or stays plain, and
 * the number is shown and said.
 */
@Composable internal fun NumberRoundView(app: App, r: Memory.NumberRound, back: () -> Unit, next: () -> Unit, startPhase: String = "show",
                                         startTyped: String = "", done: (Boolean) -> Unit) {
    var phase by remember { mutableStateOf(startPhase) }   // show → wait → type → over
    var typed by remember { mutableStateOf(startTyped) }
    LaunchedEffect(Unit) {
        if (phase != "show") return@LaunchedEffect
        app.sound.sayAwait("記住個號碼。" + r.spoken + "。跟住講一次。", app.store.voiceRate)
        delay(3500)
        app.sound.sayAwait(r.spoken + "。", app.store.voiceRate)
        delay(1500)
        if (r.delayMs > 0) { phase = "wait"; delay(r.delayMs) }
        phase = "type"; app.sound.say(r.askSpoken)
    }
    val len = r.value.length
    fun press(dg: Char) { if (phase == "type" && typed.length < len) { typed += dg; app.sound.say(Memory.digits(dg.toString())) } }
    fun rub() { if (phase == "type" && typed.isNotEmpty()) typed = typed.dropLast(1) }
    fun check() {
        if (phase != "type" || typed.length < len) return
        phase = "over"
        val ok = typed == r.value
        done(ok)
        if (ok) { app.sound.chime(); app.sound.say("啱喇，" + r.spoken + "。") } else app.sound.say("係" + r.spoken + "。")
    }
    Frame(app.store, "記數字", back) {
        when (phase) {
            "show" -> {
                Question("記住這個號碼，跟着說一次。")
                Spacer(Modifier.height(20.dp))
                Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Pal.card).border(2.dp, Pal.ink, RoundedCornerShape(16.dp)).padding(horizontal = 28.dp, vertical = 16.dp)) {
                    T(r.shown.replace(r.value, spaced(r.value)), 56.sp, FontWeight.Bold)
                }
            }
            "wait" -> { Question("記住它……"); Spacer(Modifier.height(20.dp)); T("等一等，然後輸入。", 30.sp, FontWeight.SemiBold, Pal.muted) }
            else -> {
                Question(r.ask, sub = if (phase == "over") "號碼是 ${spaced(r.value)}" else "共 $len 個數字") { app.sound.say(r.askSpoken) }
                Spacer(Modifier.height(12.dp))
                // what he has typed: one box per digit, then the orange end line
                Row(verticalAlignment = Alignment.CenterVertically) {
                    for (i in 0 until len) {
                        val ch = typed.getOrNull(i)
                        val good = phase == "over" && ch == r.value[i]
                        Box(Modifier.padding(end = 8.dp).size(64.dp, 84.dp).clip(RoundedCornerShape(10.dp)).background(if (good) Pal.good else Pal.card)
                            .border(if (phase == "type" && i == typed.length) 4.dp else 2.dp, Pal.ink, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                            T(ch?.toString() ?: "", 52.sp, FontWeight.Bold, if (good) Color.White else Pal.ink)
                        }
                    }
                    Spacer(Modifier.width(4.dp)); Box(Modifier.size(8.dp, 90.dp).background(Pal.anchor))
                }
                if (phase == "over" && typed != r.value) { Spacer(Modifier.height(8.dp)); Row {
                    for (ch in r.value) Box(Modifier.padding(end = 8.dp).size(64.dp, 70.dp), contentAlignment = Alignment.Center) { T("$ch", 44.sp, FontWeight.Bold, Pal.muted) } } }
                Spacer(Modifier.height(14.dp))
                // the keypad, laid out like a phone's, keys large and apart
                if (phase == "type") Column {
                    for (row in listOf("123", "456", "789")) Row {
                        for (ch in row) { Box(Modifier.padding(end = 10.dp, bottom = 10.dp).width(110.dp)) { Btn("$ch", height = 70.dp, size = 40.sp) { press(ch) } } }
                    }
                    Row {
                        Box(Modifier.padding(end = 10.dp).width(110.dp)) { Btn("⌫", height = 70.dp, size = 34.sp, enabled = typed.isNotEmpty()) { rub() } }
                        Box(Modifier.padding(end = 10.dp).width(110.dp)) { Btn("0", height = 70.dp, size = 40.sp) { press('0') } }
                    }
                }
                if (phase == "type") {
                    for ((i, k) in Keys.numbers.withIndex()) KeyAction(k) { press(if (i == 9) '0' else '1' + i) }
                    KeyAction(Key.Backspace) { rub() }
                }
            }
        }
        Actions {
            when (phase) {
                "type" -> { Act("核對", primary = true, enabled = typed.length == len) { check() }; KeyAction(Key.Spacebar) { check() } }
                "over" -> { Act("下一題", primary = true) { next() }; KeyAction(Key.Spacebar) { next() } }
                else -> {}
            }
        }
    }
}

// ---- 剛才說了甚麼 ----

@Composable private fun SaidGame(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    var right by remember(round) { mutableStateOf(0) }
    var asked by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    val level = remember(round) { app.store.level("memory.said", 1) }
    val fresh = remember(round) { NoRepeat() }
    if (n >= Memory.SAID_ROUNDS) {
        LaunchedEffect(round) { app.store.setLevel("memory.said", Memory.nextLevel(level, if (asked == 0) 0.0 else right.toDouble() / asked)) }
        Done(app.store, "剛才說了甚麼", "完成了，做得好！", again = { round++ }, back = back,
            harder = if (level < Memory.MAX_LEVEL) ({ app.store.setLevel("memory.said", level + 1) }) else null)
        return
    }
    key(round, n) {
        val r = remember { fresh.next({ it.items.joinToString { s -> s.spoken } }) { Memory.said(level, Rng(System.nanoTime())) } }
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, Memory.SAID_ROUNDS)) {
            SaidRoundView(app, r, back, next = { n++ }) { ok ->
                asked++; if (ok) right++
                memoryLog(app, session, "said", r.level, ok, emptyMap())
            }
        }
    }
}

/**
 * The sentence is said (and shown too at level 1); then, after a wait at the higher levels, one question at a time with four
 * answers in one column. At the end the sentence is shown in writing with what he answered.
 */
@Composable internal fun SaidRoundView(app: App, r: Memory.SaidRound, back: () -> Unit, next: () -> Unit, startPhase: String = "hear", done: (Boolean) -> Unit) {
    var phase by remember { mutableStateOf(startPhase) }   // hear → wait → ask → over
    var q by remember { mutableStateOf(0) }
    var picked by remember { mutableStateOf<Int?>(null) }
    var hears by remember { mutableStateOf(0) }
    val spoken = r.items.joinToString("") { it.spoken }
    val replay = rememberCoroutineScope()
    LaunchedEffect(hears) {
        if (phase != "hear") return@LaunchedEffect
        app.sound.sayAwait("聽住。", app.store.voiceRate)
        for (it in r.items) { app.sound.sayAwait(it.spoken, app.store.voiceRate); delay(900) }
        if (r.delayMs > 0) { phase = "wait"; delay(r.delayMs) }
        phase = "ask"; app.sound.say(r.asks[0].first.spoken)
    }
    val (ask, opts) = r.asks[q.coerceAtMost(r.asks.lastIndex)]
    val answer = ask.options[0]
    Frame(app.store, "剛才說了甚麼", back) {
        when (phase) {
            "hear" -> {
                Question("聽一聽，記住說了甚麼。")
                Spacer(Modifier.height(16.dp))
                if (r.shownWhileHeard) Note(r.items.joinToString("") { it.shown }, 32.sp, bold = true)
                else T("（只聽，不看）", 30.sp, FontWeight.SemiBold, Pal.muted)
            }
            "wait" -> { Question("記住它……"); Spacer(Modifier.height(20.dp)); T("等一等，然後回答。", 30.sp, FontWeight.SemiBold, Pal.muted) }
            else -> {
                Question(ask.shown, sub = if (r.asks.size > 1) "第 ${q + 1} 條問題（共 ${r.asks.size} 條）" else null) { app.sound.say(ask.spoken) }
                if (phase == "over" && picked != null && q == r.asks.lastIndex) { Spacer(Modifier.height(8.dp)); Note("剛才說：" + r.items.joinToString("") { it.shown }, 26.sp, bold = true) }
                Spacer(Modifier.height(10.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(12.dp)) {
                    T("請選擇答案（共 ${opts.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted); Spacer(Modifier.height(8.dp))
                    opts.forEachIndexed { i, o ->
                        val look = when { picked == null -> Look.NORMAL; o == answer -> Look.RIGHT; i == picked -> Look.CHOSEN; else -> Look.DIM }
                        val pick = {
                            picked = i
                            val ok = o == answer
                            done(ok)
                            if (ok) app.sound.chime()
                            app.sound.say((if (ok) "啱喇，" else "係") + answer + "。")
                            if (q == r.asks.lastIndex) phase = "over"
                        }
                        Btn(o, look = look, enabled = picked == null, height = 76.dp, size = 30.sp) { pick() }
                        KeyAction(Keys.numbers[i], picked == null) { pick() }
                        if (i < opts.lastIndex) Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        Actions {
            when {
                // missed it? hear the sentence again, then the question (2027-01-02)
                phase == "ask" && picked == null -> Act("再聽一次") {
                    replay.launch { app.sound.sayAwait(spoken, app.store.voiceRate); app.sound.say(ask.spoken) }
                }
                phase == "ask" && picked != null -> { val go = { q++; picked = null; app.sound.say(r.asks[q].first.spoken) }
                    Act("下一條", primary = true) { go() }; KeyAction(Key.Spacebar) { go() } }
                phase == "over" -> { Act("再聽一次") { app.sound.say(spoken) }; Act("下一題", primary = true) { next() }; KeyAction(Key.Spacebar) { next() } }
                else -> {}
            }
        }
    }
}
