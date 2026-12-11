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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import srh.core.Lang
import srh.core.Written
import srh.core.WrittenStyle
import srh.core.WrittenJyutping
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

/** What the hub shows once the content pack is loaded: the games that can run now, in a fixed order, and today's suggestion. */
private class HubState(val games: List<Game>, val suggested: Game?)

/** Loads the content pack and checks which games can run, off the main thread (the pack is about 2 MB of text). */
@Composable private fun rememberHub(c: Ctx, lang: Lang, gs: GameSettings, key: Any): HubState? {
    val audioOnly = LocalAccess.current.audioOnly
    val state by produceState<HubState?>(null, key, audioOnly, lang) {
        value = withContext(Dispatchers.IO) {
            val pack = PackStore.get(c.appContext)
            val log = c.log
            val people = peopleCells(c)
            val levels = GameLog.levels(log)
            val games = Game.values().filter { g -> g in gs.enabled() && !(audioOnly && g in readingGames) && playable(gs, g, lang) && canRun(c, gs, g, lang, pack, people, levels[g] ?: 1) }
            HubState(games, GameLog.todayPick(log, games.toSet()))
        }
    }
    return state
}

/** Dry run: a pick game is shown only if it can make a question now (for example Cantonese feature activities need checked words; PCA needs the pack). */
private fun canRun(c: Ctx, gs: GameSettings, g: Game, lang: Lang, pack: PackContent?, people: List<Cell>, level: Int): Boolean = when {
    g == Game.FAMILY -> people.size >= 2
    g.family == Family.PICK -> Gen.playable(g, level, pack, lang, gs.allowUncheckedYue, people, gs.currency) || (level > 1 && Gen.playable(g, 1, pack, lang, gs.allowUncheckedYue, people, gs.currency))
    else -> true
}

@Composable private fun Loading(c: Ctx, lang: Lang, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TopBar(c.uiText("back", lang), onExit)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(if (lang == Lang.YUE) "準備緊…" else "Getting ready…", fontSize = 26.sp) }
    }
}

/** A kind message instead of an empty or broken screen (no words yet, nothing to play). */
@Composable private fun NothingYet(c: Ctx, lang: Lang, yue: String, en: String, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        LineIcon("🙂", 72.dp, Pal.Ink)
        Spacer(Modifier.height(16.dp))
        Text(if (lang == Lang.YUE) yue else en, fontSize = 26.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        BigButton(c.uiText("done", lang), modifier = Modifier.fillMaxWidth(), onClick = onExit)
    }
}

@Composable fun GamesHome(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val gs = remember { GameSettings(c.appContext) }
    var playing by remember { mutableStateOf<Game?>(null) }
    var round by remember { mutableIntStateOf(0) }
    BackHandler { if (playing == null) onExit() else { playing = null; round++ } }
    val g = playing
    if (g != null) { GamePlay(c, g, lang, gs, onExit = { playing = null; round++ }); return }
    val hub = rememberHub(c, lang, gs, round)
    if (hub == null) { Loading(c, lang, onExit); return }
    if (hub.games.isEmpty()) { NothingYet(c, lang, "而家未有遊戲可以玩。照顧者可以喺設定開返。", "No games are ready to play yet. The carer can switch some on in the settings.", onExit); return }
    // Large text: one column of four, so no title ever breaks in the middle of a word
    val big = LocalDensity.current.fontScale > 1.15f
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TopBar(c.uiText("back", lang), onExit)
        // the order never changes; today's suggestion is marked instead of moved to the top
        PagedGrid(hub.games, if (big) 1 else 2, if (big) 4 else 6, Modifier.weight(1f)) { game ->
            val sug = game == hub.suggested
            Surface(onClick = { playing = game }, shape = RoundedCornerShape(22.dp), color = Pal.Card,
                border = androidx.compose.foundation.BorderStroke(if (sug) 3.dp else 1.5.dp, if (sug) Pal.Ink else Pal.Line), modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LineIcon(gameIcon(game), 32.dp, Pal.TealDeep)
                        if (sug) { Spacer(Modifier.weight(1f)); LineIcon("★", 22.dp, Pal.Ink); Text(if (lang == Lang.YUE) "今日" else "Today", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                    }
                    // never broken inside a word ("Shoppin/g"): smaller type first, then a second line between words
                    FitText(game.title.of(lang), 20f, 16f, Modifier.fillMaxWidth(), align = TextAlign.Start, weight = FontWeight.SemiBold, maxLines = 2, lastResortSp = 14f, oneLineFirst = true, contentAlignment = Alignment.CenterStart)
                }
            }
        }
    }
}

/** The tile icon: always a line icon (never an emoji). Icons not drawn yet fall back to a neutral one. */
private fun gameIcon(g: Game) = if (hasLineIcon(g.emoji)) g.emoji else "🎮"

