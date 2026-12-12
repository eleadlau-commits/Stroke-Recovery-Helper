package com.srh.helper

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.delay
import com.srh.helper.speech.SpeechService
import com.srh.helper.speech.SpeechStatus
import srh.games.Facets
import srh.games.explainSlip
import srh.core.*
import srh.speech.Route
import srh.speech.SpeechOutcome
import java.util.UUID


/** The patient's home: language switch and carer lock stay at the top (never scroll away); a greeting, one big Today card, four calm tiles. [onBack]: system Back (to the Who screen), null when the app is locked to the patient. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun PatientHome(c: Ctx, onStart: (String, Lang) -> Unit, onGroup: (String, Lang) -> Unit, onToday: (Lang) -> Unit, onCarer: () -> Unit, onBack: (() -> Unit)? = null) {
    BackHandler(enabled = onBack != null) { onBack?.invoke() }
    var lang by remember { mutableStateOf(c.store.lang) }
    val ctxt = androidx.compose.ui.platform.LocalContext.current
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    // Hong Kong usage: 早晨 in the morning, 你好 for the rest of the day; 晚安 is "good night", so only late in the evening.
    val greeting = if (lang == Lang.YUE) (if (hour < 12) "早晨" else if (hour >= 22) "晚安" else "你好") else (if (hour < 12) "Good morning" else if (hour < 18) "Good afternoon" else "Good evening")
    // Drift and cue: both stop at the first touch (drift also stays paused for 60 s). Both are off under the phone's reduce-motion setting; drift is also off when the carer chose a still background.
    val calm = reduceMotion()
    var touchedAt by remember { mutableLongStateOf(0L) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(touchedAt) { if (touchedAt != 0L) { delay(60_000); tick++ } }
    val driftOff = calm || !c.store.driftOn
    val driftPaused = driftOff || (touchedAt != 0L && c.now() - touchedAt < 60_000 && tick >= 0)
    val phase = rememberDriftPhase(driftPaused)
    var cueState by remember { mutableFloatStateOf(0f) }   // 0 = not yet, animates 0..1 once
    var cueDone by remember { mutableStateOf(false) }
    val ring = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(10_000)
        if (touchedAt == 0L) { if (calm) cueState = 1f else { ring.animateTo(1f, tween(1400)) }; cueDone = true }
    }
    val dateLine = remember(lang) { java.text.SimpleDateFormat(if (lang == Lang.YUE) "yyyy年M月d日 EEEE" else "EEEE d MMMM", if (lang == Lang.YUE) java.util.Locale("zh", "HK") else java.util.Locale.ENGLISH).format(java.util.Date()) }
    Box(Modifier.fillMaxSize().background(Pal.Paper).then(if (driftOff) Modifier else Modifier.driftBackground(phase))
        .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); if (e.changes.any { it.pressed }) { touchedAt = c.now(); cueState = 0f } } } }) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            // Language switch: one pill with two halves.
            Row(Modifier.clip(RoundedCornerShape(50)).background(Sand).padding(4.dp)) {
                listOf(Lang.YUE to "廣東話", Lang.EN to "English").forEach { (l, name) ->
                    val on = lang == l
                    Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(if (on) Pal.Card else Color.Transparent)
                        .clickable(role = androidx.compose.ui.semantics.Role.Tab) { lang = l; c.store.lang = l }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                        Text(name, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = if (on) Pal.Ink else Pal.Mute)
                    }
                }
            }
            // Carer entrance: visible but quiet; needs a deliberate long press so it is not hit by accident. A short tap says how to open it
            // (this replaces the first-run hint card, which pushed the tiles off small screens).
            Box(Modifier.size(52.dp).clip(CircleShape).border(1.5.dp, Pal.Line, CircleShape)
                .combinedClickable(onClick = { android.widget.Toast.makeText(ctxt, c.uiText("hold.open", lang), android.widget.Toast.LENGTH_LONG).show() }, onLongClick = { c.store.hintSeen = true; onCarer() }),
                contentAlignment = Alignment.Center) { LineIcon("🔒", 24.dp, Pal.Mute) }
        }
        Column(Modifier.padding(start = 4.dp)) {
            Text(greeting, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            // Long press on the date: app version and build, for the carer reporting a problem.
            Text(dateLine, fontSize = 17.sp, color = Pal.Mute, maxLines = 1, modifier = Modifier.combinedClickable(onClick = {}, onLongClick = {
                android.widget.Toast.makeText(ctxt, "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · build ${BuildConfig.BUILD_ID}", android.widget.Toast.LENGTH_LONG).show()
            }))
        }
        // Gentle cue: one soft ring after 10 s with no touch (a static outline under reduce-motion). Never repeats, cancelled by any touch.
        BigButton(c.uiText("m.today", lang), "▶️", Modifier.fillMaxWidth().heightIn(min = 96.dp).drawBehind {
            val t = ring.value
            if (touchedAt != 0L) return@drawBehind
            if (cueState == 1f) drawRoundRect(Pal.Teal, topLeft = androidx.compose.ui.geometry.Offset(-3.dp.toPx(), -3.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(25.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
            else if (t > 0f && t < 1f) { val e = 14.dp.toPx() * t; drawRoundRect(Pal.Teal.copy(alpha = 0.45f * (1f - t)), topLeft = androidx.compose.ui.geometry.Offset(-e, -e), size = androidx.compose.ui.geometry.Size(size.width + 2 * e, size.height + 2 * e), cornerRadius = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx() + e), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx())) }
        }) { onToday(lang) }
        val doneToday = remember { todayDone(c) }
        TodayRoute(doneToday, Modules.today.size)
        // The placement assessment suggests the order: Talk board first for people who mainly need to communicate, otherwise Words first.
        val tiles = listOf<Triple<String, @Composable (Modifier) -> Unit, Int>>(
            Triple("words", { m -> CategoryCard(c.uiText("g.words", lang), "🔤", m) { onGroup("words", lang) } }, 0),
            Triple("games", { m -> CategoryCard(c.uiText("g.games", lang), "🧩", m) { onStart("games", lang) } }, 1),
            Triple("people", { m -> CategoryCard(c.uiText("g.people", lang), "👪", m) { onGroup("people", lang) } }, 2),
            Triple("board", { m -> CategoryCard(c.uiText("m.board", lang), "📣", m) { onStart("board", lang) } }, 3),
        )
        val focus = remember { c.store.homeFocus }
        val ordered = when (focus) { "board" -> listOf("board", "people", "words", "games"); "stories" -> listOf("words", "games", "board", "people"); else -> listOf("words", "games", "people", "board") }
        // Tiles share what is left of the screen and size to their content (never less than a 72 dp target), so nothing is cut off at 360x640.
        ordered.map { k -> tiles.first { it.first == k } }.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f).heightIn(min = 72.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { it.second(Modifier.weight(1f).fillMaxHeight()) } }
        }
    }
    }
}

/** A home tile as an index card: white, hairline border, an ink top edge; icon and label left-aligned. Equal weight for every tile. */
@Composable private fun CategoryCard(label: String, icon: String, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && !reduceMotion()) 0.985f else 1f, tween(90), label = "press")
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.heightIn(min = 72.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).background(Pal.Card).border(1.5.dp, Pal.Line, shape)
        .drawBehind { drawRect(Pal.Teal, size = androidx.compose.ui.geometry.Size(size.width, 6.dp.toPx())) }
        .pressOutline(src, shape)
        .clickable(interactionSource = src, indication = null, role = androidx.compose.ui.semantics.Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.Center) {
        LineIcon(icon, 32.dp, Pal.Ink, 1.6f)
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, lineHeight = 26.sp)
    }
}

/** One group of activities (at most six tiles on a screen), with the group's name as the title. */
@Composable fun GroupScreen(c: Ctx, group: String, lang: Lang, onStart: (String, Lang) -> Unit, onBack: () -> Unit) {
    BackHandler { onBack() }
    val title = when (group) { "words" -> c.uiText("g.words", lang); "people" -> c.uiText("g.people", lang); "together" -> c.uiText("who.together", lang); else -> group }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TopBar(c.uiText("back", lang), onBack)
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
        PagedGrid(Modules.group(group, c.store.homeFocus, c), 1, 4, Modifier.weight(1f)) { m -> BigButton(c.uiText(m.titleKey, lang), m.icon, Modifier.fillMaxWidth().heightIn(min = 88.dp)) { onStart(m.id, lang) } }
    }
}

/** Between steps of Today: continue or finish. One big button each, no pressure. Back = finish (never closes the app mid-plan). */
@Composable fun BetweenScreen(c: Ctx, lang: Lang, hasMore: Boolean, onContinue: () -> Unit, onFinish: () -> Unit) {
    BackHandler { onFinish() }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        CalmCheck(120.dp)
        if (hasMore) BigButton(c.uiText("next", lang), "▶️", Modifier.fillMaxWidth().heightIn(min = 110.dp), onClick = onContinue)
        BigButton(c.uiText("done", lang), null, Modifier.fillMaxWidth(), soft = true, onClick = onFinish)
    }
}

// ---------------------------------------------------------------- shared pieces for the practice screens

/** Target-word size that fits: long words and phrases get smaller (never under 28 sp), so the word never wraps past two lines. */
internal fun wordSize(text: String, big: Int = 52): TextUnit {
    val n = text.length; val cjk = text.any { isHan(it) }
    val w = if (cjk) n * 2 else n
    return when { w <= 8 -> big; w <= 12 -> big - 8; w <= 18 -> big - 16; else -> 28 }.coerceAtLeast(28).sp
}

