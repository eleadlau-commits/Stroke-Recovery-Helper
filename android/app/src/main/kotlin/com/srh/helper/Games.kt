package com.srh.helper

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import srh.core.Lang
import srh.core.Written
import srh.core.WrittenStyle
import srh.games.*
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

/*
 * Games module. Self-contained so the shell only needs three hooks:
 *   GamesHome(c, lang, onExit)  patient side: the hub and every game (one task per screen, no scores, no failure screens)
 *   GamesCarerPane(c)           carer side: per-game on/off, currency, left-side cue, progress
 *   Kind.GAMES                  the tile on the patient home
 * Game logic lives in core/srh/games (JVM-tested). Pictures are emoji for now; Pic()/the content pack can replace them later.
 */

/** Carer's choices for the games. Kept in its own preferences file so it never touches the shell's store. */
class GameSettings(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("srh_games", Context.MODE_PRIVATE)
    var disabled: Set<Game>
        get() = (prefs.getStringSet("off", emptySet()) ?: emptySet()).mapNotNull { runCatching { Game.valueOf(it) }.getOrNull() }.toSet()
        set(v) { prefs.edit().putStringSet("off", v.map { it.name }.toSet()).apply() }
    var currency: Currency
        get() = runCatching { Currency.valueOf(prefs.getString("currency", "HKD")!!) }.getOrDefault(Currency.HKD)
        set(v) { prefs.edit().putString("currency", v.name).apply() }
    /** A bold bar down the left edge of the scanning game, to draw the eye to the left (for neglect). */
    var leftCue: Boolean
        get() = prefs.getBoolean("leftCue", true)
        set(v) { prefs.edit().putBoolean("leftCue", v).apply() }
    /** Which script the Writing game practises: "AUTO" follows the patient's language, or "YUE" (Chinese) or "EN" (English letters). */
    var writeLang: String
        get() = prefs.getString("writeLang", "AUTO") ?: "AUTO"
        set(v) { prefs.edit().putString("writeLang", v).apply() }
    /** Severe difficulty: two choices only on every pick question. */
    var gentle: Boolean
        get() = prefs.getBoolean("gentle", false)
        set(v) { prefs.edit().putBoolean("gentle", v).apply() }
    /** Cantonese wording in the feature activities has not been checked by a native speaker; it reaches the patient only when this is on. */
    var allowUncheckedYue: Boolean
        get() = prefs.getBoolean("uncheckedYue", false)
        set(v) { prefs.edit().putBoolean("uncheckedYue", v).apply() }
    /** Hint direction: "AUTO" (least to most for language, most to least for memory games), "LEAST" or "MOST" for every game. */
    var hintMode: String
        get() = prefs.getString("hintMode", "AUTO") ?: "AUTO"
        set(v) { prefs.edit().putString("hintMode", v).apply() }
    /** Seconds before the Hint button is shown more strongly, once (aphasic processing is slow: never rush). */
    var hintDelaySec: Int
        get() = prefs.getInt("hintDelay", 12)
        set(v) { prefs.edit().putInt("hintDelay", v).apply() }
    fun facetCtx(lang: Lang) = FacetCtx(lang, allowUncheckedYue)
    fun mostToLeast(g: Game) = when (hintMode) { "MOST" -> true; "LEAST" -> false; else -> g.section == Section.MEMORY }
    fun enabled(): Set<Game> = Game.values().toSet() - disabled
}
/** Feature activities need words the patient may see in this language (Cantonese ones wait for a native check unless the carer allows them). */
private fun playable(gs: GameSettings, g: Game, lang: Lang) = g != Game.PACE && (!g.usesFacets || Facets.available(gs.facetCtx(lang)))   // PACE runs only from Together

private fun todayNow(): Today { val cal = java.util.Calendar.getInstance(); return Today(cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH)) }
/** Games whose answers are written words or numbers: hidden from the home when the person works by sound and pictures only. */
private val readingGames = setOf(Game.ANSWER, Game.SCRIPT, Game.ORIENT, Game.STORY, Game.CALC, Game.SENTENCE, Game.CLOCK, Game.MONEY, Game.MATCHCLOCK, Game.WRITE, Game.CART, Game.DESCRIBE,
    Game.FEATURES, Game.WORDMATCH, Game.MISSING, Game.DESCRIBE_IT, Game.VERBS)
private fun startLevel(c: Ctx, g: Game) = GameLog.levels(c.log)[g] ?: 1
private fun seed() = (System.nanoTime() % 1_000_000).toInt()

// ---------------------------------------------------------------- hub

@Composable fun GamesHome(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val gs = remember { GameSettings(c.appContext) }
    var playing by remember { mutableStateOf<Game?>(null) }
    var round by remember { mutableIntStateOf(0) }
    BackHandler { if (playing == null) onExit() else { playing = null; round++ } }
    val g = playing
    if (g != null) { GamePlay(c, g, lang, gs, onExit = { playing = null; round++ }); return }
    val audioOnly = LocalAccess.current.audioOnly
    val order = remember(round, audioOnly) { GameLog.suggestOrder(c.log, gs.enabled()).filter { (it != Game.FAMILY || peopleCells(c).size >= 2) && !(audioOnly && it in readingGames) && playable(gs, it, lang) } }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TopBar(c.uiText("back", lang), onExit)
        PagedGrid(order, 2, 6, Modifier.weight(1f)) { game ->
            Surface(onClick = { playing = game }, shape = RoundedCornerShape(22.dp), color = Pal.Card, border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (hasLineIcon(game.emoji)) LineIcon(game.emoji, 32.dp, Pal.TealDeep) else Text(game.emoji, fontSize = 32.sp)
                    Text(game.title.of(lang), fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
            }
        }
    }
}

/** One short round of the game that suits the patient today: the domain played least recently. Same frame and Stop/Done as the others; nothing is scored on screen. */
@Composable fun GamesToday(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val gs = remember { GameSettings(c.appContext) }
    val audioOnly = LocalAccess.current.audioOnly
    val g = remember { GameLog.todayPick(c.log, gs.enabled().filter { (it != Game.FAMILY || peopleCells(c).size >= 2) && !(audioOnly && it in readingGames) && playable(gs, it, lang) }.toSet()) }
    if (g == null) { LaunchedEffect(Unit) { onExit() }; return }
    GamePlay(c, g, lang, gs, onExit, short = true)
}

