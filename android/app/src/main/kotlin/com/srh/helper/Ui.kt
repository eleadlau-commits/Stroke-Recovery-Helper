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
val Sand = Color(0xFFE8E9EE); val Gold = Color(0xFFEBCB8B); val CarerBg = Color(0xFFE9ECEF); val CarerInk = Color(0xFF3B4650)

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
        ) {
            // Do NOT set a colour in this text style: it would override every Button and Surface content colour (it made white-on-navy labels dark). Content colour comes from LocalContentColor, set here and by each component.
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) {
                ProvideTextStyle(androidx.compose.ui.text.TextStyle(fontFamily = AtkinsonFamily, letterSpacing = 0.2.sp, lineHeight = 1.3.em)) { content() }
            }
        }
    }
}
/** Carer type: Material's 14 sp labels (buttons, chips, tabs) and 12 sp captions raised to 16 sp, so all carer text is at least 16 sp. */
private val CarerType = Typography().let { t ->
    fun at16(x: androidx.compose.ui.text.TextStyle) = x.copy(fontSize = 16.sp, lineHeight = 22.sp)
    t.copy(labelLarge = at16(t.labelLarge), labelMedium = at16(t.labelMedium), labelSmall = at16(t.labelSmall), bodyMedium = at16(t.bodyMedium), bodySmall = at16(t.bodySmall),
        titleSmall = at16(t.titleSmall), titleMedium = t.titleMedium.copy(fontSize = 17.sp), bodyLarge = t.bodyLarge.copy(fontSize = 17.sp))
}
@Composable fun CarerTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(primary = Color(0xFF4A5A68), onPrimary = Color.White, background = CarerBg, surface = CarerBg, onBackground = CarerInk, onSurface = CarerInk, secondaryContainer = Color(0xFFD5DAE0),
        surfaceContainerLowest = Color(0xFFF2F4F6), surfaceContainerLow = Color(0xFFE9ECEF), surfaceContainer = Color(0xFFDDE1E6), surfaceContainerHigh = Color(0xFFD5DAE0), surfaceContainerHighest = Color(0xFFCDD3DA), surfaceVariant = Color(0xFFDDE1E6), surfaceTint = Color.Transparent,
        // No Material lilac and no red: outlines grey, containers grey-blue, "error" a dark amber (an input problem is not a failure).
        onSurfaceVariant = Color(0xFF46515C), outline = Color(0xFF6B7680), outlineVariant = Color(0xFFB9C1C9), primaryContainer = Color(0xFFD5DAE0), onPrimaryContainer = CarerInk,
        secondary = Color(0xFF55616C), onSecondary = Color.White, onSecondaryContainer = CarerInk, tertiary = Color(0xFF55616C), tertiaryContainer = Color(0xFFDDE1E6), onTertiaryContainer = CarerInk,
        inversePrimary = Color(0xFFB9C1C9), error = Color(0xFF8A5A00), onError = Color.White, errorContainer = Color(0xFFF3E6CC), onErrorContainer = Color(0xFF4A3000)),
    typography = CarerType,
    content = content,
)

