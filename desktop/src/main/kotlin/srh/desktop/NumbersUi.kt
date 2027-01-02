package srh.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import srh.desk.Lesson
import srh.desk.Lessons
import srh.desk.LogLine
import srh.desk.NumKind
import srh.desk.NumTask
import srh.desk.Numbers
import srh.desk.Orientation
import srh.desk.Pic
import srh.desk.Rec
import srh.desk.Rng
import srh.desk.Tracker
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val TASKS = 12
private val ORDER = listOf(NumKind.READ, NumKind.ARRAY, NumKind.CLOCK, NumKind.ADDSUB, NumKind.COMPARE, NumKind.LINE)

/**
 * Numbers and time: practice (the level of each kind follows his answers, see Tracker) or a taught lesson. When recent answers of a
 * kind are mostly wrong, the menu suggests its lesson first.
 */
@Composable fun NumbersScreen(app: App, back: () -> Unit) = NumbersScreenAt(app, "menu", back)

@Composable internal fun NumbersScreenAt(app: App, start: String, back: () -> Unit = {}) {
    var page by remember { mutableStateOf(start) }
    val t = remember { now() }
    val stage = remember(page) { clockStage(app) }
    var lesson by remember { mutableStateOf(if (start.startsWith("lesson:")) Lessons.all(t, stage).firstOrNull { it.id == start.removePrefix("lesson:") } else null) }
    lesson?.let { l -> LessonView(app, l) { if (start.startsWith("lesson:")) back() else lesson = null }; return }
    when (page) {
        "clockplay" -> ClockPlay(app) { page = "lessons" }
        "practice" -> Practice(app, back = { page = "menu" }) { lesson = it; page = "lessons" }
        "lessons" -> Frame(app.store, "數字和時間：講解", { page = "menu" }) {
            Lessons.all(t, stage).forEach { l ->
                Btn(l.title, height = 52.dp, size = 24.sp) { lesson = l }; Spacer(Modifier.height(6.dp))
                if (l.id == "clock") { Btn(if (stage <= 1) "撥鐘練習（自己移動短針）" else "撥鐘練習（自己移動長針和短針）", height = 52.dp, size = 24.sp) { page = "clockplay" }; Spacer(Modifier.height(6.dp)) }
            }
        }
        else -> Frame(app.store, "數字和時間", back) {
            val weak = remember { weakest(app.store.records()) }
            Btn("練習", look = Look.PRIMARY, height = 84.dp, size = 30.sp) { page = "practice" }
            KeyAction(Key.Spacebar) { page = "practice" }
            Spacer(Modifier.height(14.dp))
            Btn("講解課程", height = 84.dp, size = 30.sp) { page = "lessons" }
            if (weak != null) {
                val l = Lessons.forKind(weak, t, stage)
                Spacer(Modifier.height(28.dp))
                Note("「${weak.title}」最近答錯較多。建議先看講解：", 24.sp)
                Spacer(Modifier.height(10.dp))
                Btn("看「${l.title}」", height = 72.dp, size = 26.sp) { lesson = l }
            }
        }
    }
}

/** The kind whose last 6 answers were less than half right, if any (the worst one). */
private fun weakest(recs: List<Rec>): NumKind? = NumKind.values().mapNotNull { k ->
    val last = recs.filter { it.type == "desk_number" && it.kind == k.name }.takeLast(6)
    if (last.size < 6) null else (k to last.count { it.right })
}.filter { it.second < 3 }.minByOrNull { it.second }?.first

private fun log(app: App, session: String, task: NumTask, right: Boolean, hinted: Boolean, tag: String, ms: Long, lesson: String = "") =
    app.store.append(listOf(LogLine.of("type" to "desk_number", "session" to session, "at" to System.currentTimeMillis(), "kind" to task.kind.name,
        "level" to task.level, "right" to right, "hinted" to hinted, "chosen" to tag, "ms" to ms, "lesson" to lesson)))

