package srh.desktop

import srh.core.Lang
import srh.online.AzureCreds
import srh.online.AzureScorer
import srh.online.BinaryTransport
import srh.online.HttpReply
import srh.online.NeuralVoice
import srh.online.NoConnection
import srh.online.Tts
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** HTTP for Azure (voices and the speech check) with Java's own client. */
object Http : BinaryTransport {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
    fun postRaw(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): Pair<Int, ByteArray> = try {
        val b = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofMillis(timeoutMs.toLong())).POST(HttpRequest.BodyPublishers.ofByteArray(body))
        headers.forEach { (k, v) -> b.header(k, v) }
        val r = client.send(b.build(), HttpResponse.BodyHandlers.ofByteArray())
        r.statusCode() to r.body()
    } catch (e: java.io.IOException) { throw NoConnection(e.message ?: "no connection") }
    override fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): HttpReply =
        postRaw(url, headers, body, timeoutMs).let { HttpReply(it.first, it.second.toString(Charsets.UTF_8)) }
}

/**
 * Playback and recording. Words and prompts are spoken by the natural Azure voice (saved on the computer after the first time),
 * or by the Windows voice for Cantonese (Microsoft Tracy, if installed) when there is no key or no connection. One sound at a time:
 * a new one stops the last.
 */
class Sound(private val store: Store) {
    /** The offline voice (set by App once the model is there): text and speed to a WAV, or null. */
    @Volatile var offline: ((String, Int) -> ByteArray?)? = null
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "sound").apply { isDaemon = true } }
    private val seq = AtomicInteger()
    @Volatile private var clip: Clip? = null
    @Volatile private var sapi: Process? = null
    @Volatile var playing = false; private set

    fun creds() = AzureCreds(store.azureKey, store.azureRegion)
    fun hasAzure() = creds().valid()

    private fun voice() = NeuralVoice.byId(store.voiceId)?.takeIf { it.lang == Lang.YUE } ?: NeuralVoice.default(Lang.YUE)
    private fun cacheFile(text: String, rate: Int = store.voiceRate) = File(store.voices, Tts.cacheKey(voice(), rate, text) + ".wav")

    /** Speak Cantonese [text] at [rate] (Azure prosody %, default the carer's setting). [then] runs on the sound thread when it ends (or fails). */
    fun say(text: String, then: (() -> Unit)? = null, rate: Int = store.voiceRate) {
        val my = seq.incrementAndGet(); halt()
        if (text.isBlank()) { then?.invoke(); return }
        worker.execute {
            if (my != seq.get()) return@execute
            playing = true
            try {
                val wav = cached(text, rate) ?: fetch(text, rate) ?: offlineWav(text, rate)
                if (my != seq.get()) return@execute
                if (wav != null) playWav(wav, my) else windowsVoice(text, my, rate)
            } catch (_: Throwable) {
            } finally { if (my == seq.get()) playing = false; then?.invoke() }
        }
    }

    /** Download the voices for [texts] in the background (a session's words), so they play at once. */
    fun prefetch(texts: List<String>) {
        if (!hasAzure()) return
        Thread { texts.distinct().forEach { t -> runCatching { if (cached(t) == null) fetch(t) } } }.apply { isDaemon = true }.start()
    }

    /** Offline voice, saved like the natural ones so a replay is instant. */
    private fun offlineWav(text: String, rate: Int = store.voiceRate): ByteArray? {
        val f = File(store.voices, "offline_" + Tts.cacheKey(voice(), rate, text) + ".wav")
        if (f.exists() && f.length() > 100) return f.readBytes()
        return offline?.invoke(text, rate)?.also { runCatching { f.writeBytes(it) } }
    }
    /** True when some voice can speak: Azure, the offline voice, or (unknown until tried) Windows' own. */
    fun hasVoice() = hasAzure() || Offline.ready(Offline.VOICE)

    private fun cached(text: String, rate: Int = store.voiceRate): ByteArray? = cacheFile(text, rate).takeIf { it.exists() && it.length() > 100 }?.readBytes()

    private fun fetch(text: String, rate: Int = store.voiceRate): ByteArray? {
        if (!hasAzure()) return null
        val c = creds(); val v = voice()
        val (status, body) = try {
            Http.postRaw(Tts.url(c), mapOf("Ocp-Apim-Subscription-Key" to c.key, "Content-Type" to "application/ssml+xml",
                "X-Microsoft-OutputFormat" to "riff-24khz-16bit-mono-pcm", "User-Agent" to "srh-desktop"),
                Tts.ssml(text, v, rate).toByteArray(Charsets.UTF_8), 8000)
        } catch (_: NoConnection) { return null }
        if (status !in 200..299 || body.size < 100) return null
        cacheFile(text, rate).writeBytes(body)
        return body
    }

    private fun playWav(bytes: ByteArray, my: Int) {
        val ais = AudioSystem.getAudioInputStream(ByteArrayInputStream(bytes))
        val c = AudioSystem.getClip(); c.open(ais); clip = c
        val stopped = java.util.concurrent.atomic.AtomicBoolean(false)
        c.addLineListener { e -> if (e.type == javax.sound.sampled.LineEvent.Type.STOP) stopped.set(true) }
        c.start()
        val endAt = System.currentTimeMillis() + c.microsecondLength / 1000 + 400
        while (!stopped.get() && my == seq.get() && System.currentTimeMillis() < endAt) Thread.sleep(30)
        c.close(); if (clip === c) clip = null
    }

    /** Windows' own Cantonese voice (zh-HK), if installed. The text is passed as Base64 so nothing in it is read as a command. */
    private fun windowsVoice(text: String, my: Int, rateIn: Int = store.voiceRate) {
        if (!System.getProperty("os.name").lowercase().contains("win")) return
        val b64 = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
        val rate = (rateIn / 10).coerceIn(-10, 10)
        val ps = "Add-Type -AssemblyName System.Speech; \$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
            "\$v = \$s.GetInstalledVoices() | Where-Object { \$_.VoiceInfo.Culture.Name -eq 'zh-HK' } | Select-Object -First 1; " +
            "if (\$v) { \$s.SelectVoice(\$v.VoiceInfo.Name); \$s.Rate = $rate; \$s.Speak([Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('$b64'))) }"
        val p = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", ps).redirectErrorStream(true).start()
        sapi = p
        while (p.isAlive) { if (my != seq.get()) { p.destroy(); break }; Thread.sleep(50) }
        sapi = null
    }

    fun stop() { seq.incrementAndGet(); halt() }
    private fun halt() { runCatching { clip?.stop() }; runCatching { sapi?.destroy() }; playing = false }

    /** Soft two-tone chime for a right answer (about 300 ms); a single softer tone for "nearly". Generated, so no file is needed. */
    fun chime(near: Boolean = false) {
        if (!store.chime) return
        Thread {
            runCatching {
                val rate = 22050f; val tones = if (near) listOf(660.0) else listOf(784.0, 1047.0)
                val out = ByteArrayOutputStream()
                for (f in tones) { val n = (rate * 0.16).toInt(); for (i in 0 until n) {
                    val env = exp(-4.0 * i / n) * minOf(1.0, i / (rate * 0.01))
                    val v = (sin(2 * PI * f * i / rate) * env * (if (near) 0.18 else 0.25) * Short.MAX_VALUE).toInt()
                    out.write(v and 0xff); out.write((v shr 8) and 0xff) } }
                val data = out.toByteArray(); val fmt = AudioFormat(rate, 16, 1, true, false)
                val c = AudioSystem.getClip(); c.open(AudioInputStream(ByteArrayInputStream(data), fmt, (data.size / 2).toLong()))
                c.start(); Thread.sleep(400 + (data.size / 2 * 1000L / rate.toLong())); c.close()
            }
        }.apply { isDaemon = true }.start()
    }
}

