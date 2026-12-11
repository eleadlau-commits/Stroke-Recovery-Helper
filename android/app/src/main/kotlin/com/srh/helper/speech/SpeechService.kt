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

enum class SpeechStatus { READY, NO_ENGINE, NO_MODEL, NO_CHAR_TABLE }

/**
 * The one entry point for the UI. Everything stays on the phone.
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
    private val stopNow = AtomicBoolean(false)
    private val cancelled = AtomicBoolean(false)
    private var judge: SpeechJudge? = null
    private var scorer: SpeechScorer? = null
    private var pron: CharPron? = null
    var policy = SpeechPolicy()

    private fun offlineReady() = Engine.AVAILABLE && ModelStore.find(app) != null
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
        judge?.let { return it }
        return SpeechJudge(lexicon, combined, charPron(), policy).also { judge = it }
    }

    /** Load the model in the background so the first word is not slow (a few seconds). Call when the Say screen opens. */
    fun warmUp() { if (status() == SpeechStatus.READY) worker.execute { try { judge(); offline() } catch (_: Throwable) {} } }

    fun stop() { stopNow.set(true) }
    fun cancel() { cancelled.set(true); stopNow.set(true) }

    /** Record until the person stops, the endpointer hears the end, or [maxMs]. Runs on the worker; [done] gets the clip (null if the microphone failed or it was cancelled). */
    @SuppressLint("MissingPermission")
    private fun capture(maxMs: Int, cb: Callback, done: (Audio?) -> Unit) {
        stopNow.set(false); cancelled.set(false)
        worker.execute {
            val rate = 16000
            val frame = rate / 50
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, frame * 8))
            if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); done(null); return@execute }
            val all = ArrayList<Short>(rate * 6)
            val buf = ShortArray(frame)
            val ep = Endpointer(maxMs = maxMs)
            rec.startRecording(); main.post { cb.onListening() }
            try {
                while (!stopNow.get()) {
                    var got = 0
                    while (got < frame && !stopNow.get()) { val n = rec.read(buf, got, frame - got); if (n <= 0) { stopNow.set(true); break }; got += n }
                    if (got < frame) break
                    var s = 0.0; for (i in 0 until frame) { all.add(buf[i]); val f = buf[i] / 32768.0; s += f * f }
                    val db = AudioAnalyzer.db(Math.sqrt(s / frame))
                    main.post { cb.onLevel(db) }
                    val st = ep.onLevel(db)
                    if (st == Endpointer.State.DONE_SPEECH || st == Endpointer.State.DONE_NO_SPEECH) break
                }
            } finally { try { rec.stop() } catch (_: Exception) {}; rec.release() }
            if (cancelled.get()) return@execute
            done(audioOfPcm16(ShortArray(all.size) { all[it] }, rate))
        }
    }

    /** Listen for one word and score it against [task]. */
    fun listen(task: Task, ctx: ClsContext = ClsContext(), scope: Set<String>? = null, cb: Callback) = capture(12000, cb) { clip ->
        if (clip == null) main.post { cb.onOutcome(failed("microphone not available"), Audio(FloatArray(0))) }
        else {
            val outcome = try { judge().judge(clip, task, ctx, scope) } catch (t: Throwable) { failed("speech engine error: ${t.message}") }
            if (!cancelled.get()) main.post { cb.onOutcome(outcome, clip) }
        }
    }

    interface ReadCallback : Callback { fun onRead(o: ReadOutcome, clip: Audio) }

    /** Listen to a reading (word, phrase or sentence, up to 25 s) and score it word by word against the written text. */
    fun read(item: ReadItem, cb: ReadCallback) = capture(25000, cb) { clip ->
        val o = if (clip == null) null else try { readJudge().judge(clip, item) } catch (t: Throwable) { null }
        if (!cancelled.get()) main.post {
            if (clip == null || o == null) cb.onRead(ReadOutcome(ReadRoute.SELF_RATE, "", null, Fluency(0, 0, emptyList()), 0.0, AudioReport(0, 0, -120.0, -120.0, 0.0, 0.0, AudioIssue.SILENT, 0.0), reason = "microphone or engine problem"), Audio(FloatArray(0)))
            else cb.onRead(o, clip)
        }
    }

    @Synchronized private fun readJudge(): ReadAloudJudge = ReadAloudJudge(combined, charPron())

    private fun failed(why: String) = SpeechOutcome(Route.SELF_RATE, "", null, 0.0, 0.0, null,
        AudioReport(0, 0, -120.0, -120.0, 0.0, 0.0, AudioIssue.SILENT, 0.0), reason = why)

    fun release() { worker.shutdownNow() }

    companion object {
        @Volatile private var shared: SpeechService? = null
        /** Set once by the app: returns the Azure recogniser when it may be used right now, else null. */
        @Volatile var cloudProvider: (() -> SpeechScorer?)? = null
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
