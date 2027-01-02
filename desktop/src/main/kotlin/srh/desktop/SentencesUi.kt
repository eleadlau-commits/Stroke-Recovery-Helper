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
import srh.desk.Cloze
import srh.desk.LogLine
import srh.desk.NamingSession
import srh.desk.Rng
import srh.desk.Sentences

/**
 * 填充 or 砌句: eight questions of one kind (see srh.desk.Sentences). They were one activity taking turns until 2026-12-24, when the
 * lead found the change of task confused him; each now has its own level, starting from the old shared one.
 */
@Composable fun SentencesScreen(app: App, build: Boolean, back: () -> Unit) {
    val key = if (build) "sentence.build" else "sentence.cloze"
    val title = if (build) "砌句" else "填充"
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    var right by remember(round) { mutableStateOf(0) }
    val times = remember(round) { mutableListOf<Long>() }
    val session = remember(round) { app.session() }
    val level = remember(round) { app.store.level(key, app.store.level("sentence", 1)) }
    val pool = remember { Sentences.clozePool(app.bank, Pack::hasPicture) }
    val fresh = remember(round) { NoRepeat(5) }
    fun record(kind: String, ok: Boolean, ms: Long, vararg extra: Pair<String, Any?>) {
        if (ok) right++; times += ms
        app.store.append(listOf(LogLine.of("type" to "desk_sentence", "at" to System.currentTimeMillis(), "session" to session, "level" to level,
            "kind" to kind, "right" to ok, "ms" to ms, *extra)))
    }
    if (n >= Sentences.PER_SESSION) {
        val next = remember(round) { Sentences.nextLevel(level, right, n, times.sorted().getOrElse(times.size / 2) { 0L }).also { app.store.setLevel(key, it) } }
        Done(app.store, title, if (next > level) "完成了！下次會難一點。" else "完成了，做得好！", again = { round++ }, back = back,
            harder = if (next < Sentences.MAX_LEVEL) ({ app.store.setLevel(key, next + 1) }) else null)
        return
    }
    key(round, n) { CompositionLocalProvider(LocalProgress provides progressText(n + 1, Sentences.PER_SESSION)) {
        if (!build && pool.isNotEmpty()) {
            val c = remember { fresh.next({ it.item.id }) { Sentences.cloze(level, pool, app.bank, Pack::hasPicture, Rng(System.nanoTime())) } }
            ClozeView(app, c, back, next = { n++ }) { ok, chosen, ms -> record("cloze", ok, ms, "concept" to c.item.id, "chosen" to chosen) }
        } else {
            val b = remember { fresh.next({ it.sentence }) { Sentences.build(level, Rng(System.nanoTime())) } }
            BuildView(app, b, back, { ok, hinted, misses, ms -> record("build", ok && !hinted, ms, "misses" to misses, "chunks" to b.chunks.size) }) { n++ }
        }
    } }
}

@Composable private fun ClozeView(app: App, c: Cloze, back: () -> Unit, next: () -> Unit, record: (Boolean, String, Long) -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    val started = remember { System.currentTimeMillis() }
    LaunchedEffect(Unit) { app.sound.say("揀一個詞語填落去。" + c.spoken) }
    Frame(app.store, "句子練習：填充", back) {
        Question(if (picked == null) c.shown else c.full, "選一個詞語填在空格裏。") { app.sound.say(if (picked == null) c.spoken else c.fullSpoken) }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(12.dp)) {
            T("請選擇答案（共 ${c.options.size} 個）", 20.sp, FontWeight.SemiBold, Pal.muted)
            Spacer(Modifier.height(8.dp))
            c.options.forEachIndexed { i, b ->
                val look = when { picked == null -> Look.NORMAL; i == c.answer -> Look.RIGHT; i == picked -> Look.CHOSEN; else -> Look.DIM }
                val pick = {
                    picked = i
                    val ok = i == c.answer
                    if (ok) app.sound.chime()
                    app.sound.say(c.fullSpoken)
                    record(ok, b.id, System.currentTimeMillis() - started)
                }
                Btn(NamingSession.shownWord(b), look = look, enabled = picked == null, height = if (c.pictures) 112.dp else 64.dp, size = 30.sp,
                    leading = if (c.pictures) ({ Picture(b.id, 100.dp) }) else null) { pick() }
                KeyAction(Keys.numbers[i], picked == null) { pick() }
                if (i < c.options.lastIndex) Spacer(Modifier.height(8.dp))
            }
        }
        Actions {
            if (picked != null) { Act("下一題", primary = true) { next() }; KeyAction(Key.Spacebar) { next() } }
            else Act("再聽一次") { app.sound.say(c.spoken) }
        }
    }
}
