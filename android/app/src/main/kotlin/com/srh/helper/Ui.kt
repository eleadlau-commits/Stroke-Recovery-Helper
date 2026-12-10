package com.srh.helper

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import srh.core.*

/** Calm palette: soft cream and blue, no red or green anywhere, so nothing reads as right or wrong. */
val Cream = Pal.Paper; val Ink = Pal.Ink; val Blue = Pal.Teal; val BlueSoft = Pal.TealSoft
val Sand = Color(0xFFE8E0D0); val Gold = Color(0xFFEBCB8B); val CarerBg = Color(0xFFE9ECEF); val CarerInk = Color(0xFF3B4650)

private val PatientType = Typography().let { t ->
    fun st(x: androidx.compose.ui.text.TextStyle) = x.copy(fontFamily = AtkinsonFamily)
    t.copy(displayLarge = st(t.displayLarge), displayMedium = st(t.displayMedium), displaySmall = st(t.displaySmall), headlineLarge = st(t.headlineLarge), headlineMedium = st(t.headlineMedium),
        headlineSmall = st(t.headlineSmall), titleLarge = st(t.titleLarge), titleMedium = st(t.titleMedium), titleSmall = st(t.titleSmall), bodyLarge = st(t.bodyLarge), bodyMedium = st(t.bodyMedium),
        bodySmall = st(t.bodySmall), labelLarge = st(t.labelLarge), labelMedium = st(t.labelMedium), labelSmall = st(t.labelSmall))
}
/** Accessibility settings applied to the patient side: text size, tile size, high contrast. */
data class Access(val textScale: Float = 1f, val tileScale: Float = 1f, val highContrast: Boolean = false, val tapGuardMs: Int = 0, val audioOnly: Boolean = false, val hand: Hand = Hand.EITHER)
val LocalAccess = compositionLocalOf { Access() }

@Composable fun PatientTheme(content: @Composable () -> Unit) {
    val a = LocalAccess.current
    val d = androidx.compose.ui.platform.LocalDensity.current
    val ink = if (a.highContrast) Color.Black else Pal.Ink
    val bg = if (a.highContrast) Color.White else Pal.Paper
    val primary = if (a.highContrast) Color(0xFF0B3C5D) else Pal.Teal
    CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * a.textScale)) {
        MaterialTheme(
            colorScheme = lightColorScheme(primary = primary, onPrimary = Color.White, background = bg, surface = bg, onBackground = ink, onSurface = ink, secondaryContainer = if (a.highContrast) Color(0xFFD6E4EE) else Pal.TealSoft, onSecondaryContainer = ink),
            typography = PatientType,
        ) { ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontFamily = AtkinsonFamily, color = ink, letterSpacing = 0.2.sp, lineHeight = 1.3.em)) { content() } }
    }
}
@Composable fun CarerTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(primary = Color(0xFF4A5A68), onPrimary = Color.White, background = CarerBg, surface = CarerBg, onBackground = CarerInk, onSurface = CarerInk, secondaryContainer = Color(0xFFD5DAE0)),
    content = content,
)

/** What every screen shares: storage, audio, the word bank and the engines built on it. */
class Ctx(val store: Store, val audio: Audio, val appContext: android.content.Context) {
    var version by mutableIntStateOf(0)
    var bank: Bank = store.bank(); private set
    var lex: Lexicon = bank.lexicon(); private set
    var clf: Classifier = Classifier(lex); private set
    fun reload() { bank = store.bank(); lex = bank.lexicon(); clf = Classifier(lex); version++ }
    /** Words in practice: switched on, category on, and with a real picture or emoji (no blank pictures in picture exercises). */
    /** Items whose picture is misleading or near-identical to another item's: never used as Match targets or options until a better picture is added. */
    val weakPictures = setOf("fridge", "tea", "vegetable", "cola", "drink_v", "wok", "cook_v", "shower", "eat", "restaurant", "open", "close")
    fun hasGoodPicture(id: String) = id !in weakPictures || store.photoFile(id).exists()
    fun matchPool(): List<String> = practiceIds()
    fun practiceIds(): List<String> = bank.trainable.filter { id -> id !in store.disabled && bank.find(id)?.category !in store.disabledCats && store.hasRealPicture(id).or(TextBank.picture(id) != "❓") && hasGoodPicture(id) }
    val charPron: srh.speech.CharPron? by lazy { runCatching { srh.speech.CharPron.parse(appContext.assets.open("chars_jyutping.tsv").bufferedReader().use { it.readText() }) }.getOrNull() }
    /** Jyutping suggestion for Cantonese characters, one reading per character: the carer should check it. */
    fun suggestJyutping(text: String): String = charPron?.pronounce(text.filter { isHan(it) })?.joinToString(" ") { it.sound + it.tone } ?: ""
    fun now() = System.currentTimeMillis()
    val log get() = store.readLog()

