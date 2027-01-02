package srh.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Notebook Ink (docs/design.md), the same look as the phone app: paper, navy ink, high contrast. Right is green with a tick, wrong red with a cross (switchable). */
object Pal {
    val paper = Color(0xFFF8F7F3)
    val card = Color.White
    val ink = Color(0xFF1B2B5B)
    val muted = Color(0xFF46517A)
    val soft = Color(0xFFE6EAF5)
    val hairline = Color(0xFFCBD3E6)
    /** The anchor line at the right edge of the content: orange, never used for right or wrong. */
    val anchor = Color(0xFFD4541B)
    /** Right and wrong, as the lead asked (2026-12-21): green with a tick, red with a cross; "close" is amber. The shapes carry the
     *  meaning too, so red-green colour blindness loses nothing. The carer can switch the colours off (then navy and pale blue). */
    val good = Color(0xFF2E7D32)
    val bad = Color(0xFFC62828)
    val near = Color(0xFFB26A00)
    var colours = true
}

/** Chinese text in a Traditional (Hong Kong) font: the zh-HK locale makes the system pick Microsoft JhengHei, not a Simplified-style font. */
fun txt(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: Color = Pal.ink) =
    TextStyle(fontSize = size, fontWeight = weight, color = color, lineHeight = size * 1.3, localeList = LocaleList("zh-HK"))

@Composable fun T(s: String, size: TextUnit = 24.sp, weight: FontWeight = FontWeight.Normal, color: Color = Pal.ink, modifier: Modifier = Modifier) =
    Text(s, style = txt(size, weight, color), modifier = modifier)

/**
 * Keyboard shortcuts for the screen on top: Space is always the main action, 1 to 4 the options top to bottom. Mouse is the main input
 * (the patient uses a mouse with his right hand); keys are a second way for the carer or on a bad day.
 */
class Keys {
    private val handlers = mutableStateMapOf<Key, () -> Unit>()
    fun set(k: Key, f: () -> Unit) { handlers[k] = f }
    fun clear(k: Key) { handlers.remove(k) }
    fun handle(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown) return false
        val k = when (e.key) { Key.NumPad1 -> Key.One; Key.NumPad2 -> Key.Two; Key.NumPad3 -> Key.Three; Key.NumPad4 -> Key.Four; Key.NumPad5 -> Key.Five; Key.NumPad6 -> Key.Six; Key.NumPad7 -> Key.Seven; Key.NumPad8 -> Key.Eight; Key.NumPad9 -> Key.Nine; Key.NumPad0 -> Key.Zero; Key.Enter, Key.NumPadEnter -> Key.Spacebar; else -> e.key }
        val f = handlers[k] ?: return false
        if (!Click.ok()) return true
        f(); return true
    }
    companion object { val numbers = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine, Key.Zero) }
}
val LocalKeys = staticCompositionLocalOf { Keys() }

/** A key for as long as the calling composable is on screen. */
@Composable fun KeyAction(k: Key, enabled: Boolean = true, f: () -> Unit) {
    val keys = LocalKeys.current
    val cur by rememberUpdatedState(f)
    DisposableEffect(k, enabled) { if (enabled) keys.set(k) { cur() }; onDispose { keys.clear(k) } }
}

/**
 * The next question of a set, never the same as one of the last few (2027-01-02: 「同一題接連出現兩次」): [make] is asked again
 * while [keyOf] matches a recent one. One per set, kept across its questions.
 */
class NoRepeat(private val keep: Int = 3) {
    private val recent = ArrayDeque<String>()
    fun <T> next(keyOf: (T) -> String, make: () -> T): T {
        var t = make(); var tries = 0
        while (keyOf(t) in recent && tries++ < 40) t = make()
        recent.addLast(keyOf(t)); while (recent.size > keep) recent.removeFirst()
        return t
    }
}

/** Repeated clicks within 0.4 s count once (tremor, double-click habit, a second press while the first is still being handled). */
object Click {
    private var last = 0L
    fun ok(): Boolean { val now = System.currentTimeMillis(); if (now - last < 400) return false; last = now; return true }
}

enum class Look { PRIMARY, NORMAL, RIGHT, CHOSEN, DIM }

/**
 * The one button of the app: full width of the content column, at least 76 dp tall, its key at the left, the label after it.
 * The whole row is the target (no aiming at small text). It acts on release, so sliding off cancels a press.
 * RIGHT: the right answer after answering (ink fill and a check); CHOSEN: what he picked when it was not right (soft fill, no colour cue).
 */