/** A picture that takes the room left on the screen (up to [max]): the buttons below always stay visible, the picture shrinks instead. */
@Composable internal fun FitPic(c: Ctx, id: String, modifier: Modifier, max: Dp = 280.dp, source: String? = null) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val s = minOf(maxWidth, maxHeight, max)
        if (s >= 48.dp) Pic(c, id, s, source = source)
    }
}

/**
 * The word (and its Jyutping) with its Listen button beside it, in one row. The word follows the written style (Ctx.shownFormOf): under
 * 書面語 and Both the written form with its own Jyutping (吃 hek3), then the spoken word, the one said and practised, with its Jyutping
 * (食 sik6). [reading]: a reading task (the reading route): under 書面語 only the written form, read aloud as written.
 */
@Composable internal fun WordRow(c: Ctx, id: String, lang: Lang, jyutping: Boolean = true, listen: Boolean = true, play: (() -> Unit)? = null, reading: Boolean = false) {
    val f = c.shownFormOf(id, lang, reading)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            // shrinks to fit beside Listen; a word is never broken in the middle ("cabbag/e")
            FitText(f.text, wordSize(f.text).value, 26f, Modifier.fillMaxWidth(), weight = FontWeight.Bold, maxLines = 2)
            if (jyutping && lang == Lang.YUE) f.jyutping?.let { FitText(it, 20f, 16f, Modifier.fillMaxWidth(), color = Pal.Mute, maxLines = 2, convert = false) }
            f.spoken?.let { sp ->
                FitText(sp, 26f, 20f, Modifier.fillMaxWidth(), weight = FontWeight.SemiBold, maxLines = 1, convert = false)
                if (jyutping) f.spokenJyutping?.let { FitText(it, 18f, 16f, Modifier.fillMaxWidth(), color = Pal.Mute, maxLines = 1, convert = false) }
            }
        }
        if (listen) ListenButton(c, id, lang, compact = true, play = play, reading = reading)
    }
}

/**
 * While the response is showing: the item just answered (not the next one). Right: a big tick, the word and the praise, with the chime
 * (RightMark). Nearly: a quieter mark and the softer tone. A miss: a speaker and "Listen again", silent. No buttons, so nothing is tapped by accident.
 * [key]: one per answer, so the chime plays once.
 */
@Composable private fun AnsweredView(c: Ctx, id: String, lang: Lang, text: String, ok: Boolean, onStop: () -> Unit, near: Boolean = false, key: Any = text) {
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("stop", lang), onStop)
        FitPic(c, id, Modifier.weight(1f), if (ok) 220.dp else 280.dp)
        Spacer(Modifier.height(8.dp))
        val w = c.shownWordOf(id, lang)
        if (ok) RightMark(c, lang, key, w, text, near = near)
        else {
            FitText(w, wordSize(w).value, 26f, Modifier.fillMaxWidth(), weight = FontWeight.Bold, maxLines = 2)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { LineIcon("🔊", 48.dp, Pal.Ink); Spacer(Modifier.width(12.dp)); FitText(text, 30f, 22f, Modifier.weight(1f, fill = false), weight = FontWeight.Bold, maxLines = 2) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** "Checking…" after 4 s of judging, with Skip (the person then rates it themselves). Before that, a quiet ellipsis. */
@Composable private fun Thinking(c: Ctx, lang: Lang, onSkip: () -> Unit) {
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(4000); long = true }
    if (!long) Text("…", fontSize = 40.sp)
    else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(c.uiText("say.checking", lang), fontSize = 26.sp)
        BigButton(c.uiText("skip", lang), modifier = Modifier.fillMaxWidth(), soft = true, onClick = onSkip)
    }
}

/** The microphone level while listening, and the Finished button. */
@Composable private fun Listening(c: Ctx, lang: Lang, level: Double, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        androidx.compose.material3.LinearProgressIndicator(progress = { ((level + 70) / 60).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp))
        Spacer(Modifier.height(10.dp))
        BigButton(c.uiText("say.done", lang), "⏹", modifier = Modifier.fillMaxWidth(), onClick = onDone)
    }
}

/** Ignores taps for 700 ms after an answer is recorded, so a tremor double-tap never rates the next word. */
private class AnswerLock { var until = 0L; fun run(now: Long, f: () -> Unit) { if (now >= until) { until = now + 700; f() } } }

/** Word to picture. The word is heard and shown; tap the picture. A miss shows (and says) the right picture, never a "wrong" message. */
@Composable fun MatchScreen(c: Ctx, lang: Lang, onExit: () -> Unit, together: Boolean = false) {
    val total = 12
    val pool = remember { c.matchPool() }
    val e = remember { ChoiceEngine(c.bank, c.lex, c.pick(total, lang, pool), lang, seed = (System.nanoTime() % 100000).toInt(), startSize = c.store.matchSize(lang).coerceAtMost(c.store.matchMax), maxSize = c.store.matchMax, distractorPool = pool, clock = { c.now() }, sessionId = UUID.randomUUID().toString(), carerPresent = together || c.store.carerPresent) }
    var flash by remember { mutableStateOf<String?>(null) }
    var flashQ by remember { mutableStateOf<ChoiceQ?>(null) } // the question just answered; the engine has already moved on
    var tick by remember { mutableIntStateOf(0) }
    QuietOnExit(c)
    fun save() { c.store.append(e.drainLog()); c.store.setMatchSize(lang, e.choices) }
    fun stop() { c.audio.stop(); e.stop(); save(); onExit() }
    BackHandler { stop() }
    LaunchedEffect(flash) { if (flash != null) { delay(c.praiseHoldMs); flash = null; flashQ = null; tick++ } }
    if (e.finished && flash == null) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val q = flashQ ?: e.current() ?: ChoiceQ("", emptyList(), "", null, false)
    val shownReveal = e.reveal
    // The word is said once per question (not on every redraw); after a miss the revealed word is said with its picture.
    LaunchedEffect(q.target, shownReveal, flash == null) { if (flash == null && q.target.isNotEmpty()) c.say(shownReveal ?: q.target, lang) }
    key(tick) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { stop() })
            Dots(e.total, total)
            Spacer(Modifier.height(10.dp))
            // At the highest level the word is only heard, not shown (listen-only).
            if (flash != null) Spacer(Modifier.height(4.dp))
            else if ((e.choices < 4 && !LocalAccess.current.audioOnly) || shownReveal != null) WordRow(c, q.target, lang)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { LineIcon("🔊", 48.dp, Pal.Teal); ListenButton(c, q.target, lang, compact = true) }
            // What to do, in words (the word alone left people unsure whether to tap, say or wait).
            if (flash == null && shownReveal == null) {
                val listenOnly = !((e.choices < 4 && !LocalAccess.current.audioOnly))
                val shownWord = c.shownWordOf(q.target, lang)
                FitText(if (listenOnly) c.uiText("match.tap.listen", lang) else c.uiText("match.tap", lang).replace("%s", shownWord), 22f, 18f, Modifier.fillMaxWidth().padding(top = 6.dp), color = Pal.Mute, maxLines = 2)
            }
            Spacer(Modifier.height(10.dp))
            // Pictures are sized from the room left (BoxWithConstraints), so two rows of options never push past the bottom of a small phone.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val h = maxHeight; val w = maxWidth
                if (flash != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // the right picture, a big tick, the word and the praise (with the chime, once)
                        Pic(c, flash!!, minOf(w, h - 190.dp, 220.dp).coerceAtLeast(48.dp)); Spacer(Modifier.height(8.dp))
                        RightMark(c, lang, flashQ ?: flash!!, c.shownWordOf(flash!!, lang), c.uiText("praise", lang), size = 72.dp)
                    }
                } else if (shownReveal != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Pic(c, shownReveal, minOf(w, h - 100.dp, 240.dp).coerceAtLeast(48.dp))
                        Spacer(Modifier.height(16.dp))
                        BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth()) { e.next(); save(); flashQ = null; tick++ }
                    }
                } else {
                    // Two choices: side by side or one above the other, whichever gives the bigger pictures. Pictures use the room (up to 220 dp).
                    val n = q.options.size
                    val sideBySide = minOf((w - 12.dp) / 2 - 20.dp, h - 32.dp)
                    val stacked = minOf(w - 20.dp, h / 2 - 32.dp)
                    val cols = if (n <= 2 && stacked > sideBySide) 1 else 2
                    val rows = q.options.chunked(cols)
                    val side = minOf((w - 12.dp * (cols - 1)) / cols - 20.dp, h / maxOf(1, rows.size) - 32.dp, 220.dp).coerceAtLeast(56.dp)
                    Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
                        rows.forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                                row.forEach { id -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { PicButton(c, id, side) { val ok = e.answer(id); save(); flashQ = q; if (ok) flash = id; tick++ } } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable private fun PicButton(c: Ctx, id: String, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val guard = rememberTapGuard()
    Surface(onClick = { if (guard()) onClick() }, shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp), color = Pal.Card, border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), shadowElevation = 2.dp, modifier = Modifier.padding(2.dp)) {
        Box(Modifier.padding(8.dp)) { Pic(c, id, size) }
    }
}