@Composable private fun GamePlay(c: Ctx, g: Game, lang: Lang, gs: GameSettings, onExit: () -> Unit, short: Boolean = false) {
    when (g.family) {
        Family.PICK -> PickScreen(c, g, lang, gs, onExit, (if (short) 5 else 10) * (if (g == Game.DESCRIBE_IT || g == Game.VERBS) 2 else 1))
        Family.ORDER -> OrderScreen(c, g, lang, onExit, if (short) 2 else 5)
        Family.PAIRS -> PairsScreen(c, lang, onExit, if (short) 1 else 2)
        Family.SCAN -> ScanScreen(c, lang, gs, onExit, if (short) 1 else 3)
        Family.SEQ -> SequenceScreen(c, lang, onExit, if (short) 2 else 4)
        Family.WRITE -> WriteScreen(c, lang, onExit, if (short) 3 else 5, when (gs.writeLang) { "YUE" -> Lang.YUE; "EN" -> Lang.EN; else -> lang }, cart = g == Game.CART)
        Family.RATE -> if (g == Game.PACE) PaceScreen(c, lang, onExit) else DescribeScreen(c, lang, onExit, if (short) 2 else 5)
    }
}

// ---------------------------------------------------------------- shared pieces

/** Pack photos are used only when every picture on the screen has one, so a photo never stands out among emoji. People always use the carer's photos. */
private fun hasPic(c: Ctx, cell: Cell) = cell.key.isNotEmpty() && c.store.hasRealPicture(Content.pictureId(cell.key))
private fun allPhotos(c: Ctx, q: PickQ): Boolean {
    if (q.game == Game.FAMILY) return true
    val cells = q.options + when (val s = q.stim) { is Stim.Big -> listOf(s.cell); is Stim.Photo -> listOf(s.cell); is Stim.Gap -> listOf(s.cell); is Stim.Web -> listOf(s.center) + s.linked; is Stim.Row -> s.cells.filterNotNull(); else -> emptyList() } + (q.study ?: emptyList())
    val pics = cells.filter { it.glyph.isNotEmpty() && !it.glyph.startsWith("clock:") && it.glyph.none { ch -> ch.isLetterOrDigit() || ch == '$' } }
    return pics.isNotEmpty() && pics.all { hasPic(c, it) }
}
/** Carer photos of people: bank items in category people or family that the carer has given a photo. */
private fun peopleCells(c: Ctx): List<Cell> = c.bank.items.filter { (it.category == "people" || it.category == "family") && c.store.photoFile(it.id).exists() }
    .map { Cell(it.emoji, it.english, it.yue, it.id) }

@Composable fun CellTile(cell: Cell, lang: Lang, size: Dp, label: Boolean, bg: Color = Color.White, onClick: (() -> Unit)? = null, enabled: Boolean = true, c: Ctx? = null, photos: Boolean = false) {
    val isText = cell.glyph.any { it.isLetterOrDigit() || it == '$' || it == '£' }
    val shape = RoundedCornerShape(22.dp)
    val mod = Modifier.width(size).heightIn(min = size)
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (cell.glyph.startsWith("clock:")) { val t = cell.glyph.removePrefix("clock:").split(":"); ClockFace(t[0].toInt(), t[1].toInt(), size - 12.dp) }
            else if (photos && c != null && cell.key.isNotEmpty()) Pic(c, Content.pictureId(cell.key), size - 12.dp)
            else if (cell.glyph.isNotEmpty()) Text(cell.glyph, fontSize = (if (isText) size.value * 0.3f else size.value * 0.5f).sp, textAlign = TextAlign.Center)
            val l = cell.label(lang)
            if (label && l.isNotEmpty() && l != cell.glyph) Text(l, fontSize = if (cell.glyph.isEmpty()) 28.sp else 18.sp, textAlign = TextAlign.Center)   // a word with no picture is the whole tile: 28 sp at least (design rule is 16 sp)
        }
    }
    if (onClick != null) Surface(onClick = { if (TapGuard.ok()) onClick() }, enabled = enabled, shape = shape, color = bg, border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), modifier = mod) { Box(contentAlignment = Alignment.Center) { body() } }
    else Surface(shape = shape, color = bg, border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), modifier = mod) { Box(contentAlignment = Alignment.Center) { body() } }
}

@Composable private fun Praise(c: Ctx, lang: Lang) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CalmCheck(44.dp); Spacer(Modifier.width(12.dp)); Text(c.uiText("praise", lang), fontSize = 30.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
}

@Composable fun ClockFace(h: Int, m: Int, dp: Dp) {
    Canvas(Modifier.size(dp)) {
        val r = this.size.minDimension / 2f; val ctr = center
        drawCircle(Color.White, r); drawCircle(Ink, r, style = Stroke(6f))
        val paint = android.graphics.Paint().apply { color = 0xFF22303C.toInt(); textSize = r * 0.17f; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
        for (n in 1..12) {
            val a = Math.toRadians(n * 30.0)
            drawContext.canvas.nativeCanvas.drawText("$n", ctr.x + (r * 0.83f * sin(a)).toFloat(), ctr.y - (r * 0.83f * cos(a)).toFloat() + paint.textSize / 3f, paint)
        }
        fun hand(deg: Double, len: Float, w: Float) {
            val a = Math.toRadians(deg)
            drawLine(Ink, ctr, Offset(ctr.x + (len * sin(a)).toFloat(), ctr.y - (len * cos(a)).toFloat()), strokeWidth = w, cap = StrokeCap.Round)
        }
        hand(((h % 12) + m / 60.0) * 30.0, r * 0.42f, 14f); hand(m * 6.0, r * 0.62f, 9f)
        drawCircle(Ink, 9f, ctr)
    }
}

@Composable private fun StimView(s: Stim, lang: Lang, c: Ctx, photos: Boolean) {
    when (s) {
        Stim.None -> {}
        is Stim.Row -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            s.cells.chunked(5).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { cell ->
                        if (cell == null) Surface(shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), color = Gold.copy(alpha = 0.35f), modifier = Modifier.size(58.dp)) { Box(contentAlignment = Alignment.Center) { Text("?", fontSize = 32.sp) } }
                        else CellTile(cell, lang, 58.dp, false, c = c, photos = photos)
                    }
                }
            }
        }
        is Stim.Big -> CellTile(s.cell, lang, if (s.cell.glyph.isEmpty()) 260.dp else 150.dp, true, c = c, photos = photos)
        is Stim.Photo -> CellTile(s.cell, lang, 220.dp, false, c = c, photos = true)
        is Stim.Clock -> ClockFace(s.h, s.m, 230.dp)
        is Stim.Web -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CellTile(s.center, lang, 130.dp, true, BlueSoft, c = c, photos = photos)
            if (s.linked.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                s.linked.forEach { Text("↔", fontSize = 26.sp); CellTile(it, lang, 84.dp, true, BlueSoft, c = c, photos = photos) }
            }
        }
        is Stim.Bubble -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s.hero, fontSize = 64.sp)
            Surface(shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), color = Pal.Card) { Text(s.text.of(lang), fontSize = 28.sp, modifier = Modifier.padding(16.dp)) }
        }
        is Stim.Gap -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CellTile(s.cell, lang, 170.dp, false, c = c, photos = photos)
            Text(s.shown.toList().joinToString(" "), fontSize = 46.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        }
    }
}

