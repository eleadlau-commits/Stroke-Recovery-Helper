package srh.games

import srh.core.Cue
import srh.core.Lang
import srh.core.SessionEngine
import kotlin.random.Random
import kotlin.test.*

class FacetsTest {
    private val en = FacetCtx(Lang.EN)
    private val yueAllowed = FacetCtx(Lang.YUE, allowUnchecked = true)

    @Test fun dataIsConsistent() {
        assertEquals(emptyList(), Facets.problems())
        assertTrue(Facets.items.count { !it.isVerb } >= 50 && Facets.items.count { it.isVerb } >= 6)
        // closure: apple is a fruit, so food; food is never offered as a distractor for it
        assertTrue("food" in Facets.yes("apple", Facet.TYPE) && "food" !in Facets.no("apple", Facet.TYPE))
        assertTrue("vegetable" in Facets.no("apple", Facet.TYPE))
        // ambiguous values are neither true nor distractors (tomato-style cases; apple colour)
        assertTrue("red" in Facets.maybe("apple", Facet.LOOK) && "red" !in Facets.no("apple", Facet.LOOK))
    }

    @Test fun uncheckedCantoneseNeverReachesThePatientUnlessAllowed() {
        val yue = FacetCtx(Lang.YUE)
        assertFalse(Facets.available(yue))
        for (level in 1..4) assertNull(Facets.featureMatch(level, Random(level), yue))
        assertTrue(Facets.available(yueAllowed))
        assertNotNull(Facets.featureMatch(2, Random(1), yueAllowed))
    }

    @Test fun featureMatchWrongOptionsAreVerifiedFalse() {
        for (level in 1..4) for (seed in 1..150) {
            val q = Facets.featureMatch(level, Random(seed), en) ?: continue
            val id = (q.stim as Stim.Big).cell.key
            if (level == 1) { assertEquals(listOf(Gen.YES, Gen.NO), q.options); continue }
            val trueTexts = Facet.values().flatMap { f -> Facets.yes(id, f).map { Facets.term(f, it).text.en } }.toSet()
            val falseTexts = Facet.values().flatMap { f -> Facets.no(id, f).map { Facets.term(f, it).text.en } }.toSet()
            q.options.forEachIndexed { i, o ->
                if (i in q.answer) assertTrue(o.en in trueTexts, "$id: ${o.en} marked right")
                else { assertTrue(o.en in falseTexts, "$id: ${o.en} offered as wrong but not verified false"); assertFalse(o.en in trueTexts, "$id: ${o.en} is true") }
            }
            assertEquals(q.options.size, q.notes.size)
        }
    }

    @Test fun describeItWalksTheFeaturesThenAsksTheName() {
        val ctx = FacetCtx(Lang.EN); val rng = Random(3)
        val first = Facets.sfa(2, rng, ctx)!!
        val id = first.item
        val qs = mutableListOf(first)
        while (true) { val q = Facets.sfa(2, rng, ctx)!!; if (q.item != id) break; qs += q }
        assertTrue(qs.size >= 4, "${qs.size} steps")
        val last = qs.last()
        assertEquals(Facets.item(id)!!.name.en, last.options[last.answer[0]].en)
        // production tier: no options, a model to show
        val spoken = Facets.sfa(3, Random(4), FacetCtx(Lang.EN))!!
        assertTrue(spoken.options.isEmpty() && spoken.spoken != null)
    }

    @Test fun verbWebsAskWhoAndWhat() {
        val ctx = FacetCtx(Lang.EN)
        val q = Facets.sfa(1, Random(5), ctx, verbs = true)!!
        assertEquals(Game.VERBS, q.game); assertTrue(Facets.item(q.item)!!.isVerb)
        assertTrue(q.prompt.en.startsWith("Who"), q.prompt.en)
    }

    @Test fun groupMembersAndNonMembersAreVerified() {
        for (level in 1..4) for (seed in 1..100) {
            val q = Facets.group(level, Random(seed), en) ?: continue
            val g = q.item
            q.options.forEachIndexed { i, o ->
                if (i in q.answer) assertTrue(g in Facets.yes(o.key, Facet.TYPE), "${o.key} in $g")
                else assertTrue(g in Facets.no(o.key, Facet.TYPE), "${o.key} verified not $g")
            }
            assertNotNull(q.more)
        }
    }

