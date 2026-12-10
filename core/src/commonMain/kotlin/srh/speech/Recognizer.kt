package srh.speech

import srh.core.Lang

/** What a recogniser heard. [nBest] holds alternative readings, best first; [text] is nBest[0]. */
class SpeechHypothesis(
    val text: String,
    /** Jyutping if the recogniser itself provides it; otherwise the judge derives it from the characters. */
    val jyutping: String? = null,
    /** Recogniser's own 0..1 confidence, or null if it has none (SenseVoice has none). The judge never trusts this alone. */
    val confidence: Double? = null,
    val nBest: List<String> = listOf(text),
    /** Language the recogniser reports for the clip ("yue", "en", ...), if it says. */
    val language: String? = null,
)

/**
 * The platform speech engine (sherpa-onnx on Android). Pure interface so all scoring logic runs in JVM tests.
 * [pcm16kMono] is 16 kHz mono signed 16-bit. [expected] is the target word plus its competitors, for engines that can bias towards them.
 * Implementations return one hypothesis per decoding pass in [SpeechHypothesis.nBest]; passes that disagree lower the judge's confidence.
 */
interface SpeechScorer {
    fun recognise(pcm16kMono: ShortArray, lang: Lang, expected: List<String>): SpeechHypothesis
}

/** Scripted recogniser for tests and for running the UI without a model. */
class FakeSpeechScorer(private val script: (ShortArray, Lang, List<String>) -> SpeechHypothesis) : SpeechScorer {
    constructor(vararg texts: String) : this({ _, _, _ -> SpeechHypothesis(texts.first(), nBest = texts.toList()) })
    override fun recognise(pcm16kMono: ShortArray, lang: Lang, expected: List<String>) = script(pcm16kMono, lang, expected)
}

fun Audio.toPcm16(): ShortArray = ShortArray(samples.size) { (samples[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
fun audioOfPcm16(pcm: ShortArray, sampleRate: Int = 16000) = Audio(FloatArray(pcm.size) { pcm[it] / 32768f }, sampleRate)