/** Say it: picture first with the word shown (errorless), then naming. On their own they tap Show me and rate themselves; with a carer the carer taps. */
@Composable fun SayScreen(c: Ctx, lang: Lang, onExit: () -> Unit, together: Boolean = false, requestMic: (((Boolean) -> Unit) -> Unit)? = null, only: List<String>? = null) {
    val carer = together || c.store.carerPresent
    // [only]: a fixed list of words, straight to naming (screenshot tests of the hint states for one word)
    val items = remember { only ?: c.pick(10, lang) }
    // Feature and choice cues come from the checked feature set; Cantonese ones only when the carer allows unchecked wording (Games settings).
    val allowYue = remember { GameSettings(c.appContext).allowUncheckedYue }
    val e = remember { SessionEngine(c.clf, c.lex, items, Settings(lang, lang, lang, Hand.EITHER, c.store.minutes), { c.now() }, UUID.randomUUID().toString(), SessionMode.TRAIN, if (only != null) items.toSet() else Progress.secure(c.log, lang).intersect(items.toSet()), carer,
        cueContent = { id -> Facets.item(id)?.takeIf { lang == Lang.EN || it.yueOk || allowYue }?.let { Facets.namingHints(id, lang) } },
        startCue = SessionEngine.startCues(c.log, lang), crossLanguage = c.store.crossLanguageCue) }
    val readRoute = remember { c.store.readingRoute }
    // multiple exemplars: each new showing of a word in naming uses the next of its pictures (own photo, bundled picture, symbol)
    val shown = remember { HashMap<String, Int>() }
    val net = remember { PackStore.get(c.appContext)?.network }
    var tick by remember { mutableIntStateOf(0) }
    var revealed by remember { mutableStateOf(false) }
    // Praise is shown over the item just answered (praiseId), never over the next one; the next word plays only after it.
    var praise by remember { mutableStateOf<String?>(null) }
    var praiseId by remember { mutableStateOf<String?>(null) }
    var praiseOk by remember { mutableStateOf(true) }
    var praiseNear by remember { mutableStateOf(false) }
    var praiseN by remember { mutableIntStateOf(0) }   // one per answer, so the chime plays once
    // a right answer's tick stays about 1.2 s; a miss a little longer, so "Listen again" can be read before the word is played
    LaunchedEffect(praise) { if (praise != null) { delay(if (praiseOk) c.praiseHoldMs else 1800); praise = null; praiseId = null } }
    // Offline speech scoring: only when the phone has the engine and the speech model (carer Settings > Speech recognition).
    val speech = remember { SpeechService.shared(c.appContext, c.lex) }
    val speechReady = remember { requestMic != null && speech.status() == SpeechStatus.READY }
    var micDenied by remember { mutableStateOf(false) }
    val canListen = speechReady && !micDenied
    var phase by remember { mutableStateOf("idle") }            // idle, listening, thinking
    var level by remember { mutableDoubleStateOf(-90.0) }
    var heard by remember { mutableStateOf<SpeechOutcome?>(null) }   // what the phone heard; kept for the carer's line and for the self-rating log
    var retryNote by remember { mutableStateOf(false) }
    // After a miss where a different word was heard: (target, heard word), shown as "That sounded like …" while the word is modelled.
    var heardLike by remember { mutableStateOf<Pair<String, String>?>(null) }
    // self-cueing card: fades as the person names words with it and no app hint (full card, icons, then hidden)
    val cardStage = remember { SessionEngine.selfCueStage(SessionEngine.selfCuedWins(c.log, lang)) }
    val lock = remember { AnswerLock() }
    LaunchedEffect(Unit) { if (speechReady) speech.warmUp() }
    QuietOnExit(c)
    fun save() = c.store.append(e.drainLog())
    val exitHome = LocalExitHome.current
    fun quiet() { speech.cancel(); c.audio.stop(); phase = "idle" }
    fun stop() { quiet(); e.stop(); save(); onExit() }
    BackHandler { stop() }
    if (e.finished && praise == null) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val p0 = e.current()
    // The word plays once for each new item (keyed on the item, not on every redraw), and never while the praise for the last one shows.
    LaunchedEffect(p0?.conceptId, p0?.stage, p0?.modelOnly, p0?.cue, e.attempts.size, praise == null) {
        val q = p0 ?: return@LaunchedEffect
        if (praise == null && ((q.stage == SupportStage.ERRORLESS && !readRoute) || q.modelOnly)) c.say(q.conceptId, lang)
        // a sound-alike cue for a one-character word (杯: 好似「背」) is said as well as shown: it is a cue to hear, not to read
        else if (praise == null && lang == Lang.YUE) q.lines.firstOrNull { ItemCues.isSoundAlikeCue(it) }?.let { c.sayText(it, lang) }
    }
    val pid = praiseId; val pr = praise
    if (pr != null && pid != null) { AnsweredView(c, pid, lang, pr, praiseOk, { stop() }, near = praiseNear, key = "say$praiseN"); return }
    val p = p0 ?: return
    /**
     * Shows the response for the item just answered: right = a big tick, the word, the praise and the chime; nearly = the softer tone;
     * a miss is silent. On their own, "let's look together" becomes "listen again" (the model plays next, with a Try again).
     */
    fun cheer(key: String) { lock.until = c.now() + 700; praiseOk = key != "together"; praiseNear = key == "encourage"; praiseN++; praise = if (key == "together" && !carer) c.uiText("listen.again", lang) else fb(key, lang); praiseId = p.conceptId }
    fun answer(f: () -> Unit) = lock.run(c.now(), f)
    val exemplarSrc = remember(e.attempts.size, p.conceptId) {
        val ex = c.store.exemplars(p.conceptId)
        if (p.stage == SupportStage.ERRORLESS || ex.size < 2) null else ex[shown.getOrDefault(p.conceptId, 0) % ex.size].also {
            shown[p.conceptId] = shown.getOrDefault(p.conceptId, 0) + 1
            c.store.append(listOf("{\"type\":\"exemplar\",\"at\":${c.now()},\"concept\":\"${p.conceptId}\",\"source\":\"$it\"}"))
        }
    }
    fun selfVerdict(r: SelfRating) = when (r) { SelfRating.GOT_IT -> Verdict.RIGHT; SelfRating.NEARLY -> Verdict.CLOSE; SelfRating.NOT_YET -> Verdict.NOT_YET }
    /** The person's own rating; keeps what the phone heard in the log when there is a transcript. */
    fun selfRate(r: SelfRating): String { val h = heard; heard = null; return if (h != null && h.transcript.isNotEmpty()) e.record(selfVerdict(r), h.classifier, h.transcript, h.jyutping, InputSource.SELF) else e.recordSelf(r) }
    /** The carer's verdict, with what the phone heard (if the carer used the microphone) kept as the suggestion. */
    fun carerRate(v: Verdict): String { val h = heard; heard = null; return if (h != null && h.transcript.isNotEmpty()) e.record(v, h.classifier, h.transcript, h.jyutping, InputSource.CARER) else e.record(v) }
    fun listen() = requestMic?.invoke { ok ->
        if (!ok) { micDenied = true } else {
        // never listen while the app's own voice is still playing (it would hear itself)
        c.audio.stop()
        phase = "listening"; level = -90.0; retryNote = false; heard = null; heardLike = null
        speech.listen(Task(p.conceptId, lang), srh.core.Context(), null, object : SpeechService.Callback {
            override fun onLevel(db: Double) { level = db }
            override fun onOutcome(o: SpeechOutcome, clip: srh.speech.Audio) {
                phase = "idle"
                val modelling = p.stage == SupportStage.ERRORLESS || p.modelOnly
                when {
                    // With a carer the phone only suggests: what it heard is shown, the carer decides.
                    carer && !modelling -> { heard = o; tick++ }
                    // After a miss the word is modelled; saying it back moves on (nothing is scored: the miss is already logged).
                    p.modelOnly && o.route in setOf(Route.ACCEPT, Route.CLOSE, Route.SELF_RATE) -> { cheer(if (o.route == Route.ACCEPT) "praise" else "encourage"); e.advance(); save(); revealed = false; heard = null; retryNote = false; tick++ }
                    // Saying along with the model: a miss is not scored, the word is played again and they try again (or skip).
                    modelling && o.route == Route.MISS -> { retryNote = true; c.say(p.conceptId, lang); tick++ }
                    else -> when (o.route) {
                        Route.ACCEPT, Route.CLOSE, Route.MISS -> { heardLike = o.heardConceptId?.takeIf { o.route == Route.MISS }?.let { p.conceptId to c.uiWord(it, lang) }; cheer(e.record(o.verdict!!, o.classifier, o.transcript, o.jyutping, InputSource.ASR)); save(); revealed = false; heard = null; retryNote = false; tick++ }
                        Route.SELF_RATE -> { heard = o; if (!revealed) c.say(p.conceptId, lang); revealed = true; e.reveal(); tick++ }
                        Route.RETRY, Route.NO_SPEECH -> { retryNote = true; tick++ }
                    }
                }
            }
        })
        }
    }
    val micBusy = c.audio.micShut  // playing, or within 300 ms of the end
    key(tick) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { stop() }, c.uiText("tired", lang)) { quiet(); e.tired(); save(); (exitHome ?: onExit)() }
            Dots(e.attempts.size, e.attempts.size + e.remaining)
            val title = when {
                retryNote -> c.uiText("say.again", lang)
                heardLike?.first == p.conceptId && p.modelOnly -> c.uiText("heard.like", lang).replace("{}", heardLike!!.second)
                readRoute && p.stage == SupportStage.ERRORLESS -> if (lang == Lang.YUE) "讀出嚟" else "Read it out loud"
                else -> p.title
            }
            FitText(title, 26f, 20f, Modifier.fillMaxWidth(), maxLines = 2)
            Spacer(Modifier.height(6.dp))
            val showWord = p.stage == SupportStage.ERRORLESS || p.modelOnly || revealed
            val showCard = !showWord && !carer && p.choices.isEmpty() && phase == "idle"
            FitPic(c, p.conceptId, Modifier.weight(1f), if (showCard && cardStage == 0) 230.dp else 280.dp, source = exemplarSrc)
            Spacer(Modifier.height(8.dp))
            // After Show me, or on the model step after a miss, a full-width "Listen again" sits with the answer buttons, so the word row
            // carries no second Listen button.
            val bigListen = showWord && phase == "idle" && when {
                p.modelOnly -> true
                p.stage == SupportStage.ERRORLESS -> !revealed && !carer && !canListen
                else -> revealed && !carer && (!canListen || heard == null)
            }
            if (showWord && LocalAccess.current.audioOnly) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { LineIcon("🔊", 48.dp, Pal.Teal); if (!bigListen) ListenButton(c, p.conceptId, lang, compact = true) }
            } else if (showWord) {
                // the reading route's first step is reading the word: under 書面語 the written form, read as written (a reading task)
                WordRow(c, p.conceptId, lang, listen = !bigListen, reading = readRoute && p.stage == SupportStage.ERRORLESS && !revealed)
            } else {
                // the hint lines are the item's own cues (srh.core.ItemCues); descriptions are shown in the carer's chosen written style.
                // What is said follows the carer's "Voice under written Chinese" (Written.speechTarget). When it is the spoken word, the word
                // cue shows the written form with the spoken word under it (吃 / 食 sik6), the tone cue the spoken word's Jyutping, the sentence
                // to finish (我想食＿＿) as spoken. With "Written form" the written form is said (吃 hek3) and the cues follow it. The
                // sound-alike cue (好似「背」) stays as it is. A reading-route cue (睇字) is reading (Written.readsWritten(reading = true)).
                val readingCue = readRoute && p.cue == Cue.WRITTEN_FORM
                val f = c.shownFormOf(p.conceptId, lang, reading = readingCue)
                val spokenWord = c.wordOf(p.conceptId, lang); val spokenJp = if (lang == Lang.YUE) c.jyutpingOf(p.conceptId) else null
                val spokenTarget = !Written.readsWritten()
                p.lines.forEach { line ->
                    val shownLine = when {
                        lang != Lang.YUE -> line
                        line == spokenWord -> f.text
                        spokenJp != null && line == spokenJp -> f.voiceJyutping ?: line
                        ItemCues.isSoundAlikeCue(line) -> line
                        spokenTarget && p.cue == Cue.CARRIER_PHRASE -> line
                        (p.cue == Cue.FIRST_SOUND || p.cue == Cue.FIRST_SYLLABLE) && f.voice != spokenWord -> ItemCues.firstSound(f.text, lang, f.jyutping, carer).ifEmpty { line }
                        else -> Written.show(line, person = true)
                    }
                    FitText(shownLine, 28f, 20f, Modifier.fillMaxWidth(), maxLines = 2, convert = false)
                    // the word cue: the spoken word, the one to say, under the written form
                    if (lang == Lang.YUE && line == spokenWord) f.spoken?.let { sp -> FitText(sp + (f.spokenJyutping?.let { "  $it" } ?: ""), 22f, 16f, Modifier.fillMaxWidth(), color = Pal.Mute, maxLines = 1, convert = false) }
                }
                // word choice cue: picking the right word counts as recognition, not naming (logged with cue CHOICE). Stacked, so long words never overflow.
                if (p.choices.isNotEmpty() && phase == "idle") Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    p.choices.forEach { w -> BigButton(w, modifier = Modifier.fillMaxWidth(), soft = true, compact = true) { answer { cheer(e.choose(w)); save(); revealed = false; tick++ } } }
                }
                if (showCard) { Spacer(Modifier.height(6.dp)); SelfCueCard(c, lang, cardStage, p.conceptId) { kind -> e.selfCue(kind) } }
                if (showCard && readRoute && p.cue != Cue.WRITTEN_FORM && p.cue != Cue.MODEL) BigButton(if (lang == Lang.YUE) "睇字" else "Read it", "📖", soft = true, compact = true) { e.readCue(); tick++ }
            }
            Spacer(Modifier.height(8.dp))
            if (together && p.stage != SupportStage.ERRORLESS && !p.modelOnly) {
                // Discreet prompt for the carer only: wait, then the next cue. It never contains the answer.
                Surface(color = Pal.ClaySoft, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        FitText((if (lang == Lang.YUE) "照顧者：" else "Carer: ") + coach(p.cue, lang), 16f, 16f, Modifier.fillMaxWidth(), align = TextAlign.Start, color = CarerInk, maxLines = 4, lastResortSp = 14f)
                        heard?.takeIf { it.transcript.isNotBlank() }?.let { h -> Text((if (lang == Lang.YUE) "手機聽到：" else "The phone heard: ") + h.transcript, fontSize = 16.sp, color = CarerInk, maxLines = 1) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (micDenied && phase == "idle") Text(c.uiText("mic.off", lang), fontSize = 16.sp, color = Pal.Mute, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
            /** Listen again, full width: the try-again path when there is no speech checker (listen, say it, then say how it went). */
            @Composable fun listenAgain() = ListenButton(c, p.conceptId, lang, Modifier.fillMaxWidth(), compact = true, label = c.uiText("listen.again", lang))
            /** The microphone as the try-again: after Show me or a miss the person says it again and the phone checks it. */
            @Composable fun tryMic(label: String) = BigButton(label, "🎙️", modifier = Modifier.fillMaxWidth(), enabled = !micBusy) { listen() }
            when {
                phase == "listening" -> Listening(c, lang, level) { speech.stop(); phase = "thinking" }
                phase == "thinking" -> Thinking(c, lang) { speech.cancel(); phase = "idle"; heard = null; if (!revealed && p.stage != SupportStage.ERRORLESS && !p.modelOnly) c.say(p.conceptId, lang); revealed = true; e.reveal(); tick++ }
                // After a miss the word is modelled (played once). On their own: the microphone invites another try ("Try again"); with no
                // checker, Listen again and "I said it" (not scored: the miss is already logged). Next leaves the model.
                p.modelOnly && !carer -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (canListen) tryMic(c.uiText("try.again", lang))
                    listenAgain()
                    HandRow(10.dp) {
                        if (!canListen) BigButton(c.uiText("self.said", lang), modifier = Modifier.weight(1f), compact = true) { answer { cheer("praise"); e.advance(); save(); revealed = false; retryNote = false; tick++ } }
                        BigButton(c.uiText("next", lang), modifier = Modifier.weight(1f), soft = true, compact = true) { answer { e.advance(); save(); revealed = false; retryNote = false; tick++ } }
                    }
                }
                // "Say it with me": the person always answers. Mic when there is speech checking, else the carer's verdict or their own.
                p.stage == SupportStage.ERRORLESS || p.modelOnly -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (canListen && !carer) tryMic(c.uiText(if (revealed || retryNote) "try.again" else "say.go", lang))
                    when {
                        // the phone was unsure what it heard: the person says how it went (or tries again with the microphone above)
                        revealed && !p.modelOnly -> RatingButtons(listOf(
                            RateOption(c.uiText("self.got", lang), primary = !canListen) { answer { cheer(selfRate(SelfRating.GOT_IT)); save(); revealed = false; tick++ } },
                            RateOption(c.uiText("self.not", lang)) { answer { cheer(selfRate(SelfRating.NOT_YET)); save(); revealed = false; tick++ } }))
                        p.modelOnly -> HandRow(10.dp) {
                            ListenButton(c, p.conceptId, lang, Modifier.weight(1f), compact = true, label = c.uiText("listen.again", lang))
                            BigButton(c.uiText("next", lang), modifier = Modifier.weight(1f), compact = true) { answer { e.advance(); save(); revealed = false; retryNote = false; tick++ } }
                        }
                        carer -> RatingButtons(listOf(
                            RateOption(c.uiText("carer.right", lang), primary = true) { answer { cheer(carerRate(Verdict.RIGHT)); save(); retryNote = false; tick++ } },
                            RateOption(c.uiText("carer.notyet", lang)) { answer { carerRate(Verdict.NOT_YET); cheer("together"); save(); retryNote = false; tick++ } }))
                        canListen -> BigButton(c.uiText("skip", lang), modifier = Modifier.fillMaxWidth(), soft = true, compact = true) { answer { e.record(Verdict.NO_ANSWER, source = InputSource.SELF); save(); retryNote = false; tick++ } }
                        else -> {
                            // no checker: listen again as often as wanted, then say how it went
                            listenAgain()
                            RatingButtons(listOf(
                                RateOption(c.uiText("self.said", lang), primary = true) { answer { cheer(e.recordSelf(SelfRating.GOT_IT)); save(); tick++ } },
                                RateOption(c.uiText("self.not", lang)) { answer { e.recordSelf(SelfRating.NOT_YET); cheer("together"); save(); tick++ } }))
                        }
                    }
                }
                carer -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    heard?.let { h -> AdvisoryLine(c, p.conceptId, lang, h.transcript, h.classifier, carer) }
                    RatingButtons(listOf(
                        RateOption(c.uiText("carer.right", lang), primary = true) { answer { cheer(carerRate(Verdict.RIGHT)); save(); revealed = false; tick++ } },
                        RateOption(c.uiText("carer.close", lang)) { answer { cheer(carerRate(Verdict.CLOSE)); save(); revealed = false; tick++ } },
                        RateOption(c.uiText("carer.notyet", lang)) { answer { cheer(carerRate(Verdict.NOT_YET)); save(); revealed = false; tick++ } }))
                    RatingButtons(listOfNotNull(
                        RateOption(c.uiText("carer.noanswer", lang)) { answer { carerRate(Verdict.NO_ANSWER); cheer("together"); save(); revealed = false; tick++ } },
                        RateOption(c.uiText("hint", lang), enabled = e.canCue()) { e.giveCue(); tick++ },
                        if (canListen) RateOption(c.uiText("say.go", lang), enabled = !micBusy) { listen() } else null), minHeight = 64.dp)
                }
                !revealed -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (canListen && p.choices.isEmpty()) BigButton(c.uiText("say.go", lang), "🎙️", modifier = Modifier.fillMaxWidth(), enabled = !micBusy) { listen() }
                    HandRow(10.dp) {
                        if (p.choices.isEmpty()) BigButton(c.uiText("hint", lang), "💡", modifier = Modifier.weight(1f), soft = true, compact = true, enabled = e.canCue()) { e.giveCue(); tick++ }
                        // Show me: the answer is shown and played once; the attempt after it is logged as cued by the model
                        BigButton(c.uiText("showme", lang), "👁️", modifier = Modifier.weight(1f), soft = true, compact = true) { revealed = true; e.reveal(); c.say(p.conceptId, lang); tick++ }
                    }
                }
                // After Show me (or when the phone was unsure): try again. With a checker, the big "Say it now" microphone scores the attempt;
                // the self-ratings stay for when it was unsure. Without one: Listen again, then the person's own rating.
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    heard?.let { h -> AdvisoryLine(c, p.conceptId, lang, h.transcript, h.classifier, carer) }
                    // a close word gets the exact difference ("kitchen is where you find a wok"), from the feature set only
                    heard?.let { h -> Facets.explainSlip(p.conceptId, h.transcript, h.classifier?.matchedConceptId) ?: net?.explainSlip(p.conceptId, h.transcript) }?.let { FitText(it.of(lang), 20f, 16f, Modifier.fillMaxWidth(), maxLines = 3) }
                    if (canListen) tryMic(c.uiText("say.now", lang)) else listenAgain()
                    if (canListen && heard == null) {
                        HandRow(10.dp) {
                            ListenButton(c, p.conceptId, lang, Modifier.weight(1f), compact = true, label = c.uiText("listen.again", lang))
                            BigButton(c.uiText("self.not", lang), modifier = Modifier.weight(1f), soft = true, compact = true) { answer { cheer(selfRate(SelfRating.NOT_YET)); save(); revealed = false; tick++ } }
                        }
                    } else RatingButtons(listOf(
                        RateOption(c.uiText("self.got", lang), primary = !canListen) { answer { cheer(selfRate(SelfRating.GOT_IT)); save(); revealed = false; tick++ } },
                        RateOption(c.uiText("self.near", lang)) { answer { cheer(selfRate(SelfRating.NEARLY)); save(); revealed = false; tick++ } },
                        RateOption(c.uiText("self.not", lang)) { answer { cheer(selfRate(SelfRating.NOT_YET)); save(); revealed = false; tick++ } }))
                }
            }
        }
    }
}

