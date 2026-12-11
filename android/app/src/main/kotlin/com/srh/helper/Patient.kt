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


/** The patient's home: language switch and carer lock stay at the top (never scroll away); a greeting, one big Today card, four calm tiles. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun PatientHome(c: Ctx, onStart: (String, Lang) -> Unit, onGroup: (String, Lang) -> Unit, onToday: (Lang) -> Unit, onCarer: () -> Unit) {
    var lang by remember { mutableStateOf(c.store.lang) }
    val ctxt = androidx.compose.ui.platform.LocalContext.current
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val greeting = if (lang == Lang.YUE) (if (hour < 12) "早晨" else if (hour < 18) "午安" else "晚安") else (if (hour < 12) "Good morning" else if (hour < 18) "Good afternoon" else "Good evening")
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
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
            // Carer entrance: visible but quiet; needs a deliberate long press so it is not hit by accident.
            Box(Modifier.size(52.dp).clip(CircleShape).border(1.5.dp, Pal.Line, CircleShape)
                .combinedClickable(onClick = { android.widget.Toast.makeText(ctxt, "Hold to open", android.widget.Toast.LENGTH_SHORT).show() }, onLongClick = onCarer),
                contentAlignment = Alignment.Center) { LineIcon("🔒", 24.dp, Pal.Mute) }
        }
        var hint by remember { mutableStateOf(!c.store.hintSeen) }
        if (hint) Surface(color = Pal.ClaySoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Carer: press and hold the lock to set up words, photos and voices.", fontSize = 16.sp, color = CarerInk, modifier = Modifier.weight(1f))
                TextButton(onClick = { hint = false; c.store.hintSeen = true }) { Text("OK") }
            }
        }
        Column(Modifier.padding(start = 4.dp)) {
            Text(greeting, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(dateLine, fontSize = 17.sp, color = Pal.Mute)
        }
        // Gentle cue: one soft ring after 10 s with no touch (a static outline under reduce-motion). Never repeats, cancelled by any touch.
        BigButton(c.uiText("m.today", lang), "▶️", Modifier.fillMaxWidth().heightIn(min = 124.dp).drawBehind {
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
        ordered.map { k -> tiles.first { it.first == k } }.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) { row.forEach { it.second(Modifier.weight(1f).fillMaxHeight()) } }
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
    Column(modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).background(Pal.Card).border(1.5.dp, Pal.Line, shape)
        .drawBehind { drawRect(Pal.Teal, size = androidx.compose.ui.geometry.Size(size.width, 6.dp.toPx())) }
        .pressOutline(src, shape)
        .clickable(interactionSource = src, indication = null, role = androidx.compose.ui.semantics.Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.Bottom) {
        LineIcon(icon, 44.dp, Pal.Ink, 1.5f)
        Spacer(Modifier.height(10.dp))
        Text(label, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

/** One group of activities (at most six tiles on a screen). */
@Composable fun GroupScreen(c: Ctx, group: String, lang: Lang, onStart: (String, Lang) -> Unit, onBack: () -> Unit) {
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TopBar(c.uiText("back", lang), onBack)
        PagedGrid(Modules.group(group, c.store.homeFocus, c), 1, 4, Modifier.weight(1f)) { m -> BigButton(c.uiText(m.titleKey, lang), m.icon, Modifier.fillMaxWidth().heightIn(min = 92.dp)) { onStart(m.id, lang) } }
    }
}

/** Between steps of Today: continue or finish. One big button each, no pressure. */
@Composable fun BetweenScreen(c: Ctx, lang: Lang, hasMore: Boolean, onContinue: () -> Unit, onFinish: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        CalmCheck(120.dp)
        if (hasMore) BigButton(c.uiText("next", lang), "▶️", Modifier.fillMaxWidth().heightIn(min = 110.dp), onClick = onContinue)
        BigButton(c.uiText("done", lang), null, Modifier.fillMaxWidth(), soft = true, onClick = onFinish)
    }
}

