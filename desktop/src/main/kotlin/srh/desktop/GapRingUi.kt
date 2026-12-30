package srh.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import srh.desk.GapRing
import srh.desk.LogLine
import srh.desk.Rng

/** 缺口向哪邊: [GapRing.TRIALS] rings a session; the level moves after it (see srh.desk.GapRing). */
@Composable fun GapRingScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    var right by remember(round) { mutableStateOf(0) }
    val times = remember(round) { mutableListOf<Long>() }
    val session = remember(round) { app.session() }
    val level = remember(round) { app.store.level("gapring", 1) }
    // He or the carer picks the level before each set (2026-12-30); the stored level is chosen to begin with.
    var picking by remember(round) { mutableStateOf(true) }
    if (picking) {
        Frame(app.store, "缺口向哪邊", back) {
            Question("選擇程度", sub = "現在是第 $level 級。")
            Spacer(Modifier.height(8.dp))
            GapRing.levelNames.forEachIndexed { i, name ->
                val lv = i + 1
                Btn("$lv　$name", look = if (lv == level) Look.PRIMARY else Look.NORMAL, height = 64.dp, size = 26.sp) {
                    app.store.setLevel("gapring", lv); picking = false
                }
                KeyAction(Keys.numbers[i]) { app.store.setLevel("gapring", lv); picking = false }
                Spacer(Modifier.height(8.dp))
            }
        }
        return
    }
    val playing = remember(round, picking) { app.store.level("gapring", 1) }
    if (n >= GapRing.TRIALS) {
        LaunchedEffect(round) { app.store.setLevel("gapring", GapRing.nextLevel(playing, right, n, times.sorted().getOrElse(times.size / 2) { 0L })) }
        Done(app.store, "缺口向哪邊", "完成了，做得好！", again = { round++ }, back = back,
            harder = if (playing < GapRing.MAX_LEVEL) ({ app.store.setLevel("gapring", playing + 1) }) else null)
        return
    }
    key(round, n) {
        val t = remember { GapRing.trial(playing, Rng(System.nanoTime())) }
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, GapRing.TRIALS)) {
            GapRingTrial(app, t, back, first = n == 0, next = { n++ }) { ok, chosen, ms ->
                if (ok) right++; times += ms
                app.store.append(listOf(LogLine.of("type" to "desk_gapring", "at" to System.currentTimeMillis(), "session" to session,
                    "level" to t.level, "right" to ok, "gap" to t.gap, "chosen" to chosen, "ms" to ms)))
            }
        }
    }
}

/** A ring with a gap (a Landolt C), the gap at [gapDeg] degrees clockwise from the right; [ink] its colour. */
private fun DrawScope.gapRing(c: Offset, r: Float, gapDeg: Float, ink: Color) {
    val w = r * 0.42f
    val half = 26f   // half the gap, in degrees: the gap is about as wide as the ring is thick
    drawArc(ink, gapDeg + half, 360f - 2 * half, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(w, cap = StrokeCap.Butt))
}

/**
 * One ring: it turns where he can see it, slides and jumps to the right, stops, and he looks at where its gap points; then it goes
 * and the rings to pick from appear across the screen. The orange line on the right is where looking stops.
 */