    @Test fun togetherAnswersShareMoreThanDistractors() {
        for (level in 1..4) for (seed in 1..80) {
            val q = Facets.together(level, Random(seed), en) ?: continue
            val c = Facets.item((q.stim as Stim.Big).cell.key)!!
            val score = q.options.map { Facets.shared(c, Facets.item(it.key)!!).size }
            val right = q.answer.map { score[it] }; val wrong = q.options.indices.filter { it !in q.answer }.map { score[it] }
            assertEquals(3, q.answer.size)
            assertTrue(right.min() >= 2 && wrong.max() < right.min(), "$right vs $wrong")
            assertTrue(q.askWhy && q.why != null)
        }
    }

    @Test fun oddOneOutIsVerifiedOutsideTheGroup() {
        for (level in 2..6) for (seed in 1..80) {
            val q = Facets.odd(level, Random(seed), en) ?: continue
            val odd = q.options[q.answer[0]].key
            assertTrue(q.item in Facets.no(odd, Facet.TYPE))
            q.options.filterIndexed { i, _ -> i != q.answer[0] }.forEach { assertTrue(q.item in Facets.yes(it.key, Facet.TYPE)) }
            assertTrue(q.why!!.en.contains("is not"))
        }
    }

    @Test fun wordMatchExplainsEachSlip() {
        var sawPlace = false
        for (level in 1..4) for (seed in 1..120) {
            val q = Facets.wordMatch(level, Random(seed), en) ?: continue
            val id = (q.stim as Stim.Photo).cell.key
            assertEquals(Facets.item(id)!!.name.en, q.options[q.answer[0]].en)
            q.options.indices.filter { it != q.answer[0] }.forEach { assertNotNull(q.notes[it]); assertTrue(q.notes[it]!!.en.endsWith("“${Facets.item(id)!!.name.en}”.")) }
            if (q.notes.any { it?.en?.contains("is where you find it") == true }) sawPlace = true
        }
        assertTrue(sawPlace)
        // the pan/kitchen case: the kitchen is where you find a wok
        val wok = Facets.item("wok")!!
        assertEquals("“kitchen” is where you find it. Its name is “wok”.", Facets.nuance(wok, "kitchen", Facets.term(Facet.PLACE, "kitchen").text, Facet.PLACE).en)
        assertTrue(Facets.nuance(wok, "pot", Facets.item("pot")!!.name, null).en.contains("same group (cooking pot or pan)"))
    }

    @Test fun missingLetterNeverMakesAnotherWord() {
        val names = Facets.items.map { it.name.en.uppercase() }.toSet()
        for (level in 1..4) for (seed in 1..150) {
            val q = Facets.missing(level, Random(seed), en) ?: continue
            val g = q.stim as Stim.Gap
            val word = Facets.item(g.cell.key)!!.name.en.uppercase()
            assertEquals(word, g.shown.replace("＿", q.options[q.answer[0]].en))
            q.options.indices.filter { it != q.answer[0] }.forEach { assertFalse(g.shown.replace("＿", q.options[it].en) in names) }
        }
        val yq = Facets.missing(2, Random(1), yueAllowed)!!
        assertTrue((yq.stim as Stim.Gap).shown.contains("＿"))
    }

    @Test fun hintLadderFadesAndOnlyUnaidedSuccessRaisesTheLevel() {
        val e = PickEngine(Game.WORDMATCH, Lang.EN, 2, total = 50, seed = 7, fx = en)
        // three right answers each after a hint: level stays
        repeat(3) { val q = e.current()!!; e.hint(); e.answer(q.answer[0]); e.next() }
        assertEquals(2, e.level)
        // three unaided: level goes up
        repeat(3) { val q = e.current()!!; e.answer(q.answer[0]); e.next() }
        assertEquals(3, e.level)
        // "fewer" removes only wrong options; the answer step reveals and is logged as not correct
        val q = e.current()!!
        while (e.ladder[e.hintStep].kind != HintKind.ANSWER) e.hint()
        assertTrue(e.hidden.none { it in q.answer })
        e.hint(); assertEquals(q.answer, e.reveal)
        assertTrue(e.drainLog().last().contains("\"correct\":false"))
    }