/**
 * Microphone recording at 16 kHz mono for the speech check. Stops by itself after [endSilenceMs] of quiet once speech has started,
 * after [noSpeechMs] with nothing said, or at [maxMs]; or when [stop] is called (the "說完了" button).
 */
class Recorder {
    @Volatile private var stopFlag = false
    @Volatile var level = 0f; private set
    fun stop() { stopFlag = true }

    fun available(): Boolean = runCatching { AudioSystem.isLineSupported(DataLine.Info(TargetDataLine::class.java, FORMAT)) }.getOrDefault(false)

    /** Blocking: call on a background thread. Returns the samples, or null if the microphone could not be opened. */
    fun record(endSilenceMs: Int = 2500, noSpeechMs: Int = 15000, maxMs: Int = 12000): ShortArray? {
        stopFlag = false
        val line = runCatching { AudioSystem.getLine(DataLine.Info(TargetDataLine::class.java, FORMAT)) as TargetDataLine }.getOrNull() ?: return null
        return try {
            line.open(FORMAT); line.start()
            val out = ArrayList<Short>(16000 * 8); val buf = ByteArray(640)   // 20 ms frames
            var ms = 0; var spoke = false; var quiet = 0; var noise = 0.0; var frames = 0
            while (!stopFlag && ms < maxOf(maxMs, noSpeechMs)) {
                val n = line.read(buf, 0, buf.size); if (n <= 0) continue
                var sum = 0.0
                for (i in 0 until n / 2) { val s = ((buf[2 * i + 1].toInt() shl 8) or (buf[2 * i].toInt() and 0xff)).toShort(); out += s; sum += s.toDouble() * s }
                val rms = sqrt(sum / (n / 2)); ms += 20; frames++
                level = (rms / 6000.0).coerceAtMost(1.0).toFloat()
                if (frames <= 10) noise = maxOf(noise, rms)
                val speech = rms > maxOf(500.0, noise * 3)
                if (speech) { spoke = true; quiet = 0 } else quiet += 20
                if (spoke && quiet >= endSilenceMs) break
                if (!spoke && ms >= noSpeechMs) break
                if (spoke && ms >= maxMs) break
            }
            out.toShortArray()
        } catch (_: Throwable) { null } finally { runCatching { line.stop(); line.close() }; level = 0f }
    }

    companion object { val FORMAT = AudioFormat(16000f, 16, 1, true, false) }
}

/** The Azure speech check for one recording: transcription by the carer's Azure resource, judged offline by the shared SpeechJudge. */
fun azureScorer(sound: Sound) = AzureScorer(Http, sound.creds())
