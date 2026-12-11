package com.srh.helper

import android.app.Application
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import srh.core.Lang

/** The real app shell (MainActivity): first screen and the carer PIN dialog. Carer language English and Chinese. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi", sdk = [34])
class AppShots(private val v: V) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = carerVariants.map { arrayOf<Any>(it) }
    }
    @get:Rule val rule = createEmptyComposeRule()

    @OptIn(ExperimentalRoborazziApi::class)
    @Test fun startAndPin() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Store(app).apply { pin = "1234"; lang = Lang.YUE; carerLang = v.lang; driftOn = false; hintSeen = true }
        RuntimeEnvironment.setFontScale(v.font)
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
            captureScreenRoboImage("$SHOT_DIR/p00-app-start__${v.tag}.png")
            Layout.check(rule, "p00-app-start__${v.tag}", patient = true, keys = emptySet())
            val carer = srh.core.TextBank.ui("who.carer", Lang.YUE).let { if (srh.core.Written.style == srh.core.WrittenStyle.CANTONESE) it else srh.core.Written.show(it) }
            rule.onAllNodes(hasText(carer) and hasClickAction())[0].performClick()
            // A dialog with a text field never lets Espresso's idle check pass under Robolectric, so only the dialog window is captured.
            // Recorded in the layout report instead of failing the run.
            runCatching {
                rule.mainClock.advanceTimeBy(1000); rule.waitForIdle()
                rule.onAllNodes(isDialog())[0].captureToImage().asAndroidBitmap().captureRoboImage("$SHOT_DIR/c00-pin-dialog-app__${v.tag}.png")
                Layout.check(rule, "c00-pin-dialog-app__${v.tag}", patient = false, keys = emptySet())
            }.onFailure { Layout.note("c00-pin-dialog-app__${v.tag}\tNOT RENDERED\t${it.javaClass.simpleName}: ${it.message?.lineSequence()?.firstOrNull()?.take(160)}") }
        }
    }
}