    @Test fun mostToLeastStartsHelpedAndFades() {
        val e = PickEngine(Game.FEATURES, Lang.EN, 2, total = 50, seed = 2, fx = en, mostToLeast = true)
        val q = e.current()!!
        assertTrue(e.hintStep >= 1)
        val first = e.hintStep
        q.answer.forEach { e.answer(it) }; e.next(); e.current()
        assertTrue(e.hintStep < first || e.hintStep == 0)
    }

    @Test fun personalItemsInheritOnlyVerifiedWrongOptions() {
        val picks = mapOf(Facet.TYPE to setOf("dishes"), Facet.USE to setOf("drinkfrom"), Facet.PLACE to setOf("kitchen"))
        val line = Facets.personalLine("c_mug", 5L, picks)
        val list = Facets.personalFromLog(listOf("{\"type\":\"attempt\"}", line), { id -> if (id == "c_mug") T("我個杯", "my mug") to "" else null })
        assertEquals(1, list.size); assertEquals(picks, list[0].picks)
        Facets.setPersonal(list)
        try {
            assertTrue(Facets.isPersonal("c_mug"))
            assertTrue("dishes" in Facets.yes("c_mug", Facet.TYPE) && "kitchenware" in Facets.yes("c_mug", Facet.TYPE))
            // wrong uses are only those verified false for every built-in crockery item (bowl, plate, cup)
            val noUse = Facets.no("c_mug", Facet.USE)
            assertTrue("wear" in noUse && "drinkfrom" !in noUse)
            for (k in noUse) for (b in listOf("bowl", "plate", "cup")) assertTrue(k in Facets.no(b, Facet.USE), "$k for $b")
            // the carer's items come up often, and in Cantonese too (the carer approved them)
            val ids = (1..40).mapNotNull { Facets.sfa(3, Random(it), FacetCtx(Lang.YUE))?.item }
            assertTrue(ids.count { it == "c_mug" } >= 10, "$ids")
            assertTrue(Facets.suggestions(Facet.USE, setOf("dishes")).any { it.key == "holdfood" })
        } finally { Facets.setPersonal(emptyList()) }
    }

    @Test fun scriptRepliesGetStagedCuesAndASpokenMode() {
        var spoken = 0; var cued = 0; var clues = 0
        for (seed in 1..60) {
            val q = Gen.make(Game.SCRIPT, 3, Random(seed), Currency.HKD, Gen.WebState())
            if (q.spoken != null) spoken++ else {
                cued++
                // the first-words clue never gives a short reply away: it is only offered when the reply is long enough
                val reply = q.options[q.answer[0]]
                val clue = q.hints.firstOrNull { it.kind == HintKind.CLUE }?.text
                if (clue != null) { clues++; assertTrue(clue.yue.removeSuffix("…").length <= reply.yue.length - 2, "${clue.yue} gives away ${reply.yue}") }
                else assertTrue(reply.yue.length < 4 || reply.en.split(" ").size < 3, "no clue for ${reply.en}")
            }
        }
        assertTrue(spoken > 10 && cued > 10 && clues > 0)
        repeat(30) { assertNull(Gen.make(Game.SCRIPT, 1, Random(it), Currency.HKD, Gen.WebState()).spoken) }
    }

    @Test fun namingSlipsAreExplained() {
        assertEquals("\u201ckitchen\u201d is where you find it. Its name is \u201cwok\u201d.", Facets.explainSlip("wok", "kitchen", null)!!.en)
        assertTrue(Facets.explainSlip("wok", "pot", null)!!.en.contains("same group"))
        assertTrue(Facets.explainSlip("wok", "煮嘢食", null)!!.yue.contains("用途"))
        assertNull(Facets.explainSlip("wok", "wok", null)); assertNull(Facets.explainSlip("wok", "blorf", null))
    }

