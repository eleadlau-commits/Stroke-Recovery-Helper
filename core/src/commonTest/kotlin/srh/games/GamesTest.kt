package srh.games

import srh.core.Lang
import kotlin.random.Random
import kotlin.test.*

class GamesTest {
    private val pickGames = Game.values().filter { it.family == Family.PICK && it != Game.PCA }   // PCA needs the pack: PackGamesTest
    private val people = listOf("mum" to "媽媽", "dad" to "爸爸", "son" to "仔", "anna" to "Anna", "sam" to "Sam").map { (e, y) -> Cell("🙂", e, y, "c_$e") }

    @Test fun contentIsConsistent() {
        Content.links.forEach { l -> listOf(l.cue, l.answer, l.near).forEach { assertNotNull(Content.words[it], "missing $it") } }
        Content.webs.forEach { w -> listOf(w.item, w.use, w.where, w.goes).forEach { assertNotNull(Content.words[it], "missing $it") } }
        Content.categories.forEach { c -> c.members.forEach { assertNotNull(Content.words[it]) } }
        Content.actions.forEach { assertNotNull(Content.words[it]) }
        assertTrue(Content.words.values.all { it.en.isNotBlank() && it.yue.isNotBlank() && it.glyph.isNotBlank() })
        Content.sentences.forEach { assertTrue(it.en.size >= 2 && it.yue.size >= 2) }
        assertTrue(Content.facts.any { it.yes } && Content.facts.any { !it.yes })
        assertEquals((1..4).toSet(), Content.sentences.map { it.level }.toSet())
    }

    @Test fun factsAgreeInBothLanguages() {
        Content.facts.forEach { f -> assertTrue(f.kwEn in f.q.en, "${f.kwEn} missing in ${f.q.en}"); assertTrue(f.kwYue in f.q.yue, "${f.kwYue} missing in ${f.q.yue}") }
        // the eye fact must say see, not hear, in English
        assertTrue(Content.facts.none { it.q.en.contains("hear") && it.q.en.contains("eyes") })
    }

    @Test fun linkDistractorsAreNeverValidPartners() {
        // a near distractor must not itself be an answer for the same cue, in either direction
        Content.links.forEach { l ->
            assertTrue(Content.links.none { (it.cue == l.cue && it.answer == l.near) || (it.cue == l.near && it.answer == l.cue) }, "${l.cue} near ${l.near}")
            assertNotEquals(l.answer, l.near)
        }
        val banned = setOf("moon" to "sun", "umbrella" to "sun", "chicken" to "part of")
        assertTrue(Content.links.none { (it.cue to it.near) in banned }); assertEquals("goes with", Content.links.first { it.cue == "chicken" }.kind)
    }

    @Test fun everyPickQuestionIsWellFormed() {
        for (g in pickGames) for (level in 1..g.maxLevel) for (seed in 1..60) {
            val rng = Random(seed); val web = Gen.WebState()
            for (cur in Currency.values()) {
                val q = Gen.make(g, level, rng, cur, web, people, fx = FacetCtx(Lang.EN))
                if (q.spoken != null) { assertTrue(q.options.isEmpty() && q.spoken!!.en.isNotBlank()); continue }
                assertTrue(q.options.size >= 2, "$g L$level has ${q.options.size} options")
                assertTrue(q.answer.isNotEmpty() && q.answer.all { it in q.options.indices }, "$g L$level answer range")
                assertEquals(q.answer.size, q.answer.toSet().size, "$g answer repeats an option")
                if (g != Game.ODD) assertEquals(q.options.size, q.options.toSet().size, "$g L$level duplicate options: ${q.options.map { it.glyph + it.en }}")
                assertTrue(q.prompt.en.isNotBlank() && q.prompt.yue.isNotBlank())
                q.options.forEach { assertTrue(it.glyph.isNotBlank() || it.en.isNotBlank()); assertTrue(it.yue.isNotBlank() && it.en.isNotBlank() || it.glyph.isNotBlank()) }
            }
        }
    }