/** Word to picture. The word is heard and shown; tap the picture. A miss shows the right picture, never a "wrong" message. */
@Composable fun MatchScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val total = 12
    val pool = remember { c.matchPool() }
    val e = remember { ChoiceEngine(c.bank, c.lex, c.pick(total, lang, pool), lang, seed = (System.nanoTime() % 100000).toInt(), startSize = c.store.matchSize(lang).coerceAtMost(c.store.matchMax), maxSize = c.store.matchMax, distractorPool = pool, clock = { c.now() }, sessionId = UUID.randomUUID().toString(), carerPresent = c.store.carerPresent) }
    var flash by remember { mutableStateOf<String?>(null) }
    var flashQ by remember { mutableStateOf<ChoiceQ?>(null) } // the question just answered; the engine has already moved on
    var tick by remember { mutableIntStateOf(0) }
    fun save() { c.store.append(e.drainLog()); c.store.setMatchSize(lang, e.choices) }
    BackHandler { e.stop(); save(); onExit() }
    LaunchedEffect(flash) { if (flash != null) { delay(1100); flash = null; flashQ = null; tick++ } }
    if (e.finished && flash == null) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val q = flashQ ?: e.current() ?: ChoiceQ("", emptyList(), "", null, false)
    val shownReveal = e.reveal
    key(tick) {
        LaunchedEffect(q.target, shownReveal) { if (shownReveal == null && q.target.isNotEmpty() && flash == null) c.say(q.target, lang) }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { e.stop(); save(); onExit() })
            Dots(e.total, total)
            Spacer(Modifier.height(12.dp))
            // At the highest level the word is only heard, not shown (listen-only).
            if ((e.choices < 4 && !LocalAccess.current.audioOnly) || shownReveal != null) { Text(if (lang == Lang.YUE) Written.show(q.word) else q.word, fontSize = 54.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center); if (q.jyutping != null) Text(q.jyutping!!, fontSize = 22.sp, color = Pal.Mute) }
            else LineIcon("🔊", 56.dp, Pal.Teal)
            Spacer(Modifier.height(6.dp))
            BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.say(q.target, lang) }
            Spacer(Modifier.height(14.dp))
            if (flash != null) {
                Pic(c, flash!!, 240.dp); Spacer(Modifier.height(10.dp)); Row(verticalAlignment = Alignment.CenterVertically) { CalmCheck(44.dp); Spacer(Modifier.width(12.dp)); Text(c.uiText("praise", lang), fontSize = 34.sp, fontWeight = FontWeight.Bold) }
            } else if (shownReveal != null) {
                Pic(c, shownReveal, 240.dp)
                Spacer(Modifier.height(16.dp))
                BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth()) { e.next(); save(); flashQ = null; tick++ }
            } else {
                val rows = q.options.chunked(2)
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                        row.forEach { id -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { PicButton(c, id, if (q.options.size <= 2) 150.dp else 140.dp) { val ok = e.answer(id); save(); flashQ = q; if (ok) flash = id; tick++ } } }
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
@Composable fun SayScreen(c: Ctx, lang: Lang, onExit: () -> Unit, together: Boolean = false, requestMic: (((Boolean) -> Unit) -> Unit)? = null) {
    val items = remember { c.pick(10, lang) }
    // Feature and choice cues come from the checked feature set; Cantonese ones only when the carer allows unchecked wording (Games settings).
    val allowYue = remember { GameSettings(c.appContext).allowUncheckedYue }
    val e = remember { SessionEngine(c.clf, c.lex, items, Settings(lang, lang, lang, Hand.EITHER, c.store.minutes), { c.now() }, UUID.randomUUID().toString(), SessionMode.TRAIN, Progress.secure(c.log, lang).intersect(items.toSet()), together || c.store.carerPresent,
        cueContent = { id -> Facets.item(id)?.takeIf { lang == Lang.EN || it.yueOk || allowYue }?.let { Facets.namingHints(id, lang) } },
        startCue = SessionEngine.startCues(c.log, lang), crossLanguage = c.store.crossLanguageCue) }
    val readRoute = remember { c.store.readingRoute }
    // multiple exemplars: each new showing of a word in naming uses the next of its pictures (own photo, bundled picture, symbol)
    val shown = remember { HashMap<String, Int>() }
    val net = remember { PackStore.get(c.appContext)?.network }
    var tick by remember { mutableIntStateOf(0) }
    var revealed by remember { mutableStateOf(false) }
    var praise by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(praise) { if (praise != null) { delay(1000); praise = null } }
    val carer = together || c.store.carerPresent
    // Offline speech scoring: only when the phone has the engine and the speech model (carer Settings > Speech recognition).
    val speech = remember { SpeechService.shared(c.appContext, c.lex) }
    val speechReady = remember { requestMic != null && speech.status() == SpeechStatus.READY }
    var phase by remember { mutableStateOf("idle") }            // idle, listening, thinking
    var level by remember { mutableDoubleStateOf(-90.0) }
    var heard by remember { mutableStateOf<SpeechOutcome?>(null) }   // what the phone heard; kept for the carer's line and for the self-rating log
    var retryNote by remember { mutableStateOf(false) }
    // self-cueing card: fades as the person names words with it and no app hint (full card, icons, then hidden)
    val cardStage = remember { SessionEngine.selfCueStage(SessionEngine.selfCuedWins(c.log, lang)) }
    LaunchedEffect(Unit) { if (speechReady) speech.warmUp() }
    fun save() = c.store.append(e.drainLog())
    BackHandler { speech.cancel(); e.stop(); save(); onExit() }
    if (e.finished) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val p = e.current()!!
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
    fun listen() = requestMic?.invoke { ok ->
        if (ok) {
            phase = "listening"; level = -90.0; retryNote = false; heard = null
            speech.listen(Task(p.conceptId, lang), srh.core.Context(), null, object : SpeechService.Callback {
                override fun onLevel(db: Double) { level = db }
                override fun onOutcome(o: SpeechOutcome, clip: srh.speech.Audio) {
                    phase = "idle"
                    val modelling = p.stage == SupportStage.ERRORLESS || p.modelOnly
                    when {
                        // After a miss the word is modelled; saying it back moves on (nothing is scored: the miss is already logged).
                        p.modelOnly && o.route in setOf(Route.ACCEPT, Route.CLOSE, Route.SELF_RATE) -> { praise = fb(if (o.route == Route.ACCEPT) "praise" else "encourage", lang); e.advance(); save(); revealed = false; heard = null; retryNote = false; tick++ }
                        // Saying along with the model: a miss is not scored, the word is played again and they try again (or skip).
                        modelling && o.route == Route.MISS -> { retryNote = true; c.say(p.conceptId, lang); tick++ }
                        else -> when (o.route) {
                        Route.ACCEPT, Route.CLOSE, Route.MISS -> { praise = fb(e.record(o.verdict!!, o.classifier, o.transcript, o.jyutping, InputSource.ASR), lang); save(); revealed = false; heard = null; retryNote = false; tick++ }
                        Route.SELF_RATE -> { heard = o; revealed = true; c.say(p.conceptId, lang); tick++ }
                        Route.RETRY, Route.NO_SPEECH -> { retryNote = true; tick++ }
                        }
                    }
                }
            })
        }
    }
    key(tick) {
        // reading route: the first showing is for the person to read aloud, so no automatic voice there
        LaunchedEffect(p.conceptId, p.modelOnly, p.stage) { if ((p.stage == SupportStage.ERRORLESS && !readRoute) || p.modelOnly) c.say(p.conceptId, lang) }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { e.stop(); save(); onExit() }, c.uiText("tired", lang)) { e.tired(); save(); onExit() }
            Dots(e.attempts.size, items.size * 2)
            Text(praise ?: (if (readRoute && p.stage == SupportStage.ERRORLESS) (if (lang == Lang.YUE) "讀出嚟" else "Read it out loud") else p.title), fontSize = 28.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            val showWord = p.stage == SupportStage.ERRORLESS || p.modelOnly || revealed
            val showCard = !showWord && p.choices.isEmpty() && phase == "idle"
            Pic(c, p.conceptId, if (showCard && cardStage == 0) 230.dp else 280.dp, source = exemplarSrc)
            Spacer(Modifier.height(12.dp))
            if (showWord && LocalAccess.current.audioOnly) {
                Text("🔊", fontSize = 64.sp)
                BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.say(p.conceptId, lang) }
            } else if (showWord) {
                Text(c.shownWordOf(p.conceptId, lang), fontSize = 52.sp, textAlign = TextAlign.Center)
                if (lang == Lang.YUE) c.jyutpingOf(p.conceptId)?.let { Text(it, fontSize = 22.sp) }
                BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.say(p.conceptId, lang) }
            } else {
                p.lines.forEach { Text(it, fontSize = 34.sp, textAlign = TextAlign.Center) }
                // word choice cue: picking the right word counts as recognition, not naming (logged with cue CHOICE)
                if (p.choices.isNotEmpty() && phase == "idle") HandRow(8.dp) {
                    p.choices.forEach { w -> BigButton(w, modifier = Modifier.weight(1f), soft = true) { praise = fb(e.choose(w), lang); save(); revealed = false; tick++ } }
                }
                if (showCard) { Spacer(Modifier.height(8.dp)); SelfCueCard(c, lang, cardStage) { e.selfCue() } }
                if (showCard && readRoute && p.cue != Cue.WRITTEN_FORM && p.cue != Cue.MODEL) BigButton(if (lang == Lang.YUE) "睇字" else "Read it", "📖", soft = true, compact = true) { e.readCue(); tick++ }
            }
            Spacer(Modifier.weight(1f))
            if (together && p.stage != SupportStage.ERRORLESS && !p.modelOnly) {
                // Discreet prompt for the carer only: wait, then the next cue.
                Surface(color = Pal.ClaySoft, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("Carer: " + coach(p.cue, c.wordOf(p.conceptId, lang)), fontSize = 15.sp, color = CarerInk, modifier = Modifier.padding(10.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
            when {
                // "Say it with me": the person always answers. Mic when there is speech checking, else the carer's verdict or their own.
                (p.stage == SupportStage.ERRORLESS || p.modelOnly) && phase == "idle" -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (retryNote) Text(c.uiText("read.again", lang), fontSize = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    if (speechReady && !revealed && !carer) BigButton(c.uiText("say.go", lang), "🎙️", modifier = Modifier.fillMaxWidth()) { listen() }
                    when {
                        // the phone was unsure what it heard: the person says how it went
                        revealed && !p.modelOnly -> HandRow(8.dp) {
                            BigButton(c.uiText("self.got", lang), modifier = Modifier.weight(1f)) { praise = fb(selfRate(SelfRating.GOT_IT), lang); save(); revealed = false; tick++ }
                            BigButton(c.uiText("self.not", lang), modifier = Modifier.weight(1f), soft = true) { praise = fb(selfRate(SelfRating.NOT_YET), lang); save(); revealed = false; tick++ }
                        }
                        p.modelOnly -> BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth(), soft = speechReady) { e.advance(); save(); revealed = false; retryNote = false; tick++ }
                        carer -> HandRow(10.dp) {
                            BigButton(c.uiText("carer.right", lang), modifier = Modifier.weight(1f)) { praise = fb(e.record(Verdict.RIGHT), lang); save(); retryNote = false; tick++ }
                            BigButton(c.uiText("carer.notyet", lang), modifier = Modifier.weight(1f), soft = true) { e.record(Verdict.NOT_YET); praise = fb("together", lang); save(); retryNote = false; tick++ }
                        }
                        speechReady -> BigButton(c.uiText("skip", lang), modifier = Modifier.fillMaxWidth(), soft = true, compact = true) { e.record(Verdict.NO_ANSWER, source = InputSource.SELF); save(); retryNote = false; tick++ }
                        else -> HandRow(10.dp) {
                            BigButton(c.uiText("self.said", lang), modifier = Modifier.weight(1f)) { praise = fb(e.recordSelf(SelfRating.GOT_IT), lang); save(); tick++ }
                            BigButton(c.uiText("self.not", lang), modifier = Modifier.weight(1f), soft = true) { e.recordSelf(SelfRating.NOT_YET); praise = fb("together", lang); save(); tick++ }
                        }
                    }
                }
                carer -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HandRow(10.dp) {
                        BigButton(c.uiText("carer.right", lang), modifier = Modifier.weight(1f)) { praise = fb(e.record(Verdict.RIGHT), lang); save(); revealed = false; tick++ }
                        BigButton(c.uiText("carer.close", lang), modifier = Modifier.weight(1f), soft = true) { praise = fb(e.record(Verdict.CLOSE), lang); save(); revealed = false; tick++ }
                    }
                    HandRow(10.dp) {
                        BigButton(c.uiText("carer.notyet", lang), modifier = Modifier.weight(1f), soft = true) { praise = fb(e.record(Verdict.NOT_YET), lang); save(); revealed = false; tick++ }
                        BigButton(c.uiText("hint", lang), "💡", modifier = Modifier.weight(1f), soft = true, compact = true) { e.giveCue(); tick++ }
                    }
                }
                phase == "listening" -> Column {
                    androidx.compose.material3.LinearProgressIndicator(progress = { ((level + 70) / 60).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp))
                    Spacer(Modifier.height(10.dp))
                    BigButton(c.uiText("read.done", lang), "⏹", modifier = Modifier.fillMaxWidth()) { speech.stop(); phase = "thinking" }
                }
                phase == "thinking" -> Text("…", fontSize = 40.sp)
                !revealed -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (retryNote) Text(c.uiText("read.again", lang), fontSize = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    if (speechReady) BigButton(c.uiText("say.go", lang), "🎙️", modifier = Modifier.fillMaxWidth()) { listen() }
                    HandRow(10.dp) {
                        BigButton(c.uiText("hint", lang), "💡", modifier = Modifier.weight(1f), soft = true, compact = true) { e.giveCue(); tick++ }
                        BigButton(c.uiText("showme", lang), "👁️", modifier = Modifier.weight(1f), soft = true, compact = true) { revealed = true; c.say(p.conceptId, lang); tick++ }
                    }
                }
                else -> Column {
                    heard?.let { h -> AdvisoryLine(c, p.conceptId, lang, h.transcript, h.classifier) }
                    // a close word gets the exact difference ("kitchen is where you find a wok"), from the feature set only
                    heard?.let { h -> Facets.explainSlip(p.conceptId, h.transcript, h.classifier?.matchedConceptId) ?: net?.explainSlip(p.conceptId, h.transcript) }?.let { Text(it.of(lang), fontSize = 20.sp, textAlign = TextAlign.Center) }
                    HandRow(8.dp) {
                        BigButton(c.uiText("self.got", lang), modifier = Modifier.weight(1f)) { praise = fb(selfRate(SelfRating.GOT_IT), lang); save(); revealed = false; tick++ }
                        BigButton(c.uiText("self.near", lang), modifier = Modifier.weight(1f), soft = true) { praise = fb(selfRate(SelfRating.NEARLY), lang); save(); revealed = false; tick++ }
                        BigButton(c.uiText("self.not", lang), modifier = Modifier.weight(1f), soft = true) { praise = fb(selfRate(SelfRating.NOT_YET), lang); save(); revealed = false; tick++ }
                    }
                }
            }
        }
    }
}

