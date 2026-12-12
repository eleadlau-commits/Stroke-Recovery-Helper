package srh.speech

import srh.core.*
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.*

private fun tone(ms: Int, amp: Float = 0.3f, noise: Float = 0.002f, seed: Int = 1): FloatArray {
    val r = Random(seed)
    return FloatArray(16 * ms) { i -> amp * (sin(2 * PI * 220 * i / 16000).toFloat() * 0.6f + sin(2 * PI * 660 * i / 16000).toFloat() * 0.4f) * (0.6f + 0.4f * sin(2 * PI * 4 * i / 16000).toFloat()) + (r.nextFloat() - 0.5f) * noise }
}
private fun room(ms: Int, noise: Float = 0.002f, seed: Int = 2): FloatArray { val r = Random(seed); return FloatArray(16 * ms) { (r.nextFloat() - 0.5f) * noise } }
private fun clip(speech: FloatArray, lead: Int = 600, tail: Int = 600) = Audio(room(lead) + speech + room(tail))

class AudioTest {
    @Test fun goodClip() { val r = AudioAnalyzer.analyze(clip(tone(900))); assertEquals(AudioIssue.NONE, r.issue); assertTrue(r.quality > 0.7, "quality ${r.quality}") }
    @Test fun silence() = assertEquals(AudioIssue.SILENT, AudioAnalyzer.analyze(Audio(room(1500))).issue)
    @Test fun tooShort() = assertEquals(AudioIssue.TOO_SHORT, AudioAnalyzer.analyze(clip(tone(80))).issue)
    @Test fun tooQuiet() = assertEquals(AudioIssue.TOO_QUIET, AudioAnalyzer.analyze(clip(tone(900, amp = 0.006f, noise = 0.0002f))).issue)
    @Test fun clipped() = assertEquals(AudioIssue.CLIPPED, AudioAnalyzer.analyze(clip(FloatArray(14400) { i -> if (sin(2 * PI * 150 * i / 16000) > 0) 1f else -1f })).issue)
    @Test fun noisy() { val s = tone(900, amp = 0.25f); val n = room(900, noise = 0.12f); val mix = FloatArray(s.size) { s[it] + n[it] }
        assertEquals(AudioIssue.NOISY, AudioAnalyzer.analyze(Audio(room(600, 0.12f) + mix + room(600, 0.12f, 9))).issue) }
    @Test fun trimKeepsTheWordAndDropsTheRoom() { val a = clip(tone(900), 1500, 1500); val t = AudioAnalyzer.trim(a); assertTrue(t.durationMs in 900..1500, "${t.durationMs}") }

    private fun run(vararg segs: Pair<Boolean, Int>): Endpointer.State {
        val e = Endpointer(); var s = e.state
        for ((speech, ms) in segs) repeat(ms / 20) { s = e.onLevel(if (speech) -20.0 else -65.0) }
        return s
    }
    @Test fun endpointWaitsThroughAPauseThenFinishes() {
        assertEquals(Endpointer.State.SPEAKING, run(false to 400, true to 500, false to 1500))   // a 1.5 s pause mid-word is not the end
        assertEquals(Endpointer.State.DONE_SPEECH, run(false to 400, true to 500, false to 2100))
    }
    @Test fun endpointGivesUpOnSilence() = assertEquals(Endpointer.State.DONE_NO_SPEECH, run(false to 8200))
}

class SpeechJudgeTest {
    private val lex = Seed.lexicon()
    private val pron = CharPron.parse(File("../content/chars_jyutping.tsv").readText())
    private val good = clip(tone(900))
    private fun judge(scorer: SpeechScorer) = SpeechJudge(lex, scorer, pron)
    private fun yue(id: String) = Task(id, Lang.YUE)

    @Test fun charTableLoads() { assertTrue(pron.size > 15000); assertEquals("syut3 gwai6", pron.pronounce("雪櫃")!!.joinToString(" ") { it.sound + it.tone }) }

