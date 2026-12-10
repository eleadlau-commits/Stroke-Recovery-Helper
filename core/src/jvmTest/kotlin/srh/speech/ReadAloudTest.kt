package srh.speech

import srh.core.*
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.*

class ReadAloudTest {
    private val pron = CharPron.parse(File("../content/chars_jyutping.tsv").readText())
    private val yue = ReadItem("p_water", Lang.YUE, "我想飲水", "ngo5 soeng2 jam2 seoi2")

    private fun st(s: ReadScore) = s.units.map { it.status }

    @Test fun perfectReadingIsAllOk() {
        val s = ReadAligner.align(yue, "我想飲水", pron)
        assertEquals(List(4) { UnitStatus.OK }, st(s)); assertEquals(1.0, s.accuracy); assertEquals(0, s.insertions)
    }
    @Test fun sameSoundOtherToneIsASlip() = assertEquals(UnitStatus.SLIP, ReadAligner.align(yue, "我想飲誰", pron).units[3].status)  // 水 seoi2, 誰 seoi4
    @Test fun omissionAndSubstitution() {
        val s = ReadAligner.align(yue, "我飲食", pron)
        assertEquals(UnitStatus.OK, s.units[0].status); assertEquals(UnitStatus.OMITTED, s.units[1].status); assertEquals(UnitStatus.OK, s.units[2].status); assertEquals(UnitStatus.SUB, s.units[3].status)
        assertEquals(0, s.insertions)
        assertEquals(0.5, s.accuracy)
    }
    @Test fun toneSlipIsDetectedWhenTheCharacterShowsIt() {
        // 想 (soeng2) heard as 常 (soeng4): same sound, other tone
        val s = ReadAligner.align(yue, "我常飲水", pron)
        assertEquals(UnitStatus.SLIP, s.units[1].status); assertEquals(0.875, s.accuracy)
    }
    @Test fun insertionDoesNotLowerAccuracy() {
        val s = ReadAligner.align(yue, "我想飲水呀好", pron)
        assertEquals(1.0, s.accuracy); assertEquals(2, s.insertions)
    }
    @Test fun englishWords() {
        val item = ReadItem("p_water_en", Lang.EN, "I would like some water")
        val s = ReadAligner.align(item, "I would like water.", pron)
        assertEquals(listOf(UnitStatus.OK, UnitStatus.OK, UnitStatus.OK, UnitStatus.OMITTED, UnitStatus.OK), st(s))
        assertEquals(UnitStatus.SLIP, ReadAligner.align(item, "I would like some waters", pron).units[4].status)
        assertEquals(UnitStatus.SUB, ReadAligner.align(item, "I would like some coffee", pron).units[4].status)
    }

    private fun tone(ms: Int, seed: Int = 1): FloatArray { val r = Random(seed); return FloatArray(16 * ms) { i -> 0.3f * (sin(2 * PI * 220 * i / 16000).toFloat() * 0.6f + sin(2 * PI * 660 * i / 16000).toFloat() * 0.4f) * (0.6f + 0.4f * sin(2 * PI * 4 * i / 16000).toFloat()) + (r.nextFloat() - 0.5f) * 0.002f } }
    private fun room(ms: Int) = Random(3).let { r -> FloatArray(16 * ms) { (r.nextFloat() - 0.5f) * 0.002f } }

    @Test fun fluencyFindsOnsetPausesAndSpeed() {
        val a = Audio(room(800) + tone(1000) + room(900) + tone(1000) + room(500))
        val f = Fluency.measure(a)
        assertTrue(f.onsetMs in 700..900, "onset ${f.onsetMs}"); assertEquals(1, f.pauses); assertTrue(f.longestPauseMs in 800..1000)
        assertTrue(f.spanMs in 2800..3000)
        val upm = f.unitsPerMin(4)!!; assertTrue(upm in 75.0..90.0, "$upm")
        assertTrue(f.articulationPerMin(4)!! > upm)
    }

    private val good = Audio(room(600) + tone(1500) + room(600))
    private fun judge(vararg t: String) = ReadAloudJudge(FakeSpeechScorer(*t), pron)

    @Test fun judgeScoresACleanReading() {
        val o = judge("我想飲水", "我想飲水").judge(good, yue)
        assertEquals(ReadRoute.SCORED, o.route); assertEquals(1.0, o.score!!.accuracy); assertNotNull(o.unitsPerMin)
    }
    @Test fun disagreeingPassesGoToSelfRatingButKeepFluency() {
        val o = judge("我想飲水", "我").judge(good, yue)
        assertEquals(ReadRoute.SELF_RATE, o.route); assertNull(o.score); assertTrue(o.fluency.spanMs > 1000)
    }
    @Test fun badAudioAndSilence() {
        assertEquals(ReadRoute.NO_SPEECH, judge("x").judge(Audio(room(2000)), yue).route)
        assertEquals(ReadRoute.SELF_RATE, judge("", "").judge(good, yue).route)
    }