/**
 * Listen and repeat (words or phrases). One microphone action, "Say it": with speech checking (Azure or the offline model) the phone listens,
 * scores the attempt (Yes / Nearly / Try again) and keeps the clip, so "Hear myself" plays the person's own attempt back; without it (and for
 * phrases, which the word judge does not score, or with a carer present, who judges) the same button just records, then offers playback
 * and the rating buttons (I got it / Nearly / Not yet, or the carer's verdict). One Listen button for the model word.
 * Results go to the trial log like any other attempt.
 */
@Composable fun RepeatScreen(c: Ctx, lang: Lang, phrases: Boolean, onExit: () -> Unit, requestMic: ((Boolean) -> Unit) -> Unit, together: Boolean = false) {
    val carer = together || c.store.carerPresent
    val pool = if (phrases) c.bank.phrases.map { it.id } else c.practiceIds()
    val items = remember { pool.shuffled().take(10) }
    val e = remember { SessionEngine(c.clf, c.lex, items, Settings(lang, lang, lang, Hand.EITHER, c.store.minutes), { c.now() }, UUID.randomUUID().toString(), SessionMode.REPEAT, carerPresent = carer) }
    var tick by remember { mutableIntStateOf(0) }
    var recording by remember { mutableStateOf(false) }
    var haveMine by remember { mutableStateOf(false) }
    val mine = remember { java.io.File(c.store.audioDir.parentFile, "mine.m4a") }
    val mineWav = remember { java.io.File(c.store.audioDir.parentFile, "mine.wav") }
    var mineFile by remember { mutableStateOf(mine) }
    val speech = remember { SpeechService.shared(c.appContext, c.lex) }
    val speechReady = remember { speech.status() == SpeechStatus.READY }
    var micDenied by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("idle") }            // idle, listening, thinking
    var level by remember { mutableDoubleStateOf(-90.0) }
    var note by remember { mutableStateOf<String?>(null) }      // "try again" line
    var unsure by remember { mutableStateOf<SpeechOutcome?>(null) }  // the phone was not sure: the person rates it
    var praise by remember { mutableStateOf<String?>(null) }
    var praiseId by remember { mutableStateOf<String?>(null) }
    var praiseOk by remember { mutableStateOf(true) }
    var praiseNear by remember { mutableStateOf(false) }
    var praiseN by remember { mutableIntStateOf(0) }
    val lock = remember { AnswerLock() }
    LaunchedEffect(praise) { if (praise != null) { delay(if (praiseOk) c.praiseHoldMs else 1800); praise = null; praiseId = null } }
    LaunchedEffect(Unit) { if (speechReady) speech.warmUp() }
    // Recording your own voice stops by itself after 10 s.
    LaunchedEffect(recording) { if (recording) { delay(10_000); if (recording) { c.audio.stopRecord(); recording = false; haveMine = true } } }
    QuietOnExit(c)
    fun save() = c.store.append(e.drainLog())
    fun stop() { speech.cancel(); c.audio.stop(); c.audio.stopRecord(); recording = false; e.stop(); save(); onExit() }
    BackHandler { stop() }
    if (e.finished && praise == null) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val p0 = e.current()
    LaunchedEffect(p0?.conceptId, praise == null) { val q = p0; if (q != null && praise == null) c.say(q.conceptId, lang) }
    val pid = praiseId; val pr = praise
    if (pr != null && pid != null) { AnsweredView(c, pid, lang, pr, praiseOk, { stop() }, near = praiseNear, key = "rep$praiseN"); return }
    val p = p0 ?: return
    // the phone scores the attempt only for single words, on its own (a carer present judges; the phone would only suggest)
    val canCheck = speechReady && !micDenied && !phrases && !carer && c.lex.lexemeFor(p.conceptId, lang) != null
    fun finish(key: String) {
        if (recording) { c.audio.stopRecord(); recording = false }
        haveMine = false; unsure = null; note = null
        lock.until = c.now() + 700
        praiseOk = key != "together"; praiseNear = key == "encourage"; praiseN++
        praise = if (key == "together" && !carer) c.uiText("listen.again", lang) else fb(key, lang); praiseId = p.conceptId
        save(); tick++
    }
    fun rate(r: SelfRating) = lock.run(c.now()) {
        val h = unsure
        val v = when (r) { SelfRating.GOT_IT -> Verdict.RIGHT; SelfRating.NEARLY -> Verdict.CLOSE; SelfRating.NOT_YET -> Verdict.NOT_YET }
        if (h != null && h.transcript.isNotEmpty()) e.record(v, h.classifier, h.transcript, h.jyutping, if (carer) InputSource.CARER else InputSource.SELF)
        else e.record(v, source = if (carer) InputSource.CARER else InputSource.SELF)
        finish(when (r) { SelfRating.GOT_IT -> "praise"; SelfRating.NEARLY -> "encourage"; SelfRating.NOT_YET -> "together" })
    }
    /** Speech check: scores the attempt and keeps what was heard as the person's own clip. */
    fun listen() {
        if (recording) { c.audio.stopRecord(); recording = false }
        c.audio.stop()
        phase = "listening"; level = -90.0; note = null; unsure = null
        speech.listen(Task(p.conceptId, lang), srh.core.Context(), null, object : SpeechService.Callback {
            override fun onLevel(db: Double) { level = db }
            override fun onOutcome(o: SpeechOutcome, clip: srh.speech.Audio) {
                phase = "idle"
                if (c.audio.saveClip(clip, mineWav)) { mineFile = mineWav; haveMine = true }
                when (o.route) {
                    Route.ACCEPT -> { e.record(Verdict.RIGHT, o.classifier, o.transcript, o.jyutping, InputSource.ASR); finish("praise") }
                    Route.CLOSE -> { e.record(Verdict.CLOSE, o.classifier, o.transcript, o.jyutping, InputSource.ASR); finish("encourage") }
                    // A miss is not logged straight away: the word plays again and they can try again, or rate it themselves.
                    Route.MISS -> { note = o.heardConceptId?.let { c.uiText("heard.like", lang).replace("{}", c.uiWord(it, lang)) } ?: c.uiText("say.again", lang); unsure = o; c.say(p.conceptId, lang); tick++ }
                    Route.SELF_RATE -> { unsure = o; note = null; c.say(p.conceptId, lang); tick++ }
                    Route.RETRY, Route.NO_SPEECH -> { note = c.uiText("say.again", lang); tick++ }
                }
            }
        })
    }
    /** The one microphone button: a speech check when the phone can score this item, otherwise a recording to play back. */
    fun sayIt() = requestMic { ok ->
        if (!ok) { micDenied = true }
        else if (canCheck) listen()
        else if (recording) { c.audio.stopRecord(); recording = false; haveMine = true; mineFile = mine; tick++ }
        else { c.audio.stop(); recording = c.audio.startRecord(mine); if (recording) { haveMine = false; mineFile = mine } }
    }
    val micBusy = c.audio.micShut  // playing, or within 300 ms of the end
    key(tick) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { stop() })
            Dots(e.attempts.size, e.attempts.size + e.remaining)
            Spacer(Modifier.height(8.dp))
            FitPic(c, p.conceptId, Modifier.weight(1f), if (phrases) 180.dp else 230.dp)
            Spacer(Modifier.height(8.dp))
            val f = c.shownFormOf(p.conceptId, lang)
            FitText(f.text, wordSize(f.text, if (phrases) 38 else 52).value, 24f, Modifier.fillMaxWidth(), weight = FontWeight.Bold, maxLines = 2)
            if (lang == Lang.YUE) f.jyutping?.let { FitText(it, 20f, 16f, Modifier.fillMaxWidth(), color = Pal.Mute, maxLines = 2, convert = false) }
            f.spoken?.let { sp -> FitText(sp + (f.spokenJyutping?.let { "  $it" } ?: ""), 20f, 16f, Modifier.fillMaxWidth(), color = Pal.Mute, maxLines = 2, convert = false) }
            Spacer(Modifier.height(8.dp))
            // One Listen (the model word) and, once there is an attempt, Hear myself, side by side; the one microphone is below.
            if (phase == "idle" && !recording) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ListenButton(c, p.conceptId, lang, Modifier.weight(1f).heightIn(min = 72.dp), compact = true)
                if (haveMine) SpeakButton(c, lang, c.uiText("hear.me", lang), Modifier.weight(1f), compact = true, minHeight = 72.dp) { c.audio.play(mineFile, null, lang) }
            }
            Spacer(Modifier.height(8.dp))
            note?.let { FitText(it, 26f, 20f, Modifier.fillMaxWidth().padding(bottom = 6.dp), weight = FontWeight.Bold, maxLines = 2) }
            if (micDenied) Text(c.uiText("mic.off", lang), fontSize = 16.sp, color = Pal.Mute, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
            unsure?.let { h -> if (h.transcript.isNotEmpty()) AdvisoryLine(c, p.conceptId, lang, h.transcript, h.classifier, carer) }
            when (phase) {
                "listening" -> Listening(c, lang, level) { speech.stop(); phase = "thinking" }
                "thinking" -> Thinking(c, lang) { speech.cancel(); phase = "idle"; tick++ }
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // the one microphone: Say it (checks, or records); while recording it is the Finished button
                    if (!micDenied) BigButton(if (recording) c.uiText("rec.stop", lang) else if (note != null || haveMine) c.uiText("try.again", lang) else c.uiText("say.go", lang),
                        if (recording) "⏹" else "🎙️", modifier = Modifier.fillMaxWidth(), soft = !canCheck && haveMine, enabled = recording || !micBusy) { sayIt() }
                    // The rating buttons are always there (the carer's verdict when present, else their own): with a checker they are the way
                    // out when the phone cannot hear it; without one they are how the attempt is answered.
                    if (!recording) RatingButtons(listOf(
                        RateOption(c.uiText(if (carer) "carer.right" else "self.got", lang), primary = !(canCheck && unsure == null) && (carer || haveMine || micDenied || canCheck)) { rate(SelfRating.GOT_IT) },
                        RateOption(c.uiText(if (carer) "carer.close" else "self.near", lang)) { rate(SelfRating.NEARLY) },
                        RateOption(c.uiText(if (carer) "carer.notyet" else "self.not", lang)) { rate(SelfRating.NOT_YET) }))
                }
            }
        }
    }
}

