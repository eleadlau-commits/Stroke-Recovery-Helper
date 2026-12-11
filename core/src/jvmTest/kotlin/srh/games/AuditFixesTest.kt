package srh.games

import srh.core.Lang
import java.io.File
import java.security.MessageDigest
import kotlin.random.Random
import kotlin.test.*

/** Checks for the games audit (December 2026): each test names the finding it guards. */
class AuditFixesTest {
    private val pack: PackContent by lazy { PackContent.parse(File("../content/pack/pack.json").readText()) }
    private val net: WordNetwork by lazy { WordNetwork.parse(File("../content/pack/network.tsv").readText()) }

    @Test fun spokenQuestionsWaitForARatingAndANotEasesTheLevel() {
        // P0: a spoken question (no options) was "answered right" at once and skipped by the screen
        val e = PickEngine(Game.DESCRIBE_IT, Lang.EN, 3, total = 40, seed = 3, fx = FacetCtx(Lang.EN))
        var spoken = 0; var lowest = e.level
        repeat(40) {
            val q = e.current() ?: return@repeat
            if (q.spoken != null) { spoken++; assertFalse(e.answeredRight, "spoken question must wait for a rating"); e.rate("NOT", "self") } else { e.answer(q.answer[0]); e.next() }
            lowest = minOf(lowest, e.level)
        }
        assertTrue(spoken > 0)
        assertTrue(lowest < 3, "NOT ratings must ease a spoken-only level")
        val log = e.drainLog()
        assertTrue(log.any { it.contains("\"type\":\"gamerated\"") && it.contains("\"rating\":\"NOT\"") })
        assertTrue(log.any { it.contains("\"type\":\"game\"") && it.contains("\"rated\":true") && it.contains("\"correct\":false") })
    }

    @Test fun preAppliedHelpDoesNotCountAgainstTheAnswer() {
        // P1: most-to-least pre-applied hints made every right answer "heavy", so the level fell every session
        val e = PickEngine(Game.SHOPPING, Lang.EN, 2, total = 12, seed = 4, mostToLeast = true)
        repeat(12) { val q = e.current() ?: return@repeat; q.answer.forEach { e.answer(it) }; assertTrue(e.answeredRight); e.next() }
        assertTrue(e.level >= 2, "right answers with only pre-applied help must not lower the level (got ${e.level})")
        assertTrue(e.drainLog().filter { it.contains("\"type\":\"game\"") }.all { it.contains("\"hints\":0") })
    }

    @Test fun aReplayIsNotHeavyHelp() {
        // P1: on two-option questions REPLAY sat in the last two ladder steps and counted as heavy
        val e = PickEngine(Game.YESNO, Lang.EN, 1, total = 10, seed = 8)
        repeat(6) { val q = e.current()!!; assertEquals(HintKind.REPLAY, e.hint()!!.kind); e.answer(q.answer[0]); e.next() }
        assertEquals(1, e.level, "a replay neither raises nor lowers the level")
        assertTrue(e.drainLog().none { it.contains("\"correct\":false") })
    }

    @Test fun fewerChoicesIsSkippedWhenItWouldDoNothing() {
        val e = PickEngine(Game.ODD, Lang.EN, 3, seed = 2)
        val q = e.current()!!
        assertTrue(q.options.size - q.answer.size >= 2)
        val f = PickEngine(Game.SCRIPT, Lang.EN, 1, seed = 1)   // two options: one wrong, so "fewer" could take nothing away
        repeat(10) { val g = f.current()!!; val h = f.hint(); assertNotEquals(HintKind.FEWER, h?.kind, "fewer with one wrong option"); f.answer(g.answer[0]); f.next() }
    }

    @Test fun gentleModeKeepsTheStagedClue() {
        val q = (1..200).asSequence().map { Gen.gentle(Gen.make(Game.SCRIPT, 2, Random(it), Currency.HKD, Gen.WebState()), Random(it)) }.first { it.hints.any { h -> h.kind == HintKind.CLUE } }
        assertEquals(2, q.options.size); assertTrue(q.hints.none { it.kind == HintKind.FEWER })
    }

    @Test fun gamesThatCannotRunAreHiddenNotCrashed() {
        // P0: feature activities crashed in Cantonese with no checked words; PCA crashed with no pack
        assertFalse(Gen.playable(Game.DESCRIBE_IT, 1, pack, Lang.YUE, allowUnchecked = false))
        assertFalse(Gen.playable(Game.VERBS, 3, pack, Lang.YUE, allowUnchecked = false))
        assertFalse(Gen.playable(Game.PCA, 1, null, Lang.EN))
        assertTrue(Gen.playable(Game.PCA, 1, pack, Lang.EN))
        assertTrue(Gen.playable(Game.DESCRIBE_IT, 1, pack, Lang.EN))
        val e = PickEngine(Game.VERBS, Lang.YUE, 1, fx = FacetCtx(Lang.YUE, false))
        assertNull(e.current()); assertTrue(e.unavailable); assertTrue(e.finished)
    }