    @Test fun patternGapIsDeterminedByThePattern() {
        for (level in 1..4) for (seed in 1..200) {
            val p = Gen.pattern(level, Random(seed))
            val unit = p.full.take(p.unit)
            // the sequence repeats its unit, and the gap's right answer is the one the repeat demands
            p.full.forEachIndexed { i, c -> assertEquals(unit[i % p.unit], c) }
            assertEquals(p.full[p.gap], p.options[p.answerIndex])
            // the gap value also shows up elsewhere in the sequence, so it can be worked out
            assertTrue(p.full.withIndex().any { (i, c) -> i != p.gap && c == p.full[p.gap] })
            assertEquals(p.options.size, p.options.toSet().size)
            if (level == 1) assertEquals(p.full.size - 1, p.gap)
        }
    }

    @Test fun oddOneOutHasExactlyOneOdd() {
        for (level in 1..4) for (seed in 1..100) {
            val q = Gen.make(Game.ODD, level, Random(seed), Currency.HKD, Gen.WebState())
            val odd = q.options[q.answer[0]]
            assertEquals(1, q.options.count { it == odd }, "L$level odd is not unique")
            val others = q.options.filterIndexed { i, _ -> i != q.answer[0] }
            assertEquals(1, others.toSet().size.coerceAtLeast(if (level >= 3) 1 else 1).let { if (level <= 2) others.toSet().size else 1 })
            if (level >= 3) { // others are one group
                val cats = others.map { Content.categoryOf(it.key)?.key }.toSet(); assertEquals(1, cats.size)
                assertNotEquals(cats.first(), Content.categoryOf(odd.key)?.key)
            }
        }
    }

    @Test fun clockAnswerIsTheTimeShown() {
        for (level in 1..4) for (seed in 1..200) {
            val q = Gen.make(Game.CLOCK, level, Random(seed), Currency.HKD, Gen.WebState())
            val s = q.stim as Stim.Clock
            assertEquals("${s.h}:${s.m.toString().padStart(2, '0')}", q.options[q.answer[0]].glyph)
            if (level == 1) assertEquals(0, s.m)
            assertTrue(s.h in 1..12 && s.m in 0..59)
        }
    }

    @Test fun moneyTotalsAreRight() {
        for (cur in Currency.values()) for (level in 1..4) for (seed in 1..200) {
            val q = Gen.make(Game.MONEY, level, Random(seed), cur, Gen.WebState())
            val row = q.stim as Stim.Row
            assertEquals(level, row.cells.size)
            val denoms = Gen.denominations(cur).associateBy { Gen.fmt(cur, it) }
            val sum = row.cells.sumOf { denoms[it!!.glyph]!! }
            assertEquals(Gen.fmt(cur, sum), q.options[q.answer[0]].glyph)
            q.options.forEach { assertTrue(it.glyph.isNotBlank()) }
        }
        assertEquals("$5", Gen.fmt(Currency.HKD, 500)); assertEquals("20p", Gen.fmt(Currency.GBP, 20)); assertEquals("£1.50", Gen.fmt(Currency.GBP, 150)); assertEquals("£2", Gen.fmt(Currency.GBP, 200))
    }

    @Test fun followTapsOneTwoThree() {
        for (level in 1..4) for (seed in 1..100) {
            val q = Gen.make(Game.FOLLOW, level, Random(seed), Currency.HKD, Gen.WebState())
            assertEquals(when (level) { 1 -> 1; 2 -> 2; else -> 3 }, q.answer.size)
            // the spoken instruction names the answers in order
            val named = q.answer.map { q.options[it].en }
            var from = 0
            named.forEach { n -> val i = q.prompt.en.indexOf(n, from); assertTrue(i >= from, "$n not in order in ${q.prompt.en}"); from = i + n.length }
        }
    }