/** Build the word from tiles. Wrong tiles just spring back. Hint lights the next tile (colour, outline and a pointer, never colour alone). */
@Composable fun BuildScreen(c: Ctx, lang: Lang, onExit: () -> Unit, together: Boolean = false) {
    // Only words that fit on two rows of tiles: at most 5 letters or characters (plus 2 or 3 extra tiles, so at most 8 tiles).
    fun parts(id: String) = c.wordOf(id, lang).let { w -> if (lang == Lang.YUE) w.length else w.count { it.isLetter() } }
    val items = remember { c.pick(8, lang, c.practiceIds().filter { c.lex.lexemeFor(it, lang) != null && parts(it) in 1..5 }) }
    val e = remember { TileEngine(c.lex, items, lang, seed = (System.nanoTime() % 100000).toInt(), clock = { c.now() }, sessionId = UUID.randomUUID().toString(), carerPresent = together || c.store.carerPresent) }
    var tick by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<Int?>(null) }
    QuietOnExit(c)
    fun save() = c.store.append(e.drainLog())
    fun stop() { c.audio.stop(); e.stop(); save(); onExit() }
    BackHandler { stop() }
    if (e.finished) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val id = e.concept!!
    LaunchedEffect(id) { c.say(id, lang) }
    key(tick) {
        val tiles = e.tiles()
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { stop() })
            Dots(items.indexOf(id), items.size)
            Spacer(Modifier.height(8.dp))
            FitPic(c, id, Modifier.weight(1f), 160.dp)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = Sand, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), modifier = Modifier.weight(1f).heightIn(min = 80.dp)) {
                    val n = (e.target ?: "").let { w -> if (lang == Lang.YUE) w.length else w.count { it.isLetter() } }
                    FitText(e.built.ifEmpty { "＿".repeat(n) }, 40f, 24f, Modifier.padding(8.dp).fillMaxWidth(), maxLines = 1)
                }
                ListenButton(c, id, lang, compact = true)
            }
            Spacer(Modifier.height(10.dp))
            tiles.withIndex().toList().chunked(4).forEach { row ->
                Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (i, t) ->
                        val used = i in e.placedTiles
                        val hinted = hint == i
                        val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
                        Button(onClick = { if (e.tap(i)) { hint = null; if (e.complete) { c.say(id, lang) }; tick++ } else hint = null }, enabled = !used && !e.complete,
                            shape = shape, modifier = Modifier.size(74.dp).then(if (hinted) Modifier.border(3.dp, Pal.Ink, shape) else if (used) Modifier.border(1.5.dp, Pal.Line, shape) else Modifier), contentPadding = PaddingValues(0.dp),
                            colors = if (hinted) ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink) else ButtonDefaults.buttonColors(disabledContainerColor = Pal.Track, disabledContentColor = Pal.Mute)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                // used tile: the letter stays readable in grey with a tick; hinted tile: a pointer above the letter (not colour alone)
                                if (used) LineIcon("✓", 16.dp, Pal.Mute) else if (hinted) LineIcon("👆", 16.dp, Ink)
                                Text(t, fontSize = 30.sp, color = when { hinted -> Ink; used || e.complete -> Pal.Mute; else -> Color.White })
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            // built: a clear tick and the praise (with the chime, once), then Next
            if (e.complete) { RightMark(c, lang, "build$id", null, c.uiText("praise", lang), size = 64.dp); Spacer(Modifier.height(8.dp)) }
            if (e.complete) BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth()) { e.next(); save(); hint = null; tick++ }
            else HandRow(10.dp) {
                BigButton(c.uiText("undo", lang), "↩️", Modifier.weight(1f), soft = true) { e.undo(); tick++ }
                BigButton(c.uiText("hint", lang), "💡", Modifier.weight(1f), soft = true) { hint = e.hint(); tick++ }
            }
        }
    }
}

