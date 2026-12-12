package com.srh.helper.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import srh.core.Context as ClsContext
import srh.core.Lexicon
import srh.core.Task
import srh.online.FallbackScorer
import srh.speech.*
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

enum class SpeechStatus { READY, NO_ENGINE, NO_MODEL, NO_CHAR_TABLE }

/**
 * The one entry point for the UI. Scoring runs on the phone, unless the carer switched on the online recogniser (Azure); see [usingCloud].
 *
 *     val speech = SpeechService(context, lexicon)             // once; lexicon = bank.lexicon()
 *     if (speech.status() == SpeechStatus.READY) {              // else keep the manual verdict buttons
 *         speech.listen(Task(conceptId, lang), ctx, scope, object : SpeechService.Callback {
 *             override fun onLevel(db: Double) { ... }            // 20 ms microphone level, for a level bar
 *             override fun onOutcome(o: SpeechOutcome) { ... }    // main thread
 *         })
 *     }
 *
 * RECORD_AUDIO must already be granted. [stop] ends the recording now (a "Done" button); [cancel] discards it.
 */
class SpeechService(private val app: Context, private var lexicon: Lexicon) {
    interface Callback { fun onLevel(db: Double) {}; fun onListening() {}; fun onOutcome(o: SpeechOutcome, clip: Audio) {} }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var judge: SpeechJudge? = null
    private var scorer: SpeechScorer? = null
    private var pron: CharPron? = null
    /** How strict the check is (carer setting "How strict is the speech check", pref "speechstrict"; default Gentle). */
    val strictness: SpeechStrictness get() = SpeechStrictness.of(app.getSharedPreferences("srh", Context.MODE_PRIVATE).getString("speechstrict", null))
    private var judgeLevel: SpeechStrictness? = null

    private fun offlineReady() = Engine.AVAILABLE && ModelStore.find(app) != null
    /** True when the speech model is on the phone (scoring works offline). */
    val offlineAvailable: Boolean get() = offlineReady()
    /** The cloud recogniser, only when the carer switched it on, a key is saved, the phone is online and this month's free hours are not used up. */
    private fun cloud(): SpeechScorer? = cloudProvider?.invoke()

    /** READY if either the offline engine or the cloud recogniser can listen right now. Cloud answers that fail fall back to offline (or to self-rating). */
    fun status(): SpeechStatus = when {
        cloud() != null || offlineReady() -> SpeechStatus.READY
        !Engine.AVAILABLE -> SpeechStatus.NO_ENGINE
        else -> SpeechStatus.NO_MODEL
    }

    /** The bank changed (carer added a word). */
    fun setLexicon(l: Lexicon) { if (l !== lexicon) { lexicon = l; judge = null } }

    private fun charPron(): CharPron = pron ?: CharPron.parse(app.assets.open("chars_jyutping.tsv").bufferedReader().use { it.readText() }).also { pron = it }

    /** Cloud first when available, else the on-phone engine (loaded on first need). */
    @Synchronized private fun offline(): SpeechScorer? = scorer ?: if (offlineReady()) Engine.create(ModelStore.find(app)!!).also { scorer = it } else null
    private val combined = FallbackScorer({ cloud() }, { offline() })

    @Synchronized private fun judge(): SpeechJudge {
        val level = strictness
        judge?.let { if (judgeLevel == level) return it }
        judgeLevel = level
        return SpeechJudge(lexicon, combined, charPron(), level.policy(), limits = level.limits()).also { judge = it }
    }

    /** Load the model in the background so the first word is not slow (a few seconds). Call when the Say screen opens. */
    fun warmUp() { if (status() == SpeechStatus.READY) worker.execute { try { judge(); offline() } catch (_: Throwable) {} } }

    /** One recording. Each has its own flags and number, so cancelling one never touches the next, and a late answer from an old one is dropped. */
    private class Job(val gen: Long) { val stopNow = AtomicBoolean(false); val cancelled = AtomicBoolean(false) }
    private val generation = AtomicLong(0)
    @Volatile private var job: Job? = null

    /** True when the cloud recogniser (Azure) would be used for the next answer: the patient screen shows the online mark while it listens. */
    val usingCloud: Boolean get() = cloud() != null

    /** End the recording now (a "Done" button); the answer is still judged. */
    fun stop() { job?.stopNow?.set(true) }
    /** Discard the current recording and its answer: no callback will arrive for it. Call when a screen closes. */
    fun cancel() { job?.let { it.cancelled.set(true); it.stopNow.set(true) }; generation.incrementAndGet(); cloudListening = false }

    private fun live(j: Job) = !j.cancelled.get() && j.gen == generation.get()
    /** Posts [f] to the main thread only if the recording is still the current one (checked again on the main thread). */
    private fun post(j: Job, f: () -> Unit) { if (live(j)) main.post { if (live(j)) f() } }

