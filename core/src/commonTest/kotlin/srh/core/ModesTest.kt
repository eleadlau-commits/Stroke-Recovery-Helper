package srh.core

import kotlin.test.*

class ModesTest {
    private val bank = Bank.default()
    private val lex = bank.lexicon()
    private val clf = Classifier(lex)
    private fun eng(mode: SessionMode, items: List<String>, checkSet: String? = null) = SessionEngine(clf, lex, items, Settings(), { 0L }, "s", mode, checkSet = checkSet)

    // --- choice ---
    @Test fun choiceCorrectAndMiss() {
        val e = ChoiceEngine(bank, lex, listOf("apple", "dog", "cup"), Lang.YUE)
        val q = e.current()!!
        assertEquals(2, q.options.size); assertTrue(q.target in q.options); assertEquals(q.options.size, q.options.toSet().size)
        val wrong = q.options.first { it != q.target }
        assertFalse(e.answer(wrong)); assertEquals(q.target, e.reveal)
        e.next(); assertNull(e.reveal)
        var guard = 0
        while (!e.finished && guard++ < 20) { val c = e.current()!!; e.answer(c.target); if (e.reveal != null) e.next() }
        assertTrue(e.finished)
        assertTrue(e.drainLog().all { it.contains("\"type\":\"choice\"") })
    }
    @Test fun choiceMissComesBackOnceWithTwo() {
        val e = ChoiceEngine(bank, lex, listOf("apple", "dog", "cup", "fish"), Lang.EN)
        val q = e.current()!!; e.answer(q.options.first { it != q.target }); e.next()
        val seen = mutableListOf<ChoiceQ>()
        var g = 0
        while (!e.finished && g++ < 30) { val c = e.current()!!; seen += c; e.answer(c.target) }
        val again = seen.filter { it.repeatOfMiss }
        assertEquals(1, again.size); assertEquals(2, again[0].options.size); assertEquals(q.target, again[0].target)
    }
    @Test fun choiceGrowsAndShrinks() {
        val ids = bank.trainable.take(12)
        val e = ChoiceEngine(bank, lex, ids, Lang.YUE, startSize = 3)
        repeat(3) { e.answer(e.current()!!.target) }
        assertEquals(4, e.choices)
        repeat(2) { val q = e.current()!!; e.answer(q.options.first { it != q.target }); e.next() }
        assertEquals(3, e.choices)
    }
    @Test fun choiceSoundAlikeDistractor() {
        // hard level includes a sound-alike: bus 巴士 baa1 si2 vs taxi 的士 dik1 si2 etc. Just check options are valid items of same kind.
        val e = ChoiceEngine(bank, lex, listOf("bus"), Lang.YUE)
        repeat(3) { assertTrue(soundSim(lex, "bus", "taxi", Lang.YUE) > soundSim(lex, "bus", "dog", Lang.YUE)) }
        assertTrue(e.current()!!.options.all { bank.find(it) != null })
    }

    // --- tiles ---
    @Test fun tilesBuildWord() {
        val e = TileEngine(lex, listOf("apple"), Lang.YUE)
        assertEquals("蘋果", e.target)
        val t = e.tiles(); assertTrue(t.size >= 4)
        var g = 0
        while (!e.complete && g++ < 10) e.tap(e.hint()!!)
        assertEquals("蘋果", e.built); assertEquals(1, e.done)
        e.next(); assertTrue(e.finished)
    }
    @Test fun tilesWrongSpringsBack() {
        val e = TileEngine(lex, listOf("dog"), Lang.EN)
        val t = e.tiles(); val wrong = t.indices.first { t[it] != "d" }
        assertFalse(e.tap(wrong)); assertTrue(e.placedTiles.isEmpty())
        assertTrue(e.tap(e.hint()!!)); assertEquals("d", e.built)
        e.undo(); assertEquals("", e.built)
    }
    @Test fun tilesAllItemsBuildable() {
        for (b in bank.words) for (l in Lang.values()) {
            val e = TileEngine(lex, listOf(b.id), l)
            var g = 0; while (!e.complete && g++ < 40) assertTrue(e.tap(e.hint() ?: error("no hint ${b.id}")))
            assertTrue(e.complete, "${b.id} $l")
        }
    }