/** What every screen shares: storage, audio, the word bank and the engines built on it. */
class Ctx(val store: Store, val audio: Audio, val appContext: android.content.Context) {
    var version by mutableIntStateOf(0)
    var bank: Bank = store.bank(); private set
    var lex: Lexicon = bank.lexicon(); private set
    var clf: Classifier = Classifier(lex); private set
    /** Optional online layer (module `online`). Inert until the carer switches it on and adds a key. */
    val online by lazy { OnlineHub(appContext, store) }
    init {
        // "Voice under written Chinese" as Compose state: a screen that read it redraws as soon as the carer changes it
        Written.speechTargetSetting = StateSetting(store.speechTarget)
        com.srh.helper.speech.SpeechService.cloudProvider = { online.azureScorer() }
        runCatching { loadPersonalFacets(this) }
        audio.natural = object : Audio.Natural {
            override fun cached(text: String, l: Lang) = online.cachedVoice(text, l)
            override fun canFetch(text: String) = online.canFetchVoice() && online.mayVoiceOnline(text)
            override fun fetch(text: String, l: Lang, timeoutMs: Int) = online.fetchVoice(text, l, timeoutMs)
            override fun speed() = online.playbackSpeed()
        }
        runCatching { online.autoDownload { voiceTexts() } }   // natural voices for the library, in the background, if switched on and online
    }
    fun reload() {
        bank = store.bank(); lex = bank.lexicon(); clf = Classifier(lex); runCatching { loadPersonalFacets(this) }
        Written.style = store.writtenStyle; Written.speechTarget = store.speechTarget   // a restored backup may change them
        version++
    }
    /** The carer's "Voice under written Chinese": saved, and applied at once (Written.speechTarget is Compose state here). */
    fun setSpeechTarget(t: SpeechTarget) { store.speechTarget = t; Written.speechTarget = t }
    /** Words in practice: switched on, category on, and with a real picture or emoji (no blank pictures in picture exercises). */
    /** Items whose picture is misleading or near-identical to another item's: never used as Match targets or options until a better picture is added. */
    // summer, winter and night are drawn as the sun, a snowflake and the moon (the OpenMoji ☀️ ❄️ 🌙 of sun, snow and moon): Yes/no showed the
    // sun and asked 是不是星期？ ("is this a week?", summer's false question), which reads as a broken 星期日.
    val weakPictures = setOf("fridge", "tea", "vegetable", "cola", "drink_v", "wok", "cook_v", "shower", "eat", "restaurant", "open", "close", "summer", "winter", "night")
    fun hasGoodPicture(id: String) = id !in weakPictures || store.photoFile(id).exists()
    fun matchPool(): List<String> = practiceIds()
    fun practiceIds(): List<String> = bank.trainable.filter { id -> id !in store.disabled && bank.find(id)?.category !in store.disabledCats && store.hasRealPicture(id).or(TextBank.picture(id) != "❓") && hasGoodPicture(id) }
    val charPron: srh.speech.CharPron? by lazy { runCatching { srh.speech.CharPron.parse(appContext.assets.open("chars_jyutping.tsv").bufferedReader().use { it.readText() }) }.getOrNull() }
    /** Jyutping suggestion for Cantonese characters, one reading per character: the carer should check it. */
    fun suggestJyutping(text: String): String = charPron?.pronounce(text.filter { isHan(it) })?.joinToString(" ") { it.sound + it.tone } ?: ""
    fun now() = System.currentTimeMillis()
    /** The practice log, read again only when the file changed (length or time), so carer tabs do not re-read it on every visit. */
    val log: List<String> get() {
        val f = store.logFile(); val len = if (f.exists()) f.length() else -1L; val mod = f.lastModified()
        logCache?.let { if (it.first == len && it.second == mod) return it.third }
        return store.readLog().also { logCache = Triple(len, mod, it) }
    }
    @Volatile private var logCache: Triple<Long, Long, List<String>>? = null
    /** Carer reports built from the log, kept while the app is open: key -> (stamp, report). */
    private val reportCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Any, Any>>()
    /** What a log report depends on: the log file, app changes (version) and the hour (due dates, "last 7 days"). */
    fun logStamp(): Any { val f = store.logFile(); return listOf(version, if (f.exists()) f.length() else -1L, f.lastModified(), now() / 3_600_000L) }
    @Suppress("UNCHECKED_CAST") fun <T : Any> cachedReport(key: String): Pair<Any, T>? = reportCache[key] as Pair<Any, T>?
    fun putReport(key: String, stamp: Any, v: Any) { reportCache[key] = stamp to v }