/** One short round of the game that suits the patient today: the domain played least recently. Same frame and Stop/Done as the others; nothing is scored on screen. */
@Composable fun GamesToday(c: Ctx, lang: Lang, onExit: () -> Unit) {
    val gs = remember { GameSettings(c.appContext) }
    val hub = rememberHub(c, lang, gs, Unit)
    if (hub == null) { Loading(c, lang, onExit); return }
    val g = hub.suggested
    if (g == null) { NothingYet(c, lang, "今日冇遊戲要玩。休息吓啦。", "There is no game to play today. Have a rest.", onExit); return }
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

/**
 * Pack photos are used only when every picture on the screen has one, so a photo never stands out among emoji. People always use the carer's photos.
 * Feature items whose pack picture shows another sense of the word (Facets.senseClash) keep their emoji in the feature activities.
 */
private fun hasPic(c: Ctx, cell: Cell, game: Game? = null) = cell.key.isNotEmpty() && !(game?.usesFacets == true && cell.key in Facets.senseClash) &&
    c.store.hasRealPicture(Content.pictureId(cell.key))
private fun isYesNo(cell: Cell) = cell == Gen.YES || cell == Gen.NO
private fun isMoney(cell: Cell) = cell.key.startsWith("coin:") || cell.key.startsWith("note:")
private fun allPhotos(c: Ctx, q: PickQ): Boolean {
    if (q.game == Game.FAMILY) return true
    val cells = q.options + when (val s = q.stim) { is Stim.Big -> listOf(s.cell); is Stim.Photo -> listOf(s.cell); is Stim.Gap -> listOf(s.cell); is Stim.Web -> listOf(s.center) + s.linked; is Stim.Row -> s.cells.filterNotNull(); is Stim.Rows -> s.rows.flatten(); else -> emptyList() } + (q.study ?: emptyList())
    // yes and no are drawn as words with a line icon, never as pictures, so they do not count here
    val pics = cells.filter { !isYesNo(it) && !isMoney(it) && it.glyph.isNotEmpty() && !it.glyph.startsWith("clock:") && it.glyph.none { ch -> ch.isLetterOrDigit() || ch == '$' || ch == '£' || ch == '+' || ch == '−' || ch == '×' } }
    return pics.isNotEmpty() && pics.all { hasPic(c, it, q.game) }
}
/** Carer photos of people: bank items in category people or family that the carer has given a photo. */
private fun peopleCells(c: Ctx): List<Cell> = c.bank.items.filter { (it.category == "people" || it.category == "family") && c.store.photoFile(it.id).exists() }
    .map { Cell(it.emoji, it.english, it.yue, it.id) }

/** An emoji drawn at a size in dp (not scaled again by the phone's font size, so it always fits its tile). */
@Composable private fun Glyph(glyph: String, size: Dp) {
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(Content.safeGlyph(glyph), fontSize = sp, textAlign = TextAlign.Center)
}

/** A coin (round) or a note (oblong) with its amount written on it. */
@Composable private fun MoneyShape(label: String, coin: Boolean, size: Dp) {
    val shape = if (coin) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(8.dp)
    Box(Modifier.width(size).height(if (coin) size else size * 0.62f).clip(shape).background(if (coin) Sand else BlueSoft).border(3.dp, Pal.Ink, shape), contentAlignment = Alignment.Center) {
        Text(label, fontSize = with(LocalDensity.current) { (size * 0.3f).toSp() }, fontWeight = FontWeight.Bold, color = Pal.Ink)
    }
}

/** Yes or no: a word with a line icon (tick for yes), never an emoji, so it reads on every phone. */
@Composable private fun YesNoFace(cell: Cell, lang: Lang, size: Dp) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val icon = if (cell == Gen.YES) "✓" else if (hasLineIcon("✗")) "✗" else "👎"
        LineIcon(icon, (size * 0.38f).coerceAtMost(64.dp), Pal.Ink, 2.4f)
        Text(cell.label(lang), fontSize = 30.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * One picture or word on a square tile of [size]. The tile never grows: picture and label share it. [photos]: use pack photos (only when every
 * picture on the screen has one). An emoji that an older phone would draw as a box shows the pack picture when there is one.
 */
@Composable fun CellTile(cell: Cell, lang: Lang, size: Dp, label: Boolean, bg: Color = Color.White, onClick: (() -> Unit)? = null, enabled: Boolean = true, c: Ctx? = null, photos: Boolean = false,
                         game: Game? = null, mark: Boolean = false, check: Boolean = false) {
    val isText = cell.glyph.any { it.isLetterOrDigit() || it == '$' || it == '£' }
    val shape = RoundedCornerShape(22.dp)
    val l = cell.label(lang)
    val showLabel = label && l.isNotEmpty() && l != cell.glyph && cell.glyph.isNotEmpty() && !isYesNo(cell)
    val labelH = if (showLabel) (30f * LocalDensity.current.fontScale).dp else 0.dp
    val pic = (size - 12.dp - labelH).coerceAtLeast(24.dp)
    val canPic = c != null && cell.key.isNotEmpty() && hasPic(c, cell, game)
    val body: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                when {
                    cell.glyph.startsWith("clock:") -> { val t = cell.glyph.removePrefix("clock:").split(":"); ClockFace(t[0].toInt(), t[1].toInt(), pic) }
                    isYesNo(cell) -> YesNoFace(cell, lang, size)
                    isMoney(cell) -> MoneyShape(cell.glyph, cell.key.startsWith("coin:"), pic)
                    canPic && (photos || Content.boxy(cell.glyph)) -> Pic(c!!, Content.pictureId(cell.key), pic, fallback = Content.safeGlyph(cell.glyph))
                    cell.glyph.isEmpty() -> FitText(l, 28f, 16f, Modifier.fillMaxSize())   // a word with no picture is the whole tile
                    isText -> FitText(cell.glyph, size.value * 0.3f, 16f, Modifier.size(pic))
                    else -> Glyph(cell.glyph, pic * 0.62f)
                }
                if (showLabel) FitText(l, 18f, 16f, Modifier.fillMaxWidth().height(labelH), maxLines = 1, lastResortSp = 12f)
            }
            // the revealed or chosen answer: a tick in the corner, so colour is never the only cue
            if (check) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(30.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Pal.Card).border(2.dp, Pal.Ink, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) { LineIcon("✓", 22.dp, Pal.Ink, 2.4f) }
        }
    }
    val border = androidx.compose.foundation.BorderStroke(if (mark || check) 3.dp else 1.5.dp, if (mark || check) Pal.Ink else Pal.Line)
    // TalkBack says the word in the current language (emoji pictures had no label)
    val said = if (l.isNotBlank() && !showLabel && l != cell.glyph) Modifier.semantics { contentDescription = l } else Modifier
    if (onClick != null) Surface(onClick = { if (TapGuard.ok()) onClick() }, enabled = enabled, shape = shape, color = bg, border = border, modifier = Modifier.size(size).then(said)) { body() }
    else Surface(shape = shape, color = bg, border = border, modifier = Modifier.size(size).then(said)) { body() }
}

/** A right answer in a game: the tick and the praise, with the soft chime once per answer ([key]: one per question or round). */
@Composable private fun Praise(c: Ctx, lang: Lang, key: Any, chime: Boolean = true) {
    LaunchedEffect(key) { if (chime) c.cheerOnce(key, lang) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CalmCheck(64.dp); Spacer(Modifier.width(12.dp)); Text(c.uiText("praise", lang), fontSize = 32.sp, fontWeight = FontWeight.Bold)
    }
}