// ---------------------------------------------------------------- pick games

@Composable fun PickScreen(c: Ctx, g: Game, lang: Lang, gs: GameSettings, onExit: () -> Unit, total: Int = 10) {
    val e = remember { PickEngine(g, lang, startLevel(c, g), total, seed(), { c.now() }, UUID.randomUUID().toString(), gs.currency, if (g == Game.FAMILY) peopleCells(c) else emptyList(), todayNow(), gs.gentle, PackStore.get(c.appContext),
        fx = if (g.usesFacets || g == Game.ODD || g == Game.PCA) gs.facetCtx(lang) else null, mostToLeast = gs.mostToLeast(g)) }
    val rater = if (c.store.carerPresent) "carer" else "self"
    var tick by remember { mutableIntStateOf(0) }
    var studied by remember { mutableStateOf<PickQ?>(null) }   // the shopping list or story the person has said they have read
    var again by remember { mutableStateOf(false) }           // show a hidden story again
    val audioOnly = LocalAccess.current.audioOnly
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    val q = e.current()!!
    LaunchedEffect(q) { c.audio.play(null, (q.passage?.of(lang)?.plus(" ") ?: "") + q.say.of(lang), lang); again = false }
    // After the carer-set wait, the Hint button is shown more strongly, once. Nothing moves on by itself.
    var nudge by remember(q) { mutableStateOf(false) }
    LaunchedEffect(q) { delay(gs.hintDelaySec * 1000L); nudge = true }
    var showModel by remember(q) { mutableStateOf(false) }
    var moreCount by remember(q) { mutableIntStateOf(0) }
    val hold = q.askWhy || q.more != null
    key(tick) {
        if (e.answeredRight && !hold) LaunchedEffect(Unit) { delay(1200); e.next(); save(); tick++ }
        val photos = remember(q) { allPhotos(c, q) }
        if ((q.study != null || (q.passage != null && q.hidePassage)) && studied !== q) {
            // shopping list: show the items, wait for Ready, then hide them
            Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
                if (q.study != null) {
                    Text(q.say.of(lang), fontSize = 30.sp)
                    q.study.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { CellTile(it, lang, 104.dp, !audioOnly, BlueSoft, c = c, photos = photos) } } }
                } else {
                    BigButton(c.uiText("listen", lang), "🔊", soft = true, modifier = Modifier.fillMaxWidth()) { c.audio.play(null, q.passage!!.of(lang), lang) }
                    if (!audioOnly) Surface(shape = RoundedCornerShape(20.dp), color = Color.White) { Text(withSpoken(q.passage!!, lang), fontSize = 28.sp, modifier = Modifier.padding(16.dp)) }
                }
                BigButton(if (lang == Lang.YUE) "記住喇" else "I'm ready", modifier = Modifier.fillMaxWidth()) { studied = q; tick++ }
            }
        } else
        Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.total)
            if (q.passage != null && (!q.hidePassage || again) && !audioOnly) Surface(shape = RoundedCornerShape(20.dp), color = Color.White) { Text(withSpoken(q.passage, lang), fontSize = 24.sp, modifier = Modifier.padding(14.dp)) }
            if (q.passage != null && q.hidePassage && !again) BigButton(if (lang == Lang.YUE) Written.show("再睇一次") else "Read again", "📖", soft = true) { again = true; c.audio.play(null, q.passage.of(lang), lang); tick++ }
            if (q.stim !is Stim.Bubble && !audioOnly) Text(withSpoken(q.prompt, lang), fontSize = 28.sp, textAlign = TextAlign.Center)
            BigButton(c.uiText("listen", lang), "🔊", soft = true, modifier = if (audioOnly) Modifier.fillMaxWidth().heightIn(min = 110.dp) else Modifier) { c.audio.play(null, (if (again) (q.passage?.of(lang)?.plus(" ") ?: "") else "") + q.say.of(lang), lang) }
            StimView(q.stim, lang, c, photos)
            val locked = e.reveal != null || e.answeredRight
            if (q.spoken != null) {
                // production tier: say it, then rate it (self or carer); the model is shown only on request
                Text(if (lang == Lang.YUE) "講出嚟" else "Say it out loud", fontSize = 24.sp)
                if (showModel) Text(q.spoken.of(lang), fontSize = 30.sp, textAlign = TextAlign.Center)
                else BigButton(c.uiText("showme", lang), "👁️", soft = true) { showModel = true; c.audio.play(null, q.spoken.of(lang), lang) }
                RateRow(c, lang) { r -> e.rate(r, rater); save(); tick++ }
            } else {
            e.clue?.let { Text(it.of(lang), fontSize = 24.sp, textAlign = TextAlign.Center) }
            OptionGrid(c, photos, q, lang, e, !locked) { i -> e.answer(i); save(); tick++ }
            // Together mode: a quiet line telling the carer what the next hint does and to wait first
            if (!locked && c.store.carerPresent) e.ladder.getOrNull(e.hintStep)?.let { h ->
                Surface(color = Pal.ClaySoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("Carer: " + coachFor(h), fontSize = 15.sp, color = CarerInk, modifier = Modifier.padding(10.dp))
                }
            }
            if (!locked && e.hintStep < e.ladder.size) BigButton(c.uiText("hint", lang), "💡", soft = !nudge, modifier = Modifier.fillMaxWidth()) {
                if (e.hint()?.kind == HintKind.REPLAY) c.audio.play(null, q.say.of(lang), lang); save(); tick++ }
            when {
                e.answeredRight -> {
                    Praise(c, lang)
                    q.more?.let { m ->
                        // generative naming: say more members; a tap counts each one (self or carer)
                        Text(m.ask.of(lang), fontSize = 24.sp, textAlign = TextAlign.Center)
                        HandRow(10.dp) {
                            BigButton("+1", modifier = Modifier.weight(1f)) { moreCount++; tick++ }
                            Text("$moreCount", fontSize = 34.sp, modifier = Modifier.align(Alignment.CenterVertically))
                        }
                        if (showModel) Text(m.model.of(lang), fontSize = 22.sp, textAlign = TextAlign.Center)
                        else BigButton(c.uiText("showme", lang), "👁️", soft = true) { showModel = true }
                        BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth()) { e.named(moreCount, rater); e.next(); save(); tick++ }
                    }
                    if (q.askWhy) {
                        Text(if (lang == Lang.YUE) "講吓點解" else "Say why", fontSize = 26.sp)
                        if (showModel) q.why?.let { Text(it.of(lang), fontSize = 22.sp, textAlign = TextAlign.Center) }
                        else BigButton(c.uiText("showme", lang), "👁️", soft = true) { showModel = true }
                        // any sound reason counts; the rating is the person's or the carer's judgement, never scored
                        RateRow(c, lang) { r -> e.finishRated(r, rater); save(); tick++ }
                    }
                }
                e.reveal != null -> {
                    // the exact difference for the option tapped by mistake, then the reason, never "wrong"
                    e.lastWrong?.let { q.notes.getOrNull(it) }?.let { Text(it.of(lang), fontSize = 22.sp, textAlign = TextAlign.Center) }
                    q.why?.let { Text(it.of(lang), fontSize = 22.sp, textAlign = TextAlign.Center) }
                    Text(c.uiText("together", lang), fontSize = 26.sp)
                    BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth()) { e.next(); save(); tick++ }
                }
            }
            }
        }
    }
}

