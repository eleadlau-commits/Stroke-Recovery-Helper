package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.desk.LogLine
import srh.desk.NamingSession
import srh.desk.Rng
import srh.desk.Sort
import srh.desk.SortTask

/** 分類: eight questions on which words belong together, each with four pictures and names in one column (see srh.desk.Sort). */
@Composable fun SortScreen(app: App, back: () -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    var right by remember(round) { mutableStateOf(0) }
    val times = remember(round) { mutableListOf<Long>() }
    val session = remember(round) { app.session() }
    val pool = remember { Sort.pool(app.bank, Pack::hasPicture) }
    val level = remember(round) { app.store.level("sort", 1) }
    if (n >= Sort.PER_SESSION) {
        LaunchedEffect(round) { app.store.setLevel("sort", Sort.nextLevel(level, right, n, times.sorted().getOrElse(times.size / 2) { 0L })) }
        Done(app.store, "分類", "$n 題都完成了！", again = { round++ }, back = back,
            harder = if (level < Sort.MAX_LEVEL) ({ app.store.setLevel("sort", level + 1) }) else null)
        return
    }
    key(round, n) {
        val task = remember { Sort.make(level, pool, Rng(System.nanoTime())) }
        SortTaskView(app, task, back, next = { n++ }) { ok, chosen, ms ->
            if (ok) right++
            times += ms
            app.store.append(listOf(LogLine.of("type" to "desk_sort", "at" to System.currentTimeMillis(), "session" to session, "level" to task.level,
                "category" to task.category, "right" to ok, "chosen" to chosen, "ms" to ms)))
        }
    }
}

@Composable private fun SortTaskView(app: App, t: SortTask, back: () -> Unit, next: () -> Unit, record: (Boolean, String, Long) -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    val started = remember { System.currentTimeMillis() }
    LaunchedEffect(Unit) { app.sound.say(t.spoken) }
    Frame(app.store, "分類", back) {
        Question(t.shown, if (picked != null) t.after else null) { app.sound.say(t.spoken) }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(12.dp)) {
            T("請選擇答案（共 ${t.items.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted)
            Spacer(Modifier.height(8.dp))
            t.items.forEachIndexed { i, b ->
                val look = when { picked == null -> Look.NORMAL; i == t.answer -> Look.RIGHT; i == picked -> Look.CHOSEN; else -> Look.DIM }
                val pick = {
                    picked = i
                    val ok = i == t.answer
                    if (ok) app.sound.chime()
                    app.sound.say((if (ok) "啱喇。" else "") + t.afterSpoken)
                    record(ok, b.id, System.currentTimeMillis() - started)
                }
                Btn(NamingSession.shownWord(b), look = look, enabled = picked == null, height = 82.dp, size = 28.sp, leading = { Picture(b.id, 64.dp) }) { pick() }
                KeyAction(Keys.numbers[i], picked == null) { pick() }
                if (i < t.items.lastIndex) Spacer(Modifier.height(8.dp))
            }
        }
        Actions {
            if (picked != null) {
                Act("下一題", primary = true) { next() }
                KeyAction(Key.Spacebar) { next() }
            } else Act("再聽一次") { app.sound.say(t.spoken) }
        }
    }
}