    @Test fun placeAndActionLinksUseOnlyFarDistractors() {
        pack.network = net
        try {
            repeat(400) { i ->
                val q = pack.link(1 + i % 4, Random(i)) ?: return@repeat
                val cue = (q.stim as Stim.Big).cell.key
                q.options.filterIndexed { k, _ -> k != q.answer[0] }.forEach { o ->
                    val ci = net.indexOf(cue); val oi = net.indexOf(o.key)
                    if (ci != null && oi != null) assertFalse(net.related(ci, oi), "distractor ${o.key} is linked to $cue in the network")
                }
            }
        } finally { pack.network = null }
    }

    @Test fun directedNetworkLinksAreAskedForwards() {
        // sad -> cry asked as "cry: what happens then?" was backwards
        repeat(800) { i ->
            val q = net.question(1 + i % 6, Random(i), pack.cells, pictureOnly = i % 2 == 0) ?: return@repeat
            val cue = net.indexOf((q.stim as Stim.Big).cell.key) ?: return@repeat
            val ans = net.indexOf(q.options[q.answer[0]].key) ?: return@repeat
            val l = net.links(cue).first { it.other(cue) == ans }
            val typed = l.humanMade || ('l' in l.src && l.conf >= 0.75)
            if (!typed) assertEquals("Which one goes with it best?", q.prompt.en, "machine link (${l.type}, ${l.src}, ${l.conf}) must use the neutral wording")
            if (typed && l.type in setOf("cause_effect", "sequence", "action_object", "property")) assertEquals(l.a, cue, "${l.type} asked backwards")
            q.options.forEach { o -> net.indexOf(o.key)?.let { assertNotEquals('W', net.concepts[it].register) } }
        }
    }

    @Test fun missingLetterNeverSpellsACommonWord() {
        for (level in 1..4) for (seed in 1..200) {
            val q = Facets.missing(level, Random(seed), FacetCtx(Lang.EN)) ?: continue
            val g = q.stim as Stim.Gap
            q.options.indices.filter { it != q.answer[0] }.forEach { val w = g.shown.replace("＿", q.options[it].en); assertFalse(w in CommonWords.en, "$w is a word") }
        }
        assertTrue("CUT" in CommonWords.en && "HAM" in CommonWords.en)
    }

    @Test fun scriptWrongRepliesComeFromOtherScenes() {
        val all = Content.exchanges + pack.exchanges(3)
        val groupOfReply = all.groupBy({ it.ok.en }, { it.group })
        for (level in 1..4) for (seed in 1..150) {
            val q = Gen.make(Game.SCRIPT, level, Random(seed), Currency.HKD, Gen.WebState(), pack = pack)
            if (q.spoken != null) continue
            val they = (q.stim as Stim.Bubble).text.en
            val groups = all.filter { it.they.en == they }.map { it.group }.toSet()
            q.options.filterIndexed { i, _ -> i != q.answer[0] }.forEach { o -> assertTrue(groupOfReply.getValue(o.en).any { it !in groups }, "${o.en} from the same scene") }
        }
        pack.exchanges(3).forEach { assertNotEquals(it.ok.en, it.near.en) }
        val gbp = (1..300).map { Gen.make(Game.SCRIPT, 1, Random(it), Currency.GBP, Gen.WebState()) }.map { (it.stim as Stim.Bubble).text.en }
        assertTrue(gbp.none { "dollars" in it })
    }

    @Test fun repeatedCharactersAndOtherNaturalOrdersAreAccepted() {
        // 我 今日 喺 屋企 and 今日 我 喺 屋企 are both right
        var checked = 0
        for (seed in 1..200) {
            val e = OrderEngine(Game.SENTENCE, Lang.YUE, 3, total = 1, seed = seed)
            val q = e.current()!!
            if (q.alts.isEmpty()) continue
            val alt = q.orders[1]
            for (cell in alt) { val pos = e.tiles.indices.first { p -> e.tiles[p] !in e.placed && q.tokens[e.tiles[p]] == cell }; assertTrue(e.tap(pos), "alternative order ${alt.map { it.en }}") }
            assertTrue(e.complete); checked++
        }
        assertTrue(checked > 0)
        // a sentence with the same character twice: either tile fits
        val q = OrderQ(T("", ""), "", listOf("唔", "該", "唔", "好").map { Cell("", it, it) })
        assertEquals(2, q.tokens.count { it.en == "唔" })
    }

    @Test fun routinesHaveOneRightOrderAndTheHardestLevelIsWords() {
        assertTrue(Content.routines.none { it.key == "dress" })
        val e = OrderEngine(Game.STEPS, Lang.EN, 4, total = 1, seed = 1)
        assertFalse(e.current()!!.pictures)
        assertTrue(OrderEngine(Game.STEPS, Lang.EN, 3, total = 1, seed = 1).current()!!.pictures)
        assertNotEquals(e.current()!!.title.en, e.current()!!.say.en, "completion says the steps, not the title again")
    }