/** Coaching for the carer: what the next hint step does. Wait about 10 to 15 seconds before giving any. */
private fun coachFor(h: Hint): String = "wait 10 to 15 seconds first. Next hint: " + when (h.kind) {
    HintKind.REPLAY -> "read the question again, slowly."
    HintKind.CLUE -> "give the clue on screen (\"" + (h.text?.en ?: "") + "\")."
    HintKind.COUNT -> "say how many to find."
    HintKind.FEWER -> "take away some wrong choices."
    HintKind.SHOW_ONE -> "point to one right answer."
    HintKind.HIGHLIGHT -> "point to the right area; this nearly gives it away."
    HintKind.ANSWER -> "show the answer and say it together (counts as helped)."
}

/** Self or carer rating of something said out loud. Logged as a rating, never as accuracy. */
@Composable private fun RateRow(c: Ctx, lang: Lang, onRate: (String) -> Unit) {
    HandRow(8.dp) {
        BigButton(c.uiText("self.got", lang), modifier = Modifier.weight(1f)) { onRate("GOT") }
        BigButton(c.uiText("self.near", lang), modifier = Modifier.weight(1f), soft = true) { onRate("NEAR") }
        BigButton(c.uiText("self.not", lang), modifier = Modifier.weight(1f), soft = true) { onRate("NOT") }
    }
}

@Composable private fun OptionGrid(c: Ctx, photos: Boolean, q: PickQ, lang: Lang, e: PickEngine, enabled: Boolean, onTap: (Int) -> Unit) {
    fun bg(i: Int): Color = when { e.reveal?.contains(i) == true -> Gold; i in e.done -> BlueSoft; i in e.lit -> Gold.copy(alpha = 0.45f); else -> Color.White }
    val n = q.options.size
    if (q.options.all { it.glyph.isEmpty() }) {
        // word chips: one column up to four, two columns beyond, so nothing scrolls sideways
        val perRow = if (n > 4) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            q.options.withIndex().filter { it.index !in e.hidden }.chunked(perRow).forEach { row -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { (i, o) ->
                Surface(onClick = { if (TapGuard.ok()) onTap(i) }, enabled = enabled, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), color = bg(i), modifier = Modifier.weight(1f).heightIn(min = (76f * LocalAccess.current.tileScale).dp)) {
                    Box(Modifier.padding(16.dp), contentAlignment = Alignment.CenterStart) { Text(o.label(lang), fontSize = 26.sp) }
                }
            } } }
        }
        return
    }
    val acc = LocalAccess.current
    val per = if (n <= 4) 2 else 3
    val size = ((if (n <= 2) 172f else if (per == 2) 150f else 104f) * acc.tileScale).dp
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        q.options.withIndex().toList().chunked(per).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (i, o) -> if (i in e.hidden) Spacer(Modifier.size(size)) else CellTile(o, lang, size, q.labels && !acc.audioOnly, bg(i), { onTap(i) }, enabled, c, photos) }
            }
        }
    }
}

// ---------------------------------------------------------------- order games

@Composable fun OrderScreen(c: Ctx, g: Game, lang: Lang, onExit: () -> Unit, total: Int = 5) {
    val e = remember { OrderEngine(g, lang, startLevel(c, g), total, seed(), { c.now() }, UUID.randomUUID().toString(), PackStore.get(c.appContext)) }
    var tick by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<Int?>(null) }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    val q = e.current()!!
    LaunchedEffect(q) { c.audio.play(null, q.title.of(lang), lang) }
    key(tick) {
        if (e.complete) LaunchedEffect(Unit) { c.audio.play(null, q.say.of(lang), lang); delay(2000); e.next(); save(); hint = null; tick++ }
        Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.total)
            Text(q.hero, fontSize = 56.sp)
            Text(q.title.of(lang), fontSize = 26.sp, textAlign = TextAlign.Center)
            Surface(color = Sand, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp)) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                    val shown = e.placed.map { q.tokens[it] }
                    val text = if (shown.isEmpty()) "○ ".repeat(q.tokens.size.coerceAtMost(6))
                    else shown.joinToString(if (g == Game.STEPS) "  ➜  " else if (lang == Lang.YUE) "" else " ") { it.glyph.ifEmpty { it.label(lang) } }
                    Text(text, fontSize = 34.sp, textAlign = TextAlign.Center)
                }
            }
            if (e.complete) Praise(c, lang)
            else {
                val per = if (g == Game.STEPS) 1 else 2
                e.tiles.withIndex().toList().chunked(per).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (pos, tok) ->
                            val used = tok in e.placed
                            val cell = q.tokens[tok]
                            Surface(
                                onClick = { if (TapGuard.ok()) { if (e.tap(pos)) hint = null; save(); tick++ } }, enabled = !used,
                                shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), color = if (hint == pos) Gold else if (used) Sand else Pal.Card,
                                modifier = Modifier.weight(1f).heightIn(min = (76f * LocalAccess.current.tileScale).dp),
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (cell.glyph.isNotEmpty()) Text(cell.glyph, fontSize = 34.sp)
                                    if (!LocalAccess.current.audioOnly || cell.glyph.isEmpty()) Text(cell.label(lang), fontSize = if (g == Game.STEPS) 22.sp else 28.sp)
                                }
                            }
                        }
                    }
                }
                HandRow(10.dp) {
                    BigButton(c.uiText("undo", lang), "↩️", Modifier.weight(1f), soft = true) { e.undo(); tick++ }
                    BigButton(c.uiText("hint", lang), "💡", Modifier.weight(1f), soft = true) { hint = e.hint(); tick++ }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- memory pairs

@Composable fun PairsScreen(c: Ctx, lang: Lang, onExit: () -> Unit, rounds: Int = 2) {
    val e = remember { PairsEngine(lang, startLevel(c, Game.PAIRS), rounds, seed(), { c.now() }, UUID.randomUUID().toString()) }
    var tick by remember { mutableIntStateOf(0) }
    var peekDone by remember { mutableIntStateOf(-1) }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    val peeking = e.peekFirst && peekDone != e.asked
    val photos = remember(e.cards) { e.cards.all { hasPic(c, it) } }
    LaunchedEffect(e.asked) { if (e.peekFirst) { delay(2500); peekDone = e.asked } }
    key(tick) {
        if (e.needsTurnBack) LaunchedEffect(Unit) { delay(1200); e.turnBack(); tick++ }
        if (e.roundComplete) LaunchedEffect(Unit) { delay(1600); e.nextRound(); save(); tick++ }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.rounds)
            Text(if (peeking) (if (lang == Lang.YUE) "記住佢哋" else "Remember them") else (if (lang == Lang.YUE) "搵一對" else "Find the pairs"), fontSize = 28.sp)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cols = e.cols
                val w = ((maxWidth - 12.dp * (cols - 1)) / cols).coerceAtMost(104.dp)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    e.cards.withIndex().toList().chunked(cols).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { (i, cell) ->
                                val up = peeking || i in e.faceUp || i in e.matched
                                val done = i in e.matched
                                Surface(
                                    onClick = { if (TapGuard.ok() && !peeking) { e.flip(i); tick++ } }, enabled = !up && !e.roundComplete,
                                    shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), color = if (done) BlueSoft else if (up) Color.White else Blue, contentColor = if (done || up) Pal.Ink else Color.White, modifier = Modifier.size(w),
                                ) { Box(contentAlignment = Alignment.Center) { if (up && photos) Pic(c, Content.pictureId(cell.key), w - 8.dp) else Text(if (up) cell.glyph else "?", fontSize = (w.value * 0.5f).sp, color = if (up) Ink else Pal.Card) } }
                            }
                        }
                    }
                }
            }
            if (e.roundComplete) Praise(c, lang)
        }
    }
}

