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
import srh.desk.NumKind
import srh.desk.NumTask
import srh.desk.Numbers
import srh.desk.Rng
import srh.desk.Scan
import srh.desk.ScanBoard
import srh.desk.Shape
import srh.desk.Staircase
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
    if (boardNo >= 3) { Done(app.store, "掃描", "三版都完成了！", again = { round++ }, back = back); return }
    key(round, boardNo) {
        val board = remember { Scan.make(app.store.level("scan", 1), Rng(System.nanoTime())) }
        ScanBoardView(app, board, session, back) { boardNo++ }
    }
}

@Composable private fun ScanBoardView(app: App, board: ScanBoard, session: String, back: () -> Unit, next: () -> Unit) {
    val tapped = remember { mutableStateListOf<Int>() }
    var cued by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val started = remember { System.currentTimeMillis() }
    val found = board.items.count { it.target && it.index in tapped }
    LaunchedEffect(Unit) { app.sound.say("搵晒所有嘅${board.target.label}，由左邊睇到右邊，睇到橙色條線為止。") }

    fun finish() {
        finished = true
        val r = Scan.score(board, tapped.toSet(), cued)
        app.store.append(listOf(Scan.log(board, r, System.currentTimeMillis() - started, System.currentTimeMillis(), session)))
        app.store.setLevel("scan", Scan.nextLevel(board.level, r))
        if (r.complete) { app.sound.chime(); app.sound.say("全部搵到喇！") } else app.sound.say("仲有${r.total - r.found}個，喺有圈嘅位置。")
    }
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
        }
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

/** Number and time practice: eight tasks a session, rotating arrays (times tables), comparing, the vertical number line and the clock. */
@Composable fun NumbersScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    val stairs = remember(round) { NumKind.values().associateWith { Staircase(app.store.level("num." + it.name, 1)) } }
    val order = listOf(NumKind.ARRAY, NumKind.CLOCK, NumKind.COMPARE, NumKind.LINE)
    if (n >= 8) { Done(app.store, "數字和時間", "完成了，做得好！", again = { round++ }, back = back); return }
    key(round, n) {
        val kind = order[n % order.size]
        val task = remember { Numbers.make(kind, stairs.getValue(kind).level, Rng(System.nanoTime())) }
        NumberTaskView(app, task, back, next = { n++ }) { right, hinted, chosenTag, ms ->
            val st = stairs.getValue(kind); st.record(right, hinted); app.store.setLevel("num." + kind.name, st.level)
            app.store.append(listOf(LogLine.of("type" to "desk_number", "session" to session, "at" to System.currentTimeMillis(), "kind" to kind.name,
                "level" to task.level, "right" to right, "hinted" to hinted, "chosen" to chosenTag, "ms" to ms)))
        }
    }
}

@Composable internal fun NumberTaskView(app: App, task: NumTask, back: () -> Unit, next: () -> Unit, record: (Boolean, Boolean, String, Long) -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    var hinted by remember { mutableStateOf(false) }
    val started = remember { System.currentTimeMillis() }
    val right = task.options.indexOfFirst { it.correct }
    LaunchedEffect(Unit) { app.sound.say(task.spoken) }
    // Picture on the left; question, answer area and actions beside it, each in its own band.
    Frame(app.store, "數字和時間：" + task.kind.title, back, width = maxOf(app.store.contentWidth, 0.62f)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            Visual(task)
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Question(task.prompt) { app.sound.say(task.spoken) }
                if (hinted && picked == null) { Spacer(Modifier.height(8.dp)); Note("提示：" + task.hint, 22.sp) }
                if (picked != null) { Spacer(Modifier.height(8.dp)); Note(task.after, 26.sp, bold = true) }
                Spacer(Modifier.height(12.dp))
                Options(task.options.map { it.shown }, picked, if (picked != null) right else null, height = 58.dp) { i ->
                    picked = i
                    val ok = task.options[i].correct
                    if (ok) app.sound.chime()
                    app.sound.say((if (ok) "啱喇。" else "") + task.afterSpoken)
                    record(ok, hinted, task.options[i].tag, System.currentTimeMillis() - started)
                }
                Actions {
                    if (picked == null) {
                        Act("提示") { hinted = true; app.sound.say(task.hintSpoken) }
                        KeyAction(Key.Zero) { hinted = true; app.sound.say(task.hintSpoken) }
                    } else {
                        Act("下一題", primary = true) { next() }
                        KeyAction(Key.Spacebar) { next() }
                    }
                }
            }
        }
    }
}