/** An analogue clock: 60 minute ticks (every fifth heavier), the numbers, and the hands. */
@Composable fun ClockFace(h: Int, m: Int, dp: Dp) {
    Canvas(Modifier.size(dp)) {
        val r = this.size.minDimension / 2f; val ctr = center
        drawCircle(Color.White, r); drawCircle(Ink, r, style = Stroke(6f))
        for (k in 0 until 60) {
            val a = Math.toRadians(k * 6.0); val five = k % 5 == 0
            val inner = r * (if (five) 0.86f else 0.91f); val outer = r * 0.96f
            drawLine(Ink, Offset(ctr.x + (inner * sin(a)).toFloat(), ctr.y - (inner * cos(a)).toFloat()), Offset(ctr.x + (outer * sin(a)).toFloat(), ctr.y - (outer * cos(a)).toFloat()),
                strokeWidth = if (five) 5f else 2f, cap = StrokeCap.Round)
        }
        val paint = android.graphics.Paint().apply { color = 0xFF22303C.toInt(); textSize = r * 0.17f; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
        for (n in 1..12) {
            val a = Math.toRadians(n * 30.0)
            drawContext.canvas.nativeCanvas.drawText("$n", ctr.x + (r * 0.72f * sin(a)).toFloat(), ctr.y - (r * 0.72f * cos(a)).toFloat() + paint.textSize / 3f, paint)
        }
        fun hand(deg: Double, len: Float, w: Float) {
            val a = Math.toRadians(deg)
            drawLine(Ink, ctr, Offset(ctr.x + (len * sin(a)).toFloat(), ctr.y - (len * cos(a)).toFloat()), strokeWidth = w, cap = StrokeCap.Round)
        }
        hand(((h % 12) + m / 60.0) * 30.0, r * 0.42f, 14f); hand(m * 6.0, r * 0.66f, 9f)
        drawCircle(Ink, 9f, ctr)
    }
}

/** The stimulus, sized to fit [maxW] x [maxH]. */
@Composable private fun StimView(s: Stim, lang: Lang, c: Ctx, photos: Boolean, maxW: Dp, maxH: Dp, game: Game) {
    fun rowCell(n: Int, rows: Int) = minOf(58.dp * 1.4f, (maxW - 6.dp * (n - 1)) / n, (maxH - 6.dp * (rows - 1)) / rows).coerceAtLeast(24.dp)
    when (s) {
        Stim.None -> {}
        is Stim.Row -> {
            val rows = s.cells.chunked(5); val cs = rowCell(minOf(5, s.cells.size), rows.size)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        row.forEach { cell ->
                            // the gap: a dashed-looking ink outline and a question mark, never colour alone
                            if (cell == null) Surface(shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(3.dp, Pal.Ink), color = Gold.copy(alpha = 0.35f), modifier = Modifier.size(cs)) { Box(contentAlignment = Alignment.Center) { LineIcon("❓", cs * 0.6f, Pal.Ink, 2.2f) } }
                            else if (isMoney(cell)) MoneyShape(cell.glyph, cell.key.startsWith("coin:"), cs)
                            else CellTile(cell, lang, cs, false, c = c, photos = photos, game = game)
                        }
                    }
                }
            }
        }
        is Stim.Rows -> {
            val cs = rowCell(minOf(5, s.rows.maxOf { it.size }), s.rows.size)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                s.rows.forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { cell -> if (cell.glyph == "+") Box(Modifier.size(cs), contentAlignment = Alignment.Center) { LineIcon("➕", cs * 0.7f, Pal.Ink, 2.4f) } else CellTile(cell, lang, cs, false, c = c, photos = photos, game = game) } } }
            }
        }
        is Stim.Big -> CellTile(s.cell, lang, minOf(if (s.cell.glyph.isEmpty()) 260.dp else 170.dp, maxH, maxW), s.label, c = c, photos = photos, game = game)
        is Stim.Photo -> CellTile(s.cell, lang, minOf(220.dp, maxH, maxW), false, c = c, photos = true, game = game)
        is Stim.Clock -> ClockFace(s.h, s.m, minOf(230.dp, maxH, maxW))
        is Stim.Web -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val linkedSize = if (s.linked.isEmpty()) 0.dp else minOf(84.dp, maxH * 0.38f, (maxW - 40.dp * s.linked.size) / s.linked.size)
            CellTile(s.center, lang, minOf(130.dp, maxH - linkedSize - 8.dp, maxW), s.label, BlueSoft, c = c, photos = photos, game = game)
            if (s.linked.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                s.linked.forEach { LineIcon("🔗", 26.dp, Pal.Mute); CellTile(it, lang, linkedSize, true, BlueSoft, c = c, photos = photos, game = game) }
            }
        }
        is Stim.Bubble -> Row(Modifier.heightIn(max = maxH), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Glyph(s.hero, minOf(64.dp, maxH))
            Surface(shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.5.dp, Pal.Line), color = Pal.Card, modifier = Modifier.weight(1f, fill = false)) {
                FitText(withSpoken(s.text, lang), 28f, 18f, Modifier.padding(14.dp).heightIn(max = maxH - 28.dp), align = TextAlign.Start)
            }
        }
        is Stim.Gap -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CellTile(s.cell, lang, minOf(170.dp, maxH - 64.dp, maxW).coerceAtLeast(48.dp), false, c = c, photos = photos, game = game)
            FitText(s.shown.toList().joinToString(" "), 44f, 24f, Modifier.fillMaxWidth(), weight = FontWeight.Bold, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- pick games

/** Say the right answer out loud (after a slip or a full reveal), so the answer is heard, not only shown. */
private fun sayAnswer(c: Ctx, q: PickQ, lang: Lang) {
    val words = q.answer.mapNotNull { q.options.getOrNull(it)?.label(lang)?.takeIf { s -> s.isNotBlank() } }
    if (words.isNotEmpty()) c.audio.play(null, words.joinToString(if (lang == Lang.YUE) "，" else ", "), lang)
}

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
    val q0 = if (e.finished) null else e.current()
    if (q0 == null) {
        LaunchedEffect(Unit) { e.close(); save() }
        if (e.unavailable) NothingYet(c, lang, "呢個遊戲而家未有字可以用。照顧者可以喺字庫加字，或者喺設定開返未核對嘅廣東話。", "This game has no words to use yet. The carer can add words in the word library, or allow unchecked Cantonese wording in the settings.", onExit)
        else DoneScreen(c, lang, onExit)
        return
    }
    val q: PickQ = q0
    // A story on screen is a reading task (Written.readsWritten(reading = true)): read as written unless the carer chose "Spoken form".
    // Questions, answers and every other game follow "Voice under written Chinese" (Written.speechTarget) as non-reading text.
    val readStory = q.passage != null && !audioOnly
    val studying = (q.study != null || (q.passage != null && q.hidePassage)) && studied !== q
    // The question is read when it is asked: on the study screen only the list or the story is read; the question comes after Ready.
    LaunchedEffect(q, studying) {
        if (studying) c.audio.play(null, if (q.study != null) (q.studySay ?: q.say).of(lang) else q.passage!!.of(lang), lang, reading = q.study == null && readStory)
        else c.audio.play(null, (if (q.passage != null && !q.hidePassage) q.passage.of(lang) + " " else "") + q.say.of(lang), lang, reading = readStory)
        again = false
    }
    // After the carer-set wait, the Hint button is shown more strongly, once. Nothing moves on by itself.
    var nudge by remember(q) { mutableStateOf(false) }
    LaunchedEffect(q) { delay(gs.hintDelaySec * 1000L); nudge = true }
    var showModel by remember(q) { mutableStateOf(false) }
    var moreCount by remember(q) { mutableIntStateOf(0) }
    val hold = q.askWhy || q.more != null
    key(tick) {
        if (e.answeredRight && !hold) LaunchedEffect(Unit) { delay(1200); e.next(); save(); tick++ }
        val photos = remember(q) { allPhotos(c, q) }
        if (studying) {
            // shopping list or a story to remember: shown until Ready, then hidden
            Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
                if (q.study != null) {
                    Text((q.studySay ?: q.say).of(lang), fontSize = 30.sp, textAlign = TextAlign.Center)
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        // two or three items: bigger tiles (a short list no longer gets tiny tiles sized for three across)
                        val cols = q.study.size.coerceIn(1, 3); val rows = q.study.chunked(cols)
                        val sz = minOf(150.dp, (maxWidth - 12.dp * (cols - 1)) / cols, (maxHeight - 12.dp * (rows.size - 1)) / rows.size)
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            rows.forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { CellTile(it, lang, sz, !audioOnly, BlueSoft, c = c, photos = photos, game = g) } } }
                        }
                    }
                    SpeakButton(c, lang, c.uiText("listen", lang), Modifier.fillMaxWidth()) { c.audio.play(null, (q.studySay ?: q.say).of(lang) + " " + q.study.joinToString(if (lang == Lang.YUE) "，" else ", ") { it.label(lang) }, lang) }
                } else {
                    if (!audioOnly) Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.weight(1f).fillMaxWidth()) { FitText(withSpoken(q.passage!!, lang, readStory), 28f, 18f, Modifier.padding(16.dp), align = TextAlign.Start) }
                    else Spacer(Modifier.weight(1f))
                    SpeakButton(c, lang, c.uiText("listen", lang), Modifier.fillMaxWidth()) { c.audio.play(null, q.passage!!.of(lang), lang, reading = readStory) }
                }
                BigButton(if (lang == Lang.YUE) "記住喇" else "I'm ready", modifier = Modifier.fillMaxWidth()) { studied = q; tick++ }
            }
        } else
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.total)
            val locked = e.reveal != null || e.answeredRight
            if (q.passage != null && (!q.hidePassage || again) && !audioOnly) Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp)) {
                FitText(withSpoken(q.passage, lang, readStory), 24f, 16f, Modifier.padding(12.dp), align = TextAlign.Start) }
            if (q.passage != null && q.hidePassage && !again) BigButton(if (lang == Lang.YUE) Written.show("再睇一次") else "Read again", "📖", soft = true, compact = true) { again = true; c.audio.play(null, q.passage.of(lang), lang, reading = readStory); tick++ }
            // the question with its Listen button beside it (one row, so the pictures get the room)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (q.stim !is Stim.Bubble && !audioOnly) FitText(withSpoken(q.prompt, lang, readStory), 28f, 18f, Modifier.weight(1f).heightIn(max = 120.dp))
                SpeakButton(c, lang, if (audioOnly || q.stim is Stim.Bubble) c.uiText("listen", lang) else "", if (audioOnly || q.stim is Stim.Bubble) Modifier.weight(1f) else Modifier, compact = true) {
                    c.audio.play(null, (if (again) (q.passage?.of(lang)?.plus(" ") ?: "") else "") + q.say.of(lang), lang, reading = readStory) }
            }
            // pictures and choices share what is left; tiles shrink to fit, nothing scrolls
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val bw = maxWidth; val bh = maxHeight
                val hasStim = q.stim !is Stim.None
                val stimH = if (!hasStim) 0.dp else if (q.spoken != null || q.options.isEmpty()) bh else bh * (if (q.options.size > 4) 0.36f else 0.42f)
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                    if (hasStim) Box(Modifier.heightIn(max = stimH), contentAlignment = Alignment.Center) { StimView(q.stim, lang, c, photos, bw, stimH, g) }
                    if (q.spoken == null) OptionGrid(c, photos, q, lang, e, !locked, bw, (bh - stimH - (if (hasStim) 10.dp else 0.dp)).coerceAtLeast(60.dp)) { i ->
                        if (e.answer(i) == Tap.MISS) sayAnswer(c, q, lang); save(); tick++ }
                }
            }
            // the bar at the bottom: always on screen, never below the fold
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (q.spoken != null) {
                    // production tier: say it, then rate it (self or carer); the model is shown only on request. Held until rated.
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (showModel) FitText(withSpoken(q.spoken, lang), 28f, 18f, Modifier.weight(1f).heightIn(max = 96.dp))
                        else Text(if (lang == Lang.YUE) "講出嚟" else "Say it out loud", fontSize = 24.sp, modifier = Modifier.weight(1f))
                        if (!showModel) BigButton(c.uiText("showme", lang), "👁️", soft = true, compact = true) { showModel = true; c.audio.play(null, q.spoken.of(lang), lang) }
                    }
                    RateRow(c, lang) { r -> e.rate(r, rater); save(); tick++ }
                } else when {
                    e.answeredRight -> {
                        Praise(c, lang, q)
                        q.more?.let { m ->
                            // generative naming: say more members; a tap counts each one (self or carer)
                            Text(m.ask.of(lang), fontSize = 22.sp, textAlign = TextAlign.Center)
                            if (showModel) FitText(m.model.of(lang), 22f, 16f, Modifier.fillMaxWidth().heightIn(max = 72.dp))
                            HandRow(10.dp) {
                                BigButton("+1", modifier = Modifier.weight(1f)) { moreCount++; tick++ }
                                Text("$moreCount", fontSize = 34.sp, modifier = Modifier.align(Alignment.CenterVertically))
                                if (!showModel) BigButton(c.uiText("showme", lang), "👁️", soft = true, compact = true, modifier = Modifier.weight(1f)) { showModel = true; c.audio.play(null, m.model.of(lang), lang) }
                            }
                            BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth()) { e.named(moreCount, rater); e.next(); save(); tick++ }
                        }
                        if (q.askWhy) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (showModel) q.why?.let { FitText(it.of(lang), 22f, 16f, Modifier.weight(1f).heightIn(max = 96.dp)) }
                                else Text(if (lang == Lang.YUE) "講吓點解" else "Say why", fontSize = 26.sp, modifier = Modifier.weight(1f))
                                if (!showModel) BigButton(c.uiText("showme", lang), "👁️", soft = true, compact = true) { showModel = true; q.why?.let { c.audio.play(null, it.of(lang), lang) } }
                            }
                            // any sound reason counts; the rating is the person's or the carer's judgement, never scored
                            RateRow(c, lang) { r -> e.finishRated(r, rater); save(); tick++ }
                        }
                    }
                    e.reveal != null -> {
                        // the exact difference for the option tapped by mistake, then the reason, never "wrong"
                        val note = listOfNotNull(e.lastWrong?.let { q.notes.getOrNull(it) }?.of(lang), q.why?.of(lang)).joinToString("\n")
                        if (note.isNotEmpty()) FitText(note, 22f, 16f, Modifier.fillMaxWidth().heightIn(max = 110.dp))
                        BigButton(c.uiText("next", lang), modifier = Modifier.fillMaxWidth()) { e.next(); save(); tick++ }
                    }
                    else -> {
                        e.clue?.let { Text(it.of(lang), fontSize = 24.sp, textAlign = TextAlign.Center) }
                        // Together mode: a quiet line telling the carer what the next hint does and to wait first
                        if (c.store.carerPresent) e.ladder.getOrNull(e.hintStep)?.let { h ->
                            Surface(color = Pal.ClaySoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(coachFor(h, lang), fontSize = 16.sp, color = CarerInk, modifier = Modifier.padding(10.dp))
                            }
                        }
                        if (e.hintStep < e.ladder.size) BigButton(c.uiText("hint", lang), "💡", soft = !nudge, modifier = Modifier.fillMaxWidth()) {
                            when (e.hint()?.kind) { HintKind.REPLAY -> c.audio.play(null, q.say.of(lang), lang); HintKind.ANSWER -> sayAnswer(c, q, lang); else -> {} }
                            save(); tick++ }
                    }
                }
            }
        }
    }
}

