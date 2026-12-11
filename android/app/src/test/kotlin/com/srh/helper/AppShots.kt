package com.srh.helper

import android.app.Application
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import srh.core.Lang

/** The real app shell (MainActivity): the first screen. Carer language English and Chinese. */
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
    @Test fun start() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Store(app).apply { pin = "1234"; lang = Lang.YUE; carerLang = v.lang; driftOn = false; hintSeen = true }
        RuntimeEnvironment.setFontScale(v.font)
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
            captureScreenRoboImage("$SHOT_DIR/p00-app-start__${v.tag}.png")
            Layout.check(rule, "p00-app-start__${v.tag}", patient = true, keys = emptySet())
            // The carer PIN dialog (an AlertDialog with a text field) never lets Compose go idle under Robolectric, so it cannot be captured here.
            Layout.note("c00-pin-dialog__${v.tag}\tNOT RENDERED\tAlertDialog with a text field never goes idle under Robolectric; check it on the phone")
        }
    }
}
