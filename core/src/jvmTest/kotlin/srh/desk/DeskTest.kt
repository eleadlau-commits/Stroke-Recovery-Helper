package srh.desk

import srh.core.Bank
import srh.core.Verdict
import kotlin.test.*

class DeskTest {
    @Test fun numbersInCantonese() {
        assertEquals("二十一", Zh.num(21)); assertEquals("十二", Zh.num(12)); assertEquals("一百零五", Zh.num(105))
        assertEquals("一百一十", Zh.num(110)); assertEquals("二零二六", Zh.year(2026)); assertEquals("兩", Zh.count(2))
        assertEquals("三四十二", Numbers.chant(3, 4)); assertEquals("二五一十", Numbers.chant(2, 5)); assertEquals("二三得六", Numbers.chant(2, 3))
    }

    @Test fun todayBoardAndQuestions() {
        val t = Moment(2026, 12, 21, 1, 15, 5)
        assertEquals(listOf("2026 年 12 月 21 日", "星期一", "下午 3:05"), Orientation.lines(t))
        assertTrue(Orientation.spoken(t).contains("三點零五分"))
        for (k in listOf("weekday", "part", "month", "date")) {
            val q = Orientation.question(t, Rng(7), k)
            assertEquals(1, q.options.count { it.correct }, k)
            assertEquals(q.options.size, q.options.map { it.shown }.toSet().size, k)
            assertTrue(q.options.size in 3..4, k)
        }
        // month wraps: January's neighbours are December and February
        val jan = Orientation.question(Moment(2027, 1, 3, 7, 9, 0), Rng(1), "month")
        assertTrue(jan.options.any { it.shown == "12 月" } && jan.options.any { it.shown == "2 月" })
    }

    @Test fun numberTasksHaveOneRightAnswerAndDistinctOptions() {
        val rng = Rng(42)
        for (k in NumKind.values()) for (lv in 1..NUM_MAX_LEVEL) repeat(200) {
            val t = Numbers.make(k, lv, rng)
            assertEquals(1, t.options.count { it.correct }, "$k $lv")
            assertEquals(t.options.size, t.options.map { it.shown }.toSet().size, "$k $lv ${t.options.map { it.shown }}")
            assertTrue(t.options.size in 2..4)
            when (k) {
                NumKind.ARRAY -> if (lv <= 3) assertTrue(t.options.first { it.correct }.shown.startsWith("${t.rows * t.cols} "))
                    else if (lv == 4) assertEquals("${t.rows} 組", t.options.first { it.correct }.shown)
                NumKind.ADDSUB -> if (lv < 5) assertEquals(if (t.subtract) t.a - t.b else t.a + t.b, t.options.first { it.correct }.shown.toInt())
                    else if (!t.dots && t.text.startsWith("用")) assertEquals("${t.a - t.b} 元", t.options.first { it.correct }.shown)
                    else assertEquals(if (t.subtract) t.a - t.b else t.a + t.b, t.options.first { it.correct }.shown.toInt())
                NumKind.LINE -> assertTrue(t.lineValue in 1 until t.lineMax)
                NumKind.CLOCK -> {
                    val right = t.options.first { it.correct }.shown
                    when (lv) {
                        1 -> { assertEquals(0, t.minute); assertEquals("${t.hour} 點", right) }
                        2 -> { assertTrue(t.minute == 0 || t.minute == 30); assertEquals(Numbers.shownClock(t.hour, t.minute), right) }
                        5 -> { assertTrue(t.minute / 5 in 1..11); assertEquals(Numbers.shownClock(t.hour, t.minute), right); assertNull(t.lead) }
                        else -> {
                            assertEquals("${t.minute / 5} 個字", right); assertTrue(t.minute / 5 in 1..11)
                            if (lv == 3) { assertEquals(12, t.hour); assertNull(t.lead) }
                            else { val l = assertNotNull(t.lead); assertEquals("${t.hour} 點", l.options.first { it.correct }.shown); assertEquals(1, l.options.count { it.correct }) }
                        }
                    }
                    // never minutes or the five times table: the time is read in 字
                    assertTrue(t.part != "hourOnly" && t.lead?.part != "hourOnly")
                    assertTrue(t.options.none { "分" in it.shown } && "×" !in t.after && "五" !in t.hintSpoken.replace("五點", ""))
                }
                else -> {}
            }
        }
        assertEquals("三點三個字", Numbers.spokenClock(3, 15)); assertEquals("三點半", Numbers.spokenClock(3, 30)); assertEquals("8 點 3 個字", Numbers.shownClock(8, 15))
        // clock-setting targets never go past his stage
        for (st in 1..5) for (x in Lessons.ClockSet.targets(Rng(st.toLong()), st)) when (st) {
            1 -> assertEquals(0, x.second); 2 -> assertTrue(x.second == 0 || x.second == 30); 3 -> assertEquals(12, x.first); else -> {}
        }
        for (st in 1..5) { assertEquals(st, Lessons.clock(st).level); assertTrue(Lessons.clock(st).steps.none { (it.pic as Pic.Clock).hourOnly }) }
    }