    /** Words for one session, by spaced review: missed lately first, then due, then never seen, then the rest. Shuffled so the order is not predictable. */
    fun pick(n: Int, lang: Lang, ids: List<String> = practiceIds()): List<String> =
        Progress.order(ids.shuffled(), lang, log, now(), store.favourites).take(n).shuffled().also { prefetchVoices(it, lang) }
    /**
     * Fetches, in the background and in order, the natural voice of each word of a session that is not saved yet, so the word plays at
     * once in one voice instead of waiting (or falling back to the phone's voice) when it comes up. Words with the carer's own recording,
     * or whose natural voice the carer flagged, are skipped. Nothing is sent when online voices are off (Natural.canFetch).
     */
    fun prefetchVoices(ids: List<String>, lang: Lang) {
        val n = audio.natural ?: return
        val texts = runCatching {
            ids.filter { id -> !store.audioFile(id, lang).let { it.exists() && it.length() > 0 } && !naturalFlagged(id, lang) }
                .map { shownFormOf(it, lang).voice }.distinct().filter { t -> t.isNotBlank() && n.cached(t, lang) == null && n.canFetch(t) }
        }.getOrDefault(emptyList())
        if (texts.isEmpty()) return
        Thread { texts.forEach { t -> runCatching { if (n.cached(t, lang) == null) n.fetch(t, lang, 15_000) } } }.apply { isDaemon = true }.start()
    }
    fun uiText(key: String, lang: Lang) = TextBank.ui(key, lang).let { if (lang == Lang.YUE) Written.show(it) else it }
    fun wordOf(id: String, lang: Lang) = lex.lexemeFor(id, lang)?.canonical ?: id
    /** A word as shown to the patient (Chinese in the current written style). */
    fun uiWord(id: String, lang: Lang) = wordOf(id, lang).let { if (lang == Lang.YUE) Written.show(it) else it }
    /**
     * A word as it appears in the current written style (Written.style) and what is said (Written.form, Written.speechTarget): the line
     * shown and its Jyutping, the spoken line under it (Both, and 書面語 outside reading tasks: 吃 hek3 over 食 sik6), and the text the voice
     * reads (the spoken word 食, except in a reading task under 書面語). [reading]: Read aloud, the reading route, copying a written word.
     * English: the word, no Jyutping.
     */
    fun shownFormOf(id: String, lang: Lang, reading: Boolean = false): ShownForm {
        val w = wordOf(id, lang)
        if (lang != Lang.YUE) return ShownForm(w, null, null, null, w)
        val item = bank.find(id)
        return Written.form(w, jyutpingOf(id), item?.written, { t -> WrittenJyutping.of(t) ?: suggestJyutping(t).ifBlank { null } }, reading)
    }
    /** The word as shown on screen: Cantonese follows the carer's written style (Written.style); [wordOf] stays the spoken word. */
    fun shownWordOf(id: String, lang: Lang) = shownFormOf(id, lang).text
    /** The spoken word's Jyutping (cues, the tone hint). For what sits under the word on screen use [shownFormOf]. */
    fun jyutpingOf(id: String) = lex.lexemeFor(id, Lang.YUE)?.forms?.firstNotNullOfOrNull { it.jyutping }
    /** True when the voice should read a written form that differs from the spoken word (書面語 reading task, 站 for 企): the spoken word's own clips do not fit. */
    private fun readsWritten(id: String, lang: Lang, reading: Boolean) = lang == Lang.YUE && Written.clipTag(shownFormOf(id, lang, reading).voice != wordOf(id, lang), reading) == "yue-swc"
    /**
     * Own recording first, then the natural voice (saved on the phone, or fetched now and saved), then the phone's own voice, then the
     * placeholder voice bundled in the app. The voices say the spoken word (食 sik6) in every written style: it is what naming, repeating and
     * the talk board train (Written.speechTarget). Only a reading task ([reading]) under 書面語 reads the written form (吃 hek3), with the
     * written form's clip (audio/<id>.yue-swc.m4a) as its bundled voice. A carer recording is per word and plays everywhere. The carer can
     * flag a word's natural voice (for the chosen voice only, e.g. a wrong tone on a single character) and, separately, its placeholder voice.
     */
    fun say(id: String, lang: Lang, reading: Boolean = false): Boolean {
        val own = store.audioFile(id, lang)
        if (own.exists() && own.length() > 0) { audio.play(own, null, lang); return true }
        val text = shownFormOf(id, lang, reading).voice
        val asset = if (readsWritten(id, lang, reading)) store.writtenAssetAudioPath(id) ?: store.assetAudioPath(id, lang) else store.assetAudioPath(id, lang)
        val src = voiceSource(id, lang, reading)
        audio.play(null, text, lang, useNatural = !naturalFlagged(id, lang), asIs = true) {
            // The phone's voice when it has this language; otherwise the placeholder voice bundled in the app, even one the carer
            // flagged (flagged only means "prefer another voice": with no other voice, a flagged word is better than silence).
            if (audio.ttsHas(lang)) { audio.speakPhone(text, lang) }
            else if (asset != null) { audio.playAsset(asset) }
            Unit
        }
        return src != VoiceSource.NONE
    }
    /**
     * Speaks free text with no word id (approved sentences, self-cue questions, sound-alike cues): natural voice, then the phone's voice.
     * Cantonese is said as spoken, except in a reading task ([reading]) under 書面語. Returns false when nothing can be heard.
     */
    fun sayText(text: String, lang: Lang, reading: Boolean = false): Boolean {
        val t = if (lang == Lang.YUE) Written.voiceOf(text, reading = reading) else text
        val can = audio.ttsHas(lang) || audio.natural?.let { n -> n.cached(t, lang) != null || n.canFetch(t) } == true
        audio.play(null, t, lang, asIs = true)
        return can
    }
    /** Which voice will be heard for this word, for the carer's badges and the patient's quiet "no voice" state. */
    fun voiceSource(id: String, lang: Lang, reading: Boolean = false): VoiceSource {
        if (store.audioFile(id, lang).let { it.exists() && it.length() > 0 }) return VoiceSource.OWN
        val spoken = shownFormOf(id, lang, reading).voice
        if (!naturalFlagged(id, lang) && audio.natural?.let { n -> n.cached(spoken, lang) != null || n.canFetch(spoken) } == true) return VoiceSource.NATURAL
        if (audio.ttsHas(lang)) return VoiceSource.PHONE
        if (store.assetAudioPath(id, lang) != null || (readsWritten(id, lang, reading) && store.writtenAssetAudioPath(id) != null)) return VoiceSource.PLACEHOLDER
        return VoiceSource.NONE
    }

