package com.srh.helper

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.speech.tts.TextToSpeech
import srh.core.Lang
import java.io.File
import java.util.Locale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Plays a recorded voice if there is one, otherwise a natural voice (saved or fetched), otherwise the phone's own text-to-speech. Records short clips. */
class Audio(private val ctx: Context) {
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    // A Compose state, so screens that show "no voice" redraw once the phone's voice has started (it starts a moment after the app).
    private var ttsReady by androidx.compose.runtime.mutableStateOf(false)
    private var rec: MediaRecorder? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var playingState by androidx.compose.runtime.mutableStateOf(false)
    /** True while something is being played or fetched to be played. */
    var playing: Boolean
        get() = playingState
        private set(v) {
            playingState = v
            // The microphone stays shut a moment after the voice ends: the speaker's tail and the room echo would otherwise be heard as the answer.
            val t = ++tailToken
            if (v) micShut = true else main.postDelayed({ if (t == tailToken && !playingState) micShut = false }, MIC_TAIL_MS)
        }
    private var tailToken = 0L
    /** True while something plays or is fetched, and for [MIC_TAIL_MS] after it ends. Screens disable the microphone meanwhile, so the app never hears its own voice. */
    var micShut by androidx.compose.runtime.mutableStateOf(false)
        private set
    private var ttsUtterance: String? = null