/** Twelve tasks, the six kinds in turn; each kind at its own level, every fourth task one level easier to keep earlier steps firm. */
@Composable private fun Practice(app: App, back: () -> Unit, openLesson: (Lesson) -> Unit) {
    var round by remember { mutableStateOf(0) }
    var n by remember(round) { mutableStateOf(0) }
    val session = remember(round) { app.session() }
    val recs = remember(round) { app.store.records().toMutableList() }
    remember(round) { clockStage(app) }
    val levels = remember(round) { NumKind.values().associateWith { Tracker.nextLevel(recs, it, app.store.level("num." + it.name, 1)) }.toMutableMap() }
    val start = remember(round) { app.store.int("num.next", 0).also { app.store.set("num.next", ((it + TASKS) % ORDER.size).toString()) } }
    val wrong = remember(round) { mutableMapOf<NumKind, Int>() }
    val fresh = remember(round) { NoRepeat(4) }
    if (n >= TASKS) {
        val weak = wrong.filter { it.value >= 2 }.maxByOrNull { it.value }?.key
        Frame(app.store, "數字和時間", back) {
            Spacer(Modifier.height(20.dp))
            Check(Modifier.size(120.dp), animate = true)
            Spacer(Modifier.height(12.dp))
            T("完成了，做得好！", 36.sp, FontWeight.Bold)
            val l = weak?.let { Lessons.forKind(it, now(), clockStage(app)) }
            if (weak != null && l != null) { Spacer(Modifier.height(16.dp)); Note("「${weak.title}」答錯了幾題。可以看講解：${l.title}。", 24.sp) }
            Actions {
                if (l != null) Act("看講解") { openLesson(l) }
                Act("再做一次") { round++ }
                Act("完成", primary = true) { back() }
            }
            KeyAction(Key.Spacebar) { back() }
        }
        return
    }
    key(round, n) {
        val kind = ORDER[(start + n) % ORDER.size]
        val cur = levels.getValue(kind)
        val task = remember { fresh.next({ t -> t.spoken + "|" + t.options.firstOrNull { it.correct }?.shown }) { Numbers.make(kind, Tracker.practiceLevel(cur, n), Rng(System.nanoTime())) } }
        CompositionLocalProvider(LocalProgress provides progressText(n + 1, TASKS)) { NumberTaskView(app, task, back, next = { n++ }, skip = {
            val up = (levels.getValue(kind) + 1).coerceAtMost(srh.desk.NUM_MAX_LEVEL)
            levels[kind] = up; app.store.setLevel("num." + kind.name, up)
            app.store.append(listOf(LogLine.of("type" to "desk_skip", "at" to System.currentTimeMillis(), "kind" to kind.name, "level" to up)))
            app.sound.say("好，下一題會難啲。")
        }) { right, hinted, tag, ms ->
            log(app, session, task, right, hinted, tag, ms)
            if (!right) wrong[kind] = (wrong[kind] ?: 0) + 1
            recs += Rec("desk_number", kind.name, task.level, right, hinted, ms, tag, System.currentTimeMillis())
            val next = Tracker.nextLevel(recs, kind, cur)
            levels[kind] = next; app.store.setLevel("num." + kind.name, next)
        } }
    }
}

/** One task: the picture on the left; the question, the answer area and the actions beside it, each in its own band. */
@Composable internal fun NumberTaskView(app: App, task: NumTask, back: () -> Unit, next: () -> Unit, skip: (() -> Unit)? = null,
                                        record: (Boolean, Boolean, String, Long) -> Unit) {
    // A task with a lead (the clock: short hand, then long hand) is two questions on one picture, logged once: right only if both were.
    val lead = task.lead
    if (lead != null) {
        var first by remember { mutableStateOf<Triple<Boolean, Boolean, String>?>(null) }
        val f = first
        if (f == null) key("lead") { OneTask(app, lead, back, next = {}, skip = null, then = true) { ok, h, tag, _ -> first = Triple(ok, h, tag) } }
        else key("main") { OneTask(app, task, back, next, skip) { ok, h, tag, ms -> record(ok && f.first, h || f.second, if (!f.first) "hour-" + f.third else tag, ms) } }
        return
    }
    OneTask(app, task, back, next, skip, record = record)
}