    /**
     * A right answer: the soft chime (carer switch "Sounds: ding on right answers", on by default) and, if the carer switched on
     * "Spoken praise", 好叻 / Well done after it. [near]: "nearly", a softer single tone and no words. Never called for a miss.
     */
    /** [cheer] once for one answer: a screen that redraws (or recomposes the same success state) never chimes twice for it. */
    fun cheerOnce(key: Any, lang: Lang, near: Boolean = false) { if (key != lastCheer) { lastCheer = key; cheer(lang, near) } }
    private var lastCheer: Any? = null
    /** How long a right answer's tick stays (about 1.2 s; longer when the voice also says 好叻 / Well done). */
    val praiseHoldMs: Long get() = if (store.spokenPraise) 2000L else 1200L
    fun cheer(lang: Lang, near: Boolean = false) {
        if (store.dingOn) audio.chime(near)
        if (!near && store.spokenPraise) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ sayText(TextBank.ui("praise", lang).trimEnd('！', '!'), lang) }, if (store.dingOn) 380L else 0L)
    }
    fun naturalFlagged(id: String, lang: Lang) = "${online.ttsVoice(lang).id}|$id" in store.badNatural
    fun flagNatural(id: String, lang: Lang, bad: Boolean) { val k = "${online.ttsVoice(lang).id}|$id"; store.badNatural = if (bad) store.badNatural + k else store.badNatural - k }
    fun hasVoice(id: String, lang: Lang) = store.audioFile(id, lang).let { it.exists() && it.length() > 0 } || online.cachedVoice(shownFormOf(id, lang).voice, lang) != null || store.assetAudioPath(id, lang) != null || audio.ttsHas(lang)
    /**
     * Every word and sentence in the library that the patient can hear, per language: what "Download voices" fetches. Others are fetched
     * the first time they are played. Cantonese: the spoken form of everything, always. The Standard Written Chinese (書面語) forms follow
     * the carer's "Voice under written Chinese" (Written.speechTarget), under 書面語 or Both only: "Written form" (the default) adds the
     * written form of everything said; "Split by task" only what reading tasks read aloud (the words and phrases of Read aloud and
     * writing, approved sentences, the stories with their questions); "Spoken form" none.
     */
    fun voiceTexts(): Map<Lang, List<String>> = Lang.values().associateWith { l ->
        val custom = store.custom.map { it.id }.toSet()
        val g = srh.games.Content
        val games = runCatching { g.words.values.map { it.label(l) } + g.routines.flatMap { r -> listOf(r.title.of(l)) + r.steps.map { it.label(l) } } +
            g.exchanges.flatMap { listOf(it.they.of(l), it.ok.of(l), it.near.of(l)) } + g.facts.map { it.q.of(l) } }.getOrDefault(emptyList())
        val approved = online.approved().filter { it.lang == l }.map { it.text }
        val pack = runCatching { PackStore.get(appContext) }.getOrNull()
        // the pack's sentences, questions, role-play turns and stories (read by the games)
        val packTexts = pack?.let { p ->
            p.sentences.map { it.text } + p.questions.flatMap { listOf(it.q, it.ans) } + p.scripts.flatMap { sc -> sc.turns.map { it.text } } + p.passages.flatMap { pa -> listOf(pa.text) + pa.questions.map { it.q } }
        }?.map { it.said(l) }.orEmpty()
        val words = bank.items.filter { it.id !in custom }
        val base = (words.map { wordOf(it.id, l) } + approved + games.map { if (l == Lang.YUE) Written.spokenOf(it) else it } + packTexts).filter { it.isNotBlank() }
        if (l != Lang.YUE || Written.style == WrittenStyle.CANTONESE || Written.speechTarget == SpeechTarget.ALWAYS_SPOKEN) return@associateWith base.distinct()
        // "Written form": everything said is said as written (站 zaam6, 吃 hek3, the games' lines, the pack's sentences and turns)
        val everything = if (Written.speechTarget == SpeechTarget.SHOWN) base.flatMap { t -> listOf(Written.swc(t), Written.swc(t, person = true)) } else emptyList()
        // reading tasks (both "Written form" and "Split by task"): the written form, read aloud as written (吃 hek3 in Read aloud)
        val readWords = words.mapNotNull { b -> bank.writtenOf(b)?.takeIf { it != b.yue } }
        val readTexts = (approved + pack?.passages?.flatMap { pa -> listOf(pa.text) + pa.questions.map { it.q } }.orEmpty().map { it.yue }).flatMap { t -> listOf(Written.swc(t), Written.swc(t, person = true)) }
        (base + everything + readWords + readTexts).filter { it.isNotBlank() }.distinct()
    }
}

/** A core setting kept in Compose state, so reading it during composition redraws the screen when it changes (srh.core.Setting). */
class StateSetting<T>(initial: T) : srh.core.Setting<T>(initial) {
    private val state = mutableStateOf(initial)
    override var value: T
        get() = state.value
        set(v) { state.value = v }
}

/** Where a word's voice comes from: the carer's own recording, a natural (online) voice, the phone's text-to-speech, the voice bundled in the app, or nothing at all. */
enum class VoiceSource { OWN, NATURAL, PHONE, PLACEHOLDER, NONE }