/** The picture for a number task, drawn on the left: rows of dots, a vertical number line, a clock face, or dots for small numbers. */
@Composable private fun Visual(t: NumTask) {
    val tm = rememberTextMeasurer()
    when (t.kind) {
        NumKind.ARRAY -> {
            val d = if (t.cols > 6) 22.dp else 30.dp
            Column { repeat(t.rows) { Row { repeat(t.cols) { Box(Modifier.padding(5.dp).size(d).clip(CircleShape).background(Pal.ink)) } } } }
        }
        NumKind.COMPARE -> if (t.level == 1) Column {
            for (v in listOf(t.a, t.b)) { Row(verticalAlignment = Alignment.CenterVertically) {
                T("$v", 40.sp, FontWeight.Bold, modifier = Modifier.width(60.dp))
                repeat(v) { Box(Modifier.padding(3.dp).size(18.dp).clip(CircleShape).background(Pal.ink)) } }
                Spacer(Modifier.height(16.dp)) }
        } else Spacer(Modifier.size(1.dp))
        NumKind.LINE -> Canvas(Modifier.width(230.dp).height(440.dp)) {
            val x = size.width * 0.5f; val top = 20f; val bot = size.height - 20f
            drawLine(Pal.ink, Offset(x, top), Offset(x, bot), 6f)
            val step = if (t.lineMax == 10) 1 else if (t.level == 2) 10 else 5
            var v = 0
            while (v <= t.lineMax) {
                val y = bot - (bot - top) * v / t.lineMax
                val major = v == 0 || v == t.lineMax || (t.lineMax == 100 && v % 50 == 0)
                drawLine(Pal.ink, Offset(x - if (major) 22f else 12f, y), Offset(x + if (major) 22f else 12f, y), if (major) 5f else 3f)
                if (major) drawText(tm, "$v", Offset(x + 30f, y - 16f), style = txt(22.sp, FontWeight.Bold))
                v += step
            }
            val y = bot - (bot - top) * t.lineValue / t.lineMax
            drawPath(Path().apply { moveTo(x - 30f, y); lineTo(x - 70f, y - 18f); lineTo(x - 70f, y + 18f); close() }, Pal.anchor)
            drawLine(Pal.anchor, Offset(x - 110f, y), Offset(x - 65f, y), 8f, StrokeCap.Round)
        }
        NumKind.CLOCK -> Canvas(Modifier.size(300.dp)) {
            val c = center; val r = size.minDimension / 2 - 10f
            drawCircle(Color.White, r, c); drawCircle(Pal.ink, r, c, style = Stroke(6f))
            // the right half of the face, where 1 to 5 are, is marked with the orange anchor colour: look here too
            drawArc(Pal.anchor, -90f, 180f, false, Offset(c.x - r - 10f, c.y - r - 10f), Size(2 * r + 20f, 2 * r + 20f), style = Stroke(6f))
            for (h in 1..12) {
                val a = -PI / 2 + h * PI / 6
                val p = Offset(c.x + (r * 0.8f * cos(a)).toFloat(), c.y + (r * 0.8f * sin(a)).toFloat())
                val lay = tm.measure("$h", txt(24.sp, FontWeight.Bold))
                drawText(lay, topLeft = Offset(p.x - lay.size.width / 2, p.y - lay.size.height / 2))
            }
            val ha = -PI / 2 + ((t.hour % 12) + t.minute / 60.0) * PI / 6
            val ma = -PI / 2 + t.minute * PI / 30
            drawLine(Pal.ink, c, Offset(c.x + (r * 0.48f * cos(ha)).toFloat(), c.y + (r * 0.48f * sin(ha)).toFloat()), 12f, StrokeCap.Round)
            drawLine(Pal.ink, c, Offset(c.x + (r * 0.72f * cos(ma)).toFloat(), c.y + (r * 0.72f * sin(ma)).toFloat()), 6f, StrokeCap.Round)
            drawCircle(Pal.ink, 10f, c)
        }
    }
}
