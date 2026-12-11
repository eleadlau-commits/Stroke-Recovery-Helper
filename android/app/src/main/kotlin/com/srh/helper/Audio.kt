package com.srh.helper

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.speech.tts.TextToSpeech
import srh.core.Lang
import java.io.File
import java.util.Locale

/** Plays a recorded voice if there is one, otherwise a natural voice (saved or fetched), otherwise the phone's own text-to-speech. Records short clips. */
class Audio(private val ctx: Context) {
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var rec: MediaRecorder? = null

    init { tts = TextToSpeech(ctx) { ttsReady = it == TextToSpeech.SUCCESS } }

    private fun locale(l: Lang) = if (l == Lang.YUE) Locale("zh", "HK") else Locale.UK
    fun ttsHas(l: Lang): Boolean = ttsReady && (tts?.isLanguageAvailable(locale(l)) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE

    /** Natural voices (Azure, cached on the phone). Set by Ctx; null means none. */
    interface Natural {
        fun cached(text: String, l: Lang): File?
        fun canFetch(text: String): Boolean
        fun fetch(text: String, l: Lang, timeoutMs: Int): File?
    }
    @Volatile var natural: Natural? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    /** Bumped on every play or stop, so a voice that arrives late from the internet is dropped if something else was asked for meanwhile. */
    @Volatile private var seq = 0L

    fun stop() { seq++; stopPlayer(); try { tts?.stop() } catch (_: Exception) {} }

    /** The phone's own text-to-speech, if it has this language. */
    fun speakPhone(text: String?, l: Lang) {
        if (text != null && text.isNotBlank() && ttsHas(l)) {
            val r = tts?.setLanguage(locale(l))
            if (r != null && r >= TextToSpeech.LANG_AVAILABLE) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime())
        }
    }

    /**
     * Plays [file] if it exists (a recording). Otherwise speaks [fallbackText]: the saved natural voice first, then a natural voice fetched now
     * (at most a few seconds' wait, saved for next time), then [otherwise] (by default the phone's own voice).
     */
    fun play(file: File?, fallbackText: String?, l: Lang, useNatural: Boolean = true, otherwise: (() -> Unit)? = null) {
        stop()
        if (file != null && file.exists() && file.length() > 0 && playFile(file)) return
        val text = fallbackText?.takeIf { it.isNotBlank() } ?: return
        val last = otherwise ?: { speakPhone(text, l) }
        val n = natural
        if (useNatural && n != null) {
            n.cached(text, l)?.let { if (playFile(it)) return }
            if (n.canFetch(text)) {
                val token = seq
                Thread {
                    val f = runCatching { n.fetch(text, l, 5_000) }.getOrNull()
                    main.post { if (token == seq) { if (f == null || !playFile(f)) last() } }
                }.start()
                return
            }
        }
        last()
    }

    private fun playFile(file: File): Boolean = try {
        val p = MediaPlayer()
        player = p
        p.setDataSource(file.path); p.prepare()
        p.setOnCompletionListener { try { it.release() } catch (_: Exception) {}; if (player === it) player = null }
        p.start(); true
    } catch (e: Exception) { stopPlayer(); false }
    /** Play a voice bundled inside the app (assets). Returns false if it could not be played. */
    fun playAsset(path: String): Boolean {
        stop()
        return try {
            val afd = ctx.assets.openFd(path)
            val p = MediaPlayer(); player = p
            p.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length); afd.close(); p.prepare()
            p.setOnCompletionListener { try { it.release() } catch (_: Exception) {}; if (player === it) player = null }
            p.start(); true
        } catch (e: Exception) { stopPlayer(); false }
    }
    /** True if something will be heard for this word. */
    fun canSpeak(file: File, l: Lang) = (file.exists() && file.length() > 0) || ttsHas(l)

    private fun stopPlayer() { try { player?.release() } catch (_: Exception) {}; player = null }

    fun startRecord(file: File): Boolean = try {
        file.parentFile?.mkdirs()
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setOutputFile(file.path); r.prepare(); r.start(); rec = r; true
    } catch (e: Exception) { try { rec?.release() } catch (_: Exception) {}; rec = null; false }

    fun stopRecord() { try { rec?.stop() } catch (_: Exception) {}; try { rec?.release() } catch (_: Exception) {}; rec = null }
    fun release() { stopRecord(); stopPlayer(); tts?.shutdown() }
}