@Composable fun Btn(label: String, key: String? = null, look: Look = Look.NORMAL, enabled: Boolean = true, height: Dp = 72.dp,
                    size: TextUnit = 26.sp, leading: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val dark = look == Look.PRIMARY || look == Look.RIGHT || (look == Look.CHOSEN && Pal.colours)
    val bg = when (look) { Look.PRIMARY -> Pal.ink; Look.RIGHT -> if (Pal.colours) Pal.good else Pal.ink
        Look.CHOSEN -> if (Pal.colours) Pal.bad else Pal.soft; Look.DIM -> Pal.paper; else -> Pal.card }
    val fg = if (dark) Color.White else if (look == Look.DIM) Pal.muted else Pal.ink
    Row(
        Modifier.fillMaxWidth().heightIn(min = height).clip(RoundedCornerShape(12.dp)).background(bg)
            .border(if (pressed) 4.dp else 2.dp, if (look == Look.DIM) Pal.hairline else Pal.ink, RoundedCornerShape(12.dp))
            .clickable(src, indication = null, enabled = enabled) { if (Click.ok()) onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let { it(); Spacer(Modifier.width(16.dp)) }
        T(label, size, FontWeight.SemiBold, fg, Modifier.weight(1f))
        if (look == Look.RIGHT) { Check(Modifier.size(34.dp), Color.White) }
        if (look == Look.CHOSEN) { Cross(Modifier.size(30.dp), if (Pal.colours) Color.White else Pal.ink) }
    }
}

/**
 * The answer area: its own tinted panel, separate from the question above and the actions below, with the options in one column,
 * top to bottom. The header says how many there are, so he keeps looking until he has seen them all.
 */
@Composable fun Options(labels: List<String>, answered: Int?, rightIndex: Int?, enabled: Boolean = true, height: Dp = 72.dp, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(16.dp)) {
        T("請選擇答案（共 ${labels.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted)
        Spacer(Modifier.height(10.dp))
        labels.forEachIndexed { i, l ->
            val look = when {
                answered == null -> Look.NORMAL
                i == rightIndex -> Look.RIGHT
                i == answered -> Look.CHOSEN
                else -> Look.DIM
            }
            Btn(l, null, look, enabled = enabled && answered == null, height = height, size = 28.sp) { onPick(i) }
            KeyAction(Keys.numbers[i], enabled && answered == null) { onPick(i) }
            if (i < labels.lastIndex) Spacer(Modifier.height(10.dp))
        }
    }
}

/** The question: large, bold, on its own white card, with a button to hear it again. */
@Composable fun Question(text: String, sub: String? = null, lead: String? = null, onReplay: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.card).border(2.dp, Pal.ink, RoundedCornerShape(16.dp)).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            lead?.let { T(it, 30.sp, FontWeight.SemiBold); Spacer(Modifier.height(4.dp)) }   // the sum or story the question is about
            T(text, 36.sp, FontWeight.Bold)
            sub?.let { T(it, 22.sp, color = Pal.muted) }
        }
        if (onReplay != null) { Spacer(Modifier.width(12.dp)); Replay(onReplay) }
    }
}

/** A round "hear it again" button with a speaker drawn in line style. */
@Composable fun Replay(onClick: () -> Unit) {
    Box(Modifier.size(64.dp).clip(CircleShape).background(Pal.soft).border(2.dp, Pal.ink, CircleShape)
        .clickable(remember { MutableInteractionSource() }, null) { if (Click.ok()) onClick() }, contentAlignment = Alignment.Center) {
        Speaker(Modifier.size(34.dp))
    }
}

@Composable fun Speaker(modifier: Modifier, color: Color = Pal.ink) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val st = Stroke(w * 0.08f, cap = StrokeCap.Round)
        drawPath(Path().apply { moveTo(w * 0.1f, h * 0.38f); lineTo(w * 0.3f, h * 0.38f); lineTo(w * 0.52f, h * 0.18f); lineTo(w * 0.52f, h * 0.82f); lineTo(w * 0.3f, h * 0.62f); lineTo(w * 0.1f, h * 0.62f); close() }, color, style = st)
        drawArc(color, -45f, 90f, false, Offset(w * 0.45f, h * 0.3f), androidx.compose.ui.geometry.Size(w * 0.3f, h * 0.4f), style = st)
        drawArc(color, -50f, 100f, false, Offset(w * 0.42f, h * 0.15f), androidx.compose.ui.geometry.Size(w * 0.5f, h * 0.7f), style = st)
    }
}

