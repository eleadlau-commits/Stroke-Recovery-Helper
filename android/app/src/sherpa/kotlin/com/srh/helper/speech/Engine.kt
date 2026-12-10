package com.srh.helper.speech

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import srh.core.Lang
import srh.speech.SpeechHypothesis
import srh.speech.SpeechScorer
import java.io.File
import kotlin.math.abs

/** Compiled only when android/app/libs holds the sherpa-onnx AAR. See docs/speech.md. */
object Engine {
    const val AVAILABLE = true
    fun create(modelDir: File): SpeechScorer = SherpaScorer(modelDir)
}

/**
 * SenseVoice (Cantonese fine-tune, int8) through sherpa-onnx. One model in memory at a time: the recogniser is rebuilt when the
 * target language changes. Two decoding passes per clip on the same model (as recorded, and loudness-normalised with silence padding);
 * the judge treats passes that disagree as low confidence. SenseVoice gives no per-word confidence, so [SpeechHypothesis.confidence] is null.
 */
class SherpaScorer(private val dir: File) : SpeechScorer {
    private var rec: OfflineRecognizer? = null
    private var recLang: String? = null

    @Synchronized private fun recognizer(lang: String): OfflineRecognizer {
        if (rec != null && recLang == lang) return rec!!
        rec?.release(); rec = null
        val cfg = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OfflineModelConfig(
                senseVoice = OfflineSenseVoiceModelConfig(model = File(dir, ModelStore.MODEL).path, language = lang, useInverseTextNormalization = true),
                tokens = File(dir, ModelStore.TOKENS).path,
                numThreads = 2, debug = false, provider = "cpu",
            ),
        )
        return OfflineRecognizer(assetManager = null, config = cfg).also { rec = it; recLang = lang }
    }

    private fun decode(r: OfflineRecognizer, samples: FloatArray): String {
        val s = r.createStream()
        try { s.acceptWaveform(samples, 16000); r.decode(s); return r.getResult(s).text.replace(Regex("<\\|[^|]*\\|>"), "").trim() } finally { s.release() }
    }

    @Synchronized override fun recognise(pcm16kMono: ShortArray, lang: Lang, expected: List<String>): SpeechHypothesis {
        val r = recognizer(if (lang == Lang.YUE) "yue" else "en")
        val a = FloatArray(pcm16kMono.size) { pcm16kMono[it] / 32768f }
        val peak = a.maxOfOrNull { abs(it) } ?: 0f
        val gain = if (peak > 1e-4f) 0.7f / peak else 1f
        val pad = FloatArray(4800)
        val b = pad + FloatArray(a.size) { a[it] * gain } + pad
        val t1 = decode(r, a)
        val t2 = decode(r, b)
        return SpeechHypothesis(t1, nBest = listOf(t1, t2), language = if (lang == Lang.YUE) "yue" else "en")
    }
}