    init {
        tts = TextToSpeech(ctx) { st ->
            ttsReady = st == TextToSpeech.SUCCESS
            tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { android.os.Handler(android.os.Looper.getMainLooper()).post { if (id == ttsUtterance) { ttsUtterance = null; playing = player != null } } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { onDone(id) }
                override fun onStop(id: String?, interrupted: Boolean) { onDone(id) }
            })
        }
    }

    private fun locale(l: Lang) = if (l == Lang.YUE) Locale("zh", "HK") else Locale.UK
    fun ttsHas(l: Lang): Boolean = ttsReady && (tts?.isLanguageAvailable(locale(l)) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE

    /** Natural voices (Azure, cached on the phone). Set by Ctx; null means none. */
    interface Natural {
        fun cached(text: String, l: Lang): File?
        fun canFetch(text: String): Boolean
        fun fetch(text: String, l: Lang, timeoutMs: Int): File?
        /** Playback speed (1.0 normal, below 1 slower, pitch kept). */
        fun speed(): Float
    }
    @Volatile var natural: Natural? = null
    /** Natural voices being fetched right now; patient screens show the online mark while this is above 0. */
    var fetching by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    /** Bumped on every play or stop, so a voice that arrives late from the internet is dropped if something else was asked for meanwhile. */
    @Volatile private var seq = 0L
    /** Which play request is current: a control that started playback shows its "playing" state only while this is still its request. */
    val playId: Long get() = seq
    private var playIdState by androidx.compose.runtime.mutableLongStateOf(0L)
    /** True while this play request ([playId] read right after starting it) is still the one being heard. Reads Compose state, so a screen redraws when it ends. */
    fun isPlaying(id: Long): Boolean = playing && playIdState == id

    // ---- answer sounds (SoundPool, so a chime never stops the voice and the voice never stops the chime) ----
    private val pool: android.media.SoundPool? = runCatching {
        android.media.SoundPool.Builder().setMaxStreams(2).setAudioAttributes(android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    }.getOrNull()
    private val dingId: Int = runCatching { ctx.assets.openFd("sfx/ding.ogg").use { pool?.load(it, 1) ?: 0 } }.getOrDefault(0)
    private val nearId: Int = runCatching { ctx.assets.openFd("sfx/near.ogg").use { pool?.load(it, 1) ?: 0 } }.getOrDefault(0)
    /** A soft two-tone chime for a right answer ([near]: one quieter, lower tone for "nearly"). One shot, about 300 ms; never looped. */
    fun chime(near: Boolean = false) { val id = if (near) nearId else dingId; if (id != 0) runCatching { pool?.play(id, 0.7f, 0.7f, 1, 0, 1f) } }

    /** Stops whatever is playing, and drops any voice still on its way from the internet (it will not play later, on another screen). */
    fun stop() { seq++; playIdState = seq; halt() }
    private fun halt() { stopPlayer(); ttsUtterance = null; try { tts?.stop() } catch (_: Exception) {}; playing = false }

    /** The phone's own text-to-speech, if it has this language. */
    fun speakPhone(text: String?, l: Lang) {
        if (text != null && text.isNotBlank() && ttsHas(l)) {
            val said = if (l == Lang.EN) srh.core.Gloss.strip(text) else text   // never read a carer gloss aloud
            val r = tts?.setLanguage(locale(l))
            if (r != null && r >= TextToSpeech.LANG_AVAILABLE) {
                val u = "u" + System.nanoTime(); ttsUtterance = u; playing = true
                if (tts?.speak(said, TextToSpeech.QUEUE_FLUSH, null, u) != TextToSpeech.SUCCESS) { ttsUtterance = null; playing = player != null }
            }
        }
    }

    /**
     * Plays [file] if it exists (a recording). Otherwise speaks [fallbackText]: the saved natural voice first, then a natural voice fetched now
     * (at most a few seconds' wait, saved for next time), then [otherwise] (by default the phone's own voice).
     */
    /**
     * [asIs]: [fallbackText] is already the text to read (Ctx.say decides it per word); otherwise Cantonese is said as spoken Cantonese
     * ([srh.core.Written.voiceOf]), in every written style, except in a reading task ([reading]: stories, Read aloud) under 書面語, which
     * reads the written text on screen.
     */
    fun play(file: File?, fallbackText: String?, l: Lang, useNatural: Boolean = true, asIs: Boolean = false, reading: Boolean = false, otherwise: (() -> Unit)? = null) {
        stop()
        if (file != null && file.exists() && file.length() > 0 && playFile(file)) return
        // English: a bracketed carer gloss ("short (height)") is never spoken, by Azure or the phone.
        val text = fallbackText?.takeIf { it.isNotBlank() }?.let { if (asIs) it else if (l == Lang.YUE) srh.core.Written.voiceOf(it, reading = reading) else srh.core.Gloss.strip(it) } ?: return
        val last = otherwise ?: { speakPhone(text, l) }
        val n = natural
        if (useNatural && n != null) {
            n.cached(text, l)?.let { if (playFile(it, n.speed())) return }
            if (n.canFetch(text)) {
                // One deadline: if the natural voice is not here within 6 s, the phone voice speaks now and the fetch carries on to save the file for next time.
                val token = seq
                var settled = false
                val giveUp = Runnable { if (!settled) { settled = true; if (token == seq) { playing = false; last() } } }
                fetching++; playing = true
                main.postDelayed(giveUp, FETCH_DEADLINE_MS)
                Thread {
                    val f = runCatching { n.fetch(text, l, 15_000) }.getOrNull()
                    main.post {
                        fetching--
                        if (!settled) { settled = true; main.removeCallbacks(giveUp); if (token == seq) { playing = false; if (f == null || !playFile(f, n.speed())) last() } }
                    }
                }.start()
                return
            }
        }
        last()
    }

    companion object {
        /** How long a word may wait for its natural voice (the Listen button shows its playing state meanwhile) before the phone's voice
         *  speaks instead. Long enough that one word is heard in one voice: at 2 s the phone voice often spoke first on a slow connection. */
        private const val FETCH_DEADLINE_MS = 6_000L
        /** How long the microphone stays shut after playback ends. */
        const val MIC_TAIL_MS = 300L
    }

    /** Plays a natural-voice file at the carer's chosen speed (Settings "Test" button). */
    fun playAt(file: File, speed: Float) { stop(); playFile(file, speed) }

    private fun playFile(file: File, speed: Float = 1f): Boolean = try {
        val p = MediaPlayer()
        player = p
        p.setDataSource(file.path); p.prepare()
        if (speed != 1f) try { p.playbackParams = p.playbackParams.setSpeed(speed.coerceIn(0.5f, 1.5f)) } catch (_: Exception) {}
        p.setOnCompletionListener { try { it.release() } catch (_: Exception) {}; if (player === it) { player = null; playing = ttsUtterance != null } }
        p.start(); playing = true; true
    } catch (e: Exception) { stopPlayer(); false }
    /** Play a voice bundled inside the app (assets). Returns false if it could not be played. */
    fun playAsset(path: String): Boolean {
        halt()   // not stop(): this is the last step of a play request already under way, which keeps its id
        return try {
            val afd = ctx.assets.openFd(path)
            val p = MediaPlayer(); player = p
            p.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length); afd.close(); p.prepare()
            p.setOnCompletionListener { try { it.release() } catch (_: Exception) {}; if (player === it) { player = null; playing = ttsUtterance != null } }
            p.start(); playing = true; true
        } catch (e: Exception) { stopPlayer(); false }
    }
    /** True if something will be heard for this word. */
    fun canSpeak(file: File, l: Lang) = (file.exists() && file.length() > 0) || ttsHas(l)

    private fun stopPlayer() { try { player?.release() } catch (_: Exception) {}; player = null; playing = ttsUtterance != null }

    fun startRecord(file: File): Boolean = try {
        file.parentFile?.mkdirs()
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setOutputFile(file.path); r.prepare(); r.start(); rec = r; true
    } catch (e: Exception) { try { rec?.release() } catch (_: Exception) {}; rec = null; false }

    fun stopRecord() { try { rec?.stop() } catch (_: Exception) {}; try { rec?.release() } catch (_: Exception) {}; rec = null }
    fun release() { stopRecord(); stopPlayer(); tts?.shutdown(); runCatching { pool?.release() } }

    /** Saves what the speech checker heard (16 kHz mono floats) as a WAV file, so the person can hear their own attempt. */
    fun saveClip(clip: srh.speech.Audio, file: File): Boolean = runCatching {
        if (clip.samples.isEmpty()) return false
        file.parentFile?.mkdirs()
        val n = clip.samples.size; val bytes = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(clip.sampleRate).putInt(clip.sampleRate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        for (v in clip.samples) bytes.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        file.writeBytes(bytes.array()); true
    }.getOrDefault(false)
}
