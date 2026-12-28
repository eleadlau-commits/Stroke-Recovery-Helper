package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.desk.LogLine
import srh.desk.NamingSession
import srh.desk.Rng
import srh.desk.Sort
import srh.desk.Timing
import kotlinx.coroutines.delay
import srh.desk.WordSearch

/** 找字遊戲: [WordSearch.ROUNDS] grids; the level moves by the share of words found without a hint. */
@Composable fun WordSearchScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    var plain by remember(round) { mutableStateOf(0) }
    var total by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    val words = remember { Sort.pool(app.bank, Pack::hasPicture).values.flatten() }
    val filler = remember { app.bank.words.flatMap { NamingSession.shownWord(it).toList() }.filter { it.code in 0x4E00..0x9FFF }.distinct() }
    val level = remember(round) { app.store.level("wordsearch", 1) }
    if (n >= WordSearch.ROUNDS) {
        LaunchedEffect(round) { app.store.setLevel("wordsearch", WordSearch.nextLevel(level, if (total == 0) 0.0 else plain.toDouble() / total)) }
        Done(app.store, "找字遊戲", "完成了，做得好！", again = { round++ }, back = back,
            harder = if (level < WordSearch.MAX_LEVEL) ({ app.store.setLevel("wordsearch", level + 1) }) else null)
        return
    }
    key(round, n) {
        val g = remember { WordSearch.make(level, words, filler, Rng(System.nanoTime())) }
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, WordSearch.ROUNDS)) {
            WordSearchBoard(app, g, back, next = { n++ }) { found, hinted, ms ->
                plain += found - hinted; total += g.words.size
                app.store.append(listOf(LogLine.of("type" to "desk_wordsearch", "at" to System.currentTimeMillis(), "session" to session,
                    "level" to g.level, "right" to (hinted == 0), "words" to g.words.size, "hinted" to hinted, "ms" to ms)))
            }
        }
    }
}

/**
 * The grid on the left with the orange line at its right edge, the words to find beside it with their pictures. He clicks the
 * characters of a word in order; the picked cells are outlined; a word found turns green in the grid and gets a tick in the list,
 * and is said. "提示" lights the first character of a word not yet found.
 */
@Composable internal fun WordSearchBoard(app: App, g: WordSearch.Grid, back: () -> Unit, next: () -> Unit, done: (Int, Int, Long) -> Unit) {
    var sel by remember { mutableStateOf(listOf<Int>()) }
    val found = remember { mutableStateListOf<String>() }
    val hinted = remember { mutableStateListOf<String>() }
    var hint by remember { mutableStateOf<Int?>(null) }
    val started = remember { System.currentTimeMillis() }
    val over = found.size == g.words.size
    // the timer (2026-12-28): his earlier boards at this level, the clock while he looks, and the comparison at the end
    val before = remember { Timing.earlier(app.store.records(), "desk_wordsearch", "wordsearch", g.level) }
    var elapsed by remember { mutableStateOf(0L) }
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(over) { while (!over) { elapsed = System.currentTimeMillis() - started; delay(1000) } }
    val say = "搵出呢${g.words.size}個詞語：" + g.words.joinToString("、") { it.item.yue } + "。" + if (WordSearch.downAllowed(g.level)) "詞語由左向右，或者由上向下。" else "詞語都係由左向右。"
    LaunchedEffect(Unit) { app.sound.say(say) }
    fun click(k: Int) {
        if (over) return
        sel = WordSearch.extend(sel, k, g.size); hint = null
        WordSearch.matched(g, sel, found.toSet())?.let { w ->
            found += w.text; sel = emptyList(); app.sound.chime(); app.sound.say(w.item.yue)
            if (found.size == g.words.size) {
                val ms = System.currentTimeMillis() - started; elapsed = ms
                done(found.size, hinted.size, ms)
                val (shown, said) = Timing.compare(ms, before); result = shown
                app.sound.say("全部都搵到喇！$said")
            }
        }
    }
    // centred and as large as the window allows (2026-12-26: "可否置中並變大螢幕"): the words to find on the left, the grid beside them
    val screen = LocalScreen.current
    val listW = 270.dp
    val cell = minOf((screen.width - 120.dp - listW - 40.dp) / g.size, (screen.height - 290.dp) / g.size, 170.dp) - 10.dp
    val fontSize = with(LocalDensity.current) { (cell * 0.56f).toSp() }
    val foundCells = g.words.filter { it.text in found }.flatMap { it.cells }.toSet()
    Frame(app.store, "找字遊戲", back, width = 1f) {
        Question("找出這些詞語。", sub = (if (WordSearch.downAllowed(g.level)) "詞語由左到右，或由上到下" else "詞語都是由左到右") + "　　時間：" + Timing.say(elapsed)) { app.sound.say(say) }
        result?.let { Spacer(Modifier.height(8.dp)); Note(it, 26.sp, bold = true) }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Top) {
            // the words to find, top to bottom
            Column(Modifier.width(listW)) {
                T("要找的詞語（共 ${g.words.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted); Spacer(Modifier.height(8.dp))
                for (w in g.words) {
                    val got = w.text in found
                    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Picture(w.item.id, 80.dp); Spacer(Modifier.width(12.dp))
                        T(w.text, 34.sp, FontWeight.Bold, if (got) Pal.good else Pal.ink)
                        if (got) { Spacer(Modifier.width(8.dp)); Check(Modifier.size(30.dp), Pal.good) }
                    }
                }
            }
            Spacer(Modifier.width(40.dp))
            Row(Modifier.height(IntrinsicSize.Min)) {
                Column {
                    for (r in 0 until g.size) Row {
                        for (c in 0 until g.size) {
                            val k = r * g.size + c
                            val bg = when { k in foundCells -> Pal.good; k in sel -> Pal.soft; else -> Pal.card }
                            Box(Modifier.padding(5.dp).size(cell).clip(RoundedCornerShape(12.dp)).background(bg)
                                .border(if (k in sel || k == hint) 5.dp else 1.dp, if (k == hint) Pal.anchor else if (k in sel) Pal.ink else Pal.hairline, RoundedCornerShape(12.dp))
                                .clickable(enabled = !over && k !in foundCells) { if (Click.ok()) click(k) }, contentAlignment = Alignment.Center) {
                                T("${g.chars[k]}", fontSize, FontWeight.Bold, if (k in foundCells) Color.White else Pal.ink)
                            }
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                // the orange line: the grid ends here
                Box(Modifier.width(6.dp).fillMaxHeight().background(Pal.anchor))
            }
        }
        Actions {
            if (over) { Act("下一題", primary = true) { next() }; KeyAction(Key.Spacebar) { next() } }
            else {
                if (sel.isNotEmpty()) Act("清除") { sel = emptyList() }
                Act("提示") {
                    g.words.firstOrNull { it.text !in found }?.let { w -> hint = w.cells.first(); if (w.text !in hinted) hinted += w.text; app.sound.say("${w.item.yue}，由橙色框嗰個字開始。") }
                }
                KeyAction(Key.Zero) { g.words.firstOrNull { it.text !in found }?.let { w -> hint = w.cells.first(); if (w.text !in hinted) hinted += w.text } }
            }
        }
    }
}