    /** Words for one session, by spaced review: missed lately first, then due, then never seen, then the rest. Shuffled so the order is not predictable. */
    fun pick(n: Int, lang: Lang, ids: List<String> = practiceIds()): List<String> =
        Progress.order(ids.shuffled(), lang, log, now(), store.favourites).take(n).shuffled()
    fun uiText(key: String, lang: Lang) = TextBank.ui(key, lang)
    fun wordOf(id: String, lang: Lang) = lex.lexemeFor(id, lang)?.canonical ?: id
    fun jyutpingOf(id: String) = lex.lexemeFor(id, Lang.YUE)?.forms?.firstNotNullOfOrNull { it.jyutping }
    /** Own recording first, then the voice bundled in the app, then the phone's own voice. */
    fun say(id: String, lang: Lang) {
        val own = store.audioFile(id, lang)
        if (own.exists() && own.length() > 0) { audio.play(own, null, lang); return }
        // Phone voice beats the bundled placeholder voice, unless the carer prefers the bundled one for this word.
        if (audio.ttsHas(lang) && id !in store.bundledPreferred) { audio.play(null, wordOf(id, lang), lang); return }
        val asset = store.assetAudioPath(id, lang)
        if (asset != null && id !in store.badVoice && audio.playAsset(asset)) return
        audio.play(null, wordOf(id, lang), lang)
    }
    fun hasVoice(id: String, lang: Lang) = store.audioFile(id, lang).let { it.exists() && it.length() > 0 } || store.assetAudioPath(id, lang) != null || audio.ttsHas(lang)
}

/** A picture: the carer's photo if there is one, otherwise the pack picture or emoji. Every picture sits on the same tile (warm card, hairline border, same radius), so photos and illustrations never clash. */
@Composable fun Pic(c: Ctx, id: String, size: Dp, modifier: Modifier = Modifier) {
    val bmp = remember(id, c.version) { c.store.photo(id) }
    Box(modifier.size(size).clip(RoundedCornerShape(26.dp)).background(Color.White).border(1.5.dp, Pal.Line, RoundedCornerShape(26.dp)), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(size * 0.05f))
        else Text(TextBank.picture(id), fontSize = (size.value * 0.5f).sp, modifier = Modifier.semantics { contentDescription = id })
    }
}

/** Big button: line icon + word, fixed position, soft press with a light haptic tick. `icon` is an emoji key from the registry; it is drawn as a line icon when one exists. */
/** A row of action buttons that mirrors for left-handed users, so the main action sits under the left thumb. */
@Composable fun HandRow(spacing: Dp, content: @Composable RowScope.() -> Unit) {
    val dir = if (LocalAccess.current.hand == Hand.LEFT) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.platform.LocalLayoutDirection.current
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides dir) { Row(horizontalArrangement = Arrangement.spacedBy(spacing), content = content) }
}

/** Global tap guard for code that is not a composable button (games): same setting as rememberTapGuard. */
object TapGuard {
    @Volatile var ms = 0
    private var last = 0L
    fun ok(): Boolean { val t = System.currentTimeMillis(); return if (ms <= 0 || t - last >= ms) { last = t; true } else false }
}

/** Returns a check that is false for a tap that comes too soon after the last accepted one (setting: ignore repeat taps), for tremor or spasticity. */
@Composable fun rememberTapGuard(): () -> Boolean {
    val ms = LocalAccess.current.tapGuardMs
    val last = remember { longArrayOf(0L) }
    return { val t = System.currentTimeMillis(); if (ms <= 0 || t - last[0] >= ms) { last[0] = t; true } else false }
}

@Composable fun BigButton(label: String, icon: String? = null, modifier: Modifier = Modifier, soft: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(90), label = "press")
    val haptic = LocalHapticFeedback.current
    val guard = rememberTapGuard()
    val bg = when { !enabled -> Pal.Track; soft -> Pal.TealSoft; else -> Pal.Teal }
    val fg = when { !enabled -> Pal.Mute; soft -> Pal.TealDeep; else -> Color.White }
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.heightIn(min = (76f * LocalAccess.current.tileScale).dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).background(bg)
            .clickable(interactionSource = src, indication = null, enabled = enabled, role = Role.Button) { if (guard()) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() } }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                if (hasLineIcon(icon)) LineIcon(icon, 30.dp, fg) else Text(icon, fontSize = 28.sp)
                if (label.isNotEmpty()) Spacer(Modifier.width(12.dp))
            }
            if (label.isNotEmpty()) Text(label, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = fg, textAlign = TextAlign.Center)
        }
    }
}

/** Calm confirmation: a soft sage ring with a check that eases in. Replaces star bursts. */
@Composable fun CalmCheck(size: Dp = 96.dp) {
    val s = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { s.animateTo(1f, tween(320)) }
    Box(Modifier.size(size).graphicsLayer { scaleX = s.value; scaleY = s.value }.clip(CircleShape).background(Pal.Sage), contentAlignment = Alignment.Center) {
        LineIcon("✓", size * 0.5f, Pal.SageDeep, 2.2f)
    }
}

/** Progress as dots, never a score. */
@Composable fun Dots(done: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until total) Box(Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(50)).background(if (i < done) Pal.Teal else Pal.Track))
    }
}

@Composable fun TopBar(left: String, onLeft: () -> Unit, right: String? = null, onRight: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onLeft, colors = ButtonDefaults.textButtonColors(contentColor = Pal.Mute)) { LineIcon("‹", 22.dp, Pal.Mute); Spacer(Modifier.width(4.dp)); Text(left, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
        if (right != null && onRight != null) TextButton(onClick = onRight, colors = ButtonDefaults.textButtonColors(contentColor = Pal.Mute)) { Text(right, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** Neutral finish screen: no score, no label. */
@Composable fun DoneScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CalmCheck(140.dp)
        Spacer(Modifier.height(16.dp))
        Text(c.uiText("rest", lang), fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        BigButton(c.uiText("done", lang), modifier = Modifier.fillMaxWidth(), onClick = onExit)
    }
}
