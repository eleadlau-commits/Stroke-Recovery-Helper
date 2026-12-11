package com.srh.helper

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Before
import org.junit.Rule
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import srh.core.Hand
import srh.core.Lang
import srh.core.SessionEngine
import srh.core.SessionMode
import srh.core.Settings
import srh.core.SupportStage
import srh.core.Verdict
import srh.core.Written
import srh.core.WrittenStyle
import java.io.File

/**
 * Screenshot test support (docs/screenshots.md). Every screen is rendered on the JVM by Robolectric (native graphics) at a small phone,
 * 360 x 640 dp, at font scale 1.0 and 1.3, and saved as a PNG under build/outputs/roborazzi. Each shot also runs an automatic layout check
 * ([Layout]) whose findings go to build/outputs/roborazzi/layout-report.txt. Findings never fail the test; the CI "Layout gate" step fails the build on OFF SCREEN or KEY BUTTON findings on patient (p*) screens.
 */
data class V(val tag: String, val lang: Lang, val font: Float) {
    override fun toString() = tag
}

val patientVariants = listOf(V("yue", Lang.YUE, 1f), V("en", Lang.EN, 1f), V("yue-fs130", Lang.YUE, 1.3f), V("en-fs130", Lang.EN, 1.3f))
/** Carer variants: [V.lang] is the carer UI language (YUE = Chinese). */
val carerVariants = listOf(V("en", Lang.EN, 1f), V("zh", Lang.YUE, 1f), V("en-fs130", Lang.EN, 1.3f), V("zh-fs130", Lang.YUE, 1.3f))