// ---------------------------------------------------------------- scanning

@Composable fun ScanScreen(c: Ctx, lang: Lang, gs: GameSettings, onExit: () -> Unit, rounds: Int = 3) {
    val e = remember { ScanEngine(lang, startLevel(c, Game.SCAN), rounds, seed(), { c.now() }, UUID.randomUUID().toString()) }
    var tick by remember { mutableIntStateOf(0) }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    key(tick) {
        if (e.roundComplete) LaunchedEffect(Unit) { delay(1600); e.nextRound(); save(); tick++ }
        Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (lang == Lang.YUE) "搵晒呢啲：" else "Find all of these:", fontSize = 22.sp)
                Text(e.targetGlyph, fontSize = 48.sp)
                Text("${e.found.size}/${e.targetCount}", fontSize = 24.sp)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val cols = e.cols
                val bar = if (gs.leftCue) 6.dp else 0.dp
                val w = ((maxWidth - bar - 6.dp * (cols + 1)) / cols).coerceAtMost((maxHeight - 6.dp * (e.rows + 1)) / e.rows).coerceAtMost(110.dp)
                Row(Modifier.fillMaxSize()) {
                    if (gs.leftCue) Box(Modifier.width(bar).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Pal.Teal.copy(alpha = 0.35f)))
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 6.dp)) {
                        e.glyphs.withIndex().toList().chunked(cols).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { (i, gl) ->
                                    Surface(onClick = { if (TapGuard.ok()) { e.tap(i); save(); tick++ } }, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), color = if (i in e.found) BlueSoft else Pal.Card, modifier = Modifier.size(w)) {
                                        Box(contentAlignment = Alignment.Center) { Text(gl, fontSize = (w.value * 0.55f).sp) }
                                    }
                                }
                            }
                        }
                    } }
                }
            }
            if (e.roundComplete) Praise(c, lang)
        }
    }
}

// ---------------------------------------------------------------- watch and tap

@Composable fun SequenceScreen(c: Ctx, lang: Lang, onExit: () -> Unit, rounds: Int = 4) {
    val e = remember { SequenceEngine(lang, startLevel(c, Game.SEQUENCE), rounds, seed(), { c.now() }, UUID.randomUUID().toString()) }
    var tick by remember { mutableIntStateOf(0) }
    var lit by remember { mutableIntStateOf(-1) }
    var showing by remember { mutableStateOf(true) }
    var replay by remember { mutableIntStateOf(0) }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    // play the pattern whenever a round starts or after a first slip
    LaunchedEffect(e.pattern, replay) {
        showing = true; delay(700)
        e.pattern.forEach { lit = it; delay(750); lit = -1; delay(250) }
        showing = false
    }
    key(tick) {
        if (e.complete) LaunchedEffect(Unit) { delay(1400); e.next(); save(); tick++ }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.rounds)
            Text(if (showing) (if (lang == Lang.YUE) "睇住" else "Watch") else (if (lang == Lang.YUE) "輪到你" else "Your turn"), fontSize = 30.sp)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val n = e.cols
                val w = ((maxWidth - 12.dp * (n - 1)) / n).coerceAtMost(130.dp)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    (0 until e.cells).chunked(n).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { i ->
                                Surface(
                                    onClick = { if (TapGuard.ok() && !showing) { val t = e.tap(i); save(); if (t == Tap.MISS) replay++; tick++ } }, enabled = !showing && !e.complete,
                                    shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), color = if (lit == i) Gold else BlueSoft, modifier = Modifier.size(w),
                                ) {}
                            }
                        }
                    }
                }
            }
            if (e.complete) Praise(c, lang) else if (e.retry && !showing) Text(c.uiText("together", lang), fontSize = 24.sp)
        }
    }
}

// ---------------------------------------------------------------- describe a scene