    @Test fun exactTargetIsAcceptedWithNoCarer() {
        val o = judge(FakeSpeechScorer("蘋果", "蘋果")).judge(good, yue("apple"))
        assertEquals(Route.ACCEPT, o.route); assertEquals(Verdict.RIGHT, o.verdict); assertEquals("ping4 gwo2", o.jyutping)
        assertEquals(listOf(SylCheck.OK, SylCheck.OK), o.syllables)
    }
    @Test fun carrierPhraseAndHomophoneCharacterStillAccepted() {
        assertEquals(Route.ACCEPT, judge(FakeSpeechScorer("係蘋果", "係蘋果")).judge(good, yue("apple")).route)
        assertEquals(Route.ACCEPT, judge(FakeSpeechScorer("蘋菓", "蘋菓")).judge(good, yue("apple")).route.also { }) // 菓 is read gwo2 as well
    }
    @Test fun englishTarget() {
        assertEquals(Route.ACCEPT, judge(FakeSpeechScorer("Apple.", "apple")).judge(good, Task("apple", Lang.EN)).route)
    }
    @Test fun otherWordIsAConfidentMiss() {
        val o = judge(FakeSpeechScorer("橙", "橙")).judge(good, yue("apple"))
        assertEquals(Route.MISS, o.route); assertEquals("orange", o.heardConceptId); assertEquals(Verdict.NOT_YET, o.verdict)
    }
    @Test fun firstSyllableOnlyIsClose() {
        val o = judge(FakeSpeechScorer("蘋", "蘋")).judge(good, yue("apple"))
        assertEquals(Route.CLOSE, o.route, o.reason); assertEquals(ErrorClass.PARTIAL_WORD, o.classifier!!.primary)
    }
    @Test fun passesThatDisagreeNeverAcceptOrMiss() {
        val o = judge(FakeSpeechScorer("蘋果", "香蕉")).judge(good, yue("apple"))
        assertEquals(Route.SELF_RATE, o.route); assertEquals(Agreement.DISAGREE, o.agreement); assertNull(o.verdict)
    }
    @Test fun singlePassStillAcceptsAnExactWordOnCleanAudio() {
        assertEquals(Route.ACCEPT, judge(FakeSpeechScorer { _, _, _ -> SpeechHypothesis("蘋果") }).judge(good, yue("apple")).route)
    }
    @Test fun recognisedNothingGoesToReadRating() = assertEquals(Route.SELF_RATE, judge(FakeSpeechScorer("", "")).judge(good, yue("apple")).route)
    @Test fun badAudioIsRetriedNotScored() {
        var called = false
        val j = judge(FakeSpeechScorer { _, _, _ -> called = true; SpeechHypothesis("蘋果") })
        assertEquals(Route.RETRY, j.judge(clip(tone(900, amp = 0.006f, noise = 0.0002f)), yue("apple")).route)
        assertEquals(Route.NO_SPEECH, j.judge(Audio(room(2000)), yue("apple")).route)
        assertFalse(called, "recogniser must not run on unusable audio")
    }
    @Test fun unknownGibberishIsNotAMissUnlessTheEngineAgreesTwice() {
        assertEquals(Route.SELF_RATE, judge(FakeSpeechScorer { _, _, _ -> SpeechHypothesis("嗯嗯") }).judge(good, yue("apple")).route)
    }
    @Test fun recogniserSeesTargetAndCompetitorsAsExpected() {
        var seen = emptyList<String>()
        judge(FakeSpeechScorer { _, _, e -> seen = e; SpeechHypothesis("蘋果") }).judge(good, yue("apple"), scope = setOf("apple", "orange"))
        assertEquals(setOf("蘋果", "橙"), seen.toSet())
    }
}