/**
 * Listen and repeat (words or phrases). Every item gets an answer: with speech checking (Azure or the offline model) the phone
 * listens and says Yes / Nearly / Try again; without it the person (or the carer, when present) taps Got it / Nearly / Not yet.
 * Results go to the trial log like any other attempt. Recording your own voice to hear it back is still there.
 */
@Composable fun RepeatScreen(c: Ctx, lang: Lang, phrases: Boolean, onExit: () -> Unit, requestMic: ((Boolean) -> Unit) -> Unit) {
    val pool = if (phrases) c.bank.phrases.map { it.id } else c.practiceIds()
    val items = remember { pool.shuffled().take(10) }
    val e = remember { SessionEngine(c.clf, c.lex, items, Settings(lang, lang, lang, Hand.EITHER, c.store.minutes), { c.now() }, UUID.randomUUID().toString(), SessionMode.REPEAT) }
    var tick by remember { mutableIntStateOf(0) }
    var recording by remember { mutableStateOf(false) }
    var haveMine by remember { mutableStateOf(false) }
    val mine = remember { java.io.File(c.store.audioDir.parentFile, "mine.m4a") }
    val speech = remember { SpeechService.shared(c.appContext, c.lex) }
    val speechReady = remember { speech.status() == SpeechStatus.READY }
    var phase by remember { mutableStateOf("idle") }            // idle, listening, thinking
    var level by remember { mutableDoubleStateOf(-90.0) }
    var note by remember { mutableStateOf<String?>(null) }      // feedback line: praise, nearly, try again
    var unsure by remember { mutableStateOf<SpeechOutcome?>(null) }  // the phone was not sure: the person rates it
    val carer = c.store.carerPresent
    LaunchedEffect(Unit) { if (speechReady) speech.warmUp() }
    LaunchedEffect(note, tick) { if (note != null && note != c.uiText("read.again", lang)) { delay(1200); note = null } }
    fun save() = c.store.append(e.drainLog())
    BackHandler { speech.cancel(); c.audio.stopRecord(); e.stop(); save(); onExit() }
    if (e.finished) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val p = e.current()!!
    val canCheck = speechReady && c.lex.lexemeFor(p.conceptId, lang) != null
    fun finish(key: String) { if (recording) { c.audio.stopRecord(); recording = false }; haveMine = false; unsure = null; note = fb(key, lang); save(); tick++ }
    fun rate(r: SelfRating) {
        val h = unsure
        val v = when (r) { SelfRating.GOT_IT -> Verdict.RIGHT; SelfRating.NEARLY -> Verdict.CLOSE; SelfRating.NOT_YET -> Verdict.NOT_YET }
        if (h != null && h.transcript.isNotEmpty()) e.record(v, h.classifier, h.transcript, h.jyutping, InputSource.SELF)
        else e.record(v, source = if (carer) InputSource.CARER else InputSource.SELF)
        finish(when (r) { SelfRating.GOT_IT -> "praise"; SelfRating.NEARLY -> "encourage"; SelfRating.NOT_YET -> "together" })
    }
    fun listen() = requestMic { ok -> if (ok) {
        if (recording) { c.audio.stopRecord(); recording = false }
        phase = "listening"; level = -90.0; note = null; unsure = null
        speech.listen(Task(p.conceptId, lang), srh.core.Context(), null, object : SpeechService.Callback {
            override fun onLevel(db: Double) { level = db }
            override fun onOutcome(o: SpeechOutcome, clip: srh.speech.Audio) {
                phase = "idle"
                when (o.route) {
                    Route.ACCEPT -> { e.record(Verdict.RIGHT, o.classifier, o.transcript, o.jyutping, InputSource.ASR); finish("praise") }
                    Route.CLOSE -> { e.record(Verdict.CLOSE, o.classifier, o.transcript, o.jyutping, InputSource.ASR); finish("encourage") }
                    // A miss is not logged straight away: the word plays again and they can try again, or rate it themselves.
                    Route.MISS -> { note = c.uiText("read.again", lang); unsure = o; c.say(p.conceptId, lang); tick++ }
                    Route.SELF_RATE -> { unsure = o; note = null; c.say(p.conceptId, lang); tick++ }
                    Route.RETRY, Route.NO_SPEECH -> { note = c.uiText("read.again", lang); tick++ }
                }
            }
        })
    } }
    key(tick) {
        LaunchedEffect(p.conceptId) { c.say(p.conceptId, lang) }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { speech.cancel(); c.audio.stopRecord(); e.stop(); save(); onExit() })
            Dots(items.indexOf(p.conceptId), items.size)
            Spacer(Modifier.height(10.dp))
            Pic(c, p.conceptId, if (phrases) 180.dp else 230.dp)
            Spacer(Modifier.height(10.dp))
            Text(c.shownWordOf(p.conceptId, lang), fontSize = if (phrases) 38.sp else 52.sp, textAlign = TextAlign.Center)
            if (lang == Lang.YUE) c.jyutpingOf(p.conceptId)?.let { Text(it, fontSize = 20.sp, textAlign = TextAlign.Center) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(c.uiText("listen", lang), "🔊", Modifier.weight(1f), soft = true, compact = true) { c.say(p.conceptId, lang) }
                if (phase == "idle") BigButton(if (recording) c.uiText("stop", lang) else c.uiText("record", lang), if (recording) "⏹" else "🎙️", Modifier.weight(1f), soft = true, compact = true) {
                    if (recording) { c.audio.stopRecord(); recording = false; haveMine = true }
                    else requestMic { ok -> if (ok) { recording = c.audio.startRecord(mine) } }
                }
                if (haveMine && !recording && phase == "idle") BigButton(c.uiText("myvoice", lang), "▶️", Modifier.weight(1f), soft = true, compact = true) { c.audio.play(mine, null, lang) }
            }
            Spacer(Modifier.weight(1f))
            note?.let { Text(it, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) }
            unsure?.let { h -> if (h.transcript.isNotEmpty()) AdvisoryLine(c, p.conceptId, lang, h.transcript, h.classifier) }
            when {
                phase == "listening" -> Column {
                    androidx.compose.material3.LinearProgressIndicator(progress = { ((level + 70) / 60).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp))
                    Spacer(Modifier.height(10.dp))
                    BigButton(c.uiText("read.done", lang), "⏹", modifier = Modifier.fillMaxWidth()) { speech.stop(); phase = "thinking" }
                }
                phase == "thinking" -> Text("…", fontSize = 40.sp)
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // The phone checks when it can; the three rating buttons are always there (carer's verdict when present, else their own).
                    if (canCheck && !carer) BigButton(c.uiText("say.go", lang), "🎙️", modifier = Modifier.fillMaxWidth()) { listen() }
                    HandRow(8.dp) {
                        BigButton(c.uiText(if (carer) "carer.right" else "self.got", lang), modifier = Modifier.weight(1f), soft = canCheck && unsure == null && !carer) { rate(SelfRating.GOT_IT) }
                        BigButton(c.uiText(if (carer) "carer.close" else "self.near", lang), modifier = Modifier.weight(1f), soft = true) { rate(SelfRating.NEARLY) }
                        BigButton(c.uiText(if (carer) "carer.notyet" else "self.not", lang), modifier = Modifier.weight(1f), soft = true) { rate(SelfRating.NOT_YET) }
                    }
                }
            }
        }
    }
}