@Composable fun DescribeScreen(c: Ctx, lang: Lang, onExit: () -> Unit, total: Int = 5) {
    val e = remember { DescribeEngine(lang, startLevel(c, Game.DESCRIBE), total, seed(), { c.now() }, UUID.randomUUID().toString()) }
    var tick by remember { mutableIntStateOf(0) }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    key(tick) {
        val sc = e.scenes
        Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.total)
            Text(if (lang == Lang.YUE) "講吓發生咩事" else "Tell me what is happening", fontSize = 28.sp, textAlign = TextAlign.Center)
            sc.forEach { s -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.strip.forEach { CellTile(it, lang, 88.dp, false) } } }
            // feature prompts first (questions only), then the words, then the model sentence
            val h = e.hints
            e.prompts.take(h).lastOrNull()?.let { q ->
                Text(q.of(lang), fontSize = 30.sp, textAlign = TextAlign.Center, color = Pal.Ink)
                LaunchedEffect(h) { c.audio.play(null, q.of(lang), lang) }
            }
            if (e.reveals >= 1) {
                Text("${sc[0].who.glyph} " + (if (lang == Lang.YUE) sc[0].who.yue else "the ${sc[0].who.en}"), fontSize = 26.sp)
                Text(sc.joinToString("  ") { s -> s.obj.glyph + " " + s.obj.label(lang) + "  " + s.place.glyph + " " + s.place.label(lang) }, fontSize = 24.sp, textAlign = TextAlign.Center)
            }
            if (e.reveals >= 2) {
                Text(e.sentence.of(lang), fontSize = 28.sp, textAlign = TextAlign.Center)
                BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.audio.play(null, e.sentence.of(lang), lang) }
            }
            if (c.store.carerPresent && h < e.maxHints) Text("Carer: wait 10 to 15 seconds, then tap Hint for the next question. Questions first, words only after.", fontSize = 15.sp, color = CarerInk, textAlign = TextAlign.Center)
            if (h < e.maxHints) BigButton(c.uiText("hint", lang), "💡", soft = true, modifier = Modifier.fillMaxWidth()) { e.hint(); tick++ }
            HandRow(8.dp) {
                BigButton(c.uiText("self.got", lang), modifier = Modifier.weight(1f)) { e.rate(DescribeEngine.Rating.GOT_IT); save(); tick++ }
                BigButton(c.uiText("self.near", lang), modifier = Modifier.weight(1f), soft = true) { e.rate(DescribeEngine.Rating.NEARLY); save(); tick++ }
                BigButton(c.uiText("self.not", lang), modifier = Modifier.weight(1f), soft = true) { e.rate(DescribeEngine.Rating.NOT_YET); save(); tick++ }
            }
        }
    }
}

// ---------------------------------------------------------------- writing

/** The content pack's language tables (sentences, questions, role-plays, passages, links), read once from assets/pack.json; null if it cannot be read, and the games fall back to their own generated content. */
object PackStore {
    private var cache: PackContent? = null
    fun get(ctx: Context): PackContent? = cache ?: runCatching {
        PackContent.parse(ctx.assets.open("pack.json").bufferedReader().use { it.readText() }).also { pc ->
            pc.network = runCatching { WordNetwork.parse(ctx.assets.open("network.tsv").bufferedReader().use { it.readText() }) }.getOrNull()   // optional: without it the games use the 220 hand links
        }
    }.getOrNull().also { cache = it }
}

/** Stroke outlines for Traditional Chinese, read once from assets/strokes.txt (Make Me a Hanzi, Arphic Public License; see docs/writing.md). */
object GlyphStore {
    private var cache: Map<String, GlyphData>? = null
    fun hanzi(ctx: Context): Map<String, GlyphData> = cache ?: runCatching { Strokes.parse(ctx.assets.open("strokes.txt").bufferedReader().use { it.readText() }) }.getOrDefault(emptyMap()).also { cache = it }
}

private fun writeItems(c: Ctx, lang: Lang): List<WriteItem> = c.practiceIds().mapNotNull { id ->
    val b = c.bank.find(id) ?: return@mapNotNull null
    // Written Cantonese keeps the bank's written form (雪櫃 → 冰箱 where given); Standard Written Chinese converts the rest too (瞓覺 → 睡覺).
    if (lang == Lang.YUE) WriteItem(id, b.written.ifEmpty { Written.show(b.yue) }) else b.english.takeIf { w -> w.isNotEmpty() && w.all { it in 'a'..'z' || it in 'A'..'Z' } }?.let { WriteItem(id, it) }
}

/** Draws one glyph's outlines (Chinese) or centre lines (letters) inside the box. */
private fun DrawScope.drawGlyph(g: GlyphData, paths: List<Path>, which: Collection<Int>, color: Color, alpha: Float) {
    val box = this.size.minDimension
    if (paths.isNotEmpty()) {
        val k = box / 1024f
        which.forEach { i -> paths.getOrNull(i)?.let { p -> withTransform({ translate(0f, 900f * k); scale(k, -k, Offset.Zero) }) { drawPath(p, color, alpha) } } }
    } else which.forEach { i ->
        val m = g.medians.getOrNull(i) ?: return@forEach
        if (m.size == 2 && StrokeMatcher.length(m) < 0.1) drawCircle(color, box * 0.03f, Offset((m[0].x * box).toFloat(), (m[0].y * box).toFloat()), alpha)
        else m.zipWithNext().forEach { (a, b) -> drawLine(color, Offset((a.x * box).toFloat(), (a.y * box).toFloat()), Offset((b.x * box).toFloat(), (b.y * box).toFloat()), strokeWidth = box * 0.045f, cap = StrokeCap.Round, alpha = alpha) }
    }
}

