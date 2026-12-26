package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.desk.Homework
import srh.desk.HomeworkItem
import srh.desk.Lessons
import srh.desk.NumKind
import srh.desk.Place
import srh.desk.Rec
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Today's homework, from the log (see Homework in core). */
fun homework(app: App): List<HomeworkItem> {
    val t = now(); val recs = app.store.records()
    val today = LocalDate.now()
    return Homework.plan(t, recs, { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() == today }, Lessons.all(t, clockStage(app)), weakKind(recs)) { l ->
        val k = l.kind
        k == null || l.level <= app.store.level("num." + k.name, 1)
    }
}

/**
 * His clock stage (the clock level). On 2026-12-26 the stages were rebuilt (one hand at a time, read in 字): an older level starts
 * again at stage 1. Later that day the short-hand-alone stage was dropped (a short hand with no long hand is not a real time), so
 * every stage moved down one: his level moves down with it and he keeps his place.
 */
fun clockStage(app: App): Int {
    if (app.store.int("clock.v2", 0) == 0) { app.store.setLevel("num.CLOCK", 1); app.store.set("clock.v2", "1"); app.store.set("clock.v3", "1") }
    if (app.store.int("clock.v3", 0) == 0) { app.store.setLevel("num.CLOCK", maxOf(1, app.store.level("num.CLOCK", 1) - 1)); app.store.set("clock.v3", "1") }
    return app.store.level("num.CLOCK", 1)
}

/** The number kind whose last 6 answers were less than half right (the worst), if any. */
fun weakKind(recs: List<Rec>): NumKind? = NumKind.values().mapNotNull { k ->
    val last = recs.filter { it.type == "desk_number" && it.kind == k.name && it.concept.isEmpty() }.takeLast(6)
    if (last.size < 6) null else (k to last.count { it.right })
}.filter { it.second < 3 }.minByOrNull { it.second }?.first

/**
 * Today's homework: one row per item, top to bottom, with how much is done; a finished row turns green with a tick. A row opens its
 * activity; coming back shows the new count. The list is made fresh each day.
 */
@Composable fun HomeworkScreen(app: App, open: (HomeworkItem) -> Unit, back: () -> Unit) {
    val items = remember { homework(app) }
    val left = items.count { !it.finished }
    LaunchedEffect(Unit) { app.sound.say(if (left == 0) "今日嘅功課全部做完喇，做得好！" else "今日有${srh.desk.Zh.num(items.size)}樣功課。由第一樣開始。") }
    Frame(app.store, "今日功課", back) {
        T(if (left == 0) "全部完成了，做得好！" else "還有 $left 項。由上面開始，做完會加剔。", 26.sp, FontWeight.SemiBold, Pal.muted)
        Spacer(Modifier.height(14.dp))
        items.forEach { it ->
            HomeworkRow(it) { open(it) }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable private fun HomeworkRow(h: HomeworkItem, onClick: () -> Unit) {
    val done = h.finished
    val bg = if (done) (if (Pal.colours) Pal.good else Pal.ink) else Pal.card
    val fg = if (done) Color.White else Pal.ink
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(12.dp)).background(bg).border(2.dp, Pal.ink, RoundedCornerShape(12.dp))
        .clickable(remember { MutableInteractionSource() }, null) { if (Click.ok()) onClick() }.padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (done) { Check(Modifier.size(34.dp), Color.White); Spacer(Modifier.width(12.dp)) }
        T(h.title, 28.sp, FontWeight.SemiBold, fg, Modifier.weight(1f))
        T(if (done) "完成" else if (h.target > 1) "${h.done} / ${h.target}" else "未做", 24.sp, FontWeight.Bold, if (done) fg else Pal.muted)
    }
}

/** Where each homework place leads. */
fun Place.screen(): Screen = when (this) {
    Place.TODAY -> Screen.TODAY; Place.NAMING -> Screen.NAMING; Place.SORT -> Screen.SORT; Place.CLOZE -> Screen.CLOZE; Place.BUILD -> Screen.BUILD; Place.CLEAR -> Screen.CLEAR; Place.NUMBERS, Place.LESSON -> Screen.NUMBERS
    Place.SCAN -> Screen.SCAN; Place.LISTEN -> Screen.LISTEN
}