/** Build the word from tiles. Wrong tiles just spring back. Hint lights the next tile. */
@Composable fun BuildScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val items = remember { c.pick(8, lang) }
    val e = remember { TileEngine(c.lex, items, lang, seed = (System.nanoTime() % 100000).toInt(), clock = { c.now() }, sessionId = UUID.randomUUID().toString(), carerPresent = c.store.carerPresent) }
    var tick by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<Int?>(null) }
    fun save() = c.store.append(e.drainLog())
    BackHandler { e.stop(); save(); onExit() }
    if (e.finished) { LaunchedEffect(Unit) { save() }; DoneScreen(c, lang, onExit); return }
    val id = e.concept!!
    LaunchedEffect(id) { c.say(id, lang) }
    key(tick) {
        val tiles = e.tiles()
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(c.uiText("stop", lang), { e.stop(); save(); onExit() })
            Dots(items.indexOf(id), items.size)
            Spacer(Modifier.height(10.dp))
            Pic(c, id, 220.dp)
            Spacer(Modifier.height(10.dp))
            BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.say(id, lang) }
            Spacer(Modifier.height(12.dp))
            Surface(color = Sand, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) { Text(e.built.ifEmpty { "＿ ".repeat((e.target ?: "").length.coerceAtMost(8)) }, fontSize = 44.sp, letterSpacing = 4.sp) }
            }
            Spacer(Modifier.height(12.dp))
            tiles.withIndex().toList().chunked(4).forEach { row ->
                Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (i, t) ->
                        val used = i in e.placedTiles
                        Button(onClick = { if (e.tap(i)) { hint = null; if (e.complete) { c.say(id, lang) }; tick++ } else hint = null }, enabled = !used && !e.complete,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), modifier = Modifier.size(74.dp), contentPadding = PaddingValues(0.dp),
                            colors = if (hint == i) ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink) else ButtonDefaults.buttonColors()) { Text(t, fontSize = 34.sp, color = if (hint == i) Ink else Color.White) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (e.complete) BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth()) { e.next(); save(); hint = null; tick++ }
            else HandRow(10.dp) {
                BigButton(c.uiText("undo", lang), "↩️", Modifier.weight(1f), soft = true) { e.undo(); tick++ }
                BigButton(c.uiText("hint", lang), "💡", Modifier.weight(1f), soft = true) { hint = e.hint(); tick++ }
            }
        }
    }
}