    @Test fun wordWebRunsThreeLinksPerWord() {
        val web = Gen.WebState(); val rng = Random(3)
        val qs = List(6) { Gen.make(Game.WEB, 2, rng, Currency.HKD, web) }
        assertEquals(0, (qs[0].stim as Stim.Web).linked.size); assertEquals(1, (qs[1].stim as Stim.Web).linked.size); assertEquals(2, (qs[2].stim as Stim.Web).linked.size); assertEquals(0, (qs[3].stim as Stim.Web).linked.size)
    }

    @Test fun yesNoAnswerMatchesTruth() {
        for (level in 1..4) for (seed in 1..100) {
            val q = Gen.make(Game.YESNO, level, Random(seed), Currency.HKD, Gen.WebState())
            assertEquals(listOf(Gen.YES, Gen.NO), q.options)
            if (level == 2) {
                val t = (q.stim as Stim.Big).cell; val cat = Content.categoryOf(t.key)!!
                val yes = q.prompt.en.endsWith(" ${cat.name.en}?") || (t.en in Content.pluralWords && q.prompt.en.endsWith(" ${cat.plural}?"))
                assertFalse((q.stim as Stim.Big).label, "the word under the picture would give the answer away")
                assertEquals(if (yes) 0 else 1, q.answer[0])
            }
        }
    }

    @Test fun pickEngineAdaptsAndRemembersLevel() {
        var t = 0L
        val e = PickEngine(Game.PATTERN, Lang.EN, 1, total = 10, seed = 5, clock = { t += 500; t }, sessionId = "s1")
        var guard = 0
        while (!e.finished && guard++ < 100) { val q = e.current()!!; e.answer(q.answer[0]); e.next() }
        assertTrue(e.level >= 3, "three right in a row should lift the level, got ${e.level}")
        e.close(); e.close()
        val log = e.drainLog()
        assertEquals(10, log.count { it.contains("\"type\":\"game\"") }); assertEquals(1, log.count { it.contains("gamelevel") })
        assertEquals(e.level, GameLog.levels(log)[Game.PATTERN])
        // misses lower the level and never end the game early
        val m = PickEngine(Game.PATTERN, Lang.EN, 3, total = 6, seed = 5)
        var n = 0
        while (!m.finished && n++ < 50) { val q = m.current()!!; val wrong = q.options.indices.first { it !in q.answer }; assertEquals(Tap.MISS, m.answer(wrong)); assertNotNull(m.reveal); m.next() }
        assertEquals(1, m.level); assertEquals(6, m.asked)
    }

    @Test fun multiStepInstructionNeedsOrder() {
        val e = PickEngine(Game.FOLLOW, Lang.EN, 3, seed = 2)
        val q = e.current()!!
        assertEquals(Tap.STEP, e.answer(q.answer[0])); assertEquals(Tap.STEP, e.answer(q.answer[0]))   // tapping the same one again does nothing
        assertEquals(Tap.STEP, e.answer(q.answer[1])); assertEquals(Tap.RIGHT, e.answer(q.answer[2])); assertTrue(e.answeredRight)
        val e2 = PickEngine(Game.FOLLOW, Lang.EN, 3, seed = 2); val q2 = e2.current()!!
        assertEquals(Tap.MISS, e2.answer(q2.answer[1]))   // out of order
    }