/** One question. [then]: a lead question; its answer moves straight on to the main question after a moment. */
@Composable private fun OneTask(app: App, task: NumTask, back: () -> Unit, next: () -> Unit, skip: (() -> Unit)?, then: Boolean = false,
                                record: (Boolean, Boolean, String, Long) -> Unit) {
    var picked by remember { mutableStateOf<Int?>(null) }
    var skipped by remember { mutableStateOf(false) }
    var hinted by remember { mutableStateOf(false) }
    val started = remember { System.currentTimeMillis() }
    val right = task.options.indexOfFirst { it.correct }
    // The whole question is read: the sum or story first, then what is asked (2026-12-23).
    LaunchedEffect(Unit) { app.sound.say(task.textSpoken + task.spoken) }
    // Larger, wider-spaced dots for his double vision need room: a little wider than other screens, the anchor line still marking the edge.
    Frame(app.store, "數字和時間：" + task.kind.title, back, width = maxOf(app.store.contentWidth, 0.68f)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            Visual(task, counted = hinted || picked != null)
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                SignTag(task)
                Question(task.prompt, lead = task.text.ifBlank { null }?.takeIf { !(task.kind == NumKind.ADDSUB && task.dots) }) { app.sound.say(task.textSpoken + task.spoken) }
                if (hinted && picked == null) { Spacer(Modifier.height(8.dp)); Note("提示：" + task.hint, 22.sp) }
                if (picked != null) { Spacer(Modifier.height(8.dp)); Note(task.after, 26.sp, bold = true) }
                Spacer(Modifier.height(12.dp))
                Options(task.options.map { it.shown }, picked, if (picked != null) right else null, height = 56.dp) { i ->
                    picked = i
                    val ok = task.options[i].correct
                    if (ok) app.sound.chime()
                    app.sound.say((if (ok) "啱喇。" else "") + task.afterSpoken)
                    if (!then) record(ok, hinted, task.options[i].tag, System.currentTimeMillis() - started)
                }
                // a lead question goes on to the main one once its answer has been heard
                if (then && picked != null) LaunchedEffect(Unit) { delay(2600); record(task.options[picked!!].correct, hinted, task.options[picked!!].tag, System.currentTimeMillis() - started) }
                Actions {
                    if (picked == null) {
                        Act("提示") { hinted = true; app.sound.say(task.hintSpoken) }
                        KeyAction(Key.Zero) { hinted = true; app.sound.say(task.hintSpoken) }
                    } else if (!then) {
                        // "Too easy": after a right answer he (or the carer) can move this kind up a level at once.
                        if (skip != null && picked == right && task.level < srh.desk.NUM_MAX_LEVEL)
                            if (!skipped) Act("太容易，跳級") { skipped = true; skip() } else T("下一題會難一點。", 22.sp, FontWeight.SemiBold, Pal.muted)
                        Act("下一題", primary = true) { next() }
                        KeyAction(Key.Spacebar) { next() }
                    }
                }
            }
        }
    }
}

/**
 * A lesson: one step at a time, each read aloud, with its picture on the left; "上一步" and "下一步" in the action row. After the last
 * step come three practice questions on the same idea (logged like practice), then the end screen.
 */
@Composable fun LessonView(app: App, lesson: Lesson, start: Int = 0, back: () -> Unit) {
    var i by remember(lesson.id) { mutableStateOf(start) }
    var q by remember(lesson.id) { mutableStateOf(-1) }   // -1: the steps; 0..2: practice questions; 3: done
    val session = remember(lesson.id) { app.session() }
    val fresh = remember(lesson.id) { NoRepeat() }
    val kind = lesson.kind
    if (q >= 0 && lesson.clockPlay) { ClockPlay(app, back); return }
    if (q >= 3 || (q >= 0 && kind == null)) { Done(app.store, lesson.title, "完成了，做得好！", again = { i = 0; q = -1 }, back = back); return }
    if (q >= 0 && kind != null) {
        key(q) {
            val task = remember { fresh.next({ t -> t.spoken + "|" + t.options.firstOrNull { it.correct }?.shown }) { Numbers.make(kind, lesson.level, Rng(System.nanoTime())) } }
            NumberTaskView(app, task, back, next = { q++ }) { right, hinted, tag, ms -> log(app, session, task, right, hinted, tag, ms, lesson.id) }
        }
        return
    }
    val s = lesson.steps[i]
    val last = i == lesson.steps.lastIndex
    LaunchedEffect(lesson.id, i) { app.sound.say(s.spoken) }
    Frame(app.store, "講解：" + lesson.title, back, width = maxOf(app.store.contentWidth, 0.72f)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            CompositionLocalProvider(LocalPicScale provides 1.3f) { PicView(s.pic) }
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                T("第 ${i + 1} 步（共 ${lesson.steps.size} 步）", 20.sp, FontWeight.SemiBold, Pal.muted)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.card).border(2.dp, Pal.ink, RoundedCornerShape(16.dp)).padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    T(s.shown, 32.sp, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp)); Replay { app.sound.say(s.spoken) }
                }
                val go: () -> Unit = {
                    if (last) { q = 0; app.store.append(listOf(LogLine.of("type" to "desk_lesson", "at" to System.currentTimeMillis(), "kind" to lesson.id))) }
                    else { i++ }
                }
                Actions {
                    if (i > 0) Act("上一步") { i-- }
                    Act(if (!last) "下一步" else if (lesson.clockPlay) "自己撥鐘" else if (kind != null) "做練習" else "完成", primary = true) { go() }
                    KeyAction(Key.Spacebar) { go() }
                }
            }
        }
    }
}

