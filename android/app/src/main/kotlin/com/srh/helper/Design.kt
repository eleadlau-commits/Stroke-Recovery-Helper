package com.srh.helper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
    val Paper = Color(0xFFF5F0E6); val Card = Color(0xFFFFFDF8); val Line = Color(0xFFE3DACB); val Ink = Color(0xFF1E2A32); val Mute = Color(0xFF5E6A72)
    val Teal = Color(0xFF2B6E73); val TealSoft = Color(0xFFD6E6E4); val TealDeep = Color(0xFF1F5256)
    val Clay = Color(0xFFB9693F); val ClaySoft = Color(0xFFF1DFD1); val Sage = Color(0xFFDCE5D3); val SageDeep = Color(0xFF4C6B45)
    val Plum = Color(0xFFE6E0EE); val PlumDeep = Color(0xFF5B4A7A); val Track = Color(0xFFE2D9C8)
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
    "✓" to "M5 12.5l4.5 4.5L19 7.5",
    "‹" to "M15 5l-7 7 7 7",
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