    @Test fun orderEngineBuildsSentencesAndRoutines() {
        for (g in listOf(Game.STEPS, Game.SENTENCE)) for (lang in Lang.values()) for (level in 1..4) {
            val e = OrderEngine(g, lang, level, total = 3, seed = level)
            var guard = 0
            while (!e.finished && guard++ < 20) {
                val q = e.current()!!
                assertNotEquals(q.tokens.indices.toList(), e.tiles, "tiles must start shuffled")
                // a wrong tile springs back (one that starts no accepted order; equal tiles are interchangeable)
                val wrongPos = e.tiles.indexOfFirst { t -> q.orders.none { it[0] == q.tokens[t] } }
                assertFalse(e.tap(wrongPos))
                assertEquals(0, e.placed.size)
                for (k in q.tokens.indices) assertTrue(e.tap(e.tiles.indexOf(k)))
                assertTrue(e.complete); e.next()
            }
            assertEquals(3, e.asked)
        }
        val e = OrderEngine(Game.STEPS, Lang.EN, 1, seed = 1); e.current()
        val h = e.hint()!!; assertEquals(0, e.tiles[h])
    }

    @Test fun pairsRoundsComplete() {
        for (level in 1..4) {
            val e = PairsEngine(Lang.EN, level, rounds = 2, seed = level)
            assertEquals(e.pairs * 2, e.cards.size); assertEquals(e.cards.size, e.cards.indices.count { true })
            var guard = 0
            while (!e.finished && guard++ < 10) {
                assertEquals(e.pairs, e.cards.toSet().size)
                val seen = mutableSetOf<Int>()
                for (i in e.cards.indices) {
                    if (i in e.matched) continue
                    val j = e.cards.indices.first { it != i && e.cards[it] == e.cards[i] }
                    assertEquals(PairsEngine.Flip.FIRST, e.flip(i)); assertEquals(PairsEngine.Flip.MATCH, e.flip(j)); seen += i
                }
                assertTrue(e.roundComplete); e.nextRound()
            }
            assertTrue(e.finished); assertEquals(2, e.asked)
        }
        val e = PairsEngine(Lang.EN, 1, seed = 4)
        val a = 0; val b = e.cards.indices.first { e.cards[it] != e.cards[a] }
        e.flip(a); assertEquals(PairsEngine.Flip.MISMATCH, e.flip(b)); assertEquals(PairsEngine.Flip.IGNORED, e.flip(1.coerceAtLeast(2)))
        e.turnBack(); assertTrue(e.faceUp.isEmpty())
    }

    @Test fun scanSpreadsTargetsOverBothSides() {
        for (level in 1..4) for (seed in 1..80) {
            val e = ScanEngine(Lang.EN, level, rounds = 2, seed = seed)
            repeat(2) {
                val t = e.isTarget.indices.filter { e.isTarget[it] }
                val cols = t.map { e.colOf(it) }
                assertTrue(0 in cols && (e.cols - 1) in cols, "both edge columns have a target")
                val l = cols.count { it < e.cols / 2 }; val r = cols.count { it >= (e.cols + 1) / 2 }
                assertTrue(kotlin.math.abs(l - r) <= 1 + (if (e.cols % 2 == 1) 1 else 0), "L$level left $l right $r")
                assertEquals(e.targetCount, e.glyphs.count { it == e.targetGlyph })
                assertEquals(e.cols * e.rows, e.glyphs.size)
                val miss = e.isTarget.indices.first { !e.isTarget[it] }; assertEquals(Tap.MISS, e.tap(miss))
                t.forEach { assertEquals(Tap.RIGHT, e.tap(it)) }
                assertTrue(e.roundComplete); e.nextRound()
            }
            assertTrue(e.finished)
        }
    }