/** Write by finger: trace with the next stroke lit, copy from a faint model, or write from memory. Nothing is marked wrong: a stroke that does not fit is just not kept. */
@Composable fun WriteScreen(c: Ctx, lang: Lang, onExit: () -> Unit, total: Int = 5, script: Lang = lang, cart: Boolean = false) {
    val glyphs = remember { if (script == Lang.YUE) GlyphStore.hanzi(c.appContext) else Strokes.letters }
    val e = remember { WritingEngine(script, startLevel(c, if (cart) Game.CART else Game.WRITE), writeItems(c, script), glyphs, total, seed(), { c.now() }, UUID.randomUUID().toString(), cart) }
    var tick by remember { mutableIntStateOf(0) }
    var flash by remember { mutableIntStateOf(-1) }       // stroke just filled in for the person
    var showModel by remember { mutableStateOf(false) }
    var boxPx by remember { mutableIntStateOf(1) }
    val pts = remember { mutableStateListOf<Offset>() }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    val q = e.current()!!
    // copy and recall: after writing from memory, say the word (rated, never scored as accuracy)
    if (e.sayPending) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, total)
            Pic(c, q.item.concept, 220.dp)
            Text(if (lang == Lang.YUE) "而家講出嚟" else "Now say it", fontSize = 30.sp, textAlign = TextAlign.Center)
            Text(q.item.text, fontSize = 40.sp)
            BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.say(q.item.concept, lang) }
            val rater = if (c.store.carerPresent) "carer" else "self"
            HandRow(8.dp) {
                BigButton(c.uiText("self.got", lang), modifier = Modifier.weight(1f)) { e.sayRated("GOT_IT", rater); save(); tick++ }
                BigButton(c.uiText("self.near", lang), modifier = Modifier.weight(1f), soft = true) { e.sayRated("NEARLY", rater); save(); tick++ }
                BigButton(c.uiText("self.not", lang), modifier = Modifier.weight(1f), soft = true) { e.sayRated("NOT_YET", rater); save(); tick++ }
            }
        }
        return
    }
    val g = e.glyph!!
    val paths = remember(g.ch, lang) { g.paths.map { d -> PathParser().parsePathString(d).toPath() } }
    fun submit(list: List<Pt>) {
        val r = e.submit(list); pts.clear()
        when (r) {
            Write.HELPED -> { flash = e.drawn.lastOrNull() ?: -1 }
            Write.WORD_DONE -> { c.say(q.item.concept, lang) }
            else -> {}
        }
        save(); tick++
    }
    LaunchedEffect(q) { c.say(q.item.concept, lang) }
    key(tick, q) {
        if (flash >= 0) LaunchedEffect(flash, tick) { delay(700); flash = -1 }
        if (showModel) LaunchedEffect(showModel) { delay(2200); showModel = false }
        if (e.wordComplete) LaunchedEffect(Unit) { delay(1600); e.next(); save(); tick++ }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, total)
            if (cart) Text(if (e.cartStep < 3) (if (lang == Lang.YUE) "抄 ${e.cartStep + 1}/3" else "Copy ${e.cartStep + 1} of 3") else (if (lang == Lang.YUE) "唔睇住寫" else "Now from memory"), fontSize = 22.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pic(c, q.item.concept, 96.dp)
                Column {
                    val hint = if (script == Lang.YUE && q.mode != WriteMode.RECALL) c.jyutpingOf(q.item.concept) else if (q.mode != WriteMode.RECALL) q.item.text else null
                    if (hint != null) Text(hint, fontSize = 26.sp) else Text("○".repeat(q.glyphs.size - e.charIndex), fontSize = 26.sp)
                    BigButton(c.uiText("listen", lang), "🔊", soft = true) { c.say(q.item.concept, lang) }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight, 380.dp)
                Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.size(side)) {
                    Canvas(
                        Modifier.fillMaxSize().onSizeChanged { boxPx = it.width.coerceAtLeast(1) }
                            .pointerInput(tick) { detectTapGestures { o -> submit(listOf(Pt(o.x.toDouble() / boxPx, o.y.toDouble() / boxPx))) } }
                            .pointerInput(tick) {
                                detectDragGestures(
                                    onDragStart = { o -> pts.clear(); pts.add(o) },
                                    onDrag = { ch, _ -> pts.add(ch.position) },
                                    onDragEnd = { submit(pts.map { Pt(it.x.toDouble() / boxPx, it.y.toDouble() / boxPx) }) },
                                    onDragCancel = { pts.clear() },
                                )
                            },
                    ) {
                        val w = size.minDimension
                        drawLine(Sand, Offset(w / 2, 0f), Offset(w / 2, w), 2f); drawLine(Sand, Offset(0f, w / 2), Offset(w, w / 2), 2f)
                        val all = g.medians.indices.toList()
                        val modelVisible = q.mode != WriteMode.RECALL || showModel
                        if (modelVisible) drawGlyph(g, paths, all, Ink, if (q.mode == WriteMode.TRACE) 0.18f else 0.12f)
                        if (q.mode == WriteMode.TRACE) e.nextStroke?.let { drawGlyph(g, paths, listOf(it), Gold, 0.9f) }
                        drawGlyph(g, paths, e.drawn, Ink, 1f)
                        if (flash >= 0) drawGlyph(g, paths, listOf(flash), Gold, 1f)
                        if (pts.size > 1) pts.zipWithNext().forEach { (a, b) -> drawLine(Blue, a, b, strokeWidth = w * 0.03f, cap = StrokeCap.Round) }
                    }
                }
            }
            if (e.wordComplete) Praise(c, lang)
            else if (q.mode == WriteMode.RECALL) BigButton(c.uiText("showme", lang), "👁️", soft = true) { e.hint(); showModel = true; tick++ }
            else Text(if (q.glyphs.size > 1) "${e.charIndex + 1}/${q.glyphs.size}" else " ", fontSize = 20.sp)
        }
    }
}

// ---------------------------------------------------------------- carer side

/** The carer sets where a game starts: written to the log like a finished session, so it is the level used next time. */
private fun levelEvent(c: Ctx, g: Game, level: Int) = "{\"type\":\"gamelevel\",\"session\":\"carer\",\"at\":${c.now()},\"concept\":\"${g.name}\",\"lang\":\"${c.store.lang}\",\"game\":\"${g.name}\",\"level\":$level,\"asked\":0,\"correct\":0}"