const val SHOT_DIR = "build/outputs/roborazzi"

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi", sdk = [34])
abstract class ShotTest(val v: V, private val carerArea: Boolean) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    lateinit var c: Ctx
    val app: Application get() = ApplicationProvider.getApplicationContext()
    /** Patient language for this run (carer runs practise in Cantonese). */
    val lang: Lang get() = if (carerArea) Lang.YUE else v.lang
    val mic: ((Boolean) -> Unit) -> Unit = { cb -> cb(false) }

    @Before fun baseSetUp() {
        CarerText.load(app)
        CarerText.lang = if (carerArea) v.lang else Lang.EN
        val store = Store(app)
        store.lang = lang
        store.driftOn = false      // the home drift is the only looping motion; a still frame is what we want
        store.hintSeen = true
        Written.style = store.writtenStyle
        c = Ctx(store, Audio(app), app)
    }

    /** Renders [content] the way the app shell does (MainActivity.App): theme, access settings, carer translation, safe-area padding. */
    fun show(content: @Composable () -> Unit) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, v.font)) {
                val access = Access(c.store.textScale, c.store.tileScale, c.store.highContrast, c.store.tapGuardMs, c.store.audioOnly, c.store.hand)
                CompositionLocalProvider(LocalAccess provides access, LocalCarerUi provides carerArea) {
                    val body: @Composable () -> Unit = {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Box(Modifier.safeDrawingPadding()) { content() } }
                    }
                    if (carerArea) CarerTheme(body) else PatientTheme(body)
                }
            }
        }
        settle()
    }

    /** Lets time pass on the test clock (effects, one-shot animations, delays). The clock also advances by itself while the UI is busy. */
    fun settle(ms: Long = 1500) {
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /**
     * Saves the screen as <name>__<variant>.png and checks its layout. [screen]: capture every window (a dialog over its screen).
     * [dialog]: capture only the dialog window (for dialogs with a text field, which never let Espresso's idle check pass under Robolectric).
     */
    @OptIn(ExperimentalRoborazziApi::class)
    fun shot(name: String, screen: Boolean = false, dialog: Boolean = false) {
        val file = "$SHOT_DIR/${name}__${v.tag}.png"
        if (dialog) {
            // Roborazzi's node capture waits through Espresso, which never sees a dialog with a text field as idle here; Compose's own capture works.
            val bmp = runCatching { rule.onAllNodes(isDialog())[0].captureToImage().asAndroidBitmap() }
                .getOrElse { Layout.note("${name}__${v.tag}\tNOT RENDERED\t${it.javaClass.simpleName}: ${it.message?.lineSequence()?.firstOrNull()?.take(160)}"); return }
            bmp.captureRoboImage(file)
        }
        else if (screen) captureScreenRoboImage(file) else rule.onRoot().captureRoboImage(file)
        Layout.check(rule, "${name}__${v.tag}", patient = !carerArea, keys = keyLabels())
    }

    /** Text as the screen shows it: patient Chinese follows the written style, carer text follows the carer language. */
    fun shown(s: String): String = if (carerArea) CarerText.tr(s) else if (Written.style == WrittenStyle.CANTONESE) s else Written.show(s)
    fun ui(key: String) = c.uiText(key, lang)

    private fun keyLabels(): Set<String> = if (carerArea) setOf("Next", "Done", "Skip this part", "Right", "Not yet", "Start", "Open", "Save").map { CarerText.tr(it) }.toSet()
        else listOf("next", "skip", "done", "stop", "self.got", "self.said", "self.not", "hint", "showme", "carer.right", "carer.notyet", "listen", "back").map { ui(it) }.toSet()

    /** Clicks the first clickable node showing [text] (scrolling to it when it sits in a scrolling list). False if there is none. */
    fun click(text: String, substring: Boolean = false): Boolean {
        val all = rule.onAllNodesWithText(text, substring = substring)
        val n = all.fetchSemanticsNodes().size
        for (i in 0 until n) {
            val node = all[i]
            val sn = node.fetchSemanticsNode()
            if (SemanticsActions.OnClick !in sn.config && generateSequence(sn.parent) { it.parent }.none { SemanticsActions.OnClick in it.config }) continue
            runCatching { node.performScrollTo() }
            node.performClick()
            settle()
            return true
        }
        return false
    }
    fun has(text: String, substring: Boolean = false) = rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    /** Scrolls the first scrolling container until the node with [text] is on screen. */
    fun scrollTo(text: String) {
        runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(text)) }
        settle(300)
    }

    /** A few weeks of plausible practice in the log, so carer progress screens show data. Uses the real session engine with a fake clock. */
    fun seedLog(days: Int = 14) {
        val day = 86_400_000L
        var t = System.currentTimeMillis() - days * day
        val rnd = kotlin.random.Random(7)
        for (d in 0 until days) {
            if (d % 3 == 1) { t += day; continue }
            val l = if (d % 2 == 0) Lang.YUE else Lang.EN
            val items = c.practiceIds().shuffled(rnd).take(6)
            runCatching {
                val clock = { t }
                val e = SessionEngine(c.clf, c.lex, items, Settings(l, l, l, Hand.EITHER, 10), clock, "seed$d", SessionMode.TRAIN)
                var n = 0
                while (!e.finished && n < 30) {
                    val p = e.current() ?: break
                    if (p.modelOnly) e.advance()
                    else if (p.stage == SupportStage.ERRORLESS) e.record(Verdict.RIGHT)
                    else e.record(listOf(Verdict.RIGHT, Verdict.CLOSE, Verdict.NOT_YET)[rnd.nextInt(3)])
                    t += 25_000; n++
                }
                c.store.append(e.drainLog())
            }
            if (d % 5 == 0) runCatching {
                val clock = { t }
                val e = SessionEngine(c.clf, c.lex, c.bank.baseline.take(20), Settings(l, l, l, Hand.EITHER, 30), clock, "check$d", SessionMode.BASELINE)
                var n = 0
                while (!e.finished && n < 40) { e.current() ?: break; e.record(if (rnd.nextInt(3) == 0) Verdict.NOT_YET else Verdict.RIGHT); t += 15_000; n++ }
                c.store.append(e.drainLog())
            }
            t += day
        }
        c.reload()
    }
}

/**
 * Automatic layout check, run on every shot. Writes one line per finding to layout-report.txt:
 *  TEXT CUT      a text does not fit its box (cut off or ellipsised)
 *  OFF SCREEN    a button or text outside a scrolling list reaches past the 360 x 640 dp window
 *  CLIPPED       a button or text outside a scrolling list is partly hidden by its parent
 *  KEY BUTTON    an action button (Next, Skip, I got it, ...) is not fully visible without scrolling
 *  NEEDS SCROLL  (patient screens) a tappable thing is below the fold of a scrolling screen
 *  WORD BROKEN   a line ends in the middle of a word
 */
object Layout {
    private val report = File("$SHOT_DIR/layout-report.txt")
    @Synchronized fun note(line: String) { report.parentFile?.mkdirs(); report.appendText(line + "\n") }

