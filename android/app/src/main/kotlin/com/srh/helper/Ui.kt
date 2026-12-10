package com.srh.helper

import androidx.compose.foundation.Image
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
import androidx.compose.ui.unit.sp
import srh.core.*

/** Calm palette: soft cream and blue, no red or green anywhere, so nothing reads as right or wrong. */
val Cream = Color(0xFFFAF6EE); val Ink = Color(0xFF22303C); val Blue = Color(0xFF2F6690); val BlueSoft = Color(0xFFDCE8F2)
val Sand = Color(0xFFEFE6D5); val Gold = Color(0xFFE6B422); val CarerBg = Color(0xFFE9ECEF); val CarerInk = Color(0xFF3B4650)

@Composable fun PatientTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(primary = Blue, onPrimary = Color.White, background = Cream, surface = Cream, onBackground = Ink, onSurface = Ink, secondaryContainer = BlueSoft, onSecondaryContainer = Ink),
    content = content,
)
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
    val weakPictures = setOf("fridge", "pot", "cup", "tea", "vegetable", "mug", "cola", "drink_v", "wok", "cook_v", "shower", "wash", "eat", "restaurant", "open", "close")
    fun hasGoodPicture(id: String) = id !in weakPictures || store.photoFile(id).exists()
    fun matchPool(): List<String> = practiceIds()
    fun practiceIds(): List<String> = bank.trainable.filter { id -> id !in store.disabled && bank.find(id)?.category !in store.disabledCats && store.hasRealPicture(id).or(TextBank.picture(id) != "❓") && hasGoodPicture(id) }
    val charPron: srh.speech.CharPron? by lazy { runCatching { srh.speech.CharPron.parse(appContext.assets.open("chars_jyutping.tsv").bufferedReader().use { it.readText() }) }.getOrNull() }
    /** Jyutping suggestion for Cantonese characters, one reading per character: the carer should check it. */
    fun suggestJyutping(text: String): String = charPron?.pronounce(text.filter { isHan(it) })?.joinToString(" ") { it.sound + it.tone } ?: ""
    fun now() = System.currentTimeMillis()
    val log get() = store.readLog()

    /** Words for one session: words that went badly lately first, then a fair spread of the rest. */
    fun pick(n: Int, lang: Lang, ids: List<String> = practiceIds()): List<String> {
        val weak = Progress.words(log).filter { it.lang == lang && it.needsPractice && it.conceptId in ids }.map { it.conceptId }.shuffled().take(n / 2)
        val favs = ids.filter { it in store.favourites && it !in weak }.shuffled().take(n / 3)
        val rest = (ids - weak.toSet() - favs.toSet()).shuffled().take(n - weak.size - favs.size)
        return (weak + favs + rest).shuffled()
    }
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

/** A picture: the carer's photo if there is one, otherwise the emoji. Always on a plain background. */
@Composable fun Pic(c: Ctx, id: String, size: Dp, modifier: Modifier = Modifier) {
    val bmp = remember(id, c.version) { c.store.photo(id) }
    Box(modifier.size(size).clip(RoundedCornerShape(24.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        else Text(TextBank.picture(id), fontSize = (size.value * 0.55f).sp, modifier = Modifier.semantics { contentDescription = id })
    }
}

/** Big button: icon + word, fixed position, easy to hit. */
@Composable fun BigButton(label: String, icon: String? = null, modifier: Modifier = Modifier, soft: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 76.dp), shape = RoundedCornerShape(22.dp),
        colors = if (soft) ButtonDefaults.buttonColors(containerColor = BlueSoft, contentColor = Ink) else ButtonDefaults.buttonColors(),
    ) {
        if (icon != null) Text(icon, fontSize = 30.sp)
        if (icon != null) Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 26.sp, textAlign = TextAlign.Center)
    }
}

/** Progress as dots, never a score. */
@Composable fun Dots(done: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until total) Box(Modifier.size(12.dp).clip(RoundedCornerShape(50)).background(if (i < done) Blue else Sand))
    }
}

@Composable fun TopBar(left: String, onLeft: () -> Unit, right: String? = null, onRight: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onLeft) { Text(left, fontSize = 20.sp) }
        if (right != null && onRight != null) TextButton(onClick = onRight) { Text(right, fontSize = 20.sp) }
    }
}

/** Neutral finish screen: no score, no label. */
@Composable fun DoneScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("🌟", fontSize = 96.sp)
        Spacer(Modifier.height(16.dp))
        Text(c.uiText("rest", lang), fontSize = 34.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        BigButton(c.uiText("done", lang), modifier = Modifier.fillMaxWidth(), onClick = onExit)
    }
}