    @Test fun progressSummaryAndSuggestOrder() {
        var t = 1000L
        val a = PickEngine(Game.CLOCK, Lang.YUE, 1, total = 4, seed = 1, clock = { t += 100; t }, sessionId = "a")
        while (!a.finished) { val q = a.current()!!; a.answer(q.answer[0]); a.next() }; a.close()
        val s = ScanEngine(Lang.YUE, 1, rounds = 1, seed = 2, clock = { t += 100; t }, sessionId = "b")
        s.isTarget.indices.filter { s.isTarget[it] }.forEach { s.tap(it) }; s.nextRound(); s.close()
        val log = a.drainLog() + s.drainLog() + listOf("not json", "{\"type\":\"attempt\"}")
        val sum = GameLog.summary(log)
        val clock = sum.first { it.game == Game.CLOCK }; assertEquals(4, clock.questions); assertEquals(4, clock.correct); assertEquals(1, clock.sessions); assertEquals(100, clock.recentPercent)
        val scan = sum.first { it.game == Game.SCAN }; assertNotNull(scan.leftSec); assertNotNull(scan.rightSec)
        assertEquals("Not played yet", sum.first { it.game == Game.MONEY }.note)
        val order = GameLog.suggestOrder(log, Game.values().toSet())
        assertTrue(order.indexOf(Game.CLOCK) > order.indexOf(Game.MONEY), "unplayed games first")
        assertEquals(Game.values().size - 1, GameLog.suggestOrder(log, Game.values().toSet() - Game.MONEY).size)
    }

    @Test fun shoppingListAnyOrder() {
        for (level in 1..4) for (seed in 1..50) {
            val q = Gen.make(Game.SHOPPING, level, Random(seed), Currency.HKD, Gen.WebState())
            assertFalse(q.ordered); assertEquals(q.study!!.size, q.answer.size)
            assertEquals(q.study.toSet(), q.answer.map { q.options[it] }.toSet())
        }
        val e = PickEngine(Game.SHOPPING, Lang.EN, 2, seed = 3); val q = e.current()!!
        assertEquals(Tap.STEP, e.answer(q.answer[1])); assertEquals(Tap.STEP, e.answer(q.answer[0])); assertEquals(Tap.RIGHT, e.answer(q.answer[2]))
        val e2 = PickEngine(Game.SHOPPING, Lang.EN, 2, seed = 3); val q2 = e2.current()!!
        assertEquals(Tap.MISS, e2.answer(q2.options.indices.first { it !in q2.answer })); assertEquals(q2.answer, e2.reveal)
    }

    @Test fun familyUsesOnlyTheCarersPeople() {
        for (level in 1..4) for (seed in 1..60) {
            val q = Gen.make(Game.FAMILY, level, Random(seed), Currency.HKD, Gen.WebState(), people)
            assertTrue(q.options.size in 2..minOf(4, people.size))
            val right = q.options[q.answer[0]]
            if (q.stim is Stim.Photo) { val p = (q.stim as Stim.Photo).cell; assertEquals(p.en, right.en); assertTrue(right.glyph.isEmpty()) }
            else assertTrue(q.prompt.en.contains(right.en))
        }
        assertFailsWith<IllegalArgumentException> { Gen.make(Game.FAMILY, 1, Random(1), Currency.HKD, Gen.WebState(), people.take(1)) }
    }

    @Test fun matchClockOptionsAreFaces() {
        for (level in 1..4) for (seed in 1..100) {
            val q = Gen.make(Game.MATCHCLOCK, level, Random(seed), Currency.HKD, Gen.WebState())
            val shown = (q.stim as Stim.Big).cell.glyph
            assertEquals("clock:$shown", q.options[q.answer[0]].glyph)
            assertTrue(q.options.all { it.glyph.startsWith("clock:") })
        }
    }

    @Test fun sequenceRecallReplaysAfterASlipAndSpansBothSides() {
        for (level in 1..4) for (seed in 1..60) {
            val e = SequenceEngine(Lang.EN, level, rounds = 2, seed = seed)
            repeat(2) {
                val p = e.pattern
                assertEquals(when (level) { 1 -> 2; 2 -> 3; 3 -> 4; else -> 5 }, p.size)
                assertTrue(p.zipWithNext().none { (a, b) -> a == b })
                if (p.size >= 3) assertTrue(p.any { it % e.cols == 0 } && p.any { it % e.cols == e.cols - 1 })
                val wrong = (0 until e.cells).first { it != p[0] }
                assertEquals(Tap.MISS, e.tap(wrong)); assertTrue(e.retry)
                assertEquals(Tap.MISS, e.tap(wrong))                  // another slip replays again, but is not logged twice
                assertEquals(1, e.drainLog().count { it.contains("\"correct\":false") })
                p.forEachIndexed { i, c -> assertEquals(if (i == p.size - 1) Tap.RIGHT else Tap.STEP, e.tap(c)) }
                assertTrue(e.complete); e.next()
            }
            assertTrue(e.finished); assertEquals(2, e.asked); assertEquals(0, e.correct)
        }
    }