/**
 * Actions (hint, hear again, next, done): a separate row at the bottom of the column, pill-shaped so they never look like answers.
 * The main one (next / done / say it) is filled; the others are outlined.
 */
@Composable fun ColumnScope.Actions(content: @Composable RowScope.() -> Unit) {
    Spacer(Modifier.weight(1f))
    Box(Modifier.fillMaxWidth().height(1.dp).background(Pal.hairline))
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable fun Act(label: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val shape = RoundedCornerShape(40.dp)
    Row(Modifier.heightIn(min = 64.dp).widthIn(min = if (primary) 240.dp else 150.dp).clip(shape).background(if (primary) Pal.ink else Pal.paper)
        .border(if (pressed) 4.dp else 2.dp, Pal.ink, shape).clickable(src, null, enabled = enabled) { if (Click.ok()) onClick() }.padding(horizontal = 26.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        T(label, 24.sp, FontWeight.Bold, if (primary) Color.White else Pal.ink)
        if (primary) { Spacer(Modifier.width(12.dp)); Arrow(Modifier.size(26.dp), Color.White) }
    }
}

@Composable fun Arrow(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val st = w * 0.12f
        drawLine(color, Offset(w * 0.12f, h / 2), Offset(w * 0.85f, h / 2), st, StrokeCap.Round)
        drawLine(color, Offset(w * 0.55f, h * 0.2f), Offset(w * 0.88f, h / 2), st, StrokeCap.Round)
        drawLine(color, Offset(w * 0.55f, h * 0.8f), Offset(w * 0.88f, h / 2), st, StrokeCap.Round)
    }
}

/** A cross: the answer chosen was not right. */
@Composable fun Cross(modifier: Modifier, color: Color = Pal.ink) {
    Canvas(modifier) {
        val w = size.width; val h = size.height; val st = w * 0.12f
        drawLine(color, Offset(w * 0.2f, h * 0.2f), Offset(w * 0.8f, h * 0.8f), st, StrokeCap.Round)
        drawLine(color, Offset(w * 0.8f, h * 0.2f), Offset(w * 0.2f, h * 0.8f), st, StrokeCap.Round)
    }
}

/** A check mark drawn once (no looping motion). */
@Composable fun Check(modifier: Modifier, color: Color = Pal.ink, animate: Boolean = false) {
    val p = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { if (animate) p.animateTo(1f, tween(450)) }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val a = Offset(w * 0.15f, h * 0.55f); val b = Offset(w * 0.42f, h * 0.8f); val c = Offset(w * 0.88f, h * 0.22f)
        val t = p.value
        val path = Path().apply {
            moveTo(a.x, a.y)
            if (t < 0.4f) { val k = t / 0.4f; lineTo(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k) }
            else { lineTo(b.x, b.y); val k = (t - 0.4f) / 0.6f; lineTo(b.x + (c.x - b.x) * k, b.y + (c.y - b.y) * k) }
        }
        drawPath(path, color, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round))
    }
}

/**
 * Every patient screen: a content column from the left edge (the carer sets how wide, 60 % by default), then the orange anchor line,
 * then empty paper. Nothing to look at or press is ever placed right of the line. [emphasis] thickens the line once, as a cue to look right.
 */
/**
 * How far through a set he is, e.g. "第 3 題／共 8 題", shown at the right end of the title row on every page of the set (2026-12-24:
 * "在右上角列出做題數目，讓使用者知道還有多少題要做"). Provided by the screen that runs the set.
 */
val LocalProgress = androidx.compose.runtime.compositionLocalOf<String?> { null }
/** [done] of [total] as a row of blocks, filled ones first: how much is left without reading a number. */
@Composable fun Blocks(done: Int, total: Int) {
    Row {
        repeat(total) { i ->
            Box(Modifier.size(if (total > 12) 18.dp else 26.dp).clip(RoundedCornerShape(5.dp)).background(if (i < done) Pal.ink else Pal.hairline))
            if (i < total - 1) Spacer(Modifier.width(6.dp))
        }
    }
}
fun progressText(n: Int, of: Int) = "第 ${minOf(n, of)} 題／共 $of 題"