/** Warm message for the key the engine returns (praise / encourage / together). Never says wrong. */
private fun fb(key: String, lang: Lang) = TextBank.ui(key, lang)

/**
 * Talk board: tap and the phone says it, large on screen. Grouped: Needs, Feelings, Chat, People, Places, My words.
 * A Yes / No bar stays at the bottom the whole time so a person with very little speech can always answer. Large-tile setting gives one tile per row.
 */
@Composable fun BoardScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    BackHandler { onExit() }
    var shown by remember { mutableStateOf<String?>(null) }
    var group by remember { mutableStateOf("needs") }
    val one = LocalAccess.current.tileScale >= 1.25f
    val groups = listOf("needs" to "🙋", "feelings" to "🙂", "chat" to "💬", "people" to "👪", "places" to "🏠", "mine" to "★")
    fun title(g: String) = when (g) {
        "needs" -> if (lang == Lang.YUE) "我要" else "I need"; "feelings" -> if (lang == Lang.YUE) "感覺" else "Feelings"; "chat" -> if (lang == Lang.YUE) "傾偈" else "Chat"
        "people" -> if (lang == Lang.YUE) "人" else "People"; "places" -> if (lang == Lang.YUE) "地方" else "Places"; else -> if (lang == Lang.YUE) "我嘅字" else "My words"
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
    fun speak(id: String) { shown = id; c.say(id, lang) }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        TopBar(c.uiText("back", lang), onExit)
        Surface(color = Sand, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)) {
            Box(Modifier.padding(12.dp), contentAlignment = Alignment.Center) { Text(shown?.let { c.shownWordOf(it, lang) } ?: "", fontSize = 36.sp, textAlign = TextAlign.Center) }
        }
        Spacer(Modifier.height(8.dp))
        // Six categories in a fixed 3x2 grid: always all visible, never a sideways scroll.
        groups.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (g, icon) -> ChipButton(title(g), icon, g == group, Modifier.weight(1f)) { group = g } }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (entries.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(if (group == "mine") "Stars and words you add appear here." else "", fontSize = 18.sp, color = Pal.Mute) }
        else PagedGrid(entries, if (one) 1 else 2, if (one) 3 else 4, Modifier.weight(1f), resetKey = group) { b -> PhraseCard(c, b.id, c.wordOf(b.id, lang), b.emoji) { speak(b.id) } }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ph["p_yes"]?.let { y -> BigButton(c.wordOf(y.id, lang), "👍", Modifier.weight(1f).heightIn(min = 100.dp)) { speak(y.id) } }
            ph["p_no"]?.let { n -> BigButton(c.wordOf(n.id, lang), "👎", Modifier.weight(1f).heightIn(min = 100.dp), soft = true) { speak(n.id) } }
        }
    }
}