/** Coaching for the carer (Together mode): what the next hint step does, in the person's language. Wait about 10 to 15 seconds before giving any. */
private fun coachFor(h: Hint, lang: Lang): String = if (lang == Lang.YUE) "照顧者：先等10至15秒。下一個提示：" + when (h.kind) {
    HintKind.REPLAY -> "慢慢再讀一次問題。"
    HintKind.CLUE -> "講出畫面上嘅提示（「" + (h.text?.yue ?: "") + "」）。"
    HintKind.COUNT -> "講佢知要揀幾多個。"
    HintKind.FEWER -> "拎走啲錯嘅選擇。"
    HintKind.SHOW_ONE -> "指出其中一個啱嘅。"
    HintKind.HIGHLIGHT -> "指住啱嘅位置；差唔多講咗答案。"
    HintKind.ANSWER -> "話佢知答案，一齊講一次（算係有幫手）。"
} else "Carer: wait 10 to 15 seconds first. Next hint: " + when (h.kind) {
    HintKind.REPLAY -> "read the question again, slowly."
    HintKind.CLUE -> "give the clue on screen (\"" + (h.text?.en ?: "") + "\")."
    HintKind.COUNT -> "say how many to find."
    HintKind.FEWER -> "take away some wrong choices."
    HintKind.SHOW_ONE -> "point to one right answer."
    HintKind.HIGHLIGHT -> "point to the right area; this nearly gives it away."
    HintKind.ANSWER -> "show the answer and say it together (counts as helped)."
}

/** Self or carer rating of something said out loud. Logged as a rating; "not yet" also eases the level. */
@Composable private fun RateRow(c: Ctx, lang: Lang, onRate: (String) -> Unit) {
    // "I got it" chimes like any right answer; "Nearly" the softer tone; "Not yet" is silent
    RatingButtons(listOf(RateOption(c.uiText("self.got", lang), primary = true) { c.cheer(lang); onRate("GOT") }, RateOption(c.uiText("self.near", lang)) { c.cheer(lang, near = true); onRate("NEAR") }, RateOption(c.uiText("self.not", lang)) { onRate("NOT") }))
}