/** The carer's strictness setting: Gentle (default) must pass a soft, understood word and treat near misses as close, never as wrong. */
class SpeechStrictnessTest {
    private val lex = Seed.lexicon()
    private val pron = CharPron.parse(File("../content/chars_jyutping.tsv").readText())
    private fun judge(level: SpeechStrictness, scorer: SpeechScorer) = SpeechJudge(lex, scorer, pron, level.policy(), limits = level.limits())
    private fun azure(text: String, conf: Double = 0.75) = FakeSpeechScorer { _, _, _ -> SpeechHypothesis(text, confidence = conf) }
    private fun yue(id: String) = Task(id, Lang.YUE)
    /** A soft voice on a phone microphone: about -44 dBFS with a little room noise. */
    private val soft = clip(tone(900, amp = 0.012f, noise = 0.0004f))
    private val clean = clip(tone(900))

    @Test fun defaultIsGentle() = assertEquals(SpeechStrictness.GENTLE, SpeechStrictness.of(null))
    @Test fun softUnderstoodWordIsRightWhenGentle() {
        assertEquals(Route.RETRY, judge(SpeechStrictness.STRICT, azure("蘋果")).judge(soft, yue("apple")).route)   // the old behaviour
        assertEquals(Route.ACCEPT, judge(SpeechStrictness.GENTLE, azure("蘋果")).judge(soft, yue("apple")).route)
    }
    @Test fun singlePassWithOrdinaryCloudConfidenceIsRight() {
        // The cloud recogniser gives one reading with a confidence near 0.6-0.8; strict needed near-perfect audio on top of that.
        assertEquals(Route.ACCEPT, judge(SpeechStrictness.GENTLE, azure("蘋果", 0.6)).judge(clean, yue("apple")).route)
        assertEquals(Route.ACCEPT, judge(SpeechStrictness.STANDARD, azure("蘋果", 0.6)).judge(clean, yue("apple")).route)
    }
    @Test fun toneSlipIsCloseNotWrong() {
        // 蘋過 ping4 gwo3: the second syllable is one tone off (gwo2).
        val o = judge(SpeechStrictness.GENTLE, azure("蘋過")).judge(clean, yue("apple"))
        assertEquals(Route.CLOSE, o.route, o.reason); assertEquals(Verdict.CLOSE, o.verdict)
    }
    @Test fun aDifferentWordIsStillAMiss() = assertEquals(Route.MISS, judge(SpeechStrictness.GENTLE, azure("橙", 0.9)).judge(clean, yue("apple")).route)
    @Test fun aDifferentWordWithOrdinaryConfidenceIsASoftMissNotSelfRating() {
        val o = judge(SpeechStrictness.GENTLE, azure("橙", 0.2)).judge(clean, yue("apple"))
        assertEquals(Route.MISS, o.route, o.reason); assertEquals("orange", o.heardConceptId); assertEquals("橙", o.transcript)
    }
    @Test fun oneSyllableNearMissNeedsTheRhymePlusInitialOrTone() {
        fun r(t: String) = judge(SpeechStrictness.GENTLE, azure(t)).judge(clean, yue("orange")).route   // 橙 caang2
        assertEquals(Route.CLOSE, r("撐"))       // caang3: rhyme and initial, tone off
        assertNotEquals(Route.CLOSE, r("彭"))    // paang4: rhyme only
        assertNotEquals(Route.CLOSE, r("冷"))    // laang5: rhyme only
        assertNotEquals(Route.CLOSE, r("生"))    // sang1: neither rhyme nor initial
    }
    @Test fun silenceIsStillNoSpeech() = assertEquals(Route.NO_SPEECH, judge(SpeechStrictness.GENTLE, azure("蘋果")).judge(Audio(room(2000)), yue("apple")).route)
    @Test fun gentleEndpointerWaitsLongerToStart() {
        val e = Endpointer(endSilenceMs = SpeechStrictness.GENTLE.endSilenceMs, noSpeechTimeoutMs = SpeechStrictness.GENTLE.noSpeechTimeoutMs, maxMs = 20000, lim = SpeechStrictness.GENTLE.limits())
        var s = e.state; repeat(10_000 / 20) { s = e.onLevel(-65.0) }
        assertEquals(Endpointer.State.WAITING, s)   // 10 s of silence: still waiting for the answer
    }
}