    fun check(rule: ComposeTestRule, shot: String, patient: Boolean, keys: Set<String>) {
        val out = LinkedHashSet<String>()
        val nodes = runCatching { rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes(atLeastOneRootRequired = false) }
            .getOrElse { note("$shot\tCHECK FAILED\t${it.javaClass.simpleName}: ${it.message?.take(200)}"); return }
        for (n in nodes) runCatching { checkNode(n, patient, keys, out) }
        out.forEach { note("$shot\t$it") }
    }

    private fun label(n: SemanticsNode): String {
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ")?.takeIf { it.isNotBlank() }?.let { return it }
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.takeIf { it.isNotBlank() }?.let { return it }
        for (ch in n.children) label(ch).takeIf { it.isNotEmpty() }?.let { return it }
        return ""
    }

    private fun checkNode(n: SemanticsNode, patient: Boolean, keys: Set<String>, out: MutableSet<String>) {
        val co = n.layoutInfo.coordinates
        if (!co.isAttached) return
        val dens = n.layoutInfo.density.density
        val root = co.findRootCoordinates().size
        val pos = co.positionInRoot()
        val full = Rect(pos.x, pos.y, pos.x + co.size.width, pos.y + co.size.height)
        if (full.width <= 0f || full.height <= 0f) return
        val vis = co.boundsInRoot()
        val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ")
        val clickable = SemanticsActions.OnClick in n.config
        if (text == null && !clickable) return
        val name = label(n).replace("\n", " ").take(60)
        val inScroll = generateSequence(n.parent) { it.parent }.any { SemanticsActions.ScrollBy in it.config || SemanticsActions.ScrollToIndex in it.config }
        fun dp(r: Rect) = "[${(r.left / dens).toInt()},${(r.top / dens).toInt()} - ${(r.right / dens).toInt()},${(r.bottom / dens).toInt()} dp]"
        val slack = 1.5f * dens
        val outside = full.right > root.width + slack || full.bottom > root.height + slack || full.left < -slack || full.top < -slack
        val hidden = vis.width * vis.height < full.width * full.height * 0.95f

        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.let { a ->
            val l = mutableListOf<TextLayoutResult>()
            // Not hasVisualOverflow: it is also true for a fraction of a pixel of glyph overhang. Real cuts: lines dropped, an ellipsis,
            // or the text taller than its box by more than 1.5 dp.
            if (a(l)) l.firstOrNull()?.let { r ->
                val mp = r.multiParagraph
                val cut = mp.didExceedMaxLines || (r.lineCount > 0 && r.isLineEllipsized(r.lineCount - 1)) || mp.height > r.size.height + slack
                if (cut && !(inScroll && hidden)) out += "TEXT CUT\t\"$name\" ${dp(full)} (${mp.lineCount} lines, needs ${(mp.height / dens).toInt()} dp tall, has ${(r.size.height / dens).toInt()})"
                // a line that ends inside a Latin word ("Near/ly", "cabbag/e")
                val t = r.layoutInput.text.text
                val broken = (0 until r.lineCount - 1).any { i -> val e = r.getLineEnd(i); e in 1 until t.length && t[e - 1].isLetter() && t[e].isLetter() && t[e - 1].code < 0x2E80 && t[e].code < 0x2E80 }
                if (broken) out += "WORD BROKEN\t\"$name\" ${dp(full)} (a line ends inside a word)"
            }
        }
        if (!inScroll && outside) out += "OFF SCREEN\t\"$name\" ${dp(full)} window ${(root.width / dens).toInt()}x${(root.height / dens).toInt()} dp"
        else if (!inScroll && hidden && vis.width > 0f) out += "CLIPPED\t\"$name\" ${dp(full)} visible ${dp(vis)}"
        val inClickable = generateSequence(n.parent) { it.parent }.any { SemanticsActions.OnClick in it.config }
        if (name in keys && (clickable || !inClickable) && (hidden || outside)) out += "KEY BUTTON\t\"$name\" not fully visible ${dp(full)}" + if (inScroll) " (scroll needed)" else ""
        if (patient && clickable && inScroll && full.bottom > root.height + slack && name !in keys) out += "NEEDS SCROLL\t\"$name\" ${dp(full)}"
    }
}