/** A picture: the carer's photo if there is one, otherwise the pack picture or emoji. Every picture sits on the same tile (warm card, hairline border, same radius), so photos and illustrations never clash. */
/** [source]: one exemplar ("own", "pack" or "symbol", from Store.exemplars); null shows the best picture. */
@Composable fun Pic(c: Ctx, id: String, size: Dp, modifier: Modifier = Modifier, fallback: String? = null, source: String? = null) {
    val bmp = remember(id, c.version, source) { when (source) { "symbol" -> null; "pack" -> c.store.packPhoto(id); else -> c.store.photo(id) } }
    Box(modifier.size(size).clip(RoundedCornerShape(26.dp)).background(Color.White).border(1.5.dp, Pal.Line, RoundedCornerShape(26.dp)), contentAlignment = Alignment.Center) {
        // TalkBack reads the word in the patient's language (never an id such as "p_tired").
        val said = remember(id, c.version, c.store.lang) { c.shownWordOf(id, c.store.lang).takeIf { it != id && it.isNotBlank() } ?: "" }
        if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = said.ifEmpty { null }, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(size * 0.05f))
        else Text(TextBank.picture(id).takeIf { it != "❓" } ?: fallback ?: "❓", fontSize = (size.value * 0.5f).sp, modifier = Modifier.semantics { contentDescription = said })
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

@Composable fun BigButton(label: String, icon: String? = null, modifier: Modifier = Modifier, soft: Boolean = false, enabled: Boolean = true, compact: Boolean = false, minHeight: Dp = 76.dp, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(90), label = "press")
    val haptic = LocalHapticFeedback.current
    val guard = rememberTapGuard()
    val bg = when { !enabled -> Pal.Track; soft -> Pal.TealSoft; else -> Pal.Teal }
    val fg = when { !enabled -> Pal.Mute; soft -> Pal.TealDeep; else -> Color.White }
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.heightIn(min = (minHeight.value * LocalAccess.current.tileScale).dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).background(bg)
            .clickable(interactionSource = src, indication = null, enabled = enabled, role = Role.Button) { if (guard()) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() } }
            .padding(horizontal = if (compact) 10.dp else 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                if (hasLineIcon(icon)) LineIcon(icon, if (compact) 26.dp else 30.dp, fg) else Text(icon, fontSize = 28.sp)
                if (label.isNotEmpty()) Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
            }
            // The label shrinks to fit on one line (never under 22 sp), then wraps between words; a word is never broken in the middle.
            if (label.isNotEmpty()) FitText(label, if (compact) 22f else 26f, 22f, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold, color = fg, maxLines = 2, lastResortSp = 16f, oneLineFirst = true)
        }
    }
}

/** One answer button of a [RatingButtons] group. [primary]: the filled one (usually the first). */
class RateOption(val label: String, val primary: Boolean = false, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * Two or three answer buttons (I got it / Nearly / Not yet, Right / Not yet ...), all the same size. In one row when every label fits on one
 * line at 22 sp in a button at least 110 dp wide; otherwise the first goes full width with the others in a row under it; otherwise all stacked.
 * Mirrors for left-handed users (main answer under the left thumb).
 */
/** [twoLines]: a label may take two lines (between words) before the buttons are stacked, where height matters more (Photo chat). */
@Composable fun RatingButtons(options: List<RateOption>, modifier: Modifier = Modifier, spacing: Dp = 8.dp, minHeight: Dp = 72.dp, twoLines: Boolean = false) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shown = options.map { displayText(it.label) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val total = maxWidth
        fun fits(label: String, w: Dp): Boolean {
            if (w < 110.dp) return false
            val px = with(density) { (w - 20.dp).roundToPx() }.coerceAtLeast(1)
            val r = measurer.measure(label, style, softWrap = false, maxLines = 1, constraints = androidx.compose.ui.unit.Constraints(maxWidth = px))
            if (!r.didOverflowWidth) return true
            if (!twoLines) return false
            val r2 = measurer.measure(label, style, softWrap = true, maxLines = 2, constraints = androidx.compose.ui.unit.Constraints(maxWidth = px))
            return !r2.hasVisualOverflow && breaksBetweenWords(r2, label)
        }
        val n = options.size
        fun each(k: Int) = (total - spacing * (k - 1)) / k
        @Composable fun button(o: RateOption, m: Modifier) = BigButton(o.label, null, m, soft = !o.primary, enabled = o.enabled, compact = true, minHeight = minHeight, onClick = o.onClick)
        when {
            shown.all { fits(it, each(n)) } -> HandRow(spacing) { options.forEach { button(it, Modifier.weight(1f)) } }
            n == 3 && shown.drop(1).all { fits(it, each(2)) } -> Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                button(options[0], Modifier.fillMaxWidth())
                HandRow(spacing) { options.drop(1).forEach { button(it, Modifier.weight(1f)) } }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(spacing)) { options.forEach { button(it, Modifier.fillMaxWidth()) } }
        }
    }
}

/** What a Text in this package shows for [s]: carer text in the carer language, patient Chinese in the written style. Same rule as the package-level Text. */
@Composable fun displayText(s: String, convert: Boolean = true): String = when {
    LocalCarerUi.current -> CarerText.tr(s)
    !convert || Written.style == WrittenStyle.CANTONESE || s.none { it.code in 0x4E00..0x9FFF } -> s
    else -> Written.show(s)
}