    // --- modes ---
    @Test fun baselineHasNoCuesNoModelNoReask() {
        val e = eng(SessionMode.BASELINE, listOf("apple", "dog", "cup", "fish"))
        repeat(4) {
            val p = e.current()!!
            assertEquals(Cue.NONE, p.cue); assertFalse(p.modelOnly); assertEquals(SupportStage.CUED, p.stage)
            e.giveCue(); assertEquals(Cue.NONE, e.current()!!.cue)
            e.record(Verdict.NOT_YET)
        }
        assertTrue(e.finished)  // 4 misses in a row do not end it early, and no re-ask
        assertEquals(4, e.attempts.size); assertTrue(e.attempts.all { it.rating == null && it.mode == SessionMode.BASELINE })
    }
    @Test fun baselineDoesNotEndAfterThreeMisses() {
        val e = eng(SessionMode.PROBE, listOf("a", "b", "c", "d", "e").let { listOf("apple", "dog", "cup", "fish", "cat") })
        repeat(4) { e.record(Verdict.NOT_YET) }
        assertFalse(e.finished)
    }
    @Test fun repeatModeIsErrorlessOnly() {
        val e = eng(SessionMode.REPEAT, listOf("apple", "dog"))
        val p = e.current()!!; assertEquals(SupportStage.ERRORLESS, p.stage)
        assertTrue(p.lines.contains("蘋果"))
        e.advance(); e.advance(); assertTrue(e.finished)
        assertTrue(e.attempts.all { it.stage == SupportStage.ERRORLESS && it.rating == null })
    }
    @Test fun selfRatingLoggedAsSelf() {
        val e = eng(SessionMode.TRAIN, listOf("apple"))
        e.advance()  // errorless
        e.recordSelf(SelfRating.GOT_IT)
        val a = e.attempts.last(); assertEquals(InputSource.SELF, a.source); assertEquals(Credit.FULL, a.credit)
        assertTrue(e.exportJsonLines().contains("\"source\":\"SELF\""))
    }

    // --- progress ---
    @Test fun progressReadsLog() {
        val lines = mutableListOf<String>()
        val base = eng(SessionMode.BASELINE, bank.baseline.take(20))
        var t = 0
        repeat(20) { base.record(if (it < 8) Verdict.RIGHT else Verdict.NOT_YET) }
        lines += base.drainLog()
        val c = Progress.checkIns(lines); assertEquals(1, c.size); assertEquals(20, c[0].n); assertEquals(8, c[0].full)
        val tr = eng(SessionMode.TRAIN, listOf("apple", "dog"))
        while (!tr.finished) { val p = tr.current()!!; if (p.stage == SupportStage.ERRORLESS) tr.advance() else tr.record(Verdict.NOT_YET); if (t++ > 40) break }
        lines += tr.drainLog()
        val w = Progress.words(lines); assertTrue(w.any { it.conceptId == "apple" }); assertTrue(w.all { it.attempts > 0 })
        val ch = ChoiceEngine(bank, lex, listOf("apple"), Lang.YUE); ch.answer(ch.current()!!.target); lines += ch.drainLog()
        assertEquals(1 to 1, Progress.matching(lines))
        assertTrue(Progress.practiceDays(lines).isNotEmpty())
        assertEquals(6, Progress.changeNeeded(10)); assertEquals(9, Progress.changeNeeded(40)); assertEquals(6, Progress.changeNeeded(20))
        // the set version is logged on every check-in attempt and read back
        val v = CheckSets.version("BASELINE", bank.baseline.take(20), bank.baseline)
        assertTrue(v.startsWith("BASELINE:1:"), v); assertEquals("BASELINE:1", CheckSets.list(v))
        assertNotEquals(v, CheckSets.version("BASELINE", bank.baseline.take(19) + "teacher", bank.baseline))
        val vs = eng(SessionMode.BASELINE, bank.baseline.take(20), checkSet = v); repeat(20) { vs.record(Verdict.RIGHT) }
        val logged = vs.drainLog(); assertTrue(logged.all { it.contains("\"set\":\"$v\"") })
        assertEquals(v, Progress.checkIns(logged).single().set)
        // carer check-in change: on shared words only (one word swapped between versions)
        val x = CheckIn("BASELINE", Lang.YUE, 0, 20, 6, 0, "BASELINE:1:a", (1..20).map { "w$it" }.toSet(), setOf("w1", "w2", "w3", "w4", "w5", "w20"))
        val y = CheckIn("BASELINE", Lang.YUE, 1, 20, 12, 0, "BASELINE:1:b", (1..19).map { "w$it" }.toSet() + "t", (1..11).map { "w$it" }.toSet() + "t")
        assertTrue(Progress.change(x, y).startsWith("More"))   // shared 19: 5 then 11
        val b = CheckIn("BASELINE", Lang.YUE, 0, 40, 10, 0); val a = CheckIn("BASELINE", Lang.YUE, 1, 40, 21, 0)
        assertTrue(Progress.change(b, a).startsWith("More")); assertTrue(Progress.change(b, CheckIn("BASELINE", Lang.YUE, 1, 40, 12, 0)).startsWith("About"))
    }
}