/** A short calm acknowledgement after a rating (a check and "Thank you"), in place of the buttons, so a tap never seems to do nothing. */
@Composable private fun Noted(c: Ctx, lang: Lang) {
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        CalmCheck(48.dp); Spacer(Modifier.width(12.dp)); Text(c.uiText("noted", lang), fontSize = 28.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable private fun OptionGrid(c: Ctx, photos: Boolean, q: PickQ, lang: Lang, e: PickEngine, enabled: Boolean, maxW: Dp, maxH: Dp, onTap: (Int) -> Unit) {
    // revealed answer: gold plus a tick and a 3 dp ink outline (never colour alone); lit by a hint: outline; done: soft blue plus a tick
    fun bg(i: Int): Color = when { e.reveal?.contains(i) == true -> Gold; i in e.done -> BlueSoft; i in e.lit -> Gold.copy(alpha = 0.45f); else -> Color.White }
    fun check(i: Int) = e.reveal?.contains(i) == true || i in e.done
    fun mark(i: Int) = i in e.lit
    val acc = LocalAccess.current
    val shown = q.options.withIndex().filter { it.index !in e.hidden }
    if (q.options.all { it.glyph.isEmpty() }) {
        // word chips: one column up to four, two columns beyond (or when one column would not fit), so nothing scrolls sideways
        val min = 60.dp
        val perRow = if (shown.size > 4 || (min + 10.dp) * shown.size > maxH) 2 else 1
        val rows = shown.chunked(perRow)
        val h = ((maxH - 10.dp * (rows.size - 1)) / rows.size).coerceIn(min, (76f * acc.tileScale).dp.coerceAtLeast(min) * 1.3f)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { row -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { (i, o) ->
                Surface(onClick = { if (TapGuard.ok()) onTap(i) }, enabled = enabled, shape = RoundedCornerShape(22.dp),
                    border = androidx.compose.foundation.BorderStroke(if (check(i) || mark(i)) 3.dp else 1.5.dp, if (check(i) || mark(i)) Pal.Ink else Pal.Line), color = bg(i), modifier = Modifier.weight(1f).height(h)) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FitText(o.label(lang), 26f, 16f, Modifier.weight(1f).fillMaxHeight(), align = TextAlign.Start)
                        if (check(i)) LineIcon("✓", 26.dp, Pal.Ink, 2.4f)
                    }
                }
            }; if (row.size < perRow) Spacer(Modifier.weight(1f)) } }
        }
        return
    }
    val n = q.options.size
    val per = if (n <= 4) 2 else 3
    val rows = (n + per - 1) / per
    val size = minOf(((if (n <= 2) 172f else if (per == 2) 150f else 112f) * acc.tileScale).dp, (maxW - 12.dp * (per - 1)) / per, (maxH - 12.dp * (rows - 1)) / rows).coerceAtLeast(48.dp)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        q.options.withIndex().toList().chunked(per).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (i, o) -> if (i in e.hidden) Spacer(Modifier.size(size)) else CellTile(o, lang, size, q.labels && !acc.audioOnly, bg(i), { onTap(i) }, enabled, c, photos, q.game, mark = mark(i), check = check(i)) }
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
    val audioOnly = LocalAccess.current.audioOnly
    LaunchedEffect(q) { c.audio.play(null, q.title.of(lang), lang) }
    key(tick) {
        // when it is done: the steps or the sentence read out in order (not the title again)
        if (e.complete) LaunchedEffect(Unit) { c.audio.play(null, q.say.of(lang), lang); delay(2600); e.next(); save(); hint = null; tick++ }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.total)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (q.pictures) Text(q.hero, fontSize = with(LocalDensity.current) { 44.dp.toSp() })
                FitText(q.title.of(lang), 26f, 18f, Modifier.weight(1f).heightIn(max = 90.dp))
                SpeakButton(c, lang, "", Modifier, compact = true) { c.audio.play(null, q.title.of(lang), lang) }
            }
            Surface(color = Sand, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().height(80.dp)) {
                val shown = e.placed.map { q.tokens[it] }
                val text = if (shown.isEmpty()) "○ ".repeat(q.tokens.size.coerceAtMost(6))
                else shown.joinToString(if (g == Game.STEPS) "  ›  " else if (lang == Lang.YUE) "" else " ") { if (q.pictures) Content.safeGlyph(it.glyph).ifEmpty { it.label(lang) } else it.label(lang) }
                FitText(text, 34f, 16f, Modifier.padding(10.dp))
            }
            if (e.complete) Praise(c, lang, q)
            else {
                // columns so that no more than three rows are needed (nothing scrolls, tiles stay big)
                val n = e.tiles.size
                val per = if (g == Game.STEPS) (if (n > 4) 2 else 1) else (if (n > 6) 3 else 2)
                val rows = e.tiles.withIndex().toList().chunked(per)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val h = ((maxHeight - 10.dp * (rows.size - 1)) / rows.size).coerceIn(52.dp, (76f * LocalAccess.current.tileScale).dp.coerceAtLeast(52.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows.forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                row.forEach { (pos, tok) ->
                                    val used = tok in e.placed
                                    val cell = q.tokens[tok]
                                    Surface(
                                        onClick = { if (TapGuard.ok()) { if (e.tap(pos)) hint = null; save(); tick++ } }, enabled = !used,
                                        shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(if (hint == pos) 3.dp else 1.5.dp, if (hint == pos) Pal.Ink else Pal.Line),
                                        color = if (hint == pos) Gold else if (used) Sand else Pal.Card,
                                        modifier = Modifier.weight(1f).height(h),
                                    ) {
                                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            if (q.pictures && cell.glyph.isNotEmpty()) Glyph(cell.glyph, (h * 0.55f).coerceAtMost(40.dp))
                                            if (!audioOnly || cell.glyph.isEmpty() || !q.pictures) FitText(cell.label(lang), if (g == Game.STEPS) 22f else 28f, 16f, Modifier.weight(1f).fillMaxHeight(), align = TextAlign.Start)
                                        }
                                    }
                                }
                                if (row.size < per) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                // a tile that does not fit just springs back, with a gentle word
                if (e.slipped) Text(if (lang == Lang.YUE) "試吓第二個" else "Try another one", fontSize = 22.sp)
                HandRow(10.dp) {
                    BigButton(c.uiText("undo", lang), "↩️", Modifier.weight(1f), soft = true, compact = true) { e.undo(); tick++ }
                    BigButton(c.uiText("hint", lang), "💡", Modifier.weight(1f), soft = true, compact = true) { hint = e.hint(); tick++ }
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
    val title = if (peeking) (if (lang == Lang.YUE) "記住佢哋" else "Remember them") else (if (lang == Lang.YUE) "搵一對" else "Find the pairs")
    LaunchedEffect(e.asked) { if (e.peekFirst) { delay(2500); peekDone = e.asked } }
    LaunchedEffect(e.asked, peeking) { c.audio.play(null, title, lang) }
    key(tick) {
        if (e.needsTurnBack) LaunchedEffect(Unit) { delay(1200); e.turnBack(); tick++ }
        if (e.roundComplete) LaunchedEffect(Unit) { delay(1600); e.nextRound(); save(); tick++ }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.rounds)
            Text(title, fontSize = 28.sp)
            // cards sized to the space left (width and height), so twelve pairs fit without clipping
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val cols = e.cols; val rows = (e.cards.size + cols - 1) / cols
                val w = minOf((maxWidth - 10.dp * (cols - 1)) / cols, (maxHeight - 10.dp * (rows - 1)) / rows, 104.dp)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    e.cards.withIndex().toList().chunked(cols).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { (i, cell) ->
                                val up = peeking || i in e.faceUp || i in e.matched
                                val done = i in e.matched
                                Surface(
                                    onClick = { if (TapGuard.ok() && !peeking) { val f = e.flip(i); if (f != PairsEngine.Flip.IGNORED) c.audio.play(null, cell.label(lang), lang); if (f == PairsEngine.Flip.MATCH) c.cheer(lang); tick++ } }, enabled = !up && !e.roundComplete,
                                    shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(if (done) 3.dp else 1.5.dp, if (done) Pal.Ink else Pal.Line),
                                    color = if (done) BlueSoft else if (up) Color.White else Blue, contentColor = if (done || up) Pal.Ink else Color.White, modifier = Modifier.size(w),
                                ) { Box(contentAlignment = Alignment.Center) {
                                    if (up && photos) Pic(c, Content.pictureId(cell.key), w - 8.dp, fallback = Content.safeGlyph(cell.glyph))
                                    else if (up) Glyph(cell.glyph, w * 0.6f)
                                    else LineIcon("❓", w * 0.45f, Pal.Card, 2.2f)
                                } }
                            }
                        }
                    }
                }
            }
            if (e.roundComplete) Praise(c, lang, e to e.asked, chime = false)   // each pair found already chimed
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
    val prompt = if (lang == Lang.YUE) "搵晒呢啲：" else "Find all of these:"
    LaunchedEffect(e.asked) { c.audio.play(null, prompt, lang) }
    key(tick) {
        if (e.roundComplete) LaunchedEffect(Unit) { delay(1600); e.nextRound(); save(); tick++ }
        Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            // the prompt wraps on its own; the picture and the count keep their place
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FitText(prompt, 22f, 16f, Modifier.weight(1f).heightIn(max = 64.dp), align = TextAlign.Start)
                Glyph(e.targetGlyph, 44.dp)
                Text("${e.found.size}/${e.targetCount}", fontSize = 22.sp)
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
                                    val hit = i in e.found
                                    Surface(onClick = { if (TapGuard.ok()) { e.tap(i); save(); tick++ } }, shape = RoundedCornerShape(14.dp),
                                        border = androidx.compose.foundation.BorderStroke(if (hit) 3.dp else 1.5.dp, if (hit) Pal.Ink else Pal.Line), color = if (hit) BlueSoft else Pal.Card, modifier = Modifier.size(w)) {
                                        Box(contentAlignment = Alignment.Center) { Glyph(gl, w * 0.62f) }
                                    }
                                }
                            }
                        }
                    } }
                }
            }
            if (e.roundComplete) Praise(c, lang, e to e.asked)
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
    val watch = if (lang == Lang.YUE) "睇住" else "Watch"; val yourTurn = if (lang == Lang.YUE) "輪到你" else "Your turn"
    // play the pattern whenever a round starts (keyed on the round, so an equal pattern still plays) or after a first slip; said out loud too
    LaunchedEffect(e.round, replay) {
        showing = true; c.audio.play(null, watch, lang); delay(900)
        e.pattern.forEach { lit = it; delay(750); lit = -1; delay(250) }
        showing = false; c.audio.play(null, yourTurn, lang)
    }
    key(tick) {
        if (e.complete) LaunchedEffect(Unit) { delay(1400); e.next(); save(); tick++ }
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.rounds)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LineIcon(if (showing) "👁" else "👆", 34.dp, Pal.Ink)
                Text(if (showing) watch else yourTurn, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val n = e.cols
                val w = minOf((maxWidth - 12.dp * (n - 1)) / n, (maxHeight - 12.dp * (n - 1)) / n, 130.dp)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    (0 until e.cells).chunked(n).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { i ->
                                // the lit square: gold plus a thick ink outline and a dot, so colour is never the only cue
                                Surface(
                                    onClick = { if (TapGuard.ok() && !showing) { val t = e.tap(i); save(); if (t == Tap.MISS) replay++; tick++ } }, enabled = !showing && !e.complete,
                                    shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(if (lit == i) 5.dp else 1.5.dp, if (lit == i) Pal.Ink else Pal.Line),
                                    color = if (lit == i) Gold else BlueSoft, modifier = Modifier.size(w),
                                ) { if (lit == i) Box(contentAlignment = Alignment.Center) { Box(Modifier.size(w * 0.3f).clip(androidx.compose.foundation.shape.CircleShape).background(Pal.Ink)) } }
                            }
                        }
                    }
                }
            }
            if (e.complete) Praise(c, lang, e to e.asked) else if (e.retry && !showing) Text(c.uiText("together", lang), fontSize = 24.sp)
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
    val sc = e.scenes
    val h = e.hints
    // the rating is acknowledged over the scene just rated for about a second, then the next scene comes
    var noted by remember { mutableStateOf<DescribeEngine.Rating?>(null) }
    LaunchedEffect(noted) { noted?.let { r -> delay(900); e.rate(r); save(); noted = null; tick++ } }
    // the instruction is said when a scene appears; each prompt once, when the hint asks for it (not again on every tap)
    LaunchedEffect(sc) { c.audio.play(null, e.instruction.of(lang), lang) }
    LaunchedEffect(sc, h) { e.prompts.take(h).lastOrNull()?.let { c.audio.play(null, it.of(lang), lang) } }
    key(tick) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, e.total)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FitText(e.instruction.of(lang), 28f, 18f, Modifier.weight(1f).heightIn(max = 80.dp))
                SpeakButton(c, lang, "", Modifier, compact = true) { c.audio.play(null, e.instruction.of(lang), lang) }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val tile = minOf(96.dp, (maxWidth - 16.dp) / 3, (maxHeight - 8.dp * (sc.size - 1)) / sc.size.coerceAtLeast(1))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    sc.forEach { s -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.strip.forEach { CellTile(it, lang, tile, false, c = c) } } }
                }
            }
            // feature prompts first (questions only), then the words, then the model sentence
            e.prompts.take(h).lastOrNull()?.let { q -> FitText(q.of(lang), 28f, 20f, Modifier.fillMaxWidth(), color = Pal.Ink, maxLines = 2) }
            if (e.reveals >= 1) {
                // every person and every thing, scene by scene
                val words = sc.joinToString(if (lang == Lang.YUE) "；" else "; ") { s -> (if (lang == Lang.YUE) s.who.yue else "the ${s.who.en}") + "  " + s.obj.label(lang) + "  " + s.place.label(lang) }
                FitText(words, 24f, 16f, Modifier.fillMaxWidth().heightIn(max = 90.dp))
            }
            if (e.reveals >= 2) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FitText(e.sentence.of(lang), 26f, 16f, Modifier.weight(1f).heightIn(max = 110.dp))
                SpeakButton(c, lang, "", Modifier, compact = true) { c.audio.play(null, e.sentence.of(lang), lang) }
            }
            if (c.store.carerPresent && h < e.maxHints) Text(if (lang == Lang.YUE) "照顧者：先等10至15秒，再㩒提示睇下一條問題。先問問題，之後先畀字。" else "Carer: wait 10 to 15 seconds, then tap Hint for the next question. Questions first, words only after.",
                fontSize = 16.sp, color = CarerInk, textAlign = TextAlign.Center)
            if (noted != null) Noted(c, lang)
            else {
                if (h < e.maxHints) BigButton(c.uiText("hint", lang), "💡", soft = true, compact = true, modifier = Modifier.fillMaxWidth()) { e.hint(); tick++ }
                RatingButtons(listOf(
                    RateOption(c.uiText("self.got", lang), primary = true) { noted = DescribeEngine.Rating.GOT_IT },
                    RateOption(c.uiText("self.near", lang)) { noted = DescribeEngine.Rating.NEARLY },
                    RateOption(c.uiText("self.not", lang)) { noted = DescribeEngine.Rating.NOT_YET }))
            }
        }
    }
}