/** Photo chat: a family photo or favourite word comes up and the carer asks open questions. Nothing is scored; it is for talking together. */
@Composable fun ChatScreen(c: Ctx, lang: Lang, onExit: () -> Unit) {
    BackHandler { onExit() }
    val mine = remember(c.version) { c.bank.words.filter { it.id.startsWith("c_") || it.id in c.store.favourites || c.store.photoFile(it.id).exists() }.map { it.id }.ifEmpty { c.practiceIds().take(30) }.shuffled() }
    var i by remember { mutableIntStateOf(0) }
    var q by remember { mutableIntStateOf(0) }
    val prompts = if (lang == Lang.YUE) listOf("呢個係乜嘢／邊個？", "你識唔識講多啲？", "喺邊度見到？", "你鍾唔鍾意？", "用嚟做乜嘢？")
        else listOf("What or who is this?", "Can you tell me more?", "Where do you see it?", "Do you like it?", "What is it for?")
    val id = mine[i % mine.size]
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("back", lang), onExit)
        Pic(c, id, 300.dp)
        Spacer(Modifier.height(10.dp))
        Text(c.shownWordOf(id, lang), fontSize = 44.sp, textAlign = TextAlign.Center)
        BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.say(id, lang) }
        Spacer(Modifier.height(10.dp))
        Surface(color = Pal.ClaySoft, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Carer: ask, then wait. Don't finish their word.", fontSize = 13.sp, color = CarerInk)
                Text(prompts[q % prompts.size], fontSize = 22.sp, color = CarerInk)
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("", "❓", modifier = Modifier.weight(1f), soft = true) { q++ }
            BigButton(c.uiText("next", lang), modifier = Modifier.weight(2f)) { i++; q = 0 }
        }
    }
}

