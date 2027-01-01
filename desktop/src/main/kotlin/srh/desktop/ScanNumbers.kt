package srh.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.desk.LogLine
import srh.desk.Rng
import srh.desk.Scan
import srh.desk.ScanBoard
import srh.desk.Shape
import srh.desk.Timing
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A line shape, ink on white. */
fun DrawScope.shape(s: Shape, color: Color, stroke: Float) {
    val w = size.width; val h = size.height; val st = Stroke(stroke, cap = StrokeCap.Round)
    when (s) {
        Shape.CIRCLE -> drawCircle(color, w * 0.36f, center, style = st)
        Shape.SQUARE -> drawRect(color, Offset(w * 0.16f, h * 0.16f), Size(w * 0.68f, h * 0.68f), style = st)
        Shape.TRIANGLE -> drawPath(Path().apply { moveTo(w / 2, h * 0.12f); lineTo(w * 0.88f, h * 0.84f); lineTo(w * 0.12f, h * 0.84f); close() }, color, style = st)
        Shape.DIAMOND -> drawPath(Path().apply { moveTo(w / 2, h * 0.1f); lineTo(w * 0.9f, h / 2); lineTo(w / 2, h * 0.9f); lineTo(w * 0.1f, h / 2); close() }, color, style = st)
        Shape.CROSS -> { drawLine(color, Offset(w / 2, h * 0.12f), Offset(w / 2, h * 0.88f), stroke, StrokeCap.Round); drawLine(color, Offset(w * 0.12f, h / 2), Offset(w * 0.88f, h / 2), stroke, StrokeCap.Round) }
        Shape.STAR -> drawPath(Path().apply {
            for (i in 0 until 10) { val r = if (i % 2 == 0) w * 0.42f else w * 0.18f; val a = -PI / 2 + i * PI / 5
                val x = w / 2 + (r * cos(a)).toFloat(); val y = h / 2 + (r * sin(a)).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }
            close() }, color, style = st)
    }
}

/**
 * Scanning: find every copy of one shape across a field that reaches the anchor line, then say "done". The field widens with the level
 * (55 % of the screen up to all of it). Saying "done" with targets left gives one cue to look right, then the missed ones are shown in place.
 */
@Composable fun ScanScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var boardNo by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    if (boardNo >= 3) { Done(app.store, "掃描", "三版都完成了！", again = { round++ }, back = back,
        harder = if (app.store.level("scan", 1) < Scan.maxLevel) ({ app.store.setLevel("scan", app.store.level("scan", 1) + 1) }) else null); return }
    key(round, boardNo) {
        val board = remember { Scan.make(app.store.level("scan", 1), Rng(System.nanoTime())) }
        CompositionLocalProvider(LocalProgress provides "第 ${boardNo + 1} 版／共 3 版") { ScanBoardView(app, board, session, back) { boardNo++ } }
    }
}

@Composable private fun ScanBoardView(app: App, board: ScanBoard, session: String, back: () -> Unit, next: () -> Unit) {
    val tapped = remember { mutableStateListOf<Int>() }
    var cued by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val started = remember { System.currentTimeMillis() }
    val found = board.items.count { it.target && it.index in tapped }
    LaunchedEffect(Unit) { app.sound.say("搵晒所有嘅${board.target.label}，由左邊睇到右邊，睇到橙色條線為止。") }
    // A clock, and his time compared with his earlier complete boards at this level (2027-01-01: to make finishing quickly fun).
    val before = remember { Timing.earlier(app.store.records().filter { it.right }, "desk_scan", "scan", board.level) }
    var elapsed by remember { mutableStateOf(0L) }
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(finished) { while (!finished) { elapsed = System.currentTimeMillis() - started; delay(1000) } }

    fun finish() {
        finished = true
        val ms = System.currentTimeMillis() - started; elapsed = ms
        val r = Scan.score(board, tapped.toSet(), cued)
        app.store.append(listOf(Scan.log(board, r, ms, System.currentTimeMillis(), session)))
        app.store.setLevel("scan", Scan.nextLevel(board.level, r))
        if (r.complete) {
            val (shown, said) = Timing.compare(ms, before); result = shown
            app.sound.chime(); app.sound.say("全部搵到喇！完成！$said")
        } else app.sound.say("仲有${r.total - r.found}個，喺有圈嘅位置。")
    }
    // Every one found: finished, without his having to press 我找完了 (2027-01-01).
    LaunchedEffect(found) { if (!finished && found == board.targets) finish() }
    fun done() {
        if (finished) { next(); return }
        if (found < board.targets && !cued) { cued = true; app.sound.say("右邊仲有，慢慢睇到橙色條線為止。"); return }
        finish()
    }

    Frame(app.store, "掃描：找到橙線", back, emphasis = cued && !finished, width = board.fieldWidth) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("找出所有", 30.sp, FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
            Canvas(Modifier.size(56.dp)) { shape(board.target, Pal.ink, 6f) }
            Spacer(Modifier.width(24.dp))
            T("已找到 $found 個", 26.sp, color = Pal.muted)
            Spacer(Modifier.width(24.dp))
            T("時間：" + Timing.say(elapsed), 26.sp, FontWeight.SemiBold, Pal.muted)
        }
        result?.let { T("完成！$it", 26.sp, FontWeight.Bold) }
        if (cued && !finished) T("右邊還有。慢慢看，看到橙線為止。", 26.sp, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val cell = 72.dp
            board.items.forEach { item ->
                val on = item.index in tapped
                val missed = finished && item.target && !on
                Box(Modifier.offset(maxWidth * item.x - cell / 2, maxHeight * item.y - cell / 2).size(cell).clip(CircleShape)
                    .background(if (on) Pal.soft else Color.Transparent)
                    .border(if (on) 4.dp else 0.dp, if (on) Pal.ink else Color.Transparent, CircleShape)
                    .clickable(remember { MutableInteractionSource() }, null, enabled = !finished) { if (Click.ok()) { if (on) tapped.remove(item.index) else tapped.add(item.index) } }
                    .padding(10.dp)) {
                    Canvas(Modifier.fillMaxSize()) { shape(item.shape, Pal.ink, 5f) }
                }
                if (missed) Canvas(Modifier.offset(maxWidth * item.x - cell / 2 - 6.dp, maxHeight * item.y - cell / 2 - 6.dp).size(cell + 12.dp)) {
                    drawCircle(Pal.anchor, size.width / 2 - 3f, style = Stroke(6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
                }
            }
        }
        Actions {
            Act(if (finished) "下一版" else "我找完了", primary = true) { done() }
        }
        KeyAction(Key.Spacebar) { done() }
    }
}