    @Test fun clockOffersTheMirrorHour() {
        val rng = Rng(3); var mirror = 0
        repeat(100) { val t = Numbers.clock(1, rng); if (t.options.any { it.tag == "mirror" }) mirror++ }
        assertTrue(mirror > 80)
    }

    @Test fun scanPutsHalfTheTargetsOnTheRight() {
        val rng = Rng(9)
        for (lv in 1..Scan.maxLevel) repeat(50) {
            val b = Scan.make(lv, rng)
            assertEquals(Scan.levels[lv - 1].targets, b.targets)
            assertTrue(b.items.count { it.target && it.x >= 0.5f } >= b.targets / 2, "level $lv")
            assertTrue(b.items.filter { !it.target }.none { it.shape == b.target })
        }
        val b = Scan.make(1, Rng(5))
        val all = b.items.filter { it.target }.map { it.index }.toSet()
        val r = Scan.score(b, all, cued = false)
        assertTrue(r.complete); assertEquals(2, Scan.nextLevel(1, r))
        val missRight = all - b.items.filter { it.target && it.x >= 0.5f }.map { it.index }.toSet()
        val r2 = Scan.score(b, missRight, cued = true)
        assertTrue(r2.missedRight >= 2); assertEquals(0, r2.missedLeft); assertEquals(1, Scan.nextLevel(2, r2))
    }

    @Test fun namingLadderEndsWithTheModelAndMissedWordsComeBack() {
        val bank = Bank.default()
        val items = NamingSession.pick(bank, { true }, 3, emptySet(), 4, Rng(1))
        assertEquals(4, items.size)
        for (b in items) {
            val h = NamingSession.hintsFor(b)
            assertTrue(h.last().model); assertTrue(h.size >= 2)
            // no hint before the model shows the word itself
            h.dropLast(1).forEach { assertFalse(it.shown.contains(NamingSession.shownWord(b)) && NamingSession.shownWord(b).length > 1, "${b.id}: ${it.shown}") }
        }
        var t = 0L
        val s = NamingSession(items.map { NamingSession.item(it) }, "s1") { t += 1000; t }
        val first = s.current!!.id
        s.answer(Verdict.NOT_YET, "self")
        repeat(3) { s.answer(Verdict.RIGHT, "self") }
        assertEquals(first, s.current?.id)   // the missed word again, at the end
        s.answer(Verdict.RIGHT, "self")
        assertTrue(s.done); assertEquals(4, s.right); assertEquals(5, s.total)
        val log = s.drainLog(); assertEquals(5, log.size); assertTrue(log[0].contains("\"type\":\"desk_naming\""))
    }

    @Test fun staircase() {
        val s = Staircase()
        repeat(3) { s.record(true) }; assertEquals(2, s.level)
        s.record(true, hinted = true); s.record(false); s.record(false); assertEquals(1, s.level)
    }

    @Test fun logLineEscapes() {
        assertEquals("{\"a\":\"x\\\"y\",\"n\":3,\"l\":[1,\"b\"]}", LogLine.of("a" to "x\"y", "n" to 3, "skip" to null, "l" to listOf(1, "b")))
    }
}

class YueIpaTest {
    @Test fun syllables() {
        assertEquals("p ʰ ɪ ŋ ˨ ˩ k ʷ ɔ ː ˧ ˥", YueIpa.word("ping4 gwo2"))
        assertEquals("ŋ a ː ˨ ˩ ʦ ʰ a ː t ̚ ˧", YueIpa.word("ngaa4 caat3"))
        assertEquals("ŋ ˩ ˧", YueIpa.syllable("ng5")); assertEquals("m ̩ ˨ ˩", YueIpa.syllable("m4"))
        assertEquals("j y ː ˨ ˩", YueIpa.syllable("jyu4")); assertEquals("h ɵ y ˧", YueIpa.syllable("heoi3"))
        assertNull(YueIpa.syllable("xyz1")); assertNull(YueIpa.word("ping4 x"))
        val lex = YueIpa.lexicon("果\tgwo2\n蘋\tping4\n", listOf("蘋果" to "ping4 gwo2", "三" to "saam1"))
        assertEquals(listOf("果 k ʷ ɔ ː ˧ ˥", "蘋 p ʰ ɪ ŋ ˨ ˩", "蘋果 p ʰ ɪ ŋ ˨ ˩ k ʷ ɔ ː ˧ ˥"), lex)
    }
    @Test fun everyBankWordConverts() {
        val bank = srh.core.Bank.default()
        val bad = bank.words.filter { it.jyutping.isNotBlank() && YueIpa.word(it.jyutping) == null }.map { it.id + " " + it.jyutping }
        assertTrue(bad.isEmpty(), bad.take(10).toString())
    }
}