// ---------------------------------------------------------------- content stores

/**
 * The content pack's language tables (sentences, questions, role-plays, passages, links), read once from assets/pack.json, with the word network.
 * Loading is synchronised (the hub loads it on an IO thread; the maps screen may ask from another), so it is parsed once; null if it cannot be read,
 * and the games fall back to their own generated content.
 */
object PackStore {
    @Volatile private var cache: PackContent? = null
    @Volatile private var tried = false
    private val lock = Any()
    fun get(ctx: Context): PackContent? {
        if (tried) return cache
        synchronized(lock) {
            if (!tried) {
                cache = runCatching {
                    PackContent.parse(ctx.assets.open("pack.json").bufferedReader().use { it.readText() }).also { pc ->
                        pc.network = runCatching { WordNetwork.parse(ctx.assets.open("network.tsv").bufferedReader().use { it.readText() }) }.getOrNull()   // optional: without it the games use the 220 hand links
                    }
                }.getOrNull()
                tried = true
            }
            return cache
        }
    }
}

/** Jyutping for a word being written: the bank's own when it is the spoken word, otherwise the written form's (WrittenJyutping, then a per-character guess). */
private fun writeJyutping(c: Ctx, id: String, text: String): String? =
    if (text == c.wordOf(id, Lang.YUE)) c.jyutpingOf(id) else WrittenJyutping.of(text) ?: c.suggestJyutping(text).ifBlank { null }

/** Stroke outlines for Traditional Chinese, read once from assets/strokes.txt (Make Me a Hanzi, Arphic Public License; see docs/writing.md). */
object GlyphStore {
    @Volatile private var cache: Map<String, GlyphData>? = null
    fun hanzi(ctx: Context): Map<String, GlyphData> = cache ?: synchronized(this) { cache ?: runCatching { Strokes.parse(ctx.assets.open("strokes.txt").bufferedReader().use { it.readText() }) }.getOrDefault(emptyMap()).also { cache = it } }
}

// ---------------------------------------------------------------- writing