// ---- pictures ----

/**
 * One dot with a wide gap around it (about 0.4 of its size each side): he has double vision, the two images offset sideways and
 * up or down, so close dots or rows merge into one another (2026-12-22: "把練習的數字和圓點調整得更大、更疏").
 */
@Composable private fun Dot(d: Dp, look: Int = 0) {
    // 0 filled, 1 ring (added), 2 crossed out (taken away)
    Box(Modifier.padding(maxOf(6.dp, d * 0.4f)).size(d)) {
        when (look) {
            0 -> Box(Modifier.fillMaxSize().clip(CircleShape).background(Pal.ink))
            1 -> Box(Modifier.fillMaxSize().clip(CircleShape).border(4.dp, Pal.ink, CircleShape))
            else -> Canvas(Modifier.fillMaxSize()) {
                drawCircle(Pal.soft, size.minDimension / 2); drawCircle(Pal.muted, size.minDimension / 2, style = Stroke(3f))
                drawLine(Pal.ink, Offset(0f, 0f), Offset(size.width, size.height), 6f, StrokeCap.Round)
                drawLine(Pal.ink, Offset(size.width, 0f), Offset(0f, size.height), 6f, StrokeCap.Round)
            }
        }
    }
}

/** [n] dots in rows of five, left-aligned; [look] picks the style of dot i. */
/**
 * Rows of dots set out for counting row by row: a line under each row and an orange bar where each row ends, so he counts one row,
 * stops at the bar, then moves down (2026-12-22: "數原點好似比較難數，加返條線會好啲"). With [totals], the running count (4, 8, 12)
 * stands after each row, as in the lesson. Only the first [shown] rows are drawn (the lesson builds them up).
 */
@Composable private fun DotRows(rows: Int, cols: Int, shown: Int, totals: Boolean, size: Dp? = null, groups: Boolean = false) {
    if (groups) { DotGroups(rows, cols, shown, totals, size); return }
    // As large as fits beside the question: at most 40 dp, smaller only for big arrays.
    val d = size ?: minOf(40.dp * LocalPicScale.current, 500.dp / (rows * 1.9f), 380.dp * LocalPicScale.current / (cols * 1.8f))
    Column {
        for (r in 0 until rows) {
            if (r < shown) {
                Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                    // a wider gap after every fifth dot, so a long row reads as fives
                    repeat(cols) { c -> Dot(d); if (c % 5 == 4 && c < cols - 1) Spacer(Modifier.width(10.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.width(6.dp).fillMaxHeight().padding(vertical = 2.dp).background(Pal.anchor))
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.width(52.dp)) { if (totals) T("${(r + 1) * cols}", 26.sp, FontWeight.Bold, Pal.muted) }
                }
                Box(Modifier.width((d + maxOf(6.dp, d * 0.4f) * 2) * cols + 10.dp * ((cols - 1) / 5) + 12.dp).height(2.dp).background(Pal.anchor.copy(alpha = 0.7f)))
            } else Spacer(Modifier.height(d + maxOf(6.dp, d * 0.4f) * 2 + 2.dp))
        }
    }
}

/**
 * Dividing as making groups: each group of [cols] in its own box, numbered on the left ("第 1 組"). The first [grouped] rows are boxed,
 * the rest are still loose dots waiting to be grouped (the lesson boxes them one by one).
 */
@Composable private fun DotGroups(rows: Int, cols: Int, grouped: Int, totals: Boolean, size: Dp?) {
    val d = size ?: minOf(36.dp * LocalPicScale.current, 420.dp / (rows * 2.1f), 300.dp * LocalPicScale.current / (cols * 1.8f))
    val gap = maxOf(6.dp, d * 0.4f)
    Column {
        for (r in 0 until rows) {
            val boxed = r < grouped
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(74.dp)) { if (boxed) T("第 ${r + 1} 組", 22.sp, FontWeight.Bold, Pal.muted) }
                Row(Modifier.clip(RoundedCornerShape(14.dp)).border(if (boxed) 3.dp else 0.dp, if (boxed) Pal.anchor else Color.Transparent, RoundedCornerShape(14.dp)).padding(4.dp)) {
                    repeat(cols) { Dot(d) }
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(52.dp)) { if (totals && boxed) T("${(r + 1) * cols}", 26.sp, FontWeight.Bold, Pal.muted) }
            }
            Spacer(Modifier.height(gap))
        }
    }
}

/**
 * Which sum this is, before the question: "× 乘數：幾行，每行幾個" or "+ 加數：放在一起" (2026-12-22: after the times-table practice he
 * first took an addition for a multiplication).
 */