/** Warm message for the key the engine returns (praise / encourage / together). Never says wrong. */
private fun fb(key: String, lang: Lang) = TextBank.ui(key, lang).let { if (lang == Lang.YUE) Written.show(it) else it }

/**
 * Talk board: tap and the phone says it, large on screen. Grouped: Needs, Feelings, Chat, People, Places, My words.
 * A Yes / No bar stays at the bottom the whole time so a person with very little speech can always answer. Large-tile setting gives one tile per row.
 */
@Composable fun BoardScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    BackHandler { onExit() }
    QuietOnExit(c)
    var shown by remember { mutableStateOf<String?>(null) }
    var silent by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf("needs") }
    val one = LocalAccess.current.tileScale >= 1.25f
    val groups = listOf("needs" to "🙋", "feelings" to "🙂", "chat" to "💬", "people" to "👪", "places" to "🏠", "mine" to "★")
    fun title(g: String) = when (g) {
        "needs" -> if (lang == Lang.YUE) "我要" else "I need"; "feelings" -> if (lang == Lang.YUE) "感覺" else "Feelings"; "chat" -> if (lang == Lang.YUE) "傾偈" else "Chat"
        "people" -> if (lang == Lang.YUE) "親友" else "People"; "places" -> if (lang == Lang.YUE) "地方" else "Places"; else -> if (lang == Lang.YUE) "我嘅字" else "My words"
    }
    val ph = c.bank.phrases.associateBy { it.id }
    fun phrases(vararg ids: String) = ids.mapNotNull { ph[it] }
    val entries: List<BankItem> = remember(group, c.version) {
        when (group) {
            "needs" -> phrases("p_water", "p_eat", "p_toilet", "p_sleep", "p_help", "p_tv", "p_walk", "p_pain")
            "feelings" -> phrases("p_tired", "p_unwell", "p_pain", "p_love", "p_sorry") + c.bank.words.filter { it.category == "feeling" && c.hasGoodPicture(it.id) }
            "chat" -> phrases("p_hello", "p_morning", "p_thanks", "p_please", "p_bye", "p_wait", "p_notunderstand", "p_slower", "p_eaten")
            "people" -> c.bank.words.filter { it.category == "people" && c.hasGoodPicture(it.id) }
            "places" -> c.bank.words.filter { it.category == "place" && c.hasGoodPicture(it.id) }
            else -> c.bank.words.filter { (it.id in c.store.favourites || it.id.startsWith("c_")) && c.hasGoodPicture(it.id) }
        }
    }
    // When nothing can say it (no voice on this phone for this phrase), the word still shows big, with a quiet "no voice" mark.
    // The tapped card or button shows that it is speaking (a static 3 dp outline and a speaker) until the sound ends.
    var playId by remember { mutableLongStateOf(-1L) }
    fun speak(id: String) { shown = id; silent = !c.say(id, lang); playId = c.audio.playId }
    fun speaking(id: String) = shown == id && c.audio.isPlaying(playId)
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        TopBar(c.uiText("back", lang), onExit)
        Surface(color = Sand, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp)) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val t = shown?.let { c.shownWordOf(it, lang) } ?: ""
                FitText(t, wordSize(t, 36).value, 20f, Modifier.weight(1f).heightIn(max = 96.dp), maxLines = 2)
                if (silent && shown != null) LineIcon("🔇", 28.dp, Pal.Mute)
                else if (shown?.let { speaking(it) } == true) LineIcon("🔊", 30.dp, Pal.Ink)
            }
        }
        Spacer(Modifier.height(8.dp))
        // Six categories in a fixed 3x2 grid: always all visible, never a sideways scroll.
        groups.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (g, icon) -> ChipButton(title(g), icon, g == group, Modifier.weight(1f)) { group = g } }
            }
        }
        Spacer(Modifier.height(4.dp))
        // Pages hold as many cards as fit: 2 on a short screen (or large text), so the grid and its Back/Next never clip.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // One card per row, full width, so a phrase reads in one or two lines (two narrow columns broke "I would like something" into slivers).
            // As many rows as fit at 72 dp or more; Back and Next (80 dp) only when there is more than one page.
            val cols = 1
            var rows = ((maxHeight + 12.dp) / 84.dp).toInt().coerceIn(1, 4)
            if (entries.size > rows) rows = ((maxHeight - 80.dp + 12.dp) / 84.dp).toInt().coerceIn(1, 4)
            val per = rows * cols
            val nav = if (entries.size > per) 80.dp else 0.dp
            val cardH = ((maxHeight - nav - 12.dp * (rows - 1)) / rows).coerceIn(72.dp, 120.dp)
            if (entries.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (group == "mine") c.uiText("board.mine.empty", lang) else "", fontSize = 18.sp, color = Pal.Mute, textAlign = TextAlign.Center) }
            else PagedGrid(entries, cols, per, Modifier.fillMaxSize(), resetKey = group to per) { b -> PhraseCard(c, b.id, c.shownWordOf(b.id, lang), b.emoji, cardH, speaking(b.id)) { speak(b.id) } }
        }
        Spacer(Modifier.height(6.dp))
        // Yes and No, set apart from the phrases under their own caption ("Answer"), with a tick and a cross: they say yes or no out loud.
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).height(1.5.dp).background(Pal.Line))
            Text(c.uiText("answer", lang), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Pal.Mute, maxLines = 1)
            Box(Modifier.weight(1f).height(1.5.dp).background(Pal.Line))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val shape = RoundedCornerShape(22.dp)
            ph["p_yes"]?.let { y -> BigButton(c.shownWordOf(y.id, lang), "✓", Modifier.weight(1f).then(if (speaking(y.id)) Modifier.border(3.dp, Pal.Ink, shape).padding(3.dp) else Modifier), minHeight = 80.dp) { speak(y.id) } }
            ph["p_no"]?.let { n -> BigButton(c.shownWordOf(n.id, lang), "✗", Modifier.weight(1f).then(if (speaking(n.id)) Modifier.border(3.dp, Pal.Ink, shape).padding(3.dp) else Modifier), soft = true, minHeight = 80.dp) { speak(n.id) } }
        }
    }
}

