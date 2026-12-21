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
        shot("05-numbers") { NumbersScreen(app) {} }
        for (k in NumKind.values()) for (lv in listOf(1, 3, 5)) {
            val t = Numbers.make(k, lv, Rng(11))
            shot("06-num-${k.name.lowercase()}-$lv") { NumberTaskView(app, t, {}, {}) { _, _, _, _ -> } }
        }
        for (l in srh.desk.Lessons.all(now())) shot("08-lesson-${l.id}") { LessonView(app, l) {} }
        for ((n, v) in listOf("right" to srh.core.Verdict.RIGHT, "close" to srh.core.Verdict.CLOSE, "wrong" to srh.core.Verdict.NOT_YET))
            shot("09-verdict-$n") { Frame(app.store, "找字：說出名稱", {}) { VerdictPanel(v, "蘋果", "平果", true) } }
        shot("10-options-answered") { Frame(app.store, "今天", {}) { Options(listOf("星期一", "星期二", "星期三"), 2, 0) {} } }
        val clock = srh.desk.Lessons.clock
        for (i in listOf(2, 6, 9, 10)) shot("11-clock-step-$i") { LessonView(app, clock, start = i) {} }
        shot("13-lesson-equation-3") { LessonView(app, srh.desk.Lessons.equation, start = 2) {} }
        shot("13-lesson-equation-6") { LessonView(app, srh.desk.Lessons.equation, start = 5) {} }
        shot("13-lesson-read-2") { LessonView(app, srh.desk.Lessons.readNumbers, start = 1) {} }
        shot("13-lessons-list") { NumbersScreenAt(app, "lessons") }
        shot("12-clockplay") { ClockPlay(app) {} }
        shot("07-carer") { CarerScreen(app, {}, {}, {}) }
        app.sound.stop()
    }
}