@Composable private fun SignTag(t: NumTask) {
    val (sign, words) = when (t.kind) {
        NumKind.ARRAY -> if (t.level == 4) "÷" to "除數：分組" else "×" to "乘數：幾行，每行幾個"
        NumKind.ADDSUB -> if (t.subtract) "−" to "減數：拿走" else "+" to "加數：放在一起"
        else -> return
    }
    Row(Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Pal.soft).border(2.dp, Pal.ink, RoundedCornerShape(12.dp))
        .padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T(sign, 40.sp, FontWeight.Bold); Spacer(Modifier.width(12.dp)); T(words, 24.sp, FontWeight.SemiBold)
    }
}

@Composable private fun Fives(n: Int, d: Dp = 30.dp * LocalPicScale.current, look: (Int) -> Int = { 0 }) {
    Column { for (r in 0 until (n + 4) / 5) Row { for (c in 0 until minOf(5, n - r * 5)) Dot(d, look(r * 5 + c)) } }
}

/** Lesson pictures are drawn larger than practice ones (2026-12-24: "數學教學嘅圖片太細"): every picture size is multiplied by this. */
val LocalPicScale = compositionLocalOf { 1f }

@Composable private fun Group(a: Int, b: Int, subtract: Boolean) {
    if (subtract) Fives(a) { if (it >= a - b) 2 else 0 }
    else Column { Fives(a); if (b > 0) { Spacer(Modifier.height(16.dp)); Fives(b) { 1 } } }
}

/** Figures, one digit per box, then the orange end line: read to the line. Digits from [upto] on are faint (lessons). */
@Composable private fun Numeral(value: Int, upto: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        value.toString().forEachIndexed { i, ch ->
            val k = LocalPicScale.current
            Box(Modifier.padding(end = 6.dp).size(70.dp * k, 96.dp * k).clip(RoundedCornerShape(10.dp)).background(Pal.card)
                .border(2.dp, if (i < upto) Pal.ink else Pal.hairline, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                T("$ch", 64.sp * k, FontWeight.Bold, if (i < upto) Pal.ink else Pal.hairline)
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(10.dp, 110.dp).clip(RoundedCornerShape(5.dp)).background(Pal.anchor))
    }
}

/**
 * A sum with its objects, set out like a written sum on a card: a sign column, the numbers right-aligned, and the objects for each
 * number on the same row ("3" and three dots; "+ 2" and two rings; "− 2" with the last two of the first row crossed out); a rule,
 * then "= 5" (or "= ?" in practice). Every row has the same grid, so the symbols line up under each other.
 */
@Composable private fun Equation(a: Int, b: Int, subtract: Boolean, upto: Int, result: Boolean = true) {
    val k = LocalPicScale.current
    @Composable fun Line(sign: String, num: String, dots: @Composable () -> Unit) {
        Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(44.dp * k), contentAlignment = Alignment.Center) { T(sign, 48.sp * k, FontWeight.Bold) }
            Box(Modifier.width(72.dp * k), contentAlignment = Alignment.CenterEnd) { T(num, 48.sp * k, FontWeight.Bold) }
            Spacer(Modifier.width(20.dp))
            Box(Modifier.width(280.dp * k)) { dots() }
        }
    }
    val r = if (subtract) a - b else a + b
    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(Pal.card).border(2.dp, Pal.hairline, RoundedCornerShape(16.dp)).padding(16.dp)) {
        Line("", "$a") { Fives(a) { if (subtract && upto >= 2 && it >= a - b) 2 else 0 } }
        if (upto >= 2) { Spacer(Modifier.height(8.dp))
            Line(if (subtract) "−" else "+", "$b") { if (subtract) T("拿走 $b 個", 24.sp, FontWeight.SemiBold, Pal.muted) else Fives(b) { 1 } } }
        if (upto >= 3) {
            Spacer(Modifier.height(8.dp)); Box(Modifier.width(416.dp * k).height(3.dp).background(Pal.ink)); Spacer(Modifier.height(8.dp))
            Line("=", if (result) "$r" else "?") { if (result) Fives(r) { if (!subtract && it >= a) 1 else 0 } }
        }
    }
}