    /** Record until the person stops, the endpointer hears the end, or [maxMs]. Runs on the worker; [done] gets the clip (null if the microphone failed). Nothing is delivered for a cancelled recording. */
    @SuppressLint("MissingPermission")
    private fun capture(maxMs: Int, cb: Callback, done: (Job, Audio?) -> Unit) {
        job?.let { it.cancelled.set(true); it.stopNow.set(true) }
        val j = Job(generation.incrementAndGet()); job = j
        cloudListening = usingCloud
        worker.execute {
            if (!live(j)) return@execute
            val clip: Audio? = try {
                val rate = 16000
                val frame = rate / 50
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, frame * 8))
                if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); null }
                else {
                    val all = ArrayList<Short>(rate * 6)
                    val buf = ShortArray(frame)
                    val level = strictness
                    val ep = Endpointer(endSilenceMs = level.endSilenceMs, noSpeechTimeoutMs = level.noSpeechTimeoutMs, maxMs = maxMs, lim = level.limits())
                    try {
                        rec.startRecording(); post(j) { cb.onListening() }
                        while (!j.stopNow.get()) {
                            var got = 0
                            while (got < frame && !j.stopNow.get()) { val n = rec.read(buf, got, frame - got); if (n <= 0) { j.stopNow.set(true); break }; got += n }
                            if (got < frame) break
                            var s = 0.0; for (i in 0 until frame) { all.add(buf[i]); val f = buf[i] / 32768.0; s += f * f }
                            val db = AudioAnalyzer.db(Math.sqrt(s / frame))
                            post(j) { cb.onLevel(db) }
                            val st = ep.onLevel(db)
                            if (st == Endpointer.State.DONE_SPEECH || st == Endpointer.State.DONE_NO_SPEECH) break
                        }
                    } finally { try { rec.stop() } catch (_: Exception) {}; rec.release() }
                    audioOfPcm16(ShortArray(all.size) { all[it] }, rate)
                }
            } catch (t: Throwable) { null }   // SecurityException (microphone taken away), device errors: treated as "microphone not available"
            if (!live(j)) return@execute
            try { done(j, clip) } catch (t: Throwable) { post(j) { cloudListening = false } }
        }
    }

    /** Listen for one word and score it against [task]. */
    fun listen(task: Task, ctx: ClsContext = ClsContext(), scope: Set<String>? = null, cb: Callback) = capture(if (strictness == SpeechStrictness.STRICT) 12000 else 20000, cb) { j, clip ->
        if (clip == null) post(j) { cloudListening = false; cb.onOutcome(failed("microphone not available"), Audio(FloatArray(0))) }
        else {
            val outcome = try { judge().judge(clip, task, ctx, scope) } catch (t: Throwable) { failed("speech engine error: ${t.message}") }
            post(j) { cloudListening = false; cb.onOutcome(outcome, clip) }
        }
    }

    interface ReadCallback : Callback { fun onRead(o: ReadOutcome, clip: Audio) }

    /** Listen to a reading (word, phrase or sentence, up to 25 s) and score it word by word against the written text. */
    fun read(item: ReadItem, cb: ReadCallback) = capture(25000, cb) { j, clip ->
        val o = if (clip == null) null else try { readJudge().judge(clip, item) } catch (t: Throwable) { null }
        post(j) {
            cloudListening = false
            if (clip == null || o == null) cb.onRead(ReadOutcome(ReadRoute.SELF_RATE, "", null, Fluency(0, 0, emptyList()), 0.0, AudioReport(0, 0, -120.0, -120.0, 0.0, 0.0, AudioIssue.SILENT, 0.0), reason = "microphone or engine problem"), Audio(FloatArray(0)))
            else cb.onRead(o, clip)
        }
    }

    @Synchronized private fun readJudge(): ReadAloudJudge = ReadAloudJudge(combined, charPron(), limits = strictness.limits())

    private fun failed(why: String) = SpeechOutcome(Route.SELF_RATE, "", null, 0.0, 0.0, null,
        AudioReport(0, 0, -120.0, -120.0, 0.0, 0.0, AudioIssue.SILENT, 0.0), reason = why)

    fun release() { worker.shutdownNow() }

    companion object {
        @Volatile private var shared: SpeechService? = null
        /** Set once by the app: returns the Azure recogniser when it may be used right now, else null. */
        @Volatile var cloudProvider: (() -> SpeechScorer?)? = null
        /** True while an answer is being recorded or judged by the cloud recogniser: patient screens show the online mark meanwhile. Main thread only. */
        var cloudListening by androidx.compose.runtime.mutableStateOf(false)
            private set
        /** Cancels whatever the shared service is recording (the app went to the background, or a screen closed). */
        fun cancelShared() { shared?.cancel() }
        /** One service per process: the model is large, so every screen shares it. */
        fun shared(app: Context, lexicon: Lexicon): SpeechService = (shared ?: synchronized(this) { shared ?: SpeechService(app.applicationContext, lexicon).also { shared = it } }).also { it.setLexicon(lexicon) }

        /** Write a clip as 16 kHz mono WAV. */
        fun writeWav(file: File, a: Audio) {
            val pcm = a.toPcm16(); val n = pcm.size * 2
            file.parentFile?.mkdirs()
            file.outputStream().buffered().use { o ->
                fun le(v: Int, b: Int) { for (i in 0 until b) o.write((v shr (8 * i)) and 0xff) }
                o.write("RIFF".toByteArray()); le(36 + n, 4); o.write("WAVEfmt ".toByteArray()); le(16, 4); le(1, 2); le(1, 2); le(a.sampleRate, 4); le(a.sampleRate * 2, 4); le(2, 2); le(16, 2)
                o.write("data".toByteArray()); le(n, 4); for (s in pcm) le(s.toInt(), 2)
            }
        }
    }
}