class TrackerTest {
    private fun num(kind: NumKind, level: Int, right: Boolean, ms: Long = 5000, tag: String = if (right) "target" else "other", hinted: Boolean = false) =
        LogLine.of("type" to "desk_number", "kind" to kind.name, "level" to level, "right" to right, "hinted" to hinted, "chosen" to tag, "ms" to ms, "at" to 1)

    @Test fun levelsMoveWithEvidence() {
        val up = Tracker.parse((List(5) { num(NumKind.CLOCK, 2, true) } + num(NumKind.CLOCK, 2, false)).asSequence())
        assertEquals(3, Tracker.nextLevel(up, NumKind.CLOCK, 2))
        val slow = Tracker.parse(List(6) { num(NumKind.CLOCK, 2, true, ms = 40_000) }.asSequence())
        assertEquals(2, Tracker.nextLevel(slow, NumKind.CLOCK, 2))
        val hinted = Tracker.parse(List(6) { num(NumKind.CLOCK, 2, true, hinted = true) }.asSequence())
        assertEquals(2, Tracker.nextLevel(hinted, NumKind.CLOCK, 2))
        val down = Tracker.parse(List(4) { num(NumKind.CLOCK, 2, false) }.asSequence())
        assertEquals(1, Tracker.nextLevel(down, NumKind.CLOCK, 2))
        val afterDrop = Tracker.parse((List(6) { num(NumKind.CLOCK, 1, true) } + List(4) { num(NumKind.CLOCK, 2, false) }).asSequence())
        assertEquals(1, Tracker.nextLevel(afterDrop, NumKind.CLOCK, 1))   // the old level-1 answers do not bounce him straight back up
        assertEquals(6, Lessons.multiply.steps.size)
        assertEquals("一千零一十", Zh.num(1010)); assertEquals("二千零二十六", Zh.num(2026)); assertEquals("一百零五", Zh.num(105))
        for (lv in 1..5) repeat(30) { val t = Numbers.read(lv, Rng(it.toLong() + lv * 100)); assertEquals(1, t.options.count { it.correct }); assertEquals(t.options.size, t.options.map { it.shown }.toSet().size) }
        assertTrue(Numbers.read(2, Rng(3)).options.any { it.tag == "right-cut" })
        assertEquals(0, Lessons.ClockSet.minute(Lessons.ClockSet.step(715, 5)))   // 11:55 + 5 minutes = 12:00
        assertEquals(12, Lessons.ClockSet.hour(Lessons.ClockSet.step(715, 5))); assertEquals(715, Lessons.ClockSet.step(0, -5))
        assertTrue(Numbers.clock(2, Rng(5)).let { "×" !in it.after && (it.minute == 0 || it.after.contains("半")) })
        assertEquals(1, Tracker.practiceLevel(2, 3)); assertEquals(2, Tracker.practiceLevel(2, 2)); assertEquals(1, Tracker.practiceLevel(1, 3))
    }

    @Test fun homeworkFillsFromTodaysLog() {
        val t = Moment(2026, 12, 21, 1, 9, 0)
        val lines = List(3) { LogLine.of("type" to "desk_naming", "concept" to "apple", "verdict" to "RIGHT", "at" to 100L) } +
            LogLine.of("type" to "desk_naming", "concept" to "cup", "verdict" to "RIGHT", "at" to 5L) +   // yesterday
            LogLine.of("type" to "desk_lesson", "kind" to "clock", "at" to 100L)
        val hw = Homework.plan(t, Tracker.parse(lines.asSequence()), { it >= 50 }, Lessons.all(t), NumKind.CLOCK)
        assertEquals(3, hw.first { it.place == Place.NAMING }.done)
        assertTrue(hw.first { it.place == Place.LESSON }.let { it.lessonId == "clock" && it.finished })
        assertEquals(8, hw.size)
    }

    @Test fun insightsNameErrorPatterns() {
        val lines = List(3) { num(NumKind.CLOCK, 1, false, tag = "mirror") } + List(3) { num(NumKind.ARRAY, 1, false, tag = "sum") } +
            listOf(LogLine.of("type" to "desk_scan", "level" to 2, "found" to 3, "total" to 6, "missed_left" to 0, "missed_right" to 3, "cued" to true, "ms" to 1, "at" to 1),
                LogLine.of("type" to "desk_naming", "concept" to "apple", "verdict" to "NOT_YET", "hints" to 2, "after_model" to true, "ms" to 1, "at" to 1),
                LogLine.of("type" to "desk_naming", "concept" to "apple", "verdict" to "NOT_YET", "hints" to 2, "after_model" to true, "ms" to 1, "at" to 2),
                "not json", "{\"type\":\"other\"}")
        val ins = Tracker.insights(Tracker.parse(lines.asSequence()), { 1 }) { if (it == "apple") "蘋果" else it }
        val all = ins.flatMap { it.lines }.joinToString("\n")
        assertTrue(all.contains("左右對調"), all); assertTrue(all.contains("乘數當作加數"), all)
        assertTrue(all.contains("右邊 3 個"), all); assertTrue(all.contains("蘋果"), all)
    }
}
