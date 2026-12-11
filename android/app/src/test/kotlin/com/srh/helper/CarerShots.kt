package com.srh.helper

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import srh.core.SessionMode

/** Every carer screen, carer language English and Chinese, at font scale 1.0 and 1.3. Most run with a few weeks of practice in the log. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class CarerShots(v: V) : ShotTest(v, carerArea = true) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = carerVariants.map { arrayOf<Any>(it) }
    }

    private fun area(seed: Boolean = true) {
        if (seed) seedLog()
        show { CarerArea(c, {}, { _, _, _ -> }, mic, { _, _, _ -> }) }
    }
    private fun tr(s: String) = CarerText.tr(s)
    private fun tab(label: String) = click(tr(label))
    private fun setting(title: String): Boolean { tab("Settings"); scrollTo(tr(title)); return click(tr(title)) }
    /** A row on a Settings sub-page (Practice, Data, ...). */
    private fun subSetting(page: String, title: String): Boolean { if (!setting(page)) return false; scrollTo(tr(title)); return click(tr(title)) }
    /** Scrolls the first scrolling container down by about one screen. */
    private fun scrollPage() {
        runCatching { rule.onAllNodes(hasScrollAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))[0].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 900f) } }
        settle(500)
    }
    private fun missing(name: String, why: String) = Layout.note("${name}__${v.tag}\tNOT RENDERED\t$why")

    @Test fun dashboardEmpty() { area(seed = false); logRead(); shot("c01-dashboard-empty") }
    @Test fun dashboard() { area(); logRead(); shot("c01-dashboard"); scrollPage(); shot("c01-dashboard-2") }

    @Test fun library() { area(); tab("Library"); shot("c02-library"); scrollPage(); shot("c02-library-2") }
    @Test fun libraryCategory() {
        area(); tab("Library")
        val cat = c.bank.words.map { it.category }.distinct().sorted().firstOrNull() ?: return
        // The Group menu holds the categories.
        if (!click(tr("All"))) { missing("c02-library-category", "Group menu not found"); return }
        shot("c02-library-group-menu", screen = true)
        click(cat); shot("c02-library-category")
    }
    @Test fun addWord() { area(); tab("Library"); if (click(tr("Add word"))) shot("c03-add-word") else missing("c03-add-word", "Add word button not found") }
    @Test fun libraryWordOpen() {
        area(); tab("Library")
        if (!click(tr("Photo · Voice"))) { missing("c02-library-word", "word tools not found"); return }
        shot("c02-library-word")
    }

    @Test fun checkIn() { area(); logRead(); if (click(tr("Run a check-in"))) shot("c04-check-in") else missing("c04-check-in", "row not found") }
    @Test fun checkSession() {
        seedLog()
        show { CheckSession(c, SessionMode.BASELINE, c.bank.baseline.take(20), lang) {} }
        shot("c05-check-session")
    }

    /** The dashboard and Progress read the log off the main thread: wait until "Reading the practice log…" has gone. */
    private fun logRead() { runCatching { rule.waitUntil(20_000) { !has(tr("Reading the practice log…")) } }; settle() }

    private fun progress(sub: String?, name: String) {
        area(); tab("Progress")
        if (sub != null && !click(tr(sub))) { missing(name, "tab $sub not found"); return }
        // The analytics are computed off the main thread: wait until "Reading the practice log…" has gone.
        runCatching { rule.waitUntil(20_000) { !has(tr("Reading the practice log…")) } }
        settle()
        shot(name); scrollPage(); shot("$name-2")
    }
    @Test fun progressOverview() = progress(null, "c06-progress-overview")
    @Test fun progressCharts() = progress("Charts", "c06-progress-charts")
    @Test fun progressCheckins() = progress("Check-ins", "c06-progress-checkins")
    @Test fun progressTables() = progress("Tables", "c06-progress-tables")
    @Test fun progressWords() = progress("Words", "c06-progress-words")
    @Test fun progressGames() = progress("Games", "c06-progress-games")
    @Test fun progressMaps() = progress("Maps", "c06-progress-maps")
    @Test fun progressExport() = progress("Export", "c06-progress-export")

    @Test fun settings() {
        area(); tab("Settings"); shot("c07-settings-1")
        scrollPage(); shot("c07-settings-2")
    }
    private fun page(title: String, name: String, pages: Int = 2) {
        area()
        if (!setting(title)) { missing(name, "Settings row \"$title\" not found"); return }
        shot(name)
        for (i in 2..pages) { scrollPage(); shot("$name-$i") }
    }
    @Test fun settingsPractice() = page("Practice", "c07-settings-practice", pages = 3)
    @Test fun settingsPatient() = page("Patient screen", "c07-settings-patient", pages = 3)
    @Test fun settingsLock() = page("Lock and PIN", "c07-settings-lock", pages = 1)
    @Test fun settingsData() = page("Data", "c07-settings-data", pages = 1)

    private fun route(title: String, name: String, pages: Int = 2) {
        area()
        if (!setting(title)) { missing(name, "Settings row \"$title\" not found"); return }
        shot(name)
        for (i in 2..pages) { scrollPage(); shot("$name-$i") }
    }
    @Test fun profile() = route("Patient profile", "c08-profile")
    @Test fun games() { area(); if (subSetting("Practice", "Games")) { shot("c09-games-settings"); scrollPage(); shot("c09-games-settings-2") } else missing("c09-games-settings", "row not found") }
    @Test fun online() = route("Azure speech checking", "c10-online", pages = 5)
    /** The Azure page with a key saved (switches, Download voices now, voice choices): what the carer sees after Save key. Used for the setup guide. */
    @Test fun onlineWithKey() {
        c.online.azureRegion = "eastasia"; OnlineHub.testAzureKey = "0123456789abcdef0123456789abcdef"
        try {
            area()
            if (!setting("Azure speech checking")) { missing("c10-online-key", "Settings row not found"); return }
            // The number of words to download is counted off the main thread.
            runCatching { rule.waitUntil(20_000) { !has(tr("Counting the words to download…")) } }; settle()
            shot("c10-online-key")
            for (i in 2..7) { scrollPage(); shot("c10-online-key-$i") }
        } finally { OnlineHub.testAzureKey = null }
    }
    @Test fun backup() { area(); if (subSetting("Data", "Backup and restore")) { shot("c11-backup"); scrollPage(); shot("c11-backup-2") } else missing("c11-backup", "row not found") }
    @Test fun help() = route("How to use", "c12-help", pages = 3)
    @Test fun credits() = route("Credits and licences", "c13-credits")
    @Test fun speechDialog() {
        area()
        if (!subSetting("Data", "Speech recognition")) { missing("c14-speech-dialog", "row not found"); return }
        shot("c14-speech-dialog", screen = true)
    }

    @Test fun placement() {
        area()
        if (!subSetting("Practice", "Placement assessment")) { missing("c15-placement", "row not found"); return }
        shot("c15-placement-intro")
        if (!click(tr("Start"))) { missing("c15-placement-step", "Start not found"); return }
        // Each part: capture its first step, then skip to the next part.
        for (i in 1..10) {
            shot("c15-placement-step-$i")
            if (!click(tr("Skip this part"))) break
        }
        shot("c15-placement-end")
    }
}
