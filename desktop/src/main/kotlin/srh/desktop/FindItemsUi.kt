package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import srh.desk.FindItems
import srh.desk.LogLine
import srh.desk.NamingSession
import srh.desk.Rng
import srh.desk.Timing

/** 找日常用品: [FindItems.BOARDS] boards a set; the level moves after it (see srh.desk.FindItems). */
@Composable fun FindItemsScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var boardNo by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    val level = remember(round) { app.store.level("finditems", 1) }
    val times = remember(round) { mutableListOf<Long>() }
    var clean by remember(round) { mutableStateOf(0) }
    var unfinished by remember(round) { mutableStateOf(0) }
    val pool = remember { FindItems.pool(app.bank.words, Pack::hasPicture) }
    if (boardNo >= FindItems.BOARDS) {
        LaunchedEffect(round) { app.store.setLevel("finditems", FindItems.nextLevel(level, clean, unfinished, times.sorted().getOrElse(times.size / 2) { 0L })) }
        Done(app.store, "找日常用品", "三版都完成了！", again = { round++ }, back = back,
            harder = if (level < FindItems.MAX_LEVEL) ({ app.store.setLevel("finditems", level + 1) }) else null)
        return
    }
    key(round, boardNo) {
        val board = remember { FindItems.make(level, pool, Rng(System.nanoTime())) }
        CompositionLocalProvider(LocalProgress provides "第 ${boardNo + 1} 版／共 ${FindItems.BOARDS} 版") {
            FindItemsBoard(app, board, back, next = { boardNo++ }) { complete, wrong, ms ->
                if (complete) times += ms else unfinished++
                if (complete && wrong == 0) clean++
                app.store.append(listOf(LogLine.of("type" to "desk_find", "at" to System.currentTimeMillis(), "session" to session, "level" to board.level,
                    "right" to complete, "wrong_taps" to wrong, "find" to board.find.size, "ms" to ms)))
            }
        }
    }
}

/**
 * One board: the things to find, each with its photo and name, at the top; the photos below, across the screen to the orange line.
 * A right photo stays marked in green; a wrong one gets only a quiet 「唔係呢個」. All found: 完成 by itself, with the time.
 */
@Composable internal fun FindItemsBoard(app: App, b: FindItems.Board, back: () -> Unit, next: () -> Unit, log: (Boolean, Int, Long) -> Unit) {
    val found = remember { mutableStateListOf<String>() }
    var wrong by remember { mutableStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    var gaveUp by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val started = remember { System.currentTimeMillis() }
    var elapsed by remember { mutableStateOf(0L) }
    val before = remember { Timing.earlier(app.store.records().filter { it.right }, "desk_find", "find", b.level) }
    val names = b.find.joinToString("、") { it.yue }
    LaunchedEffect(Unit) { app.sound.say("搵出$names。由左邊睇到右邊，睇到橙色條線為止。") }
    LaunchedEffect(finished) { while (!finished) { elapsed = System.currentTimeMillis() - started; delay(1000) } }
    fun finish(complete: Boolean) {
        finished = true
        val ms = System.currentTimeMillis() - started; elapsed = ms
        log(complete, wrong, ms)
        if (complete) { val (shown, said) = Timing.compare(ms, before); result = shown; app.sound.chime(); app.sound.say("全部搵到喇！完成！$said") }
    }
    fun tap(s: FindItems.Spot) {
        if (finished || s.item.id in found) return
        if (s.target) {
            found += s.item.id
            if (found.size == b.find.size) finish(true) else app.sound.say(s.item.yue)
        } else { wrong++; app.sound.say("唔係呢個。") }
    }
    Frame(app.store, "找日常用品", back, width = b.fieldWidth) {
        // the list to find, in one row at the left: photo and name, ticked once found
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("找出：", 28.sp, FontWeight.Bold); Spacer(Modifier.width(8.dp))
            b.find.forEach { f ->
                Row(Modifier.padding(end = 14.dp).clip(RoundedCornerShape(10.dp)).background(if (f.id in found) Pal.soft else Pal.card)
                    .border(2.dp, if (f.id in found) Pal.ink else Pal.hairline, RoundedCornerShape(10.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Picture(f.id, 56.dp); Spacer(Modifier.width(6.dp))
                    T(NamingSession.shownWord(f), 24.sp, FontWeight.Bold)
                    if (f.id in found) { Spacer(Modifier.width(4.dp)); Check(Modifier.size(28.dp)) }
                }
            }
            Spacer(Modifier.weight(1f))
            T("時間：" + Timing.say(elapsed), 24.sp, FontWeight.SemiBold, Pal.muted)
        }
        result?.let { T("完成！$it", 24.sp, FontWeight.Bold) }
        Spacer(Modifier.height(6.dp))
        // The field is sized from the window (a scrolling page gives no height to fill): large photos, well apart.
        val screen = LocalScreen.current
        val areaW = screen.width * b.fieldWidth - 90.dp
        val areaH = (screen.height - 290.dp).coerceAtLeast(300.dp)
        Box(Modifier.size(areaW, areaH)) {
            val maxWidth = areaW; val maxHeight = areaH
            val cell = minOf(maxWidth / b.cols, maxHeight / b.rows)
            val pic = minOf(cell * 0.82f, 170.dp)
            b.spots.forEach { s ->
                val on = s.item.id in found
                val missed = gaveUp && s.target && !on
                Box(Modifier.offset(maxWidth * s.x - pic / 2, maxHeight * s.y - pic / 2).size(pic).clip(RoundedCornerShape(12.dp))
                    .border(if (on || missed) 5.dp else 0.dp, if (on) Pal.good else if (missed) Pal.anchor else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable(remember { MutableInteractionSource() }, null, enabled = !finished) { if (Click.ok()) tap(s) }) {
                    Picture(s.item.id, pic)
                }
            }
        }
        Actions {
            if (finished) { Act("下一版", primary = true) { next() }; KeyAction(androidx.compose.ui.input.key.Key.Spacebar) { next() } }
            else Act("找不到，給我看") { gaveUp = true; finish(false); app.sound.say("喺有橙色框嘅位置。") }
        }
    }
}