private fun cjk(ch: Char) = isHan(ch) || ch in '\u3000'..'\u303F' || ch in '\uFF00'..'\uFFEF'
/** True when every line break in [r] falls between words: at a space, after a hyphen or slash, or (in Chinese longer than six characters) between characters. */
private fun breaksBetweenWords(r: androidx.compose.ui.text.TextLayoutResult, s: String): Boolean {
    val longCjk = s.count { isHan(it) } > 6
    for (i in 0 until r.lineCount - 1) {
        val end = r.getLineEnd(i)
        if (end <= 0 || end >= s.length) continue
        val a = s[end - 1]; val b = s[end]
        if (a.isWhitespace() || b.isWhitespace() || a == '-' || a == '/' || a == '\n') continue
        if (a in "，。、？！：；）」』" ) continue
        if ((cjk(a) || cjk(b)) && longCjk) continue
        return false
    }
    return true
}

/**
 * Text that fits the space it is given: the size goes down from [maxSp] to [minSp] until it fits on one line, then on up to [maxLines] lines with
 * breaks only between words (never "Near/ly" or "差一/點"). Below [minSp] only down to [lastResortSp], and only when nothing else fits.
 * Nothing is cut off and nothing scrolls. Carer and patient text conversions apply as for the package-level Text.
 */
@Composable fun FitText(text: String, maxSp: Float, minSp: Float, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center, weight: FontWeight? = null,
                        color: Color = Color.Unspecified, maxLines: Int = Int.MAX_VALUE, lastResortSp: Float = minSp, oneLineFirst: Boolean = false, contentAlignment: Alignment = Alignment.Center,
                        convert: Boolean = true) {
    // [convert] false: the text is shown exactly as given (the spoken Cantonese line under the written one, in the Both style)
    val shown = displayText(text, convert)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val base = LocalTextStyle.current.merge(androidx.compose.ui.text.TextStyle(fontWeight = weight, textAlign = align))
    BoxWithConstraints(modifier, contentAlignment = contentAlignment) {
        val cs = constraints
        val pick = remember(shown, cs, maxSp, minSp, maxLines, lastResortSp, base, oneLineFirst) {
            val w = if (cs.hasBoundedWidth) cs.maxWidth else androidx.compose.ui.unit.Constraints.Infinity
            fun ok(sp: Float, lines: Int): Boolean {
                val r = measurer.measure(shown, base.copy(fontSize = sp.sp), softWrap = lines > 1, maxLines = lines, overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
                    constraints = androidx.compose.ui.unit.Constraints(maxWidth = w))
                return !r.hasVisualOverflow && (!cs.hasBoundedHeight || r.size.height <= cs.maxHeight) && breaksBetweenWords(r, shown)
            }
            val sizes = generateSequence(maxSp) { it - 1f }.takeWhile { it >= minSp }.toList().ifEmpty { listOf(minSp) }
            val tries = (if (oneLineFirst && maxLines > 1) sizes.map { it to 1 } else emptyList()) + sizes.map { it to maxLines } +
                generateSequence(minSp - 1f) { it - 1f }.takeWhile { it >= lastResortSp }.map { it to maxLines }
            tries.firstOrNull { (sp, l) -> ok(sp, l) } ?: (lastResortSp to maxLines)
        }
        androidx.compose.material3.Text(shown, fontSize = pick.first.sp, textAlign = align, fontWeight = weight, color = color, maxLines = pick.second, softWrap = pick.second > 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Clip)
    }
}

/**
 * The Listen button for a word. When nothing on this phone can say the word (no recording, no natural voice, no phone voice for this
 * language, no bundled voice) it shows a quiet "no voice" state instead of a button that silently does nothing.
 */
/** [reading]: a reading task (Read aloud, the reading route, writing): under 書面語 the written form is read as written (Ctx.say). */
@Composable fun ListenButton(c: Ctx, id: String, lang: Lang, modifier: Modifier = Modifier, compact: Boolean = false, label: String? = null, reading: Boolean = false, play: (() -> Unit)? = null) {
    val src = c.voiceSource(id, lang, reading)
    if (src == VoiceSource.NONE && play == null) NoVoice(c, lang, modifier)
    else SpeakButton(c, lang, label ?: c.uiText("listen", lang), modifier, compact) { if (play != null) play() else c.say(id, lang, reading) }
}

/**
 * A button that plays something. While its sound is heard it turns filled (white on ink) and says 播放緊 / Playing, then returns to
 * normal when the sound ends. Static: no glow, no pulse.
 */
