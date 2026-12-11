package com.srh.helper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Patient-side design system ("quiet paper"). One place for the look: palette, type, shape, and the line-icon set.
 * Rules: warm paper background, one teal accent, clay and sage as quiet secondaries, no red or green for right and wrong;
 * one icon style (1.8 stroke on a 24 grid) instead of emoji in the interface; pictures live on one tile style (see Pic in Ui.kt).
 * Latin text uses Atkinson Hyperlegible Next (res/font, SIL OFL); Cantonese falls back to the phone's Noto Sans CJK.
 */
object Pal {
    val Paper = Color(0xFFF8F7F3); val Card = Color(0xFFFFFFFF); val Line = Color(0xFFCBD3E6); val Ink = Color(0xFF1B2B5B); val Mute = Color(0xFF46517A)
    // "Teal" names are historical: the accent is now ink navy (Notebook Ink). Do not add colours; see docs/design.md.
    val Teal = Color(0xFF1B2B5B); val TealSoft = Color(0xFFE6EAF5); val TealDeep = Color(0xFF1B2B5B)
    val Clay = Color(0xFFB9693F); val ClaySoft = Color(0xFFF1DFD1); val Sage = Color(0xFFDCE5D3); val SageDeep = Color(0xFF4C6B45)
    val Plum = Color(0xFFE6E0EE); val PlumDeep = Color(0xFF5B4A7A); val Track = Color(0xFFDDE2EE)
}

val AtkinsonFamily = FontFamily(
    Font(R.font.atkinson_400, FontWeight.Normal), Font(R.font.atkinson_600, FontWeight.SemiBold), Font(R.font.atkinson_700, FontWeight.Bold),
)

