package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import srh.core.Bank
import srh.core.Lexicon
import srh.desk.Moment
import srh.desk.Orientation
import srh.speech.CharPron
import srh.speech.SpeechJudge
import srh.speech.SpeechStrictness
import java.time.LocalDateTime

/** What every screen needs. Built once at start. */
class App(val store: Store) {
    init { Pack.customDir = java.io.File(store.dir, "pictures").apply { mkdirs() } }
    val sound = Sound(store)
    val recorder = Recorder().also { it.microphone = store.microphone }
    val bank: Bank = Pack.bank()
    val lexicon: Lexicon by lazy { bank.lexicon() }
    val pron: CharPron by lazy { CharPron.parse(Pack.text("chars_jyutping.tsv").orEmpty()) }
    /** The speech check: Azure transcribes, the shared offline judge decides (gentle setting: soft, slow speech is the norm). */
    /** Azure when there is a key (and it answers), else the offline recogniser. */
    val scorer = srh.online.FallbackScorer({ if (sound.hasAzure()) azureScorer(sound) else null }, { if (Offline.earReady()) Offline.scorer else null })
    fun judge(): SpeechJudge = (if (store.speechStrict == "standard") SpeechStrictness.STANDARD else SpeechStrictness.GENTLE)
        .let { SpeechJudge(lexicon, scorer, pron, it.policy(), limits = it.limits()) }
    fun speechReady() = store.speechCheck && recorder.available() && (sound.hasAzure() || Offline.earReady())

    init {
        Pal.colours = store.colours
        Offline.ensure(store)
        sound.checkWindowsVoice()
        sound.offline = { text, rate -> if (Offline.ready(Offline.VOICE)) Offline.speak(this, text, rate) else null }
    }
    /** Where the numbers screen opens next ("menu", "practice" or "lesson:<id>"), set by today's homework. */
    var numbersStart = "menu"
    fun session() = "d" + System.currentTimeMillis().toString(36)
}

fun now(): Moment = LocalDateTime.now().let { Moment(it.year, it.monthValue, it.dayOfMonth, it.dayOfWeek.value, it.hour, it.minute) }

enum class Screen { HOME, HOMEWORK, TODAY, NAMING, SORT, CLOZE, BUILD, CLEAR, SCAN, NUMBERS, LISTEN, MEMORY, WORDSEARCH, CARER }

fun main() = application {
    val app = remember { App(Store()) }
    val keys = remember { Keys() }
    val state = rememberWindowState(placement = if (app.store.fullScreen) WindowPlacement.Fullscreen else WindowPlacement.Maximized, size = DpSize(1280.dp, 800.dp))
    Window(onCloseRequest = ::exitApplication, state = state, title = "說話練習 Stroke Recovery Helper", onPreviewKeyEvent = { keys.handle(it) }) {
        CompositionLocalProvider(LocalKeys provides keys) {
            var screen by remember { mutableStateOf(Screen.TODAY) }   // every start begins with the Today board (orientation)
            var fromHomework by remember { mutableStateOf(false) }
            // Back from an activity: to today's homework when it was opened from there, else home.
            val home = { app.sound.stop(); screen = if (fromHomework) Screen.HOMEWORK else Screen.HOME }
            BoxWithConstraints(Modifier.fillMaxSize().background(Pal.paper)) {
              CompositionLocalProvider(LocalScreen provides DpSize(maxWidth, maxHeight)) {
                when (screen) {
                    Screen.HOME -> Home(app, exit = ::exitApplication) { fromHomework = false; screen = it }
                    Screen.HOMEWORK -> HomeworkScreen(app, open = { h ->
                        fromHomework = true
                        app.numbersStart = when (h.place) { srh.desk.Place.LESSON -> "lesson:" + h.lessonId; srh.desk.Place.NUMBERS -> "practice"; else -> "menu" }
                        screen = h.place.screen()
                    }) { fromHomework = false; app.sound.stop(); screen = Screen.HOME }
                    Screen.TODAY -> TodayScreen(app, home)
                    Screen.NAMING -> NamingScreen(app, home)
                    Screen.SORT -> SortScreen(app, home)
                    Screen.MEMORY -> MemoryScreen(app, home)
                    Screen.WORDSEARCH -> WordSearchScreen(app, home)
                    Screen.CLOZE -> SentencesScreen(app, build = false, back = home)
                    Screen.BUILD -> SentencesScreen(app, build = true, back = home)
                    Screen.CLEAR -> ClearSpeechScreen(app, home)
                    Screen.SCAN -> ScanScreen(app, home)
                    Screen.NUMBERS -> { val st = remember { app.numbersStart.also { app.numbersStart = "menu" } }; NumbersScreenAt(app, st, home) }
                    Screen.LISTEN -> ListenScreen(app, home)
                    Screen.CARER -> CarerScreen(app, onFullScreen = { state.placement = if (it) WindowPlacement.Fullscreen else WindowPlacement.Maximized }, close = ::exitApplication, back = home)
                }
              }
            }
        }
    }
}

/** Home: today's date at the top, then the seven activities in one column. The carer's settings open on a long press. */
@Composable fun Home(app: App, exit: () -> Unit = {}, go: (Screen) -> Unit) {
    var leaving by remember { mutableStateOf(false) }
    val t = remember { now() }
    Frame(app.store, "主頁", null) {
        val l = Orientation.lines(t)
        T("${l[0]}　${l[1]}　${l[2]}", 26.sp, FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        // Today's homework first: the one place to start each day.
        val hw = remember { homework(app) }
        val left = hw.count { !it.finished }
        Btn(if (left == 0) "今日功課：全部完成" else "今日功課（還有 $left 項）", look = if (left == 0) Look.RIGHT else Look.PRIMARY, height = 76.dp, size = 30.sp) { go(Screen.HOMEWORK) }
        KeyAction(androidx.compose.ui.input.key.Key.Spacebar) { go(Screen.HOMEWORK) }
        Spacer(Modifier.height(16.dp))
        val items = listOf("今天" to Screen.TODAY, "找字：說出名稱" to Screen.NAMING, "分類：哪些是同一類" to Screen.SORT, "填充：把詞語填進句子" to Screen.CLOZE, "砌句：把詞語砌成句子" to Screen.BUILD, "說清楚：慢慢讀句子" to Screen.CLEAR, "掃描：找到橙線" to Screen.SCAN, "數字和時間" to Screen.NUMBERS, "遊戲：記憶、找字、看缺口、找用品" to Screen.MEMORY, "聽新聞和經文" to Screen.LISTEN)
        items.forEachIndexed { i, (label, s) ->
            Btn(label, height = 42.dp, size = 23.sp) { go(s) }
            if (i < Keys.numbers.size) KeyAction(Keys.numbers[i]) { go(s) }
            Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.weight(1f))
        if (Offline.status.isNotBlank()) { T(Offline.status, 20.sp, FontWeight.SemiBold, Pal.muted); Spacer(Modifier.height(8.dp)) }
        // Carer settings: press and hold (about half a second), so a single click does not open them.
        Box(Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { go(Screen.CARER) }) }.padding(8.dp)) {
            T("照顧者設定（按住不放）", 18.sp, color = Pal.muted)
        }
        // Leaving the app: one click asks, a second confirms (a stray click does not close it). Practice is saved after every answer.
        Actions {
            if (!leaving) Act("離開程式") { leaving = true }
            else { T("確定離開？", 24.sp, FontWeight.Bold); Act("取消") { leaving = false }; Act("離開", primary = true) { app.sound.stop(); exit() } }
        }
    }
}