@Composable internal fun GapRingTrial(app: App, t: GapRing.Trial, back: () -> Unit, first: Boolean, next: () -> Unit, startPhase: String = "",
                                     done: (Boolean, Int, Long) -> Unit) {
    var phase by remember { mutableStateOf(startPhase.ifEmpty { if (first) "ready" else "spin" }) }   // ready → spin → move → hold → pick → over
    var x by remember { mutableStateOf(t.startX) }
    var angle by remember { mutableStateOf(0f) }
    var picked by remember { mutableStateOf<Int?>(null) }
    var shown by remember { mutableStateOf(0L) }
    val ink = Pal.ink.copy(alpha = t.contrast)
    val final = t.gap * 45f
    LaunchedEffect(phase == "ready") {
        if (phase == "ready") { app.sound.say(if (t.endX > t.startX) "個圓圈會轉，然後走去右邊。停咗之後，睇吓個缺口向邊。撳開始。" else "個圓圈會喺右邊轉。停咗之後，睇吓個缺口向邊。撳開始。"); return@LaunchedEffect }
        if (phase != "spin") return@LaunchedEffect
        // turn about two rounds, slowing to a stop in the last place
        val spin = 1600L; val t0 = System.currentTimeMillis()
        while (true) {
            val f = ((System.currentTimeMillis() - t0).toFloat() / spin).coerceAtMost(1f)
            angle = final - 720f * (1 - f) * (1 - f)
            if (f >= 1f) break
            delay(16)
        }
        if (t.endX > t.startX) {
            phase = "move"
            val slide = 700L; val t1 = System.currentTimeMillis()
            while (true) {
                val f = ((System.currentTimeMillis() - t1).toFloat() / slide).coerceAtMost(1f)
                x = t.startX + (t.midX - t.startX) * f
                if (f >= 1f) break
                delay(16)
            }
            delay(250); x = t.endX   // the jump
        }
        phase = "hold"
        app.sound.say("個缺口向邊？")
        delay(2200)
        phase = "pick"; shown = System.currentTimeMillis()
        app.sound.say("邊個圓圈嘅缺口同佢一樣？")
    }
    LaunchedEffect(picked) {
        if (picked != null) { delay(2200); next() }
    }
    val screen = LocalScreen.current
    val areaW = screen.width - 120.dp
    val areaH = (screen.height - 300.dp).coerceAtLeast(300.dp)
    val r: Dp = minOf(areaH / 7, 80.dp)
    Frame(app.store, "缺口向哪邊", back, width = 1f) {
        Question(when (phase) {
            "ready" -> if (t.endX > t.startX) "圓圈轉動後會走向右邊。停下來時，看缺口向哪邊。" else "圓圈會在右邊轉動。停下來時，看缺口向哪邊。"
            "pick", "over" -> "哪一個圓圈的缺口和剛才一樣？"
            else -> "看着圓圈，跟着它走。"
        }, sub = if (picked != null) "缺口" + GapRing.names[t.gap].first else null)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.size(areaW, areaH)) {
            Canvas(Modifier.fillMaxSize()) {
                // the orange line: look as far as here
                drawLine(Pal.anchor, Offset(size.width - 4f, 0f), Offset(size.width - 4f, size.height), 8f)
                if (phase == "spin" || phase == "move" || phase == "hold")
                    gapRing(Offset(size.width * x, size.height * t.y), r.toPx(), angle, ink)
            }
            if (phase == "pick" || phase == "over") t.options.forEachIndexed { i, o ->
                val isRight = i == t.answer
                Box(Modifier.offset(areaW * o.x - r * 1.4f, areaH * o.y - r * 1.4f).size(r * 2.8f).clip(CircleShape)
                    .clickable(enabled = picked == null) {
                        if (Click.ok()) {
                            picked = i; phase = "over"
                            val ok = isRight
                            done(ok, o.gap, System.currentTimeMillis() - shown)
                            if (ok) { app.sound.chime(); app.sound.say("啱喇！") } else app.sound.say("個缺口" + GapRing.names[t.gap].second + "。")
                        } }) {
                    Canvas(Modifier.fillMaxSize()) {
                        val c = Offset(size.width / 2, size.height / 2)
                        gapRing(c, r.toPx(), o.gap * 45f, if (picked != null && isRight) Pal.good else ink)
                        if (picked == i && !isRight) drawCircle(Pal.muted, size.minDimension / 2 - 4f, c, style = Stroke(4f))
                        if (picked != null && isRight) drawCircle(Pal.good, size.minDimension / 2 - 4f, c, style = Stroke(8f))
                    }
                }
            }
        }
        Actions {
            if (phase == "ready") { val go = { phase = "spin" }; Act("開始", primary = true) { go() }; KeyAction(Key.Spacebar) { go() } }
        }
    }
}