/** Line-icon paths on a 24x24 grid, keyed by the emoji the activity registry still uses, so every call site gets the new icon for free. */
private val iconPaths: Map<String, String> = mapOf(
    "▶" to "M8 5l11 7-11 7z",
    "🔊" to "M4 10v4h4l5 4V6L8 10z M16 9a4 4 0 0 1 0 6 M18.5 6.5a8 8 0 0 1 0 11",
    "🎙" to "M12 4a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0V7a3 3 0 0 1 3-3z M6 11a6 6 0 0 0 12 0 M12 17v3",
    "↩" to "M9 6L4 11l5 5 M4 11h10a5 5 0 0 1 0 10h-3",
    "💡" to "M9 18h6 M10 21h4 M12 3a6 6 0 0 0-3.5 10.9c.5.4.5 1.1.5 1.6V16h6v-.5c0-.5 0-1.2.5-1.6A6 6 0 0 0 12 3z",
    "👁" to "M2 12s4-7 10-7 10 7 10 7-4 7-10 7-10-7-10-7z M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
    "🔒" to "M5 11h14v9H5z M8 11V8a4 4 0 0 1 8 0v3",
    "🔤" to "M3 19L8 6l5 13 M5 15h6 M18 12a3 3 0 1 0 0 6 M21 12v6",
    "🧩" to "M4 9h4a2 2 0 1 1 4 0h4v4a2 2 0 1 1 0 4v3H4z",
    "🎮" to "M4 9h4a2 2 0 1 1 4 0h4v4a2 2 0 1 1 0 4v3H4z",
    "👪" to "M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6z M3 20c0-3.5 2.7-6 6-6s6 2.5 6 6 M17 10a2.4 2.4 0 1 0 0-4.8 M16 14c3 0 5 2 5 5",
    "📣" to "M4 10v4h3l8 4V6L7 10z M18 9v6",
    "🤝" to "M13 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0z M19 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0z",
    "🗂" to "M4 6h6l2 2h8v11H4z",
    "🙂" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M8 14c1 1.5 2.3 2 4 2s3-.5 4-2 M9 10v.5 M15 10v.5",
    "😀" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M7.5 13.5c1 2.5 2.5 3.5 4.5 3.5s3.5-1 4.5-3.5z M9 9.5v.5 M15 9.5v.5",
    "😐" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M8.5 15h7 M9 10v.5 M15 10v.5",
    "🖼" to "M4 5h16v14H4z M4 16l5-5 4 4 3-3 4 4 M9 9.5a1 1 0 1 0 .01 0",
    "🗣" to "M4 5h16v11H10l-4 4v-4H4z",
    "💬" to "M4 5h16v11H10l-4 4v-4H4z M8 9h8 M8 12h5",
    "🔁" to "M17 3l3 3-3 3 M4 11V9a3 3 0 0 1 3-3h13 M7 21l-3-3 3-3 M20 13v2a3 3 0 0 1-3 3H4",
    "📖" to "M4 5h6a2 2 0 0 1 2 2v13a2 2 0 0 0-2-2H4z M20 5h-6a2 2 0 0 0-2 2v13a2 2 0 0 1 2-2h6z",
    "📷" to "M4 8h3l2-3h6l2 3h3v11H4z M12 10a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7z",
    "⭐" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M8 12.5l3 3 5-6",
    "🌟" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M8 12.5l3 3 5-6",
    "❓" to "M9.5 9a2.5 2.5 0 1 1 3.5 2.3c-.7.4-1 1-1 1.7 M12 17v.5",
    "🔍" to "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14z M16 16l5 5",
    "🛒" to "M3 4h3l2 11h10l2-8H7 M10 20h.01 M17 20h.01",
    "✨" to "M12 3v6 M12 15v6 M3 12h6 M15 12h6",
    "🃏" to "M7 4h10v16H7z M10 9h4 M10 12h4",
    "🔷" to "M12 3l9 9-9 9-9-9z",
    "🔗" to "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1 M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1",
    "🕸" to "M12 3v18 M3 12h18 M5.5 5.5l13 13 M18.5 5.5l-13 13 M12 7.5l4.5 4.5-4.5 4.5L7.5 12z",
    "🏃" to "M14 5a1.8 1.8 0 1 0 0-3.6 M12 8l-3 4 4 3-1 6 M12 8l4 2 3-1 M9 12l-4 1",
    "👍" to "M7 11v9H4v-9z M7 11l4-7c2 0 2.5 1.5 2 4h6l-1.5 9a2 2 0 0 1-2 1.5H7",
    "👆" to "M11 11V4a1.5 1.5 0 0 1 3 0v7 M14 10a1.5 1.5 0 0 1 3 .5V12a1.5 1.5 0 0 1 3 1v3c0 3-2 5-5 5h-2c-2 0-3-1-4-2.5L5 14a1.5 1.5 0 0 1 2.5-1.5l2 2",
    "🧱" to "M3 6h18v5H3z M3 11h9v5H3z M12 11h9v5h-9z M3 16h18v3H3z",
    "🎭" to "M4 5h16v11H10l-4 4v-4H4z M8 9v.5 M12 9v.5 M16 9v.5",
    "📋" to "M8 4h8v3H8z M6 5H5v16h14V5h-1 M8.5 12h7 M8.5 16h7",
    "🕒" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M12 7v5l3 2",
    "⏰" to "M12 6a7 7 0 1 0 0 14 7 7 0 0 0 0-14z M12 10v4l2.5 1.5 M5 3.5L3 6 M19 3.5L21 6",
    "💰" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M14.5 9.5c-.5-1-1.5-1.5-2.5-1.5-1.5 0-2.5.8-2.5 2s1 1.6 2.5 2 2.5.8 2.5 2-1 2-2.5 2c-1 0-2-.5-2.5-1.5 M12 6.5v1.5 M12 16v1.5",
    "✍" to "M4 20l1-4L16 5l3 3L8 19z M14 7l3 3 M4 21h16",
    "📰" to "M5 5h12v14H5z M17 9h3v8a2 2 0 0 1-2 2H5 M8 9h6 M8 12h6 M8 15h4",
    "📅" to "M4 6h16v14H4z M4 10h16 M8 3v4 M16 3v4",
    "🔢" to "M4 8h16 M4 16h16 M9 4L7 20 M17 4l-2 16",
    "✓" to "M5 12.5l4.5 4.5L19 7.5",
    "☁" to "M7 18a4 4 0 0 1-.5-8 5.5 5.5 0 0 1 10.6 1.2A3.4 3.4 0 0 1 17 18z",
    "⚖" to "M12 4v16 M7 20h10 M5 7h14 M5 7l-2.5 6a2.5 2.5 0 0 0 5 0z M19 7l-2.5 6a2.5 2.5 0 0 0 5 0z",
    "📝" to "M5 4h11l3 3v13H5z M8 10h8 M8 14h8 M8 17h5",
    "🗨" to "M4 5h16v11H10l-4 4v-4H4z",
    "📁" to "M3 6h7l2 2h9v11H3z",
    "🙋" to "M8 12V7a1.5 1.5 0 0 1 3 0v4 M11 11V5a1.5 1.5 0 0 1 3 0v6 M14 11V7a1.5 1.5 0 0 1 3 0v6c0 4-2 7-6 7-3 0-4.5-2-6-5l-1-2a1.5 1.5 0 0 1 2.5-1.5l1.5 2",
    "🏠" to "M4 11l8-7 8 7 M6 10v10h12V10 M10 20v-5h4v5",
    "★" to "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z",
    "👎" to "M17 11V4h3v7z M17 11l-4 7c-2 0-2.5-1.5-2-4H5l1.5-7A2 2 0 0 1 8.5 5H17",
    "🌫" to "M3 9c3-3 6 3 9 0s6 3 9 0 M3 15c3-3 6 3 9 0s6 3 9 0",
    "⏹" to "M6 6h12v12H6z",
    "🧭" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M15.5 8.5l-2 5-5 2 2-5z",
    "✅" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M8 12.5l3 3 5-6",
    "➕" to "M12 5v14 M5 12h14",
    "📈" to "M4 19V5 M4 19h16 M8 15l4-4 3 3 5-6",
    "🌐" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M3 12h18 M12 3c3 3 3 15 0 18 M12 3c-3 3-3 15 0 18",
    "👥" to "M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6z M3 20c0-3.5 2.7-6 6-6s6 2.5 6 6 M17 10a2.4 2.4 0 1 0 0-4.8 M16 14c3 0 5 2 5 5",
    "🔠" to "M3 19L8 6l5 13 M5 15h6 M18 12a3 3 0 1 0 0 6 M21 12v6",
    "🔳" to "M4 4h7v7H4z M13 4h7v7h-7z M4 13h7v7H4z M13 13h7v7h-7z",
    "🤐" to "M4 4l16 16 M12 4a3 3 0 0 1 3 3v5 M9 9v3a3 3 0 0 0 4.5 2.6 M6 11a6 6 0 0 0 9 5.2 M12 17v3",
    "✋" to "M8 12V7a1.5 1.5 0 0 1 3 0v4 M11 11V5a1.5 1.5 0 0 1 3 0v6 M14 11V7a1.5 1.5 0 0 1 3 0v6c0 4-2 7-6 7-3 0-4.5-2-6-5l-1-2a1.5 1.5 0 0 1 2.5-1.5l1.5 2",
    "☁" to "M7 18a4 4 0 0 1-.5-7.97A5.5 5.5 0 0 1 17 8.5 4 4 0 0 1 17 18z",
    "💾" to "M5 4h11l3 3v13H5z M8 4v5h7V4 M8 20v-6h8v6",
    "📤" to "M12 15V4 M8 8l4-4 4 4 M5 14v6h14v-6",
    "📁" to "M4 6h6l2 2h8v11H4z",
    "📚" to "M4 5h6a2 2 0 0 1 2 2v13a2 2 0 0 0-2-2H4z M20 5h-6a2 2 0 0 0-2 2v13a2 2 0 0 1 2-2h6z",
    "⚙" to "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z M12 3v3 M12 18v3 M3 12h3 M18 12h3 M5.6 5.6l2.1 2.1 M16.3 16.3l2.1 2.1 M18.4 5.6l-2.1 2.1 M7.7 16.3l-2.1 2.1",
    // Added for every emoji key still used as an interface icon (home, settings, games hub, self-cue card, talk tools).
    "👄" to "M3 12c3-4 6-5 9-3 3-2 6-1 9 3-3 4-6 6-9 6s-6-2-9-6z M3 12h18",
    "📍" to "M12 21s-6-6.2-6-11a6 6 0 0 1 12 0c0 4.8-6 11-6 11z M12 7.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z",
    "🧠" to "M12 5v14 M12 5a3 3 0 0 0-5.5 1A3 3 0 0 0 4 10a3 3 0 0 0 .5 4.5A3 3 0 0 0 7 19a2.5 2.5 0 0 0 5 0 M12 5a3 3 0 0 1 5.5 1A3 3 0 0 1 20 10a3 3 0 0 1-.5 4.5A3 3 0 0 1 17 19a2.5 2.5 0 0 1-5 0",
    "🏷" to "M3 12V4h8l10 10-8 8z M7.5 7.5v.01",
    "🧺" to "M3 10h18l-2 10H5z M7 10l4-6 M17 10l-4-6 M9 14v3 M15 14v3",
    "✏" to "M4 20l1-4L16 5l3 3L8 19z M14 7l3 3",
    "⏱" to "M12 7a7 7 0 1 0 0 14 7 7 0 0 0 0-14z M12 11v3 M10 3h4 M12 3v4 M18 7l1.5-1.5",
    "ℹ" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M12 11v6 M12 7.5v.01",
    "◐" to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M12 3v18 M12 6a6 6 0 0 0 0 12 M12 9a3 3 0 0 0 0 6",
    "◀" to "M16 5L5 12l11 7z",
    "☕" to "M5 9h11v6a5 5 0 0 1-5 5h-1a5 5 0 0 1-5-5z M16 11h1.5a2.5 2.5 0 0 1 0 5H16 M8 3v3 M12 3v3",
    "👨‍👩‍👧" to "M8 10a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z M3 20c0-3 2.2-6 5-6s5 3 5 6 M17 11a2 2 0 1 0 0-4 2 2 0 0 0 0 4z M14 20c0-2.5 1.3-5 3-5s3 2.5 3 5",
    "🩺" to "M6 3v6a4 4 0 0 0 8 0V3 M10 13v2a5 5 0 0 0 10 0v-2 M20 11a2 2 0 1 0 0 .01",
    "📞" to "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z",
    "➡" to "M4 12h15 M13 6l6 6-6 6",
    "✗" to "M6 6l12 12 M18 6L6 18",
    "🔇" to "M4 10v4h4l5 4V6L8 10z M16 9l5 6 M21 9l-5 6",
    "☆" to "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z",
    "↔" to "M3 12h18 M7 8l-4 4 4 4 M17 8l4 4-4 4",
    "○" to "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z",
    "−" to "M5 12h14",
    "‹" to "M15 5l-7 7 7 7",
    "›" to "M9 5l7 7-7 7",
)
private fun key(glyph: String) = glyph.replace("️", "").trim()
fun hasLineIcon(glyph: String) = key(glyph) in iconPaths