@Composable fun Frame(store: Store, title: String, onBack: (() -> Unit)?, emphasis: Boolean = false, width: Float? = null, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Pal.paper)) {
        // Never wider than leaves room for the anchor line: at full width the line went off screen (2026-12-22, scanning).
        val w = minOf(maxWidth * (width ?: store.contentWidth), maxWidth - 40.dp)
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(w).fillMaxHeight().padding(start = 28.dp, end = 20.dp, top = 16.dp, bottom = 16.dp)) {
                Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        Act("返回") { onBack() }
                        KeyAction(Key.Escape) { onBack() }
                        Spacer(Modifier.width(20.dp))
                    }
                    T(title, 26.sp, FontWeight.Bold, Pal.muted, modifier = Modifier.weight(1f))
                    LocalProgress.current?.let { T(it, 28.sp, FontWeight.Bold) }
                }
                Spacer(Modifier.height(12.dp))
                ScrollArea(content)
            }
            Anchor(emphasis)
        }
    }
}

/**
 * The page body. When it fits the window it is laid out exactly as before (actions at the bottom); when it does not, it scrolls,
 * with a wide scroll bar at its right edge, inside the anchor line (2026-12-24: "一個版面的資料太多，可否有碌上碌落嘅 bar").
 * The body's natural height is asked first; a body with a list that cannot say its height keeps the window height (its list scrolls).
 */
@Composable private fun ColumnScope.ScrollArea(content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val view = constraints.maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).layout { m, c ->
            val need = try { m.minIntrinsicHeight(c.maxWidth) } catch (_: Throwable) { 0 }
            val h = maxOf(view, need)
            val p = m.measure(c.copy(minHeight = h, maxHeight = h))
            layout(p.width, p.height) { p.place(0, 0) }
        }, content = content)
        if (scroll.maxValue > 0) androidx.compose.foundation.VerticalScrollbar(androidx.compose.foundation.rememberScrollbarAdapter(scroll),
            Modifier.align(Alignment.CenterEnd).offset(x = 16.dp).fillMaxHeight(), style = bigScrollbar())
    }
}

/** A scroll bar wide and dark enough to see and to drag with a mouse. */
fun bigScrollbar() = androidx.compose.foundation.ScrollbarStyle(minimalHeight = 48.dp, thickness = 14.dp, shape = RoundedCornerShape(7.dp),
    hoverDurationMillis = 0, unhoverColor = Pal.ink.copy(alpha = 0.45f), hoverColor = Pal.ink.copy(alpha = 0.8f))

@Composable fun Anchor(emphasis: Boolean) {
    Box(Modifier.width(if (emphasis) 18.dp else 8.dp).fillMaxHeight().padding(vertical = 12.dp).clip(RoundedCornerShape(4.dp)).background(Pal.anchor))
}

/** A card of text on white, for hints and "after" lines. */
@Composable fun Note(text: String, size: TextUnit = 26.sp, bold: Boolean = false) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Pal.card).border(1.dp, Pal.hairline, RoundedCornerShape(12.dp)).padding(16.dp)) {
        T(text, size, if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}

private val pictures = HashMap<String, ImageBitmap?>()
fun picture(id: String): ImageBitmap? = pictures.getOrPut(id) {
    (Pack.customPicture(id)?.readBytes() ?: Pack.bytes("img/$id.jpg"))?.let { runCatching { org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap() }.getOrNull() }
}
/** Forget a loaded picture (after the carer changes it). */
fun forgetPicture(id: String) { pictures.remove(id) }

/** The window's size, for screens that fill it (the word search, the card game). Set in main; the screenshot size by default. */
val LocalScreen = compositionLocalOf { DpSize(1366.dp, 768.dp) }

/** A picture on a white card with a plain background. */
@Composable fun Picture(id: String, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(Color.White).border(BorderStroke(1.dp, Pal.hairline), RoundedCornerShape(14.dp)).padding(12.dp),
        contentAlignment = Alignment.Center) {
        picture(id)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

/** End of an activity: a calm check, one line, and the way back. No score. */
@Composable fun Done(store: Store, title: String, line: String, again: () -> Unit, back: () -> Unit, harder: (() -> Unit)? = null) {
    var raised by remember { mutableStateOf(false) }
    Frame(store, title, back) {
        Spacer(Modifier.height(20.dp))
        Check(Modifier.size(120.dp), animate = true)
        Spacer(Modifier.height(12.dp))
        T(line, 36.sp, FontWeight.Bold)
        if (raised) { Spacer(Modifier.height(12.dp)); T("好，下次會難一點。", 26.sp, FontWeight.SemiBold, Pal.muted) }
        Actions {
            if (harder != null && !raised) Act("太容易，跳級") { raised = true; harder() }
            Act("再做一次") { again() }
            Act("返回主頁", primary = true) { back() }
        }
        KeyAction(Key.Spacebar) { back() }
    }
}