    private fun pool() = listOf(
        ReadItem("a", Lang.YUE, "你好"), ReadItem("b", Lang.YUE, "多謝"), ReadItem("c", Lang.YUE, "我好攰"), ReadItem("d", Lang.YUE, "我想食嘢"),
        ReadItem("e", Lang.YUE, "我想去洗手間吖"), ReadItem("f", Lang.YUE, "唔該幫我拎杯水"), ReadItem("g", Lang.EN, "hello"),
    )
    private fun scored(acc: Double): ReadOutcome {
        val u = List(10) { ReadUnit("字", if (it < (acc * 10).toInt()) UnitStatus.OK else UnitStatus.OMITTED, null) }
        return ReadOutcome(ReadRoute.SCORED, "x", ReadScore(u, 0, 10), Fluency(500, 4000, listOf(500)), 0.9, AudioReport(0, 0, 0.0, 0.0, 0.0, 0.0, AudioIssue.NONE, 1.0))
    }

    @Test fun engineLogsAndAdapts() {
        val e = ReadEngine(pool(), Lang.YUE, startLevel = 0, maxItems = 5, sessionId = "s1")
        val first = e.current()!!; assertEquals(0, first.text.length / 3)  // starts with the shortest items (1-2 characters)
        e.record(scored(0.9)); assertEquals(0, e.level)
        e.current(); e.record(scored(0.9)); assertEquals(1, e.level)
        e.current(); e.record(scored(0.2)); e.current(); e.record(scored(0.2)); assertEquals(0, e.level)
        val lines = e.drainLog(); assertEquals(4, lines.size)
        assertTrue(lines[0].contains("\"type\":\"read\"") && lines[0].contains("\"accuracy\":0.9") && lines[0].contains("\"credit\":\"FULL\""))
        assertTrue(e.drainLog().isEmpty())
        e.current(); e.recordRated(null, SelfRating.EASY); assertTrue(e.finished)
        assertTrue(e.drainLog().single().contains("\"rating\":\"EASY\""))
    }

    @Test fun progressReadsTheLog() {
        val e = ReadEngine(pool(), Lang.YUE, maxItems = 3, sessionId = "s9", clock = { 1000L })
        repeat(3) { e.current(); e.record(scored(0.8)) }
        val st = Progress.reading(e.drainLog())
        assertEquals(1, st.size); assertEquals(3, st[0].items); assertEquals(0.8, st[0].accuracy!!, 0.001); assertEquals(1.0, st[0].pausesPerItem)
        assertTrue(Progress.practiceDays(e.drainLog()).isEmpty())
    }

    @Test fun ratedReadingsAreNeverAveragedWithMeasuredAccuracy() {
        val e = ReadEngine(pool(), Lang.YUE, maxItems = 4, sessionId = "m1", clock = { 5L })
        e.current(); e.record(scored(0.8))
        e.current(); e.recordRated(scored(0.8), SelfRating.EASY, InputSource.CARER)
        e.current(); e.recordRated(null, SelfRating.HARD)
        val lines = e.drainLog()
        assertTrue(lines[1].contains("\"accuracy\":null") && lines[1].contains("\"rating\":\"EASY\"") && lines[1].contains("\"credit\":\"FULL\""))
        val st = Progress.reading(lines).single()
        assertEquals(1, st.measured); assertEquals(2, st.rated); assertEquals(0.8, st.accuracy!!, 0.001)   // not (0.8 + 0.95 + 0.3) / 3
    }
    @Test fun onlyRatedMeansNoAccuracy() {
        val e = ReadEngine(pool(), Lang.YUE, maxItems = 2, sessionId = "m2")
        e.current(); e.recordRated(null, SelfRating.OK); e.current(); e.recordRated(null, SelfRating.OK)
        assertNull(Progress.reading(e.drainLog()).single().accuracy)
    }
    @Test fun skippingAnUnusableReadingLogsNoRatingAndKeepsTheLevel() {
        val e = ReadEngine(pool(), Lang.YUE, startLevel = 1, maxItems = 3, sessionId = "k1")
        e.current(); e.skip(); e.current(); e.skip()
        val lines = e.drainLog()
        assertEquals(2, lines.size); assertEquals(1, e.level)
        lines.forEach { assertTrue(it.contains("\"skipped\":true") && it.contains("\"rating\":null") && it.contains("\"accuracy\":null") && it.contains("\"credit\":\"\"") && it.contains("\"pauses\":null")) }
        val st = Progress.reading(lines).single(); assertEquals(2, st.skipped); assertEquals(0, st.measured); assertEquals(0, st.rated); assertNull(st.accuracy); assertNull(st.pausesPerItem)
    }
}