/** The picture for a number task: rows of dots, dots added or taken away, a vertical number line, a clock face, or nothing. */
@Composable private fun Visual(t: NumTask, counted: Boolean = false) {
    if (!t.dots) { Spacer(Modifier.size(1.dp)); return }
    when (t.kind) {
        NumKind.ARRAY -> DotRows(t.rows, t.cols, t.rows, totals = counted, groups = t.level == 4)
        NumKind.ADDSUB -> Equation(t.a, t.b, t.subtract, 3, result = false)
        NumKind.READ -> if (t.listen) Spacer(Modifier.size(1.dp)) else Numeral(t.a, 4)
        NumKind.COMPARE -> if (t.level == 1) Column {
            for (v in listOf(t.a, t.b)) {
                Row(verticalAlignment = Alignment.Top) { T("$v", 48.sp, FontWeight.Bold, modifier = Modifier.width(70.dp)); Fives(v, 28.dp) }
                Spacer(Modifier.height(16.dp))
            }
        } else Spacer(Modifier.size(1.dp))
        NumKind.LINE -> NumberLine(t.lineMax, lineStep(t.lineMax, t.level), t.lineValue, labelAll = false)
        NumKind.CLOCK -> Clock(t.hour, t.minute, part = t.part, legend = true)
    }
}

private fun lineStep(max: Int, level: Int) = when { max == 10 -> 1; max == 100 -> if (level == 2) 10 else 5; else -> if (level == 4) 100 else 50 }

/** A vertical number line, 0 at the bottom like a thermometer, with an orange arrow at [value]. */
@Composable private fun NumberLine(max: Int, step: Int, value: Int?, labelAll: Boolean) {
    val tm = rememberTextMeasurer()
    Canvas(Modifier.width(230.dp).height(440.dp)) {
        val x = size.width * 0.5f; val top = 20f; val bot = size.height - 20f
        drawLine(Pal.ink, Offset(x, top), Offset(x, bot), 6f)
        var v = 0
        while (v <= max) {
            val y = bot - (bot - top) * v / max
            val major = labelAll || v == 0 || v == max || v * 2 == max
            drawLine(Pal.ink, Offset(x - if (major) 22f else 12f, y), Offset(x + if (major) 22f else 12f, y), if (major) 5f else 3f)
            if (major) drawText(tm, "$v", Offset(x + 30f, y - 16f), style = txt(22.sp, FontWeight.Bold))
            v += step
        }
        if (value != null) {
            val y = bot - (bot - top) * value / max
            drawPath(Path().apply { moveTo(x - 30f, y); lineTo(x - 70f, y - 18f); lineTo(x - 70f, y + 18f); close() }, Pal.anchor)
            drawLine(Pal.anchor, Offset(x - 110f, y), Offset(x - 65f, y), 8f, StrokeCap.Round)
        }
    }
}

/** The long hand's colour: green, never used for anything else on the clock, so the two hands cannot be taken for each other. */
private val LONG_HAND = Color(0xFF00897B)

/**
 * A clock face, as large as fits (he has double vision). The right half of the rim, where 1 to 5 are, is orange: look there too.
 * The hands look nothing alike: the short hand thick, short and dark blue; the long hand thin, long and green (2026-12-26: he mixed
 * them up). [part] says which hand is being read: "hourOnly" draws no long hand; "hour" or "minute" fades the other hand; "both"
 * draws both in full. [focus] (lessons) is the same as [part]. [legend] names the hands under the face. [digital]: the time below.
 */
