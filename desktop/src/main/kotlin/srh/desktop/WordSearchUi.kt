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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.desk.LogLine
import srh.desk.NamingSession
import srh.desk.Rng
import srh.desk.Sort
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
    val say = "搵出呢${g.words.size}個詞語：" + g.words.joinToString("、") { it.item.yue } + "。" + if (WordSearch.downAllowed(g.level)) "詞語由左向右，或者由上向下。" else "詞語都係由左向右。"
    LaunchedEffect(Unit) { app.sound.say(say) }
    fun click(k: Int) {
        if (over) return
        sel = WordSearch.extend(sel, k, g.size); hint = null
        WordSearch.matched(g, sel, found.toSet())?.let { w ->
            found += w.text; sel = emptyList(); app.sound.chime(); app.sound.say(w.item.yue)
            if (found.size == g.words.size) { done(found.size, hinted.size, System.currentTimeMillis() - started); app.sound.say("全部都搵到喇！") }
        }
    }
    val cell = when (g.size) { 4 -> 92.dp; 5 -> 80.dp; else -> 70.dp }
    val foundCells = g.words.filter { it.text in found }.flatMap { it.cells }.toSet()
    Frame(app.store, "找字遊戲", back, width = maxOf(app.store.contentWidth, 0.72f)) {
        Question("找出下面的詞語。", sub = if (WordSearch.downAllowed(g.level)) "詞語由左到右，或由上到下" else "詞語都是由左到右") { app.sound.say(say) }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Top) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Column {
                    for (r in 0 until g.size) Row {
                        for (c in 0 until g.size) {
                            val k = r * g.size + c
                            val bg = when { k in foundCells -> Pal.good; k in sel -> Pal.soft; else -> Pal.card }
                            Box(Modifier.padding(5.dp).size(cell).clip(RoundedCornerShape(10.dp)).background(bg)
                                .border(if (k in sel || k == hint) 4.dp else 1.dp, if (k == hint) Pal.anchor else if (k in sel) Pal.ink else Pal.hairline, RoundedCornerShape(10.dp))
                                .clickable(enabled = !over && k !in foundCells) { if (Click.ok()) click(k) }, contentAlignment = Alignment.Center) {
                                T("${g.chars[k]}", if (g.size <= 4) 48.sp else 42.sp, FontWeight.Bold, if (k in foundCells) Color.White else Pal.ink)
                            }
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Box(Modifier.width(6.dp).fillMaxHeight().background(Pal.anchor))
            }
            Spacer(Modifier.width(28.dp))
            // the words to find, top to bottom
            Column {
                T("要找的詞語（共 ${g.words.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted); Spacer(Modifier.height(8.dp))
                for (w in g.words) {
                    val got = w.text in found
                    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Picture(w.item.id, 72.dp); Spacer(Modifier.width(12.dp))
                        T(w.text, 32.sp, FontWeight.Bold, if (got) Pal.good else Pal.ink)
                        if (got) { Spacer(Modifier.width(8.dp)); Check(Modifier.size(30.dp), Pal.good) }
                    }
                }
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