/**
 * Photo chat: a family photo or favourite word comes up and the carer asks open questions. After each picture the carer taps how much
 * the person said (a lot, a few words, not yet); that is logged as {"type":"gamerated","task":"chat",...}, so the activity takes a response.
 */
@Composable fun ChatScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    BackHandler { onExit() }
    QuietOnExit(c)
    val mine = remember(c.version) { c.bank.words.filter { it.id.startsWith("c_") || it.id in c.store.favourites || c.store.photoFile(it.id).exists() }.map { it.id }.ifEmpty { c.practiceIds().take(30) }.shuffled() }
    val sid = remember { UUID.randomUUID().toString() }
    var i by remember { mutableIntStateOf(0) }
    var q by remember { mutableIntStateOf(0) }
    var shownAt by remember { mutableLongStateOf(c.now()) }
    if (mine.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("back", lang), onExit)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(c.uiText("chat.empty", lang), fontSize = 22.sp, color = Pal.Mute, textAlign = TextAlign.Center) }
        }
        return
    }
    val id = mine[i % mine.size]
    // Questions for this picture only: "where" and "what for" only when the word has a real answer (never "what is Thursday for?").
    val prompts = remember(id, lang) { chatPrompts(id, lang) }
    // A tap on a rating is acknowledged on the picture just rated (a calm check, about a second) before the next picture comes up.
    var ack by remember { mutableStateOf(false) }
    LaunchedEffect(ack) { if (ack) { delay(900); ack = false; i++; q = 0; shownAt = c.now() } }
    fun rated(level: String) {
        if (ack) return
        c.store.append(listOf("{\"type\":\"gamerated\",\"task\":\"chat\",\"session\":\"$sid\",\"at\":${c.now()},\"concept\":\"$id\",\"lang\":\"$lang\",\"rating\":\"$level\",\"questions\":${q + 1},\"durationMs\":${c.now() - shownAt},\"carerPresent\":true}"))
        ack = true
    }
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("back", lang), onExit)
        FitPic(c, id, Modifier.weight(1f), 240.dp)
        Spacer(Modifier.height(8.dp))
        WordRow(c, id, lang, jyutping = false)
        Spacer(Modifier.height(8.dp))
        // The carer's line and the question share one card; "Ask another" sits beside the question (at most 140 dp wide), so the card stays short.
        Surface(color = Pal.ClaySoft, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                FitText(if (lang == Lang.YUE) "照顧者：問完要等，唔好幫佢講埋。" else "Carer: ask, then wait. Don't finish their word.", 16f, 16f, Modifier.fillMaxWidth(), align = TextAlign.Start, color = CarerInk, maxLines = 2, lastResortSp = 14f)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitText(prompts[q % prompts.size], 22f, 18f, Modifier.weight(1f), align = TextAlign.Start, color = CarerInk, maxLines = 2, contentAlignment = Alignment.CenterStart)
                    BigButton(c.uiText("ask.another", lang), null, Modifier.widthIn(max = 140.dp), soft = true, compact = true, minHeight = 64.dp) { q++ }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        // The carer's rating of how much was said moves on to the next picture (after a short acknowledgement).
        if (ack) Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            CalmCheck(48.dp); Spacer(Modifier.width(12.dp)); Text(c.uiText("noted", lang), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        else RatingButtons(listOf(
            RateOption(c.uiText("chat.lot", lang), primary = true) { rated("lot") },
            RateOption(c.uiText("chat.few", lang)) { rated("few") },
            RateOption(c.uiText("chat.none", lang)) { rated("none") }), twoLines = true)
    }
}

/** Photo chat questions for one picture: open questions always, then the item's own cue questions (srh.core.ItemCues) when it has an answer. */
internal fun chatPrompts(id: String, lang: Lang): List<String> {
    val y = lang == Lang.YUE
    val out = mutableListOf(if (y) "呢個係乜嘢／邊個？" else "What or who is this?", if (y) "你識唔識講多啲？" else "Can you tell me more?")
    if (ItemCues.get(id, CueKind.PLACE) != null) out += if (y) "喺邊度見到？" else "Where do you see it?"
    out += if (y) "你鍾唔鍾意？" else "Do you like it?"
    if (ItemCues.get(id, CueKind.USE) != null) out += if (y) "用嚟做乜嘢？" else "What is it for?"
    ItemCues.get(id, CueKind.CLUE)?.let { out += ItemCues.question(CueKind.CLUE, it.key, lang) }
    return out.map { if (y) Written.show(it) else it }
}