@Composable private fun Clock(hour: Int, minute: Int, focus: String? = null, hourOnly: Boolean = false, minuteLabels: Boolean = false,
                              digital: Boolean = false, part: String? = null, legend: Boolean = false) {
    val tm = rememberTextMeasurer()
    // both hands always: a short hand alone on 3 is not 3 o'clock (2026-12-26); the hand not being read is faded instead
    val p = (part ?: focus ?: "both").let { if (it == "hourOnly") "hour" else it }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val k = LocalPicScale.current
        Canvas(Modifier.size(380.dp * k)) {
            val c = center; val r = size.minDimension / 2 - 12f
            drawCircle(Color.White, r, c); drawCircle(Pal.ink, r, c, style = Stroke(6f))
            drawArc(Pal.anchor, -90f, 180f, false, Offset(c.x - r - 10f, c.y - r - 10f), Size(2 * r + 20f, 2 * r + 20f), style = Stroke(6f))
            for (h in 1..12) {
                val a = -PI / 2 + h * PI / 6
                val q = Offset(c.x + (r * 0.82f * cos(a)).toFloat(), c.y + (r * 0.82f * sin(a)).toFloat())
                val lay = tm.measure("$h", txt(40.sp * k, FontWeight.Bold))
                drawText(lay, topLeft = Offset(q.x - lay.size.width / 2, q.y - lay.size.height / 2))
            }
            val ha = -PI / 2 + ((hour % 12) + minute / 60.0) * PI / 6
            val ma = -PI / 2 + minute * PI / 30
            val faint = 0.22f
            if (p != "hourOnly") drawLine(LONG_HAND.copy(alpha = if (p == "hour") faint else 1f), c,
                Offset(c.x + (r * 0.74f * cos(ma)).toFloat(), c.y + (r * 0.74f * sin(ma)).toFloat()), 9f, StrokeCap.Round)
            drawLine(Pal.ink.copy(alpha = if (p == "minute") faint else 1f), c,
                Offset(c.x + (r * 0.46f * cos(ha)).toFloat(), c.y + (r * 0.46f * sin(ha)).toFloat()), 24f, StrokeCap.Round)
            drawCircle(Pal.ink, 12f, c)
        }
        if (legend) {
            Spacer(Modifier.height(6.dp))
            @Composable fun HandKey(color: Color, w: Dp, len: Dp, label: String, on: Boolean) = Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 3.dp)) {
                Box(Modifier.size(len, w).clip(RoundedCornerShape(w / 2)).background(color.copy(alpha = if (on) 1f else 0.3f)))
                Spacer(Modifier.width(12.dp)); T(label, 24.sp, if (on) FontWeight.Bold else FontWeight.Normal, if (on) Pal.ink else Pal.muted)
            }
            Column {
                HandKey(Pal.ink, 14.dp, 46.dp, "短針：幾點", p != "minute")
                if (p != "hourOnly") HandKey(LONG_HAND, 6.dp, 74.dp, "長針：幾個字", p != "hour")
            }
        }
        if (digital) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Pal.ink).padding(horizontal = 18.dp, vertical = 6.dp)) {
                T(when { p == "hourOnly" || (minute == 0 && p == "hour") -> "$hour 點"; else -> Numbers.shownClock(hour, minute) }, 34.sp, FontWeight.Bold, Color.White)
            }
        }
    }
}

/**
 * Setting the clock with buttons (no dragging): the long hand five minutes at a time, the short hand an hour at a time; going past
 * 12 on the long hand moves the short hand on. First a free turn to watch the hands move together, then six times to set, each
 * checked with "核對" (green tick or red cross). The time in figures is shown while he plays, hidden while he sets a target.
 */