    @Test fun todayPicksLeastRecentDomain() {
        assertNotNull(GameLog.todayPick(emptyList(), Game.values().toSet()))
        assertNull(GameLog.todayPick(emptyList(), emptySet()))
        var t = 1000L
        val a = PickEngine(Game.PATTERN, Lang.EN, 1, total = 3, seed = 1, clock = { t += 100; t }, sessionId = "a")
        while (!a.finished) { val q = a.current()!!; a.answer(q.answer[0]); a.next() }; a.close()
        val log = a.drainLog()
        val pick = GameLog.todayPick(log, setOf(Game.PATTERN, Game.ODD, Game.CLOCK))!!
        assertEquals(Game.CLOCK, pick)   // patterns were just played; clock is another domain and never played
        assertEquals(Game.ODD, GameLog.todayPick(log, setOf(Game.PATTERN, Game.ODD))!!)   // same domain: the unplayed one
    }

    private val dayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    private val monthNames = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

    @Test fun dateMathKnownDates() {
        assertEquals(3, Today.DEFAULT.dow)   // 10 Dec 2026 is a Thursday
        assertEquals(0, DateMath.dow(DateMath.toDays(2024, 1, 1)))   // 1 Jan 2024 was a Monday
        val t = DateMath.addDays(Today.DEFAULT, 21); assertEquals(Triple(2026, 12, 31), Triple(t.year, t.month, t.day))
        val n = DateMath.addDays(t, 1); assertEquals(Triple(2027, 1, 1), Triple(n.year, n.month, n.day)); assertEquals(4, n.dow)
        val leap = DateMath.addDays(Today(2028, 2, 28), 1); assertEquals(Triple(2028, 2, 29), Triple(leap.year, leap.month, leap.day))
        val nf = DateMath.nextWeekday(Today.DEFAULT, 3); assertEquals(17, nf.day)    // next Thursday is a week on
        val nm = DateMath.nextWeekday(Today.DEFAULT, 4); assertEquals(11, nm.day)
        assertEquals(0, DateMath.season(12)); assertEquals(2, DateMath.season(7))
        for (d in 0 until 3000 step 7) { val x = DateMath.fromDays(d.toLong() * 3); assertEquals(x.days, DateMath.toDays(x.year, x.month, x.day)) }
    }