@Composable fun SpeakButton(c: Ctx, lang: Lang, label: String, modifier: Modifier = Modifier, compact: Boolean = false, minHeight: Dp = 76.dp, play: () -> Unit) {
    val pb = rememberPlayback(c)
    val on = pb.on
    BigButton(if (on && label.isNotEmpty()) c.uiText("playing", lang) else label, "🔊", modifier, soft = !on, compact = compact, minHeight = minHeight) { pb.start(play) }
}
/** Quiet, disabled-looking state shown where a Listen button would be, when the phone has no voice for this item. */
@Composable fun NoVoice(c: Ctx, lang: Lang, modifier: Modifier = Modifier) {
    Row(modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(22.dp)).background(Pal.Track).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        LineIcon("🔇", 26.dp, Pal.Mute); Spacer(Modifier.width(8.dp)); Text(c.uiText("novoice", lang), fontSize = 20.sp, color = Pal.Mute)
    }
}

/**
 * A right answer, shown clearly: a big calm tick, the word that was right (when there is one) and the praise line; the soft chime plays once
 * as it appears ([Ctx.cheerOnce] with [key]). [near]: "nearly": the softer single tone, no tick (a speaker-free neutral mark instead).
 * One-shot motion only (CalmCheck), no loop. Every activity that takes an answer uses it (placement excluded).
 */
@Composable fun RightMark(c: Ctx, lang: Lang, key: Any, word: String?, text: String, near: Boolean = false, size: Dp = 84.dp) {
    LaunchedEffect(key) { c.cheerOnce(key, lang, near) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (near) LineIcon("✓", size * 0.6f, Pal.Mute) else CalmCheck(size)
        if (!word.isNullOrBlank()) FitText(word, 40f, 24f, Modifier.fillMaxWidth(), weight = FontWeight.Bold, maxLines = 2)
        FitText(text, 30f, 22f, Modifier.fillMaxWidth(), weight = FontWeight.Bold, maxLines = 2)
    }
}

/**
 * A control that plays something and shows that it is playing: remember one per control, start playback through [start], and read [on]
 * while drawing. [on] is true only while this control's own request is being heard (Audio.isPlaying), so it ends with the sound.
 */
class Playback(private val c: Ctx) {
    private var id by mutableLongStateOf(-1L)
    fun start(play: () -> Unit) { play(); id = c.audio.playId }
    val on: Boolean get() = id >= 0 && c.audio.isPlaying(id)
}
@Composable fun rememberPlayback(c: Ctx) = remember { Playback(c) }

/** Calm confirmation: a soft neutral ring with an ink check that eases in (no green: right and wrong never have a colour). Replaces star bursts. */
@Composable fun CalmCheck(size: Dp = 96.dp) {
    val s = remember { Animatable(0.85f) }
    val calm = reduceMotion()
    LaunchedEffect(Unit) { if (calm) s.snapTo(1f) else s.animateTo(1f, tween(320)) }
    Box(Modifier.size(size).graphicsLayer { scaleX = s.value; scaleY = s.value }.clip(CircleShape).background(Pal.TealSoft), contentAlignment = Alignment.Center) {
        LineIcon("✓", size * 0.5f, Pal.Ink, 2.2f)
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

/** Called by DoneScreen: the activity reached its end (the shell logs it as completed, which fills a Today stop). */
val LocalSessionDone = compositionLocalOf<() -> Unit> { {} }
/** Leave the whole plan and go Home (used by "I'm tired", also from inside Today). Defaults to nothing; screens then fall back to their own exit. */
val LocalExitHome = compositionLocalOf<(() -> Unit)?> { null }

/** Stops sound, recording and listening when the screen closes, so nothing from this exercise plays or posts on the next one. */
@Composable fun QuietOnExit(c: Ctx) {
    DisposableEffect(Unit) { onDispose { c.audio.stop(); c.audio.stopRecord(); com.srh.helper.speech.SpeechService.cancelShared() } }
}

/** Neutral finish screen: no score, no label. */
@Composable fun DoneScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val markDone = LocalSessionDone.current
    LaunchedEffect(Unit) { markDone() }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CalmCheck(140.dp)
        Spacer(Modifier.height(16.dp))
        Text(c.uiText("rest", lang), fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        BigButton(c.uiText("done", lang), modifier = Modifier.fillMaxWidth(), onClick = onExit)
    }
}


/** True when the phone's "remove animations" setting is on: all motion here is one-shot and skipped then. */
@Composable fun reduceMotion(): Boolean {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun read() = android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var off by remember { mutableStateOf(read()) }
    // Re-read when the setting changes while the app is open (not only at start).
    DisposableEffect(ctx) {
        val obs = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { off = read() } }
        ctx.contentResolver.registerContentObserver(android.provider.Settings.Global.getUriFor(android.provider.Settings.Global.ANIMATOR_DURATION_SCALE), false, obs)
        off = read()
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }
    return off
}