@Composable fun ClockPlay(app: App, back: () -> Unit) {
    val stage = remember { clockStage(app) }
    val targets = remember { Lessons.ClockSet.targets(Rng(System.nanoTime()), stage) }
    var k by remember { mutableStateOf(-1) }   // -1: free turn
    var total by remember { mutableStateOf(0) }
    var checked by remember { mutableStateOf<Boolean?>(null) }
    var misses by remember { mutableStateOf(0) }
    val session = remember { app.session() }
    val started = remember(k) { System.currentTimeMillis() }
    if (k >= targets.size) { Done(app.store, "撥鐘練習", "完成了，做得好！", again = { k = -1; total = 0; checked = null }, back = back); return }
    val target = targets.getOrNull(k)
    LaunchedEffect(k) {
        if (target == null) app.sound.say(if (stage <= 1) "試吓撳短針向前，睇吓短針點樣行。" else "試吓撳長針向前一個字，睇吓兩支針點樣行。")
        else app.sound.say("請將個鐘撥到${Numbers.spokenClock(target.first, target.second)}。")
    }
    val h = Lessons.ClockSet.hour(total); val m = Lessons.ClockSet.minute(total)
    fun move(d: Int) { if (checked == true) return; total = Lessons.ClockSet.step(total, d); checked = null }
    fun check() {
        val t = target ?: return
        val ok = h == t.first && m == t.second
        checked = ok
        app.store.append(listOf(LogLine.of("type" to "desk_clockset", "session" to session, "at" to System.currentTimeMillis(), "target_h" to t.first,
            "target_m" to t.second, "set_h" to h, "set_m" to m, "right" to ok, "ms" to (System.currentTimeMillis() - started))))
        if (ok) { app.sound.chime(); app.sound.say("啱喇！${Numbers.spokenClock(h, m)}。") }
        else { misses++; app.sound.say("未啱。而家係${Numbers.spokenClock(h, m)}。" + if (h != t.first) "睇吓短針。" else "睇吓長針指住幾多個字。") }
    }
    fun nextTarget() { k++; checked = null; misses = 0; if (stage == 3) total = 0 }
    Frame(app.store, "撥鐘練習", back, width = maxOf(app.store.contentWidth, 0.62f)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            Clock(h, m, part = "both", legend = true, digital = target == null || checked != null)
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (target == null) Question(if (stage <= 1) "先試試：按按鈕，看短針怎樣走。" else "先試試：按按鈕，看兩支針怎樣走。") {
                    app.sound.say(if (stage <= 1) "試吓撳短針向前，睇吓短針點樣行。" else "試吓撳長針向前一個字，睇吓兩支針點樣行。") }
                else Question("請把鐘撥到：${Numbers.shownClock(target.first, target.second)}", sub = "第 ${k + 1} 題（共 ${targets.size} 題）") {
                    app.sound.say("請將個鐘撥到${Numbers.spokenClock(target.first, target.second)}。") }
                Spacer(Modifier.height(10.dp))
                when (checked) {
                    true -> VerdictPanel(srh.core.Verdict.RIGHT, Numbers.shownClock(h, m), null, false)
                    false -> Note(if (misses >= 2 && target != null) "提示：短針指着 ${target.first}；長針指着 ${if (target.second == 0) 12 else target.second / 5}。"
                        else if (h != target?.first) "未對。先看短針。" else "未對。看長針：指着幾，就是幾個字。", 24.sp, bold = true)
                    null -> {}
                }
                Spacer(Modifier.height(10.dp))
                if (checked != true) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pal.soft).padding(14.dp)) {
                    T("撥鐘", 20.sp, FontWeight.SemiBold, Pal.muted); Spacer(Modifier.height(8.dp))
                    // short hand first, as it is read; the long hand only from the stage that reads it
                    if (stage != 3) { Btn("短針　向前 1 點", height = 54.dp, size = 24.sp) { move(60) }; Spacer(Modifier.height(8.dp))
                        Btn("短針　向後 1 點", height = 54.dp, size = 24.sp) { move(-60) }; Spacer(Modifier.height(8.dp)) }
                    if (stage >= 2) { Btn("長針　向前 1 個字", height = 54.dp, size = 24.sp) { move(5) }; Spacer(Modifier.height(8.dp))
                        Btn("長針　向後 1 個字", height = 54.dp, size = 24.sp) { move(-5) } }
                }
                Actions {
                    when {
                        target == null -> { Act("開始", primary = true) { nextTarget() }; KeyAction(Key.Spacebar) { nextTarget() } }
                        checked == true -> { Act("下一題", primary = true) { nextTarget() }; KeyAction(Key.Spacebar) { nextTarget() } }
                        else -> { Act("跳過") { nextTarget() }; Act("核對", primary = true) { check() }; KeyAction(Key.Spacebar) { check() } }
                    }
                }
            }
        }
    }
}

/** The picture of a lesson step. */
@Composable private fun PicView(p: Pic) {
    when (p) {
        is Pic.Dots -> DotRows(p.rows, p.cols, p.shown, totals = true, groups = p.groups)
        is Pic.Group -> Group(p.a, p.b, p.subtract)
        is Pic.Numeral -> Numeral(p.value, p.upto)
        is Pic.Equation -> Equation(p.a, p.b, p.subtract, p.upto)
        is Pic.Tens -> Column {
            repeat(p.tens) {
                Row(Modifier.padding(vertical = 3.dp).border(2.dp, Pal.ink, RoundedCornerShape(4.dp)).padding(2.dp)) {
                    repeat(10) { Box(Modifier.padding(1.dp).size(14.dp * LocalPicScale.current).background(Pal.ink)) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row { repeat(p.ones) { Box(Modifier.padding(3.dp).size(14.dp * LocalPicScale.current).background(Pal.ink)) } }
            Spacer(Modifier.height(10.dp))
            T("${p.tens} 個十，${p.ones} 個一", 22.sp, FontWeight.Bold)
        }
        is Pic.Line -> NumberLine(p.max, p.step, p.value, labelAll = p.max / p.step <= 10)
        is Pic.Clock -> Clock(p.hour, p.minute, p.focus, p.hourOnly, p.minuteLabels, p.digital, legend = true)
        is Pic.Week -> Column(Modifier.width(260.dp)) {
            Orientation.weekdays.forEachIndexed { k, d ->
                val day = k + 1
                val tag = when (day) { p.today -> "今天"; (p.today + 5) % 7 + 1 -> "昨天"; p.today % 7 + 1 -> "明天"; else -> "" }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (day == p.today) Pal.soft else Color.Transparent)
                    .border(if (day == p.today) 2.dp else 1.dp, if (day == p.today) Pal.ink else Pal.hairline, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    T(d, 26.sp, if (day == p.today) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.width(120.dp))
                    T(tag, 22.sp, FontWeight.Bold, Pal.muted)
                }
            }
        }
    }
}