    @Test fun orientationAnswersAreRightForAnyToday() {
        val rng = Random(9)
        repeat(400) { i ->
            val t = DateMath.addDays(Today(2025, 3, 1), rng.nextInt(1200)); val level = 1 + i % 6
            val q = Gen.make(Game.ORIENT, level, rng, Currency.HKD, Gen.WebState(), emptyList(), t)
            val a = q.options[q.answer[0]].en; val p = q.prompt.en
            assertEquals(q.options.size, q.options.toSet().size)
            when {
                p == "What day is it today?" -> assertEquals(dayNames[t.dow], a)
                p == "What month is it?" -> assertEquals(monthNames[t.month - 1], a)
                p == "What day was yesterday?" -> assertEquals(dayNames[(t.dow + 6) % 7], a)
                p == "What day is tomorrow?" -> assertEquals(dayNames[(t.dow + 1) % 7], a)
                p == "What year is it?" -> assertEquals("${t.year}", a)
                p == "What is today's date?" -> assertEquals("${t.day} ${monthNames[t.month - 1]}", a)
                p == "What season is it?" -> assertEquals(listOf("winter", "spring", "summer", "autumn")[DateMath.seasonHK(t.month)], a)
                Regex("What day comes after (\\w+)\\?").matches(p) -> assertEquals(dayNames[(dayNames.indexOf(Regex("after (\\w+)").find(p)!!.groupValues[1]) + 1) % 7], a)
                Regex("What day comes before (\\w+)\\?").matches(p) -> assertEquals(dayNames[(dayNames.indexOf(Regex("before (\\w+)").find(p)!!.groupValues[1]) + 6) % 7], a)
                // "next Friday" (下個星期五) is the Friday of next week, Monday to Sunday
                p.startsWith("What is the date on ") -> { val d = dayNames.indexOf(p.removePrefix("What is the date on ").removeSuffix(" next week?")); val x = DateMath.addDays(t, 7 - t.dow + d)
                    assertTrue(x.days - t.days > 6 - t.dow && DateMath.dow(x.days) == d); assertEquals("${x.day} ${monthNames[x.month - 1]}", a) }
                p.startsWith("How many days until ") -> { val d = dayNames.indexOf(p.removePrefix("How many days until ").removeSuffix("?")); assertNotEquals(t.dow, d, "never today"); assertEquals("${DateMath.nextWeekday(t, d).days - t.days}", a) }
                p.startsWith("What will the date be in ") -> { val k = Regex("in (\\d+) days").find(p)!!.groupValues[1].toInt(); val x = DateMath.addDays(t, k); assertEquals("${x.day} ${monthNames[x.month - 1]}", a) }
                p.startsWith("What day will it be in ") -> { val k = Regex("in (\\d+) days").find(p)!!.groupValues[1].toInt(); assertEquals(dayNames[DateMath.addDays(t, k).dow], a) }
                p.startsWith("What was the date ") -> { val k = Regex("date (\\d+) days").find(p)!!.groupValues[1].toInt(); val x = DateMath.addDays(t, -k); assertEquals("${x.day} ${monthNames[x.month - 1]}", a) }
                else -> fail("unknown orientation question: $p")
            }
        }
    }

    @Test fun calculationAnswersAreRight() {
        val rng = Random(4)
        repeat(600) { i ->
            val level = 1 + i % 6; val q = Gen.make(Game.CALC, level, rng, Currency.HKD, Gen.WebState())
            fun num(g: String) = g.removePrefix("$").removePrefix("£").toInt()
            val a = num(q.options[q.answer[0]].glyph); assertEquals(q.options.size, q.options.toSet().size); assertTrue(q.options.all { num(it.glyph) >= 0 })
            val s = q.stim
            if (s is Stim.Big) {
                val m = Regex("(\\d+) ([+−×]) (\\d+)").matchEntire(s.cell.glyph)!!; val x = m.groupValues[1].toInt(); val y = m.groupValues[3].toInt()
                assertEquals(when (m.groupValues[2]) { "+" -> x + y; "−" -> x - y; else -> x * y }, a)
            } else if (s is Stim.Row) {
                assertEquals(s.cells.count { it!!.glyph != "+" }, a)
            } else if (s is Stim.Rows) {
                assertEquals(3, s.rows.size); assertTrue(s.rows.all { it.size <= 5 }, "each group fits one row")
                assertEquals(s.rows.flatten().count { it.glyph != "+" }, a)
            } else {
                val nums = Regex("\\d+").findAll(q.prompt.en).map { it.value.toInt() }.toList(); val p = q.prompt.en
                assertEquals(when { "more" in p -> nums[0] + nums[1]; "change" in p -> nums[1] - nums[0]; "bags" in p -> nums[0] * nums[1]; "shared" in p -> nums[0] / nums[1]; else -> fail(p) }, a)
            }
        }
    }