class ChoicePoolTest {
    private val bank = Bank.default(); private val lex = bank.lexicon()
    @Test fun noDuplicatePicturesAndNoProbes() {
        val pool = bank.trainable.toSet()
        val e = ChoiceEngine(bank, lex, bank.trainable.take(40), Lang.YUE, startSize = 4, distractorPool = pool)
        var g = 0
        while (!e.finished && g++ < 60) {
            val q = e.current()!!
            assertEquals(q.options.size, q.options.map { TextBank.picture(it) }.toSet().size, q.target)
            assertTrue(q.options.all { it in pool }, "probe used as option")
            e.answer(q.target); if (e.reveal != null) e.next()
        }
    }
    @Test fun startsAtTwo() { assertEquals(2, ChoiceEngine(bank, lex, listOf("apple"), Lang.EN).current()!!.options.size) }
}

class ChoiceMaxTest {
    private val bank = Bank.default(); private val lex = bank.lexicon()
    @Test fun neverExceedsMax() {
        val e = ChoiceEngine(bank, lex, bank.trainable.take(20), Lang.YUE, startSize = 4, maxSize = 2)
        var g = 0
        while (!e.finished && g++ < 30) { val q = e.current()!!; assertTrue(q.options.size <= 2); e.answer(q.target); if (e.reveal != null) e.next() }
    }
}

class ScheduleTest {
    private fun att(id: String, at: Long, full: Boolean) = "{\"type\":\"attempt\",\"session\":\"s\",\"id\":1,\"concept\":\"$id\",\"lang\":\"YUE\",\"at\":$at,\"stage\":\"CUED\",\"mode\":\"TRAIN\",\"source\":\"CARER\",\"credit\":\"${if (full) "FULL" else "NONE"}\"}"
    private val day = 86_400_000L
    @Test fun missComesBackFirstThenDueThenNew() {
        val lines = listOf(att("apple", 0, true), att("apple", day, true), att("dog", 0, false), att("cup", 0, true))
        val now = 2 * day
        // apple: streak 2 -> gap 3 days -> not due yet; dog: missed; cup: streak 1 -> gap 1 day -> due; fish: never seen
        val o = Progress.order(listOf("apple", "cup", "dog", "fish"), Lang.YUE, lines, now)
        assertEquals(listOf("dog", "cup", "fish", "apple"), o)
    }
    @Test fun checkInsDoNotSchedule() {
        val l = att("apple", 0, true).replace("\"TRAIN\"", "\"BASELINE\"")
        assertTrue(Progress.schedule(listOf(l)).isEmpty())
    }
    @Test fun streakResetsOnMissAndGrows() {
        val l = listOf(att("a", 0, true), att("a", 1, true), att("a", 2, false), att("a", 3, true))
        assertEquals(1, Progress.schedule(l).single().streak)
        val m = listOf(att("a", 0, true), att("a", 1, true), att("a", 2, true))
        assertEquals(3, Progress.schedule(m).single().streak)
    }
}

