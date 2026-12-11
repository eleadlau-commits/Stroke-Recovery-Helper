package com.srh.helper

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import srh.games.Game

/** Every patient screen, in Cantonese and English, at font scale 1.0 and 1.3. */
@RunWith(ParameterizedRobolectricTestRunner::class)
class PatientShots(v: V) : ShotTest(v, carerArea = false) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = patientVariants.map { arrayOf<Any>(it) }
    }

    private fun module(id: String) = show { Modules.byId(id).Run(Env(c, mic), lang) {} }

    @Test fun who() { show { WhoScreen(c, {}, {}, {}) }; shot("p01-who") }

    @Test fun home() {
        c.store.hintSeen = false
        show { PatientHome(c, { _, _ -> }, { _, _ -> }, {}, {}) }
        shot("p02-home-first-run")
        click("OK")   // dismiss the carer hint
        shot("p02-home")
    }

    @Test fun groups() {
        // Separate compositions: setContent can only be called once per test, so the other groups have their own tests.
        show { GroupScreen(c, "words", lang, { _, _ -> }, {}) }; shot("p03-group-words")
    }
    @Test fun groupPeople() { show { GroupScreen(c, "people", lang, { _, _ -> }, {}) }; shot("p03-group-people") }
    @Test fun groupTogether() { show { GroupScreen(c, "together", lang, { _, _ -> }, {}) }; shot("p03-group-together") }
    @Test fun between() { show { BetweenScreen(c, lang, true, {}, {}) }; shot("p04-between-today") }
    @Test fun done() { show { DoneScreen(c, lang) {} }; shot("p05-done") }

    @Test fun match() {
        module("match"); shot("p10-match-1")
        // tap the first picture choice (any clickable that is not Stop/Back)
        val stop = setOf(ui("stop"), ui("back"), ui("tired"))
        val nodes = rule.onAllNodes(hasClickAction())
        val n = nodes.fetchSemanticsNodes().size
        for (i in 0 until n) {
            val sn = nodes[i].fetchSemanticsNode()
            val t = sn.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") ?: ""
            if (t in stop) continue
            nodes[i].performClickSafe(); settle(300); shot("p10-match-2-after-tap"); break
        }
    }

    @Test fun say() {
        module("say"); shot("p11-say-1")
        // Walk the session: errorless "say it with me" items first, then naming with hints. Capture praise and each new state once.
        val seen = HashSet<String>()
        var step = 0
        while (step < 30) {
            step++
            when {
                has(ui("hint")) && "hint" !in seen -> { seen += "hint"; shot("p11-say-naming"); click(ui("hint")); shot("p11-say-hint-1"); click(ui("hint")); shot("p11-say-hint-2"); click(ui("showme")); shot("p11-say-showme") }
                has(ui("self.said")) -> { clickNow(ui("self.said")); if ("praise" !in seen) { seen += "praise"; shot("p11-say-praise") }; settle(1500); if ("errorless2" !in seen) { seen += "errorless2"; shot("p11-say-2") } }
                has(ui("self.got")) -> { click(ui("self.got")) }
                has(ui("next")) -> click(ui("next"))
                else -> break
            }
            if ("hint" in seen && "showme-done" !in seen) { seen += "showme-done"; break }
        }
    }

    /**
     * Say it hint states for two words: Thursday (no "what is it for" or "where": group, the day before, a sentence to finish, first sound)
     * and cup (every cue). Each Hint tap is captured, so every line the ladder can show is seen at font 1.3.
     */
    @Test fun sayHintsPerItem() {
        show { SayScreen(c, lang, {}, only = listOf("thursday", "cup")) }
        var step = 0; var word = 0
        while (step++ < 40 && word < 2) {
            when {
                has(ui("hint")) -> {
                    val w = if (word == 0) "thursday" else "cup"
                    shot("p11-say-$w-0-naming")
                    var n = 1
                    while (n <= 8 && hintEnabled()) { click(ui("hint")); shot("p11-say-$w-$n"); n++ }
                    click(ui("showme")); click(ui("self.got")); settle(1500); word++
                }
                has(ui("self.said")) -> { clickNow(ui("self.said")); settle(1500) }
                has(ui("self.got")) -> click(ui("self.got"))
                has(ui("next")) -> click(ui("next"))
                else -> break
            }
        }
    }
    private fun hintEnabled(): Boolean = rule.onAllNodes(hasText(ui("hint")) and androidx.compose.ui.test.isEnabled()).fetchSemanticsNodes().isNotEmpty()

    /**
     * 站 (stand) under 書面語 (the default style) with the default voice ("Written form"): the written form with its own Jyutping (zaam6),
     * said as written. Show me plays the word and offers the try-again path (no speech checker here: Listen again and the self-ratings);
     * a miss goes to the model step.
     */
    @Test fun sayWrittenForm() = sayStand("p11-say-stand")
    /** "Split by task": 站 zaam6 as the label, and under it the spoken word that is said and practised (企 kei5). */
    @Test fun sayWrittenFormSplit() { c.setSpeechTarget(srh.core.SpeechTarget.SPLIT); sayStand("p11-say-stand-split") }
    /** "eat" under 書面語, default voice ("Written form"): 吃 hek3, said as written. */
    @Test fun sayEatWritten() {
        show { SayScreen(c, lang, {}, only = listOf("eat")) }
        shot("p11-say-eat-naming")
        if (click(ui("showme"))) shot("p11-say-eat-showme")
    }
    /** "eat" with "Split by task" (the referee's example): 吃 hek3 as the label, 食 sik6 (what is said) under it. */
    @Test fun sayEatSplit() {
        c.setSpeechTarget(srh.core.SpeechTarget.SPLIT)
        show { SayScreen(c, lang, {}, only = listOf("eat")) }
        shot("p11-say-eat-split-naming")
        if (click(ui("showme"))) shot("p11-say-eat-split-showme")
    }
    /** The same under Both: the written line and its Jyutping, then the spoken line with its own. */
    @Test fun sayWrittenFormBoth() { c.store.writtenStyle = srh.core.WrittenStyle.BOTH; srh.core.Written.style = srh.core.WrittenStyle.BOTH; sayStand("p11-say-stand-both") }
    private fun sayStand(name: String) {
        show { SayScreen(c, lang, {}, only = listOf("stand")) }
        shot("$name-naming")
        if (click(ui("showme"))) shot("$name-showme")
        clickNow(ui("self.not")); settle(2500); shot("$name-model")
    }

    /** Talk board: Yes and No sit under their own "Answer" caption, with a tick and a cross, apart from the phrases. */
    @Test fun boardAnswer() {
        module("board")
        org.junit.Assert.assertTrue("Answer caption", has(ui("answer")))
        shot("p19-talk-board-answer")
    }

    @Test fun sayTogether() { module("together"); shot("p12-together-say") }
    @Test fun yesNo() { c.store.noSpeech = true; module("say"); shot("p13-yesno") }
    @Test fun sayCarerPresent() { c.store.carerPresent = true; module("say"); shot("p14-say-carer-present") }

    @Test fun repeat() { module("repeat"); shot("p15-repeat"); clickNow(ui("self.got")); shot("p15-repeat-after-got-it") }
    @Test fun phrases() { module("phrases"); shot("p16-phrases") }
    @Test fun read() { module("read"); shot("p17-read-aloud") }
    @Test fun readTogether() { module("readtogether"); shot("p17-read-together") }
    @Test fun build() { module("build"); shot("p18-build-word") }
    @Test fun board() { module("board"); shot("p19-talk-board") }
    @Test fun chat() { module("chat"); shot("p20-photo-chat") }
    @Test fun talk() { module("talk"); shot("p21-talk-online") }
    @Test fun describe() { module("describe"); shot("p22-describe-online") }
    @Test fun pace() { module("pace"); shot("p23-pace") }
    @Test fun gamesToday() { module("gamestoday"); waitHub(); shot("p24-games-today") }
    @Test fun gamesHub() { module("games"); waitHub(); shot("p25-games-hub") }

    /** The hub reads the content pack on a background thread: wait until "Getting ready" has gone (it was captured half the time). */
    private fun waitHub() {
        val loading = listOf("準備緊…", "Getting ready…").map { shown(it) }
        runCatching { rule.waitUntil(20_000) { loading.none { has(it) } } }
        settle(300)
    }

    @Test fun selfCue() {
        // item-specific: Thursday has three questions (group, what comes before, first sound), cup four; then the icon-only and hidden stages
        show { Column(Modifier.fillMaxSize().padding(16.dp)) { SelfCueCard(c, lang, 0, "thursday") {}; SelfCueCard(c, lang, 0, "cup") {}; SelfCueCard(c, lang, 0, "angry") {}; SelfCueCard(c, lang, 1, "cup") {}; SelfCueCard(c, lang, 2, "cup") {} } }
        shot("p26-self-cue-card-stages-0-1-2")
    }

    /** One test per game: only that game is switched on, so the hub shows one tile; tap it and capture the first question. */
    private fun game(g: Game) {
        val gs = GameSettings(app)
        gs.disabled = Game.values().toSet() - g
        gs.allowUncheckedYue = true
        module("games")
        waitHub()
        if (!click(shown(g.title.of(lang)))) { Layout.note("p30-game-${g.name.lowercase()}__${v.tag}\tNOT RENDERED\tgame tile not on the hub (not playable here)"); return }
        settle(500)
        shot("p30-game-${g.name.lowercase()}")
    }
    @Test fun gameScan() = game(Game.SCAN)
    @Test fun gameShopping() = game(Game.SHOPPING)
    @Test fun gameSequence() = game(Game.SEQUENCE)
    @Test fun gamePairs() = game(Game.PAIRS)
    @Test fun gamePattern() = game(Game.PATTERN)
    @Test fun gameOdd() = game(Game.ODD)
    @Test fun gameCategory() = game(Game.CATEGORY)
    @Test fun gameAnswer() = game(Game.ANSWER)
    @Test fun gameLink() = game(Game.LINK)
    @Test fun gameWeb() = game(Game.WEB)
    @Test fun gameAction() = game(Game.ACTION)
    @Test fun gameYesNo() = game(Game.YESNO)
    @Test fun gameFollow() = game(Game.FOLLOW)
    @Test fun gameSentence() = game(Game.SENTENCE)
    @Test fun gameScript() = game(Game.SCRIPT)
    @Test fun gameSteps() = game(Game.STEPS)
    @Test fun gameWrite() = game(Game.WRITE)
    @Test fun gameCart() = game(Game.CART)
    @Test fun gamePca() = game(Game.PCA)
    @Test fun gameOrient() = game(Game.ORIENT)
    @Test fun gameCalc() = game(Game.CALC)
    @Test fun gameStory() = game(Game.STORY)
    @Test fun gameDescribe() = game(Game.DESCRIBE)
    @Test fun gameClock() = game(Game.CLOCK)
    @Test fun gameMatchClock() = game(Game.MATCHCLOCK)
    @Test fun gameMoney() = game(Game.MONEY)
    @Test fun gameDescribeIt() = game(Game.DESCRIBE_IT)
    @Test fun gameFeatures() = game(Game.FEATURES)
    @Test fun gameWordMatch() = game(Game.WORDMATCH)
    @Test fun gameGroup() = game(Game.GROUP)
    @Test fun gameTogether() = game(Game.TOGETHER)
    @Test fun gameVerbs() = game(Game.VERBS)
    @Test fun gameMissing() = game(Game.MISSING)

    private fun SemanticsNodeInteraction.performClickSafe() { runCatching { performClick() } }
    /** Clicks without settling, so a short-lived state (praise) can be captured. */
    private fun clickNow(t: String) { runCatching { rule.onAllNodes(hasText(t) and hasClickAction())[0].performClick() } }
}