/** Carer: switch games on or off, choose currency and the left cue, and see how each game is going. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun GamesCarerPane(c: Ctx) {
    val gs = remember { GameSettings(c.appContext) }
    var off by remember { mutableStateOf(gs.disabled) }
    var cur by remember { mutableStateOf(gs.currency) }
    var cue by remember { mutableStateOf(gs.leftCue) }
    var gentle by remember { mutableStateOf(gs.gentle) }
    var wl by remember { mutableStateOf(gs.writeLang) }
    var unchecked by remember { mutableStateOf(gs.allowUncheckedYue) }
    var hm by remember { mutableStateOf(gs.hintMode) }
    var hd by remember { mutableIntStateOf(gs.hintDelaySec) }
    var ver by remember { mutableIntStateOf(0) }
    val summary = remember(ver) { GameLog.summary(c.log).associateBy { it.game } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Switch off any game that is not suitable. Levels adapt by themselves and are remembered per game. These are practice tasks; do not expect them to improve daily-life ability unless they resemble what the person needs to do.", fontSize = 14.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Money in:", fontSize = 15.sp)
            Currency.values().forEach { k ->
                if (k == cur) Button(onClick = {}) { Text(k.name) } else OutlinedButton(onClick = { cur = k; gs.currency = k }) { Text(k.name) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Bold left-edge bar in Find them (left-side neglect)", fontSize = 15.sp, modifier = Modifier.weight(1f))
            Switch(checked = cue, onCheckedChange = { cue = it; gs.leftCue = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Gentle mode: two choices only (for severe difficulty)", fontSize = 15.sp, modifier = Modifier.weight(1f))
            Switch(checked = gentle, onCheckedChange = { gentle = it; gs.gentle = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Word-meaning activities in Cantonese: allow wording not yet checked by a native speaker (Tell me about it, Which words fit, Which word, What belongs, Which go together, Who does what, Missing letter)", fontSize = 15.sp, modifier = Modifier.weight(1f))
            Switch(checked = unchecked, onCheckedChange = { unchecked = it; gs.allowUncheckedYue = it })
        }
        FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Hints:", fontSize = 15.sp, modifier = Modifier.align(Alignment.CenterVertically))
            listOf("AUTO" to "Build up (language), fade (memory)", "LEAST" to "Always build up", "MOST" to "Always start helped").forEach { (k, label) ->
                if (k == hm) Button(onClick = {}) { Text(label, fontSize = 13.sp) } else OutlinedButton(onClick = { hm = k; gs.hintMode = k }) { Text(label, fontSize = 13.sp) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Wait before the Hint button is shown more strongly: ${hd}s", fontSize = 15.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { if (hd > 5) { hd -= 5; gs.hintDelaySec = hd } }) { Text("−", fontSize = 20.sp) }
            TextButton(onClick = { if (hd < 60) { hd += 5; gs.hintDelaySec = hd } }) { Text("+", fontSize = 20.sp) }
        }
        Text("Levels go up only on answers given without hints. A spoken answer (Say it, Say why, Name more) is rated by you or the person and kept apart from right/wrong.", fontSize = 13.sp)
        FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Writing in:", fontSize = 15.sp, modifier = Modifier.align(Alignment.CenterVertically))
            listOf("AUTO" to "Patient's", "YUE" to "Chinese", "EN" to "English").forEach { (k, label) ->
                if (k == wl) Button(onClick = {}) { Text(label, fontSize = 13.sp) } else OutlinedButton(onClick = { wl = k; gs.writeLang = k }) { Text(label, fontSize = 13.sp) }
            }
        }
        HorizontalDivider()
        Section.values().forEach { sec ->
            Text(sec.title.en, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Game.values().filter { it.section == sec }.forEach { g ->
                val s = summary[g]
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (hasLineIcon(g.emoji)) LineIcon(g.emoji, 22.dp, Pal.TealDeep) else Text(g.emoji, fontSize = 18.sp)
                            Text(g.title.en, fontSize = 16.sp)
                        }
                        if (s != null && s.questions > 0) Text("Level ${s.level}/${g.maxLevel} · ${s.sessions} sessions · ${s.recentPercent}% · ${s.note}" + (if (s.leftSec != null && s.rightSec != null) " · L %.1fs R %.1fs".format(s.leftSec, s.rightSec) else ""), fontSize = 12.sp)
                        else Text("Not played yet", fontSize = 12.sp)
                    }
                    val lv = (summary[g]?.level ?: 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { if (lv > 1) { c.store.append(listOf(levelEvent(c, g, lv - 1))); ver++ } }) { Text("−", fontSize = 20.sp) }
                        Text("L$lv", fontSize = 15.sp)
                        TextButton(onClick = { if (lv < g.maxLevel) { c.store.append(listOf(levelEvent(c, g, lv + 1))); ver++ } }) { Text("+", fontSize = 20.sp) }
                    }
                    Switch(checked = g !in off, onCheckedChange = { on -> off = if (on) off - g else off + g; gs.disabled = off })
                }
            }
        }
    }
}

// ---------------------------------------------------------------- PACE (Together only)

/** Get it across: the sender sees a hidden picture and gets it across any way they can; the other guesses. Rates the message, not the word. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun PaceScreen(c: Ctx, lang: Lang, onExit: () -> Unit, total: Int = 8) {
    val e = remember { PaceEngine(lang, c.practiceIds(), total, seed(), { c.now() }, UUID.randomUUID().toString()) }
    var tick by remember { mutableIntStateOf(0) }
    var ways by remember { mutableStateOf(setOf<PaceEngine.Way>()) }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    val card = e.card!!
    val person = e.sender == PaceEngine.Who.PERSON
    key(tick) {
        Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.turn, e.total)
            Text(if (person) (if (lang == Lang.YUE) "到你：唔好俾人睇到" else "Your turn: keep it hidden") else (if (lang == Lang.YUE) "到照顧者：你嚟估" else "Carer's turn: you guess"), fontSize = 28.sp, textAlign = TextAlign.Center)
            if (!e.revealed) {
                Surface(shape = RoundedCornerShape(26.dp), color = Pal.ClaySoft, modifier = Modifier.size(220.dp)) {}
                BigButton(if (lang == Lang.YUE) "睇張圖" else "Look at the picture", "👁️", modifier = Modifier.fillMaxWidth()) { e.reveal(); tick++ }
                Text("Carer: " + (if (person) "look away while they look. Then they get it across any way: saying, gesture, drawing, writing or pointing. Guess out loud and ask yes/no questions." else "take the phone and keep the picture hidden. Get it across using more than speech (gesture, draw, write), so they see other ways work."), fontSize = 15.sp, color = CarerInk, textAlign = TextAlign.Center)
            } else {
                Pic(c, card, 220.dp)
                Text(if (lang == Lang.YUE) "用任何方法表達：講、做手勢、畫、寫、指" else "Get it across any way: say, gesture, draw, write, point", fontSize = 20.sp, textAlign = TextAlign.Center)
                Text(if (lang == Lang.YUE) "用咗：" else "Used:", fontSize = 18.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaceEngine.Way.values().forEach { w ->
                        val label = when (w) { PaceEngine.Way.SAID -> "講 said"; PaceEngine.Way.GESTURE -> "手勢 gesture"; PaceEngine.Way.DREW -> "畫 drew"; PaceEngine.Way.WROTE -> "寫 wrote"; PaceEngine.Way.POINTED -> "指 pointed"; PaceEngine.Way.DESCRIBED -> "形容 described" }
                        FilterChip(w in ways, { ways = if (w in ways) ways - w else ways + w; tick++ }, { Text(label, fontSize = 16.sp) })
                    }
                }
                Text(if (lang == Lang.YUE) "傳達到未？" else "Did it get across?", fontSize = 22.sp)
                HandRow(8.dp) {
                    BigButton(if (lang == Lang.YUE) "一次就得" else "First try", modifier = Modifier.weight(1f)) { e.done(PaceEngine.Outcome.FIRST_TRY, ways); ways = emptySet(); save(); tick++ }
                    BigButton(if (lang == Lang.YUE) "問完先得" else "After questions", modifier = Modifier.weight(1f), soft = true) { e.done(PaceEngine.Outcome.AFTER_QUESTIONS, ways); ways = emptySet(); save(); tick++ }
                    BigButton(if (lang == Lang.YUE) "未得" else "Not yet", modifier = Modifier.weight(1f), soft = true) { e.done(PaceEngine.Outcome.NOT_YET, ways); ways = emptySet(); save(); tick++ }
                }
            }
        }
    }
}

/** Text to show; with the written style Both, the spoken Cantonese follows on its own line where it differs. */
private fun withSpoken(t: T, lang: Lang): String = t.of(lang).let { shown ->
    if (lang == Lang.YUE && Written.style == WrittenStyle.BOTH && shown != t.yue) "$shown\n${t.yue}" else shown
}