/** Coaching line for the carer: what to do for the current cue level. The patient sees only the picture and the cue text. */
private fun coach(cue: Cue, word: String) = when (cue) {
    Cue.NONE -> "Show the picture and wait about 10 seconds. Don't finish their word. Then tap Hint."
    Cue.SEMANTIC -> "Say what group it belongs to, then wait."
    Cue.CARRIER_PHRASE -> "Start the sentence and stop before the word, then wait."
    Cue.FIRST_SOUND, Cue.FIRST_SYLLABLE -> "Say only the first sound of \"$word\", then wait."
    Cue.TONE -> "Say the word slowly with the tone shown, then wait."
    Cue.WRITTEN_FORM -> "Point to the written word and read it with them."
    Cue.MODEL -> "Say the whole word together, slowly. Praise the effort."
    Cue.FEATURE_USE -> "Ask what it is used for (shown on screen), then wait."
    Cue.FEATURE_PLACE -> "Ask where you find it (shown on screen), then wait."
    Cue.CHOICE -> "Read out the three words on screen and let them pick. Picking is recognition, not naming; then ask them to say it."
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
            val other = c.practiceIds().filter { it != id && c.lex.concept(it).category == cat }.ifEmpty { c.practiceIds().filter { it != id } }.random(rnd)
            id to (if (rnd.nextBoolean()) id else other)
        }
    }
    var i by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }
    BackHandler { onExit() }
    LaunchedEffect(flash) { if (flash) { delay(900); flash = false; i++ } }
    if (i >= pairs.size) { DoneScreen(c, lang, onExit); return }
    val (pic, word) = pairs[i]
    LaunchedEffect(i) { c.say(word, lang) }
    fun answer(yes: Boolean) {
        val ok = yes == (pic == word)
        c.store.append(listOf("{\"type\":\"choice\",\"session\":\"$sid\",\"at\":${c.now()},\"concept\":\"$pic\",\"lang\":\"$lang\",\"picked\":\"${if (yes) word else "no"}\",\"options\":2,\"correct\":$ok,\"class\":\"${if (ok) "CORRECT" else "SEMANTIC"}\",\"latencyMs\":0,\"again\":false,\"task\":\"yesno\"}"))
        flash = true
    }
    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(c.uiText("stop", lang), onExit)
        Dots(i, pairs.size)
        Spacer(Modifier.height(10.dp))
        Pic(c, pic, 260.dp)
        Spacer(Modifier.height(10.dp))
        if (!LocalAccess.current.audioOnly) Text(c.wordOf(word, lang), fontSize = 48.sp, textAlign = TextAlign.Center)
        BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.say(word, lang) }
        Spacer(Modifier.weight(1f))
        if (flash) Text("⭐", fontSize = 56.sp)
        else HandRow(10.dp) {
            BigButton(c.wordOf("p_yes", lang), "👍", Modifier.weight(1f).heightIn(min = 110.dp)) { answer(true) }
            BigButton(c.wordOf("p_no", lang), "👎", Modifier.weight(1f).heightIn(min = 110.dp), soft = true) { answer(false) }
        }
    }
}