    @Test fun storyAnswersMatchThePassage() {
        val rng = Random(2)
        repeat(600) { i ->
            val level = 1 + i % 6; val q = Gen.make(Game.STORY, level, rng, Currency.HKD, Gen.WebState())
            val passage = q.passage!!.en; val p = q.prompt.en; val a = q.options[q.answer[0]]
            assertEquals(level >= 4, q.hidePassage)
            when {
                p.startsWith("What did the") && !p.contains("do first") -> assertTrue(passage.contains(a.en), "$p / $passage / ${a.en}")
                p.startsWith("Where") -> assertTrue(passage.contains("in the ${a.en}"), "$p / $passage")
                p.startsWith("Who") -> assertTrue(passage.contains("The ${a.en} ") || passage.contains("then the ${a.en} ") || passage.contains("Then the ${a.en} "), "$p / $passage")
                p.contains("do first") -> assertTrue(passage.substringBefore(".").contains(a.en), "$p / $passage")
                p.startsWith("Did") -> {
                    val m = Regex("Did the (\\w+) (\\w+) (.+) in the (\\w+)\\?").matchEntire(p)!!
                    val past = mapOf("eat" to "ate", "drink" to "drank", "read" to "read", "buy" to "bought", "cook" to "cooked", "wash" to "washed")[m.groupValues[2]]!!
                    val said = passage.contains("The ${m.groupValues[1]} $past ${m.groupValues[3]} in the ${m.groupValues[4]}.") || passage.contains("the ${m.groupValues[1]} $past ${m.groupValues[3]} in the ${m.groupValues[4]}.")
                    assertEquals(if (said) "yes" else "no", a.en, "$p / $passage") }
            }
            assertTrue(q.options.size >= 2)
        }
    }

    @Test fun gentleModeLeavesTwoChoices() {
        val e = PickEngine(Game.CATEGORY, Lang.EN, 4, seed = 1, gentle = true)
        repeat(10) { val q = e.current()!!; assertEquals(2, q.options.size); assertEquals(Tap.RIGHT, e.answer(q.answer[0])); e.next() }
    }

    @Test fun describeEngineRatesAndEases() {
        val e = DescribeEngine(Lang.EN, 1, total = 4, seed = 3)
        repeat(4) { assertTrue(e.scenes.isNotEmpty()); e.rate(DescribeEngine.Rating.NOT_YET) }
        assertTrue(e.finished); assertEquals(0, e.correct)
        val e2 = DescribeEngine(Lang.EN, 1, total = 3, seed = 3); repeat(3) { e2.rate(DescribeEngine.Rating.GOT_IT) }
        assertEquals(3, e2.correct); assertTrue(e2.level >= 2)
        // feature prompts first (questions only), then the words, then the model; help keeps the level where it is
        val e3 = DescribeEngine(Lang.EN, 1, total = 3, seed = 3)
        assertEquals("Who is it?", e3.prompts.first().en); assertEquals(0, e3.reveals)
        repeat(e3.prompts.size + 1) { e3.hint() }; assertEquals(1, e3.reveals)
        repeat(3) { e3.hint(); e3.rate(DescribeEngine.Rating.GOT_IT) }
        assertEquals(3, e3.correct); assertEquals(1, e3.level)
    }

    @Test fun higherLevelsGetGenuinelyHarder() {
        for (g in listOf(Game.SCAN, Game.PAIRS, Game.SEQUENCE)) {
            val sizes = (1..6).map { l -> when (g) { Game.SCAN -> ScanEngine(Lang.EN, l, seed = 1).glyphs.size; Game.PAIRS -> PairsEngine(Lang.EN, l, seed = 1).cards.size; else -> SequenceEngine(Lang.EN, l, seed = 1).pattern.size } }
            assertEquals(sizes.sorted(), sizes, "$g should not get easier"); assertTrue(sizes.last() > sizes[3], "$g has real steps beyond level 4")
        }
        for (level in 5..6) { val p = Gen.pattern(level, Random(1)); assertTrue(p.unit >= 5) }
    }
}