    @Test fun namingCuesComeFromTheFeatureSet() {
        val h = Facets.namingHints("kettle", Lang.EN)!!
        assertEquals("used to boil water", h.use); assertEquals("found in the kitchen", h.place)
        assertTrue("kettle" in h.choices && h.choices.size == 3)
        assertNull(Facets.namingHints("nonexistent", Lang.EN))
    }

    @Test fun eachWordStartsOneStepBelowTheCueItLastNeeded() {
        val lines = listOf(
            "{\"type\":\"attempt\",\"session\":\"s\",\"id\":1,\"concept\":\"kettle\",\"lang\":\"YUE\",\"at\":1,\"stage\":\"CUED\",\"mode\":\"TRAIN\",\"cues\":4}",
            "{\"type\":\"attempt\",\"session\":\"s\",\"id\":2,\"concept\":\"cup\",\"lang\":\"YUE\",\"at\":2,\"stage\":\"CUED\",\"mode\":\"PROBE\",\"cues\":0}",
            "{\"type\":\"attempt\",\"session\":\"s\",\"id\":3,\"concept\":\"apple\",\"lang\":\"EN\",\"at\":3,\"stage\":\"CUED\",\"mode\":\"TRAIN\",\"cues\":2}",
        )
        assertEquals(mapOf("kettle" to 3), SessionEngine.startCues(lines, Lang.YUE))
        assertEquals(Cue.CHOICE.name, "CHOICE")
    }

    @Test fun verbWebsEndWithASentenceFromOneSet() {
        val cook = Facets.items.first { it.id == "cook_v" }
        val q = Facets.sentenceStep(cook, 2, Random(1))!!
        assertTrue(q.options.map { it.en }.contains("A chef cooks rice."), q.options.map { it.en }.toString())
        assertTrue(q.options.any { it.en == "Rice cooks a chef." })
        assertEquals("A chef cooks rice.", q.options[q.answer[0]].en)
        val sleep = Facets.items.first { it.id == "sleep" }
        assertEquals("A person sleeps in the bedroom.", Facets.sentenceStep(sleep, 3, Random(1))!!.spoken!!.en)
        // a whole verb web reaches the sentence step, then moves on to a new verb
        val ctx = FacetCtx(Lang.EN, allowUnchecked = true); val rng = Random(4)
        val seen = (1..40).mapNotNull { Facets.sfa(2, rng, ctx, verbs = true)?.prompt?.en }
        assertTrue(seen.count { it.startsWith("Put it in one sentence") } >= 3, seen.toString())
    }

    @Test fun selfCueCardFadesAfterSelfCuedWins() {
        fun line(selfCues: Int, cues: Int) = "{\"type\":\"attempt\",\"lang\":\"EN\",\"credit\":\"FULL\",\"cues\":$cues,\"selfCues\":$selfCues,\"x\":1}"
        val lines = List(5) { line(1, 0) } + List(3) { line(0, 0) } + List(3) { line(2, 1) }
        assertEquals(5, SessionEngine.selfCuedWins(lines, Lang.EN))
        assertEquals(0, SessionEngine.selfCueStage(4)); assertEquals(1, SessionEngine.selfCueStage(5)); assertEquals(2, SessionEngine.selfCueStage(15))
    }

    @Test fun networkSlipLinesAreTypedOnlyForHandMadeLinks() {
        val net = WordNetwork.parse("""
@concepts
wok|wok|鑊|wok6|n|2|40|P|1|artifact|1|1
kitchen|kitchen|廚房|cyu4 fong4|n|2|40|P|1|artifact|1|1
pan|pan|煎鍋|zin1 wo1|n|2|40|P|1|artifact|1|1
@links
1|0|place|80|91|h|2
0|2|same_group|80|91|c|2
""".trimIndent())
        assertEquals("\u201ckitchen\u201d is where you find it. This is the wok.", net.explainSlip("wok", "kitchen")!!.en)
        assertEquals("\u201cpan\u201d is a different word in the same area. This is the wok.", net.explainSlip("wok", "pan")!!.en)
        assertNull(net.explainSlip("wok", "wok")); assertNull(net.explainSlip("wok", "car"))
    }
}