/** How many of today's planned activities have been finished since midnight (from the session end marks in the log). */
private fun todayDone(c: Ctx): Int {
    val cal = java.util.Calendar.getInstance(); cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
    val midnight = cal.timeInMillis
    val at = Regex("\"at\":(\\d+)")
    val ended = c.log.filter { it.contains("\"sessionmark\"") && it.contains("\"event\":\"end\"") && (at.find(it)?.groupValues?.get(1)?.toLongOrNull() ?: 0L) >= midnight }
    return Modules.today.count { m -> ended.any { it.contains("\"module\":\"$m\"") } }
}


/** One word on the talk board: the picture on its standard tile, the word beside it. */
@Composable private fun PhraseCard(c: Ctx, id: String, word: String, emoji: String, onClick: () -> Unit) {
    // Phrases like p_toilet use the pack picture "toilet" when there is a reliable one, otherwise the phrase's own emoji (never a blank question mark).
    val picId = id.removePrefix("p_").takeIf { id.startsWith("p_") && c.store.hasRealPicture(it) && c.hasGoodPicture(it) } ?: id
    val haptic = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(24.dp)).background(Pal.Card).border(1.5.dp, Pal.Line, RoundedCornerShape(24.dp))
        .clickable(role = androidx.compose.ui.semantics.Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Pic(c, picId, 64.dp, fallback = emoji)
        Text(word, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
    }
}