/** Coaching line for the carer: what to do for the current cue level. It never contains the answer (the patient can see it too). */
private fun coach(cue: Cue, lang: Lang): String = if (lang == Lang.YUE) when (cue) {
    Cue.NONE -> "畀佢睇張相，等大約十秒，唔好幫佢講埋。之後撳「提示」。"
    Cue.SEMANTIC -> "講佢屬於邊一類（畫面有寫），然後等。"
    Cue.CARRIER_PHRASE -> "讀出畫面上嘅句子，喺空格前面停，然後等。"
    Cue.FIRST_SOUND, Cue.FIRST_SYLLABLE -> "只講第一個音，然後等。"
    Cue.TONE -> "跟住畫面嘅聲調慢慢講，然後等。"
    Cue.WRITTEN_FORM -> "指住寫出嚟嘅字，同佢一齊讀。"
    Cue.MODEL -> "一齊慢慢講成個字，讚佢肯試。"
    Cue.FEATURE_USE -> "問佢用嚟做乜（畫面有寫），然後等。"
    Cue.FEATURE_PLACE -> "問佢喺邊度搵到（畫面有寫），然後等。"
    Cue.FEATURE_CLUE -> "講畫面上嘅提示（例如前後係乜、幾時用），然後等。"
    Cue.CHOICE -> "讀出畫面上嘅字畀佢揀。揀啱係認得，未算講到；之後請佢講出嚟。"
    Cue.OTHER_LANGUAGE -> "用佢另一種語言講（畫面有寫），然後等佢用呢種語言講。"
} else when (cue) {
    Cue.NONE -> "Show the picture and wait about 10 seconds. Don't finish their word. Then tap Hint."
    Cue.SEMANTIC -> "Say what group it belongs to (shown on screen), then wait."
    Cue.CARRIER_PHRASE -> "Read the sentence on screen and stop at the gap, then wait."
    Cue.FIRST_SOUND, Cue.FIRST_SYLLABLE -> "Say only the first sound, then wait."
    Cue.TONE -> "Say the word slowly with the tone shown, then wait."
    Cue.WRITTEN_FORM -> "Point to the written word and read it with them."
    Cue.MODEL -> "Say the whole word together, slowly. Praise the effort."
    Cue.FEATURE_USE -> "Ask what it is used for (shown on screen), then wait."
    Cue.FEATURE_PLACE -> "Ask where you find it (shown on screen), then wait."
    Cue.FEATURE_CLUE -> "Give the clue on screen (what comes before, when, who ...), then wait."
    Cue.CHOICE -> "Read out the words on screen and let them pick. Picking is recognition, not naming; then ask them to say it."
    Cue.OTHER_LANGUAGE -> "Say the word in their other language (shown), then wait for the word in this language."
}

/** Start screen: who is using the app now? Three big choices. The carer can lock the app to Patient in Settings, which skips this screen. */
@Composable fun WhoScreen(c: Ctx, onPatient: () -> Unit, onTogether: () -> Unit, onCarer: () -> Unit) {
    var lang by remember { mutableStateOf(c.store.lang) }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("廣東話", modifier = Modifier.weight(1f), soft = lang != Lang.YUE) { lang = Lang.YUE; c.store.lang = lang }
            BigButton("English", modifier = Modifier.weight(1f), soft = lang != Lang.EN) { lang = Lang.EN; c.store.lang = lang }
        }
        Text(c.uiText("who", lang), fontSize = 30.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        BigButton(c.uiText("who.patient", lang), "🙂", Modifier.fillMaxWidth().weight(1f)) { onPatient() }
        BigButton(c.uiText("who.together", lang), "🤝", Modifier.fillMaxWidth().weight(1f), soft = true) { onTogether() }
        BigButton(c.uiText("who.carer", lang), "🗂️", Modifier.fillMaxWidth().weight(1f), soft = true) { onCarer() }
    }
}

/**
 * Yes / No: "Is this a cup?" with the picture. For people who cannot name aloud. Half the questions show the right word, half a word from the same group.
 * Auto-scored, logged as a two-choice answer (picture matching totals include it). Right and wrong answers get the same calm response.
 */
@Composable fun YesNoScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val total = 10
    val ids = remember { c.pick(total, lang) }
    val rnd = remember { kotlin.random.Random(System.nanoTime()) }
    val sid = remember { UUID.randomUUID().toString() }
    val pairs = remember {
        ids.map { id ->
            val cat = c.lex.concept(id).category
            // With one practice word there is no other word to ask about: then the question is always the true one.
            // never a word drawn with the same picture (sun and summer were both ☀️): the honest answer would be unclear
            val pool = c.practiceIds().filter { it != id && (TextBank.picture(it) != TextBank.picture(id) || TextBank.picture(id) == "❓") }
            val other = pool.filter { c.lex.concept(it).category == cat }.ifEmpty { pool }.randomOrNull(rnd) ?: id
            id to (if (rnd.nextBoolean()) id else other)
        }
    }
    var i by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }
    var flashOk by remember { mutableStateOf(true) }
    var shownAt by remember { mutableLongStateOf(c.now()) }
    QuietOnExit(c)
    BackHandler { onExit() }
    LaunchedEffect(flash) { if (flash) { delay(if (flashOk) c.praiseHoldMs else 1800); flash = false; i++ } }
    if (i >= pairs.size) { DoneScreen(c, lang, onExit); return }
    val (pic, word) = pairs[i]
    val w = c.wordOf(word, lang)
    val question = if (lang == Lang.YUE) "係唔係$w？" else "Is this a $w?"
    // The question is said as a question when a voice can speak free text; otherwise the word alone (it has its own voice).
    fun ask() { val spoken = c.wordOf(word, lang); if (c.audio.ttsHas(lang) || c.voiceSource(word, lang) == VoiceSource.NATURAL) c.sayText(if (lang == Lang.YUE) "係唔係$spoken？" else "Is this a $spoken?", lang) else c.say(word, lang) }
    LaunchedEffect(i) { shownAt = c.now(); ask() }
    fun answer(yes: Boolean) {
        if (flash) return
        val ok = yes == (pic == word)
        // A "no" to a true match is a false rejection, not a meaning error.
        val cls = when { ok -> "CORRECT"; pic == word -> "FALSE_REJECT"; else -> "SEMANTIC" }
        c.store.append(listOf("{\"type\":\"choice\",\"session\":\"$sid\",\"at\":${c.now()},\"concept\":\"$pic\",\"lang\":\"$lang\",\"picked\":\"${if (yes) word else "no"}\",\"options\":2,\"correct\":$ok,\"class\":\"$cls\",\"latencyMs\":${c.now() - shownAt},\"again\":false,\"task\":\"yesno\"}"))
        // right: a tick, the word and the chime; otherwise the picture's word is shown and said (silent, never "wrong")
        flashOk = ok; flash = true
        if (!ok) c.say(pic, lang)
    }
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("stop", lang), { c.audio.stop(); onExit() })
        Dots(i, pairs.size)
        Spacer(Modifier.height(8.dp))
        FitPic(c, pic, Modifier.weight(1f), 220.dp)
        Spacer(Modifier.height(8.dp))
        if (!LocalAccess.current.audioOnly) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(question, fontSize = wordSize(question, 40), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.weight(1f))
            ListenButton(c, word, lang, compact = true) { ask() }
        } else ListenButton(c, word, lang) { ask() }
        Spacer(Modifier.height(10.dp))
        if (flash && flashOk) Box(Modifier.fillMaxWidth().heightIn(min = 110.dp), contentAlignment = Alignment.Center) { RightMark(c, lang, "yn$i", null, c.uiText("praise", lang), size = 64.dp) }
        else if (flash) Row(Modifier.fillMaxWidth().heightIn(min = 110.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            LineIcon("🔊", 44.dp, Pal.Ink); Spacer(Modifier.width(12.dp)); FitText(c.shownWordOf(pic, lang), 36f, 22f, Modifier.weight(1f, fill = false), weight = FontWeight.Bold, maxLines = 2)
        }
        else HandRow(10.dp) {
            BigButton(c.wordOf("p_yes", lang), "👍", Modifier.weight(1f).heightIn(min = 110.dp)) { answer(true) }
            BigButton(c.wordOf("p_no", lang), "👎", Modifier.weight(1f).heightIn(min = 110.dp), soft = true) { answer(false) }
        }
    }
}


/** Today's activities finished since midnight: an activity counts only when it reached its finish screen ("completed":true in its end mark). */
private fun todayDoneSet(c: Ctx): Set<String> {
    val cal = java.util.Calendar.getInstance(); cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
    val midnight = cal.timeInMillis
    val at = Regex("\"at\":(\\d+)")
    val ended = c.log.filter { it.contains("\"sessionmark\"") && it.contains("\"event\":\"end\"") && it.contains("\"completed\":true") && (at.find(it)?.groupValues?.get(1)?.toLongOrNull() ?: 0L) >= midnight }
    return Modules.today.filter { m -> ended.any { it.contains("\"module\":\"$m\"") } }.toSet()
}
private fun todayDone(c: Ctx): Int = todayDoneSet(c).size
/** The Today plan from the first activity not finished yet; when all are done, the whole plan again. */
internal fun todayLeft(c: Ctx): List<String> { val done = todayDoneSet(c); return Modules.today.filter { it !in done }.ifEmpty { Modules.today } }


/** One word on the talk board: the picture on its standard tile, the word beside it. */
@Composable private fun PhraseCard(c: Ctx, id: String, word: String, emoji: String, height: Dp, speaking: Boolean = false, onClick: () -> Unit) {
    // Phrases like p_toilet use the pack picture "toilet" when there is a reliable one, otherwise the phrase's own emoji (never a blank question mark).
    val picId = id.removePrefix("p_").takeIf { id.startsWith("p_") && c.store.hasRealPicture(it) && c.hasGoodPicture(it) } ?: id
    val haptic = LocalHapticFeedback.current
    // while it is being said: a static 3 dp ink outline and a speaker at the end (no glow, no pulse)
    Row(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(24.dp)).background(Pal.Card).border(if (speaking) 3.dp else 1.5.dp, if (speaking) Pal.Ink else Pal.Line, RoundedCornerShape(24.dp))
        .clickable(role = androidx.compose.ui.semantics.Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Pic(c, picId, minOf(64.dp, height - 20.dp), fallback = emoji)
        // never broken inside a word ("woul/d like"): smaller type first, then more lines
        FitText(word, 22f, 16f, Modifier.weight(1f).fillMaxHeight(), align = TextAlign.Start, weight = FontWeight.SemiBold, maxLines = 4, oneLineFirst = false, contentAlignment = Alignment.CenterStart)
        if (speaking) LineIcon("🔊", 28.dp, Pal.Ink)
    }
}