/** Back and Next together, centred (not at the screen edges, so field loss or neglect cannot hide one), with the page dots between. 72 dp wide targets. */
@Composable fun PagedNav(page: Int, pages: Int, onPage: (Int) -> Unit) {
    @Composable fun arrow(glyph: String, enabled: Boolean, to: Int) {
        Box(Modifier.width(88.dp).height(72.dp).clip(RoundedCornerShape(22.dp)).background(Pal.TealSoft).graphicsLayer { alpha = if (enabled) 1f else 0.3f }
            .clickable(enabled = enabled, role = Role.Button) { onPage(to) }, contentAlignment = Alignment.Center) { LineIcon(glyph, 36.dp, Pal.TealDeep, 2.2f) }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        arrow("‹", page > 0, page - 1)
        // Dots up to five pages; beyond that "3 / 9", so Back and Next always keep their full 88 dp.
        if (pages <= 5) Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until pages) Box(Modifier.height(11.dp).width(if (i == page) 28.dp else 11.dp).clip(CircleShape).background(if (i == page) Pal.Teal else Pal.Track))
        }
        else Text("${page + 1} / $pages", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Pal.Mute, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 14.dp))
        arrow("›", page < pages - 1, page + 1)
    }
}

/** A fixed-size page of items in `cols` columns, with PagedNav below when there is more than one page. No scrolling anywhere: everything is one tap away. */
@Composable fun <T> PagedGrid(items: List<T>, cols: Int, perPage: Int, modifier: Modifier = Modifier, resetKey: Any? = null, cell: @Composable (T) -> Unit) {
    var page by remember(resetKey) { mutableIntStateOf(0) }
    val pages = maxOf(1, (items.size + perPage - 1) / perPage)
    val p = page.coerceIn(0, pages - 1)
    Column(modifier) {
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items.drop(p * perPage).take(perPage).chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { Box(Modifier.weight(1f)) { cell(it) } }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (pages > 1) PagedNav(p, pages) { page = it }
    }
}

/** Today's plan as a small centred route: one stop per activity, filled when it has been finished (right or wrong does not matter). No streaks, no empty-day state. */
@Composable fun TodayRoute(done: Int, stops: Int = 4) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until stops) {
            val on = i < done
            val col by androidx.compose.animation.animateColorAsState(if (on) Pal.Teal else Pal.Track, tween(500), label = "stop")
            if (i > 0) Box(Modifier.width(28.dp).height(3.dp).background(if (i <= done - 0 && on) Pal.Teal else Pal.Track))
            Box(Modifier.size(16.dp).clip(CircleShape).background(col).border(2.dp, if (on) Pal.Teal else Pal.Line, CircleShape))
        }
    }
}

/** A compact category chip: line icon and short label, filled when selected. */
@Composable fun ChipButton(label: String, icon: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg = if (selected) Pal.Teal else Pal.TealSoft; val fg = if (selected) Color.White else Pal.TealDeep
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shown = displayText(label)
    BoxWithConstraints(modifier.heightIn(min = 60.dp).clip(RoundedCornerShape(20.dp)).background(bg).clickable(role = Role.Tab) { onClick() }.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        // The icon goes when the label would not fit beside it at 16 sp: the word matters more than the icon.
        val room = with(density) { (maxWidth - 30.dp).roundToPx() }.coerceAtLeast(1)
        val withIcon = hasLineIcon(icon) && !measurer.measure(shown, style, softWrap = false, maxLines = 1, constraints = androidx.compose.ui.unit.Constraints(maxWidth = room)).didOverflowWidth
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (withIcon) { LineIcon(icon, 24.dp, fg); Spacer(Modifier.width(6.dp)) }
            FitText(label, 19f, 16f, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold, color = fg, maxLines = 2, lastResortSp = 14f, oneLineFirst = true)
        }
    }
}

/** A tappable picture on the standard tile (no button outline around it); dimmed when already used. */
@Composable fun PicTap(c: Ctx, id: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(Modifier.padding(4.dp).graphicsLayer { alpha = if (enabled) 1f else 0.35f }.clip(RoundedCornerShape(26.dp)).clickable(enabled = enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }) { Pic(c, id, size) }
}


/** A 3 dp accent outline that appears the moment a control is touched and stays about 300 ms (visible even for a brief tap). */
@Composable fun Modifier.pressOutline(src: MutableInteractionSource, shape: androidx.compose.ui.graphics.Shape): Modifier {
    val pressed by src.collectIsPressedAsState()
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) { if (pressed) show = true else if (show) { kotlinx.coroutines.delay(300); show = false } }
    return if (show) this.border(3.dp, Pal.Teal, shape) else this
}


/**
 * A report built from the practice log, cached in [c]: a tab shows its last report at once when the carer comes back to it, and builds a new one
 * (in the background, keeping the old one on screen) only when the log or the app's data actually changed.
 */
@Composable fun <T : Any> rememberLogReport(c: Ctx, name: String, vararg keys: Any?, build: suspend () -> T): State<T?> {
    val key = name + keys.joinToString("|", prefix = "|")
    return produceState(c.cachedReport<T>(key)?.second, c.version, *keys) {
        val stamp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.logStamp() }
        val hit = c.cachedReport<T>(key)
        if (hit != null && hit.first == stamp) { value = hit.second; return@produceState }
        val v = build(); c.putReport(key, stamp, v); value = v
    }
}