private fun writeItems(c: Ctx, lang: Lang): List<WriteItem> = c.practiceIds().mapNotNull { id ->
    val b = c.bank.find(id) ?: return@mapNotNull null
    // Written Cantonese keeps the bank's written form (雪櫃 → 冰箱 where given); Standard Written Chinese converts the rest too (瞓覺 → 睡覺).
    if (lang == Lang.YUE) WriteItem(id, b.written.ifEmpty { Written.show(b.yue) }) else srh.core.Gloss.strip(b.english).takeIf { w -> w.isNotEmpty() && w.all { it in 'a'..'z' || it in 'A'..'Z' } }?.let { WriteItem(id, it) }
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
    var held by remember { mutableStateOf<GlyphData?>(null) }   // a finished character stays on screen a moment before the next one
    var boxPx by remember { mutableIntStateOf(1) }
    val pts = remember { mutableStateListOf<Offset>() }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    if (e.noWords) { NothingYet(c, lang, "未有字可以寫。照顧者可以喺字庫揀啲字。", "There are no words to write yet. The carer can choose words in the word library.", onExit); return }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    val q = e.current()!!
    // the word is said in the language being written (Chinese characters are read in Cantonese, letters in English). Writing a written
    // word is a reading task: under 書面語 the word written (睡覺) is read as written, not as the spoken 瞓覺.
    fun sayWord() = c.say(q.item.concept, script, reading = true)
    // copy and recall: after writing from memory, say the word (rated, never scored as accuracy)
    if (e.sayPending) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, total)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Pic(c, q.item.concept, minOf(220.dp, maxHeight, maxWidth)) }
            Text(if (lang == Lang.YUE) "而家講出嚟" else "Now say it", fontSize = 30.sp, textAlign = TextAlign.Center)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(q.item.text, fontSize = 40.sp)
                SpeakButton(c, lang, "", Modifier, compact = true) { sayWord() }
            }
            val rater = if (c.store.carerPresent) "carer" else "self"
            RatingButtons(listOf(
                RateOption(c.uiText("self.got", lang), primary = true) { e.sayRated("GOT_IT", rater); save(); tick++ },
                RateOption(c.uiText("self.near", lang)) { e.sayRated("NEARLY", rater); save(); tick++ },
                RateOption(c.uiText("self.not", lang)) { e.sayRated("NOT_YET", rater); save(); tick++ }))
        }
        return
    }
    val g = e.glyph!!
    val shownGlyph = held ?: g
    val paths = remember(shownGlyph.ch, script) { shownGlyph.paths.map { d -> PathParser().parsePathString(d).toPath() } }
    fun submit(list: List<Pt>) {
        val before = e.glyph
        val r = e.submit(list); pts.clear()
        when (r) {
            Write.HELPED -> { flash = e.drawn.lastOrNull() ?: -1 }
            Write.CHAR_DONE -> { held = before }
            Write.WORD_DONE -> { sayWord() }
            else -> {}
        }
        save(); tick++
    }
    // the word is said when it first appears; the CART copies of the same word do not say it again (it was just said when the copy was finished)
    LaunchedEffect(q) { if (!(cart && e.cartStep in 1..3)) sayWord() }
    LaunchedEffect(held) { if (held != null) { delay(700); held = null } }
    key(tick, q) {
        if (flash >= 0) LaunchedEffect(flash, tick) { delay(700); flash = -1 }
        if (showModel) LaunchedEffect(showModel) { delay(2200); showModel = false }
        if (e.wordComplete) LaunchedEffect(Unit) { delay(1600); e.next(); save(); tick++ }
        val listening = !e.wordComplete && held == null
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.asked, total)
            if (cart) Text(if (e.cartStep < 3) (if (lang == Lang.YUE) "抄 ${e.cartStep + 1}/3" else "Copy ${e.cartStep + 1} of 3") else (if (lang == Lang.YUE) "唔睇住寫" else "Now from memory"), fontSize = 22.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pic(c, q.item.concept, 96.dp)
                Column {
                    // the Jyutping of what is being written: the written form's own reading under 書面語 (睡覺 seoi6 gaau3, not 瞓覺 fan3 gaau3)
                    val hint = if (script == Lang.YUE && q.mode != WriteMode.RECALL) writeJyutping(c, q.item.concept, q.item.text) else if (q.mode != WriteMode.RECALL) q.item.text else null
                    if (hint != null) Text(hint, fontSize = 26.sp) else Text("○".repeat(q.glyphs.size - e.charIndex), fontSize = 26.sp)
                    SpeakButton(c, lang, c.uiText("listen", lang), Modifier, compact = true) { sayWord() }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight, 380.dp)
                Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.size(side)) {
                    // input is switched off while a finished character is shown and once the word is done (a stray tap used to crash)
                    val input = if (!listening) Modifier else Modifier
                        .pointerInput(tick) { detectTapGestures { o -> submit(listOf(Pt(o.x.toDouble() / boxPx, o.y.toDouble() / boxPx))) } }
                        .pointerInput(tick) {
                            detectDragGestures(
                                onDragStart = { o -> pts.clear(); pts.add(o) },
                                onDrag = { ch, _ -> pts.add(ch.position) },
                                onDragEnd = { submit(pts.map { Pt(it.x.toDouble() / boxPx, it.y.toDouble() / boxPx) }) },
                                onDragCancel = { pts.clear() },
                            )
                        }
                    Canvas(Modifier.fillMaxSize().onSizeChanged { boxPx = it.width.coerceAtLeast(1) }.then(input)) {
                        val w = size.minDimension
                        drawLine(Sand, Offset(w / 2, 0f), Offset(w / 2, w), 2f); drawLine(Sand, Offset(0f, w / 2), Offset(w, w / 2), 2f)
                        val h0 = held
                        if (h0 != null) { drawGlyph(h0, paths, h0.medians.indices.toList(), Ink, 1f); return@Canvas }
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
            if (e.wordComplete) Praise(c, lang, q)
            else if (q.mode == WriteMode.RECALL) BigButton(c.uiText("showme", lang), "👁️", soft = true, compact = true) { e.hint(); showModel = true; tick++ }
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
        Text("Switch off any game that is not suitable. Levels adapt by themselves and are remembered per game. These are practice tasks; do not expect them to improve daily-life ability unless they resemble what the person needs to do.", fontSize = 16.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Money in:", fontSize = 16.sp)
            Currency.values().forEach { k ->
                if (k == cur) Button(onClick = {}) { Text(k.name) } else OutlinedButton(onClick = { cur = k; gs.currency = k }) { Text(k.name) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Bold left-edge bar in Find them (left-side neglect)", fontSize = 16.sp, modifier = Modifier.weight(1f))
            Switch(checked = cue, onCheckedChange = { cue = it; gs.leftCue = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Gentle mode: two choices only (for severe difficulty)", fontSize = 16.sp, modifier = Modifier.weight(1f))
            Switch(checked = gentle, onCheckedChange = { gentle = it; gs.gentle = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("Word-meaning activities in Cantonese: allow wording not yet checked by a native speaker (Tell me about it, Which words fit, Which word, What belongs, Which go together, Who does what, Missing letter)", fontSize = 16.sp, modifier = Modifier.weight(1f))
            Switch(checked = unchecked, onCheckedChange = { unchecked = it; gs.allowUncheckedYue = it })
        }
        FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Hints:", fontSize = 16.sp, modifier = Modifier.align(Alignment.CenterVertically))
            listOf("AUTO" to "Build up (language), fade (memory)", "LEAST" to "Always build up", "MOST" to "Always start helped").forEach { (k, label) ->
                if (k == hm) Button(onClick = {}) { Text(label, fontSize = 16.sp) } else OutlinedButton(onClick = { hm = k; gs.hintMode = k }) { Text(label, fontSize = 16.sp) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Wait before the Hint button is shown more strongly: ${hd}s", fontSize = 16.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { if (hd > 5) { hd -= 5; gs.hintDelaySec = hd } }) { Text("−", fontSize = 20.sp) }
            TextButton(onClick = { if (hd < 60) { hd += 5; gs.hintDelaySec = hd } }) { Text("+", fontSize = 20.sp) }
        }
        Text("Levels go up only on answers given without hints. A spoken answer (Say it, Say why, Name more) is rated by you or the person and kept apart from right/wrong.", fontSize = 16.sp)
        FlowRow(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Writing in:", fontSize = 16.sp, modifier = Modifier.align(Alignment.CenterVertically))
            listOf("AUTO" to "Patient's", "YUE" to "Chinese", "EN" to "English").forEach { (k, label) ->
                if (k == wl) Button(onClick = {}) { Text(label, fontSize = 16.sp) } else OutlinedButton(onClick = { wl = k; gs.writeLang = k }) { Text(label, fontSize = 16.sp) }
            }
        }
        HorizontalDivider()
        Section.values().forEach { sec ->
            Text(sec.title.en, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Game.values().filter { it.section == sec }.forEach { g ->
                val s = summary[g]
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LineIcon(gameIcon(g), 22.dp, Pal.TealDeep)
                            Text(g.title.en, fontSize = 16.sp)
                        }
                        if (s != null && s.questions > 0) Text("Level ${s.level}/${g.maxLevel} · ${s.sessions} sessions · ${s.recentPercent}% · ${s.note}" + (if (s.leftSec != null && s.rightSec != null) " · L %.1fs R %.1fs".format(s.leftSec, s.rightSec) else ""), fontSize = 16.sp)
                        else Text("Not played yet", fontSize = 16.sp)
                    }
                    val lv = (summary[g]?.level ?: 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { if (lv > 1) { c.store.append(listOf(levelEvent(c, g, lv - 1))); ver++ } }) { Text("−", fontSize = 20.sp) }
                        Text("L$lv", fontSize = 16.sp)
                        TextButton(onClick = { if (lv < g.maxLevel) { c.store.append(listOf(levelEvent(c, g, lv + 1))); ver++ } }) { Text("+", fontSize = 20.sp) }
                    }
                    Switch(checked = g !in off, onCheckedChange = { on -> off = if (on) off - g else off + g; gs.disabled = off })
                }
            }
        }
    }
}

// ---------------------------------------------------------------- PACE (Together only)

/** Get it across: the sender sees a hidden picture and gets it across any way they can; the other guesses. Rates the message, not the word. One screen, no scrolling. */
@Composable fun PaceScreen(c: Ctx, lang: Lang, onExit: () -> Unit, total: Int = 8) {
    val e = remember { PaceEngine(lang, c.practiceIds(), total, seed(), { c.now() }, UUID.randomUUID().toString()) }
    var tick by remember { mutableIntStateOf(0) }
    var ways by remember { mutableStateOf(setOf<PaceEngine.Way>()) }
    var rating by remember { mutableStateOf(false) }
    fun save() = c.store.append(e.drainLog())
    val leave = { e.stop(); e.close(); save(); onExit() }
    BackHandler { leave() }
    val yue = lang == Lang.YUE
    if (e.turn == 0 && e.card == null) { NothingYet(c, lang, "未有圖可以用。照顧者可以喺字庫揀啲字。", "There are no pictures to use yet. The carer can choose words in the word library.", onExit); return }
    if (e.finished) { LaunchedEffect(Unit) { e.close(); save() }; DoneScreen(c, lang, onExit); return }
    val card = e.card!!
    val person = e.sender == PaceEngine.Who.PERSON
    key(tick) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopBar(c.uiText("stop", lang), leave, c.uiText("tired", lang), leave)
            Dots(e.turn, e.total)
            Text(if (person) (if (yue) "到你：唔好畀人睇到" else "Your turn: keep it hidden") else (if (yue) "到照顧者：佢做，你估" else "Carer's turn: they show it, you guess"), fontSize = 26.sp, textAlign = TextAlign.Center)
            if (!e.revealed) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Surface(shape = RoundedCornerShape(26.dp), color = Pal.ClaySoft, modifier = Modifier.size(minOf(160.dp, maxHeight, maxWidth))) { Box(contentAlignment = Alignment.Center) { LineIcon("❓", 56.dp, Pal.Ink) } }
                }
                Text(if (person) (if (yue) "照顧者：佢睇嗰陣望第二邊。佢可以講、做手勢、畫、寫或者指；你大聲估，問佢係唔係。" else "Carer: look away while they look. They get it across any way: say, gesture, draw, write or point. Guess out loud; ask yes/no questions.")
                    else (if (yue) "照顧者：拎住部電話，唔好畀佢睇到張圖。除咗講，仲要用手勢、畫或者寫，等佢見到其他方法都得。" else "Carer: hold the phone and keep the picture hidden. Use more than speech (gesture, draw, write), so they see other ways work."),
                    fontSize = 16.sp, color = CarerInk, textAlign = TextAlign.Center)
                BigButton(if (yue) "睇張圖" else "Look at the picture", "👁️", modifier = Modifier.fillMaxWidth()) { e.reveal(); tick++ }
            } else if (!rating) {
                // the sender keeps the picture in view while getting it across
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Pic(c, card, minOf(220.dp, maxHeight, maxWidth)) }
                Text(if (yue) "用任何方法：講、手勢、畫、寫、指" else "Any way: say, gesture, draw, write, point", fontSize = 18.sp, textAlign = TextAlign.Center)
                BigButton(if (yue) "做完" else "We're done", "✓", modifier = Modifier.fillMaxWidth()) { rating = true; tick++ }
            } else {
                // then the two of them say how it went: which ways were used, and whether it got across
                Spacer(Modifier.weight(1f))
                // the ways used: a fixed 3 x 2 grid, labels in one language
                PaceEngine.Way.values().toList().chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { w ->
                            val label = when (w) {
                                PaceEngine.Way.SAID -> if (yue) "講" else "Said"; PaceEngine.Way.GESTURE -> if (yue) "手勢" else "Gesture"; PaceEngine.Way.DREW -> if (yue) "畫" else "Drew"
                                PaceEngine.Way.WROTE -> if (yue) "寫" else "Wrote"; PaceEngine.Way.POINTED -> if (yue) "指" else "Pointed"; PaceEngine.Way.DESCRIBED -> if (yue) "形容" else "Described"
                            }
                            val on = w in ways
                            Surface(onClick = { ways = if (on) ways - w else ways + w; tick++ }, shape = RoundedCornerShape(16.dp), color = if (on) BlueSoft else Pal.Card,
                                border = androidx.compose.foundation.BorderStroke(if (on) 3.dp else 1.5.dp, if (on) Pal.Ink else Pal.Line), modifier = Modifier.weight(1f).height(52.dp)) {
                                Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                    if (on) { LineIcon("✓", 20.dp, Pal.Ink, 2.4f); Spacer(Modifier.width(4.dp)) }
                                    FitText(label, 18f, 16f, Modifier.weight(1f, fill = false))
                                }
                            }
                        }
                    }
                }
                Text(if (yue) "佢明唔明？" else "Did it get across?", fontSize = 22.sp)
                // stacked, so long labels never wrap into each other
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(if (yue) "一次就得" else "First try", modifier = Modifier.fillMaxWidth(), compact = true) { e.done(PaceEngine.Outcome.FIRST_TRY, ways); ways = emptySet(); rating = false; save(); tick++ }
                    BigButton(if (yue) "問咗幾次先得" else "After questions", modifier = Modifier.fillMaxWidth(), soft = true, compact = true) { e.done(PaceEngine.Outcome.AFTER_QUESTIONS, ways); ways = emptySet(); rating = false; save(); tick++ }
                    BigButton(if (yue) "未得" else "Not yet", modifier = Modifier.fillMaxWidth(), soft = true, compact = true) { e.done(PaceEngine.Outcome.NOT_YET, ways); ways = emptySet(); rating = false; save(); tick++ }
                }
            }
        }
    }
}

/**
 * Text to show; the spoken Cantonese follows on its own line where it differs (Written.showsSpokenLine: Both always, 書面語
 * whenever the voice says the spoken word). [reading]: a story being read (a reading task).
 */
private fun withSpoken(t: T, lang: Lang, reading: Boolean = false): String = t.of(lang).let { shown ->
    if (lang == Lang.YUE && Written.showsSpokenLine(reading) && shown != t.yue) "$shown\n${t.yue}" else shown
}
