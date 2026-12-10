package srh.speech

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/** Mono audio as floats in -1..1. */
class Audio(val samples: FloatArray, val sampleRate: Int = 16000) {
    val durationMs: Long get() = samples.size * 1000L / sampleRate
}

enum class AudioIssue { NONE, SILENT, TOO_SHORT, TOO_QUIET, CLIPPED, NOISY }

class AudioReport(
    val durationMs: Long, val speechMs: Long, val speechDb: Double, val noiseDb: Double, val snrDb: Double,
    val clippedFraction: Double, val issue: AudioIssue,
    /** 0..1, how trustworthy a recogniser's output on this clip can be. 0 for a clip with nothing usable in it. */
    val quality: Double,
)

/** Thresholds for deciding whether a clip is good enough to score. Provisional: tune on real recordings from the patient's phone and room. */
class AudioLimits(
    val frameMs: Int = 20,
    val minSpeechMs: Int = 150,
    /** Frames this far above the noise floor count as speech. */
    val speechAboveNoiseDb: Double = 6.0,
    /** Never call anything below this level speech (dBFS RMS). */
    val absoluteFloorDb: Double = -62.0,
    val tooQuietDb: Double = -38.0,
    val clipAt: Float = 0.985f,
    val maxClipFraction: Double = 0.02,
    val minSnrDb: Double = 12.0,
    val hangoverMs: Int = 120,
)

object AudioAnalyzer {
    fun db(rms: Double) = if (rms <= 1e-9) -120.0 else 20 * log10(rms)

    fun frameDb(a: Audio, frameMs: Int): DoubleArray {
        val n = a.sampleRate * frameMs / 1000
        val frames = a.samples.size / n
        return DoubleArray(frames) { f ->
            var s = 0.0
            for (i in f * n until (f + 1) * n) s += a.samples[i].toDouble() * a.samples[i]
            db(sqrt(s / n))
        }
    }

    /** Which frames are speech: above an adaptive noise floor (10th percentile level), with short gaps bridged. */
    fun speechFrames(levels: DoubleArray, lim: AudioLimits = AudioLimits()): Pair<BooleanArray, Double> {
        if (levels.isEmpty()) return BooleanArray(0) to -120.0
        val sorted = levels.sorted()
        val noise = sorted[(sorted.size * 0.1).toInt().coerceAtMost(sorted.size - 1)]
        val thr = maxOf(noise + lim.speechAboveNoiseDb, lim.absoluteFloorDb)
        val raw = BooleanArray(levels.size) { levels[it] > thr }
        val bridge = lim.hangoverMs / lim.frameMs
        val out = raw.copyOf()
        var last = -1
        for (i in raw.indices) if (raw[i]) { if (last >= 0 && i - last - 1 in 1..bridge) for (j in last + 1 until i) out[j] = true; last = i }
        return out to noise
    }

    fun analyze(a: Audio, lim: AudioLimits = AudioLimits()): AudioReport {
        val levels = frameDb(a, lim.frameMs)
        val (isSpeech, noise) = speechFrames(levels, lim)
        val speechFrames = isSpeech.count { it }
        val speechMs = speechFrames.toLong() * lim.frameMs
        val speechDb = if (speechFrames == 0) -120.0 else {
            var pow = 0.0
            for (i in levels.indices) if (isSpeech[i]) pow += Math10.pow10(levels[i] / 10)
            10 * log10(pow / speechFrames)
        }
        val clipped = if (a.samples.isEmpty()) 0.0 else a.samples.count { abs(it) >= lim.clipAt }.toDouble() / a.samples.size
        val snr = speechDb - noise
        val issue = when {
            speechFrames == 0 -> AudioIssue.SILENT
            speechMs < lim.minSpeechMs -> AudioIssue.TOO_SHORT
            speechDb < lim.tooQuietDb -> AudioIssue.TOO_QUIET
            clipped > lim.maxClipFraction -> AudioIssue.CLIPPED
            snr < lim.minSnrDb -> AudioIssue.NOISY
            else -> AudioIssue.NONE
        }
        val quality = if (issue == AudioIssue.SILENT || issue == AudioIssue.TOO_SHORT) 0.0 else minOf(
            ((snr - 5) / 20).coerceIn(0.0, 1.0),
            ((speechDb + 45) / 15).coerceIn(0.0, 1.0),
            (1 - clipped * 10).coerceIn(0.0, 1.0),
        ).let { if (issue == AudioIssue.NONE) maxOf(it, 0.3) else minOf(it, 0.3) }
        return AudioReport(a.durationMs, speechMs, speechDb, noise, snr, clipped, issue, quality)
    }

    /** Cut leading and trailing silence, keeping a margin, so the recogniser sees the word and not the room. */
    fun trim(a: Audio, padMs: Int = 200, lim: AudioLimits = AudioLimits()): Audio {
        val (sp, _) = speechFrames(frameDb(a, lim.frameMs), lim)
        val first = sp.indexOfFirst { it }; val last = sp.indexOfLast { it }
        if (first < 0) return a
        val n = a.sampleRate * lim.frameMs / 1000
        val pad = a.sampleRate * padMs / 1000
        val from = maxOf(0, first * n - pad); val to = minOf(a.samples.size, (last + 1) * n + pad)
        return Audio(a.samples.copyOfRange(from, to), a.sampleRate)
    }
}

internal object Math10 { fun pow10(x: Double) = kotlin.math.exp(x * kotlin.math.ln(10.0)) }

/**
 * Live endpointing for the microphone: feed it 20 ms levels (dBFS RMS). It reports when speech has started and when the person has
 * finished. People with aphasia pause a lot mid-word, so the end-of-speech silence is long by default (2 s) and a "done" button should
 * always be available too.
 */
class Endpointer(
    private val frameMs: Int = 20,
    private val endSilenceMs: Int = 2000,
    private val noSpeechTimeoutMs: Int = 8000,
    private val maxMs: Int = 12000,
    private val lim: AudioLimits = AudioLimits(),
) {
    enum class State { WAITING, SPEAKING, DONE_SPEECH, DONE_NO_SPEECH }
    var state = State.WAITING; private set
    private var elapsed = 0; private var silentRun = 0; private var speechFramesSeen = 0
    private var noise = -60.0; private var calibrating = 10 // first 200 ms sets the noise floor

    fun onLevel(levelDb: Double): State {
        if (state == State.DONE_SPEECH || state == State.DONE_NO_SPEECH) return state
        elapsed += frameMs
        if (calibrating > 0) { noise = if (calibrating == 10) levelDb else minOf(noise, levelDb); calibrating--; return state }
        val loud = levelDb > maxOf(noise + lim.speechAboveNoiseDb, lim.absoluteFloorDb)
        if (!loud && state == State.WAITING) noise = 0.95 * noise + 0.05 * levelDb
        if (loud) { silentRun = 0; speechFramesSeen++; if (speechFramesSeen * frameMs >= 60) state = State.SPEAKING } else silentRun += frameMs
        state = when {
            state == State.SPEAKING && silentRun >= endSilenceMs -> State.DONE_SPEECH
            elapsed >= maxMs -> if (speechFramesSeen * frameMs >= lim.minSpeechMs) State.DONE_SPEECH else State.DONE_NO_SPEECH
            state == State.WAITING && elapsed >= noSpeechTimeoutMs -> State.DONE_NO_SPEECH
            else -> state
        }
        return state
    }
}
