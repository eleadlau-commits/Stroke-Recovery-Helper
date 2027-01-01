package srh.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import org.jetbrains.skia.EncodedImageFormat
import srh.desk.NumKind
import srh.desk.Numbers
import srh.desk.Rng
import java.io.File
import kotlin.test.Test

/** Renders each screen at 1366 x 768 (a common laptop) to desktop/build/shots, for a look in CI (artifact "windows-screens"). */
class ShotsTest {
    private val out = File("build/shots").apply { mkdirs() }
    private val app = App(Store(kotlin.io.path.createTempDirectory("srh").toFile()))

    private fun shot(name: String, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(1366, 768, Density(1f)) { CompositionLocalProvider(LocalKeys provides Keys()) { content() } }
        try {
            scene.render(0); val img = scene.render(500_000_000L)
            File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } finally { scene.close() }
    }

    @Test fun screens() {
        shot("01-home") { Home(app) {} }
        shot("02-today") { TodayScreen(app) {} }
        shot("03-naming") { NamingScreen(app) {} }
        shot("04-scan") { ScanScreen(app) {} }
        for (lv in listOf(1, 3, 5)) { app.store.setLevel("finditems", lv); shot("22-find-level-$lv") { FindItemsScreen(app) {} } }
        for (lv in listOf(3, 6)) { app.store.setLevel("scan", lv); shot("04-scan-level-$lv") { ScanScreen(app) {} } }
        app.store.setLevel("scan", 1)
        for (lv in 1..srh.desk.Sort.MAX_LEVEL) { app.store.setLevel("sort", lv); shot("16-sort-level-$lv") { SortPractice(app) {} } }
        shot("16-sort-lesson") { SortLesson(app, {}) {} }
        shot("18-clear-own") { OwnAnswerView(app, srh.desk.ClearSpeech.asks[0], srh.desk.ClearSpeech.chains[0][2], {}, {}) { _, _, _ -> } }
        shot("18-clear-speech") { ClearLineView(app, srh.desk.ClearSpeech.chains[0][2], {}) { _, _, _ -> } }
        app.store.setLevel("sort", 1)
        for (lv in listOf(1, 3)) { app.store.setLevel("sentence.cloze", lv); shot("17-sentence-cloze-$lv") { SentencesScreen(app, build = false) {} } }
        app.store.setLevel("sentence", 1)
        for (lv in listOf(1, 4)) shot("17-sentence-build-$lv") { BuildView(app, srh.desk.Sentences.build(lv, srh.desk.Rng(2)), {}, { _, _, _, _ -> }) {} }
        for (lv in 1..5) shot("06-num-read-listen-$lv") { NumberTaskView(app, generateSequence { srh.desk.Numbers.read(lv, srh.desk.Rng(System.nanoTime())) }.first { it.listen }, {}, {}) { _, _, _, _ -> } }
        shot("05-numbers") { NumbersScreen(app) {} }
        for (k in NumKind.values()) for (lv in listOf(1, 3, 5)) {
            val t = Numbers.make(k, lv, Rng(11))
            shot("06-num-${k.name.lowercase()}-$lv") { NumberTaskView(app, t, {}, {}) { _, _, _, _ -> } }
        }
        for (l in srh.desk.Lessons.all(now())) shot("08-lesson-${l.id}") { LessonView(app, l) {} }
        for ((n, v) in listOf("right" to srh.core.Verdict.RIGHT, "close" to srh.core.Verdict.CLOSE, "wrong" to srh.core.Verdict.NOT_YET))
            shot("09-verdict-$n") { Frame(app.store, "找字：說出名稱", {}) { VerdictPanel(v, "蘋果", "平果", true) } }
        shot("10-options-answered") { Frame(app.store, "今天", {}) { Options(listOf("星期一", "星期二", "星期三"), 2, 0) {} } }
        for (st in 1..5) shot("11-clock-stage-$st") { LessonView(app, srh.desk.Lessons.clock(st), start = if (st == 4) 2 else 1) {} }
        for (lv in listOf(2, 4)) shot("06-num-clocks-$lv") { NumberTaskView(app, Numbers.make(NumKind.CLOCK, lv, Rng(11)), {}, {}) { _, _, _, _ -> } }
        shot("13-lesson-equation-3") { LessonView(app, srh.desk.Lessons.equation, start = 2) {} }
        shot("13-lesson-equation-5") { LessonView(app, srh.desk.Lessons.equation, start = 4) {} }
        shot("13-lesson-subtract-2") { LessonView(app, srh.desk.Lessons.subtract, start = 1) {} }
        for (i in listOf(0, 2, 4)) shot("13-lesson-divide-$i") { LessonView(app, srh.desk.Lessons.divide, start = i) {} }
        shot("13-lesson-read-2") { LessonView(app, srh.desk.Lessons.readNumbers, start = 1) {} }
        shot("13-lessons-list") { NumbersScreenAt(app, "lessons") }
        shot("12-clockplay") { ClockPlay(app) {} }
        val mpool = srh.desk.Sort.pool(app.bank, Pack::hasPicture)
        shot("19-memory-menu") { MemoryScreen(app) {} }
        shot("19-memory-show") { RecallRound(app, srh.desk.Memory.recall(2, mpool, Rng(4)), {}, {}) { _, _ -> } }
        shot("19-memory-pick") { RecallRound(app, srh.desk.Memory.recall(3, mpool, Rng(4)), {}, {}, startPhase = "pick") { _, _ -> } }
        shot("19-memory-number") { NumberRoundView(app, srh.desk.Memory.number(3, Rng(4)), {}, {}) { } }
        shot("19-memory-number-pick") { NumberRoundView(app, srh.desk.Memory.number(2, Rng(4)), {}, {}, startPhase = "type", startTyped = "29") { } }
        shot("19-memory-said") { SaidRoundView(app, srh.desk.Memory.said(1, Rng(4)), {}, {}) { } }
        shot("19-memory-said-ask") { SaidRoundView(app, srh.desk.Memory.said(3, Rng(4)), {}, {}, startPhase = "ask") { } }
        val wfill = app.bank.words.flatMap { srh.desk.NamingSession.shownWord(it).toList() }.filter { it.code in 0x4E00..0x9FFF }.distinct()
        for (lv in listOf(1, 4)) shot("20-wordsearch-$lv") { WordSearchBoard(app, srh.desk.WordSearch.make(lv, mpool.values.flatten(), wfill, Rng(4)), {}, {}) { _, _, _ -> } }
        shot("20-home") { Home(app, exit = {}) {} }
        shot("21-gapring-hold") { GapRingTrial(app, srh.desk.GapRing.trial(3, Rng(2)), {}, first = false, next = {}, startPhase = "hold") { _, _, _ -> } }
        shot("21-gapring-hold-1") { GapRingTrial(app, srh.desk.GapRing.trial(1, Rng(2)), {}, first = false, next = {}, startPhase = "hold") { _, _, _ -> } }
        shot("21-gapring-pick-1") { GapRingTrial(app, srh.desk.GapRing.trial(1, Rng(2)), {}, first = false, next = {}, startPhase = "pick") { _, _, _ -> } }
        shot("21-gapring-levels") { GapRingScreen(app) {} }
        shot("21-gapring-pick") { GapRingTrial(app, srh.desk.GapRing.trial(4, Rng(2)), {}, first = false, next = {}, startPhase = "pick") { _, _, _ -> } }
        shot("19-memory-pairs-5") { PairsBoard(app, srh.desk.Memory.pairs(5, mpool, Rng(4)), {}, {}) { _, _ -> } }
        shot("19-memory-pairs") { PairsBoard(app, srh.desk.Memory.pairs(3, mpool, Rng(4)), {}, {}) { _, _ -> } }
        // Listening (聽新聞和經文): menu, listening at the shortest and the longest passage, each question kind, sentence building, speaking.
        shot("09-listen-menu") { ListenMenu(app, {}, {}) {} }
        val L = srh.desk.Listening
        val longest = L.all.maxByOrNull { it.text.length }!!
        val n04 = L.all.first { it.id == "n04" }
        shot("10-listen-play-short") { PlayView(app, n04, "聽新聞", {}) {} }
        shot("10-listen-play-long") { PlayView(app, longest, "聽經文", {}) {} }
        val vocab = listenVocab(app)
        val n17 = L.all.first { it.id == "n17" }
        val qs = L.questions(n17, 4, vocab, Rng(4))
        for (q in qs) shot("11-listen-ask-${q.kind}") { AskView(app, n17, q, qs.indexOf(q), qs.size, {}, { _, _, _, _, _ -> }) {} }
        val b = L.build(L.all.first { it.id == "f22" }, 5, Rng(2))!!
        shot("12-listen-build") { BuildView(app, b, {}, { _, _, _, _ -> }) {} }
        shot("13-listen-say-word") { SayView(app, L.say(n04, 1, Rng(1)), {}, { _, _, _, _, _, _ -> }) {} }
        shot("13-listen-say-sentence") { SayView(app, L.say(longest, 5, Rng(1)), {}, { _, _, _, _, _, _ -> }) {} }
        shot("14-listen-relax") { ListenRelax(app, setOf(srh.desk.Genre.BIBLE)) {} }
        shot("14-listen-relax-play") { PlayView(app, n04, "慢慢聽", {}, primary = "聽完了", done = 1 to RELAX_PASSAGES) {} }
        shot("14-homework") { HomeworkScreen(app, {}) {} }
        shot("15-own-recordings") { OwnRecordings(app) {} }
        shot("07-carer") { CarerScreen(app, {}, {}, {}) }
        app.sound.stop()
    }
}