    @Test fun clockLevelsGetFinerInOrder() {
        val m4 = (1..200).map { Gen.make(Game.CLOCK, 4, Random(it), Currency.HKD, Gen.WebState()).stim as Stim.Clock }.map { it.m }
        val m5 = (1..200).map { Gen.make(Game.CLOCK, 5, Random(it), Currency.HKD, Gen.WebState()).stim as Stim.Clock }.map { it.m }
        assertTrue(m4.all { it % 5 == 0 }); assertTrue(m5.any { it % 5 != 0 })
    }

    @Test fun writingIgnoresATapAfterTheWordIsDone() {
        val f = listOf("../android/app/src/main/assets/strokes.txt").map { File(it) }.firstOrNull { it.exists() } ?: return
        val data = Strokes.parse(f.readText())
        val e = WritingEngine(Lang.YUE, 1, listOf(WriteItem("person", "人")), data, total = 1)
        val g = e.glyph!!
        g.medians.forEach { e.submit(it) }
        assertTrue(e.wordComplete)
        assertEquals(Write.IGNORED, e.submit(listOf(Pt(0.5, 0.5))))
        assertTrue(WritingEngine(Lang.YUE, 1, emptyList(), data).noWords)
    }

    @Test fun yesNoWordingHasArticlesAndHidesTheAnswer() {
        assertEquals("Is this rain?", Gen.isThis("rain")); assertEquals("Are these grapes?", Gen.isThis("grapes")); assertEquals("Is this an apple?", Gen.isThis("apple"))
        assertEquals("the sun", Gen.an("sun"))
        for (seed in 1..200) {
            val q = Gen.make(Game.YESNO, 1 + seed % 2, Random(seed), Currency.HKD, Gen.WebState())
            assertFalse(Regex("\\ba (rain|grapes|trousers|scissors|glasses)\\b").containsMatchIn(q.prompt.en), q.prompt.en)
            assertTrue(q.prompt.yue.contains("唔係"), q.prompt.yue)
        }
        val tool = Content.categories.first { it.key == "tool" }
        assertFalse("phone" in tool.members || "key" in tool.members)
    }

    @Test fun featureQuestionsReadNaturally() {
        assertEquals("an animal", Facets.typeEn("animal", "animal")); assertEquals("a farm animal", Facets.typeEn("farmanimal", "farm animal")); assertEquals("food", Facets.typeEn("food", "food"))
        assertEquals("in outer space", Facets.placeEn("space", "outer space")); assertEquals("on a farm", Facets.placeEn("farm", "farm"))
        assertEquals("睇書", Facets.term(Facet.USE, "read").text.yue)
    }

    @Test fun webQuestionsHaveOnlyOneRightAnswer() {
        val st = Gen.WebState()
        repeat(60) { i ->
            val q = Gen.make(Game.WEB, 1 + i % 4, Random(i), Currency.HKD, st)
            assertTrue(q.options.none { it.key == "p_house" })
        }
        assertEquals("p_bedroom", Content.pictureId("p_bedroom"))
    }

    @Test fun storyNeverHasTwoRightAnswers() {
        val rng = Random(11)
        repeat(800) { i ->
            val q = Gen.make(Game.STORY, 2 + i % 5, rng, Currency.HKD, Gen.WebState())
            if (q.prompt.en.contains("do first")) assertTrue(q.options.all { o -> o.en.split(" ").first() in setOf("ate", "drank", "read", "bought", "cooked", "washed") }, "first question offers what she did")
            assertTrue(q.prompt.yue.none { it == '商' })
        }
    }

    @Test fun pairsAvoidLookAlikesAndScanTilesStayLarge() {
        repeat(50) { s ->
            val p = PairsEngine(Lang.EN, 6, seed = s)
            val keys = p.cards.map { it.key }.toSet()
            assertFalse("train" in keys && "station" in keys)
            assertTrue(p.cards.size / p.cols <= 5)
        }
        val sc = ScanEngine(Lang.EN, 6, seed = 1)
        assertTrue(sc.cols <= 5 && sc.rows <= 8)
    }

    @Test fun duplicatePackPicturesAreFlagged() {
        // Content check: two different words must not share the same picture file. Known pairs wait for the content fixer;
        // any new duplicate fails here. Skipped when the pictures are not checked out.
        val dir = File("../content/img"); if (!dir.isDirectory) return
        fun md5(f: File) = MessageDigest.getInstance("MD5").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
        val groups = dir.listFiles()!!.filter { it.isFile }.groupBy { md5(it) }.values.filter { it.size > 1 }.map { g -> g.map { it.nameWithoutExtension }.toSet() }
        val known = listOf(setOf("knit", "wool"), setOf("buy", "trolley"), setOf("look", "watch"), setOf("clinic", "hospital"), setOf("lamp", "lightbulb", "turn_on"),
            setOf("mop_v", "wipe"), setOf("football", "kick"), setOf("good_night", "night"), setOf("card", "pay"), setOf("plug", "plug_in"))
        val fresh = groups.filter { g -> known.none { it.containsAll(g) } }
        if (groups.isNotEmpty()) println("Pictures shared by different words (content fix pending): $groups")
        assertTrue(fresh.isEmpty(), "new identical pictures: $fresh")
    }
}
