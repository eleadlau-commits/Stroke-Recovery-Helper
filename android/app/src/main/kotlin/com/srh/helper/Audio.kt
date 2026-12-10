package com.srh.helper

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.speech.tts.TextToSpeech
import srh.core.Lang
import java.io.File
import java.util.Locale

/** Plays a recorded voice if there is one, otherwise the phone's own text-to-speech if it has that language. Records short clips. */
class Audio(private val ctx: Context) {
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var rec: MediaRecorder? = null

    init { tts = TextToSpeech(ctx) { ttsReady = it == TextToSpeech.SUCCESS } }

    private fun locale(l: Lang) = if (l == Lang.YUE) Locale("zh", "HK") else Locale.UK
    fun ttsHas(l: Lang): Boolean = ttsReady && (tts?.isLanguageAvailable(locale(l)) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE

    fun stop() { stopPlayer(); try { tts?.stop() } catch (_: Exception) {} }

    fun play(file: File?, fallbackText: String?, l: Lang) {
        stop()
        if (file != null && file.exists() && file.length() > 0) {
            try {
                val p = MediaPlayer()
                player = p
                p.setDataSource(file.path); p.prepare()
                p.setOnCompletionListener { try { it.release() } catch (_: Exception) {}; if (player === it) player = null }
                p.start(); return
            } catch (e: Exception) { stopPlayer() }
        }
        if (fallbackText != null && fallbackText.isNotBlank() && ttsHas(l)) {
            val r = tts?.setLanguage(locale(l))
            if (r != null && r >= TextToSpeech.LANG_AVAILABLE) tts?.speak(fallbackText, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime())
        }
    }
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