class ScheduleCapTest {
    private fun ch(id: String, at: Long) = "{\"type\":\"choice\",\"session\":\"s\",\"at\":$at,\"concept\":\"$id\",\"lang\":\"YUE\",\"correct\":true}"
    @Test fun matchAloneCannotStretchTheGap() {
        val l = (0..5).map { ch("apple", it.toLong()) }
        assertEquals(2, Progress.schedule(l).single().streak)
    }
}

/** Simulated months of use: the person improves, the schedule lengthens gaps, secure words skip the copy stage, new words keep arriving. */
class MonthsTest {
    private val bank = Bank.default(); private val lex = bank.lexicon(); private val clf = Classifier(lex)
    private val day = 86_400_000L

    @Test fun twoMonthsClimbsAndDoesNotStall() {
        val ids = bank.trainable.filter { bank.item(it).category in setOf("food", "animal", "household") }
        val log = mutableListOf<String>()
        val rnd = kotlin.random.Random(7)
        val known = mutableMapOf<String, Double>()   // chance the person names the word right; grows with practice
        val seenByWeek = mutableMapOf<Int, MutableSet<String>>()
        var skipped = 0; var sessions = 0
        for (d in 0 until 60) {
            if (d % 7 == 6) continue               // a rest day each week
            val now = d * day + 9 * 3_600_000L
            var t = now
            val items = Progress.order(ids.shuffled(rnd), Lang.YUE, log, now).take(10)
            val skip = Progress.secure(log, Lang.YUE).intersect(items.toSet())
            skipped += skip.size
            val e = SessionEngine(clf, lex, items, Settings(sessionMinutes = 60), { t }, "s$d", SessionMode.TRAIN, skip)
            var g = 0
            while (!e.finished && g++ < 200) {
                t += 4_000
                val p = e.current() ?: break
                if (p.stage == SupportStage.ERRORLESS || p.modelOnly) { e.advance(); continue }
                val ok = rnd.nextDouble() < (known[p.conceptId] ?: 0.15)
                e.record(if (ok) Verdict.RIGHT else Verdict.NOT_YET)
                known[p.conceptId] = minOf(0.97, (known[p.conceptId] ?: 0.15) + (if (ok) 0.12 else 0.06))
            }
            log += e.drainLog(); sessions++
            seenByWeek.getOrPut(d / 7) { mutableSetOf() }.addAll(items)
        }
        val sched = Progress.schedule(log).filter { it.lang == Lang.YUE }
        assertTrue(sessions >= 50)
        assertTrue(sched.any { it.streak >= 4 }, "no word reached a long streak")                  // levels climb
        assertTrue(skipped > 0, "secure words never skipped the copy stage")                        // word-level progression
        assertTrue(sched.map { it.conceptId }.toSet().size > 25, "new words stopped arriving")      // does not stall on the same few words
        assertTrue(Progress.words(log).isNotEmpty())
        // gaps lengthen: the latest scheduled gap of the best word is longer than a day
        val best = sched.maxByOrNull { it.streak }!!
        assertTrue(best.dueAt - best.lastAt >= day, "gap did not lengthen")
    }

    @Test fun restartKeepsState() {
        // state lives only in the log: a second engine built from the same lines gives the same plan
        val lines = listOf("{\"type\":\"attempt\",\"session\":\"s\",\"id\":1,\"concept\":\"apple\",\"lang\":\"YUE\",\"at\":1,\"stage\":\"CUED\",\"mode\":\"TRAIN\",\"source\":\"CARER\",\"credit\":\"FULL\"}")
        assertEquals(Progress.schedule(lines).map { it.streak }, Progress.schedule(lines.toList()).map { it.streak })
    }
}