/** Draws a line icon for an emoji key (or "✓", "‹"). Unknown glyphs draw nothing. */
@Composable fun LineIcon(glyph: String, size: Dp = 26.dp, tint: Color = Pal.Ink, strokeWidth: Float = 1.8f) {
    val path = remember(glyph) { iconPaths[key(glyph)]?.let { PathParser().parsePathString(it).toPath() } }
    Canvas(Modifier.size(size)) {
        val p = path ?: return@Canvas
        val s = this.size.minDimension / 24f
        val filled = key(glyph) == "▶"
        withTransform({ scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero) }) {
            drawPath(p, tint, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (filled) drawPath(p, tint)
        }
    }
}


/** Phase 0..1 of the home background drift. One full cycle takes [CYCLE_SECONDS] (referee cap: at least 120 s). Pauses while [paused]. Read it only in a draw lambda so nothing recomposes. */
const val DRIFT_CYCLE_SECONDS = 150f
@Composable fun rememberDriftPhase(paused: Boolean): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            phase.floatValue = (phase.floatValue + (now - last) / 1e9f / DRIFT_CYCLE_SECONDS) % 1f
            last = now
        }
    }
    return phase
}

/** Very pale paper tints; lightness stays within about 3 points so text on the solid cards never changes contrast. The gradient is 150% of the screen and travels at most a few px per second. */
fun Modifier.driftBackground(phase: State<Float>): Modifier = this.drawBehind {
    val t = kotlin.math.sin(phase.value * 2f * Math.PI.toFloat()) * 0.5f + 0.5f
    val w = size.width * 1.5f; val h = size.height * 1.5f
    val ox = -(w - size.width) * t; val oy = -(h - size.height) * (1f - t)
    drawRect(androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(Color(0xFFF8F7F3), Color(0xFFEEF0F8), Color(0xFFF8F5EE), Color(0xFFF1F2F9)),
        start = androidx.compose.ui.geometry.Offset(ox, oy), end = androidx.compose.ui.geometry.Offset(ox + w, oy + h)))
}
