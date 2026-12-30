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
 * Playback and recording. In order of preference: the carer's own recording of a word (played wherever that word is said), the
 * natural Azure voice (saved on the computer after the first time), the Windows Cantonese voice (Microsoft Tracy or Danny, when the
 * Hong Kong speech pack is installed), then the offline voice. One sound at a time: a new one stops the last.
 */
class Sound(private val store: Store) {
    /** The offline voice (set by App once the model is there): text and speed to a WAV, or null. */
    @Volatile var offline: ((String, Int) -> ByteArray?)? = null
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "sound").apply { isDaemon = true } }
    private val seq = AtomicInteger()
    @Volatile private var clip: Clip? = null
    @Volatile private var sapi: Process? = null
    @Volatile var playing = false; private set

    // ---- the carer's own recordings, one WAV per word, named by the word's UTF-8 bytes in hex ----
    val ownDir = File(store.dir, "own").apply { mkdirs() }
    private fun ownFile(word: String) = File(ownDir, word.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) } + ".wav")
    @Volatile private var ownWords: Set<String> = ownDir.listFiles().orEmpty().mapNotNull { f ->
        runCatching { f.nameWithoutExtension.chunked(2).map { it.toInt(16).toByte() }.toByteArray().toString(Charsets.UTF_8) }.getOrNull() }.toSet()
    fun hasOwn(word: String) = ownKey(word) in ownWords
    fun ownCount() = ownWords.size
    fun saveOwn(word: String, pcm: ShortArray) { val k = ownKey(word); ownFile(k).writeBytes(wavOf(pcm, 16000)); ownWords = ownWords + k }
    fun deleteOwn(word: String) { val k = ownKey(word); ownFile(k).delete(); ownWords = ownWords - k }

    /**
     * The carer's recording is used only once the carer turns it on, and only for a whole thing said, never spliced into a
     * sentence: a sentence half in one voice and half in another is hard to follow (2026-12-24).
     */
    /**
     * One voice for a whole question (2026-12-30: 「要完整，千萬不要一忽照顧者聲音，一忽系統聲音」). A screen names everything
     * its question says with [beginGroup]; only when every one of them is recorded is the carer's voice used, for all of it.
     * Otherwise, and everywhere no group is open, the system voice says everything.
     */
    @Volatile private var groupOwn = false
    fun beginGroup(says: Collection<String>) { groupOwn = store.useOwn && complete(says) }
    fun endGroup() { groupOwn = false }
    /** True while the open group is in the carer's voice: then say only what the group named. */
    val inOwnGroup get() = groupOwn
    /** Whether every one of [says] is recorded (the recording page shows what a question still lacks). */
    fun complete(says: Collection<String>) = says.isNotEmpty() && says.all { ownKey(it) in ownWords }
    private fun segments(text: String): List<Pair<String, Boolean>> =
        listOf(text to (groupOwn && ownKey(text) in ownWords))
    private fun ownKey(text: String) = text.trim().trimEnd('。', '？', '！')

    /** Play the carer's recording of [word] (the recording page's own play button), whatever the setting. */
    fun playOwn(word: String) {
        val my = seq.incrementAndGet(); halt()
        worker.execute {
            if (my != seq.get()) return@execute
            playing = true
            try { playWav(ownFile(ownKey(word)).readBytes(), my) } catch (_: Throwable) {} finally { if (my == seq.get()) playing = false }
        }
    }

    /** Play a recording (the microphone test). */
    fun playPcm(pcm: ShortArray) {
        val my = seq.incrementAndGet(); halt()
        worker.execute { if (my == seq.get()) { playing = true; try { playWav(wavOf(pcm, 16000), my) } catch (_: Throwable) {} finally { if (my == seq.get()) playing = false } } }
    }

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
                for ((part, own) in segments(text)) {
                    if (my != seq.get()) return@execute
                    val wav = if (own) ownFile(ownKey(part)).readBytes() else voiceWav(part, rate)
                    if (my != seq.get()) return@execute
                    if (wav != null) playWav(wav, my)
                }
            } catch (_: Throwable) {
            } finally { if (my == seq.get()) playing = false; then?.invoke() }
        }
    }

    /** Download the voices for [texts] in the background (a session's words), so they play at once. */
    fun prefetch(texts: List<String>) {
        if (!hasAzure()) return
        Thread { texts.map { srh.desk.Respell.forVoice(it) }.distinct().forEach { t -> runCatching { if (cached(t) == null) fetch(t) } } }.apply { isDaemon = true }.start()
    }

    private fun voiceWav(said: String, rate: Int): ByteArray? = srh.desk.Respell.forVoice(said).let { text -> cached(text, rate) ?: fetch(text, rate) ?: windowsWav(text, rate) ?: offlineWav(text, rate) }

    /** Offline voice, saved like the natural ones so a replay is instant. */
    private fun offlineWav(text: String, rate: Int = store.voiceRate): ByteArray? {
        val f = File(store.voices, "offline_" + Tts.cacheKey(voice(), rate, text) + ".wav")
        if (f.exists() && f.length() > 100) return f.readBytes()
        return offline?.invoke(text, rate)?.also { runCatching { f.writeBytes(it) } }
    }
    /** Which voice is heard now, in words for the carer screen, and what to do when the chosen male voice is not available. */
    fun voiceNow(): String {
        val male = wantsMale()
        return when {
            hasAzure() -> "現在用：Azure 自然聲音（" + (if (male) "男聲" else "女聲") + "）。"
            windowsVoice() != null && windowsVoice()!!.male == male -> "現在用：Windows 粵語聲音 ${windowsVoice()!!.name}（" + (if (male) "男聲" else "女聲") + "）。"
            male && windowsVoices.isNotEmpty() -> "現在用：Windows 女聲 ${windowsVoice()!!.name}。這部電腦沒有 Windows 男聲 Microsoft Danny。"
            male -> "現在用：離線聲音（只有女聲）。要男聲：安裝下面的 Windows 粵語聲音（會有男聲 Danny），或輸入 Azure 金鑰。"
            else -> if (windowsVoices.isNotEmpty()) "現在用：Windows 粵語聲音 ${windowsVoice()!!.name}。" else "現在用：離線聲音。"
        }
    }
    /** True when some voice can speak: Azure, the offline voice, or (unknown until tried) Windows' own. */
    fun hasVoice() = hasAzure() || windowsVoiceName != null || Offline.ready(Offline.VOICE)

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

    /**
     * The Windows Cantonese voice (zh-HK), found once at start: the newer OneCore voices (Microsoft Tracy, Danny; installed with the
     * "中文（香港特別行政區）" language and its text-to-speech feature) or an older SAPI one. Null when none is installed.
     */
    /** Every Windows zh-HK voice found: kind (onecore/sapi), name, and whether it is male (Danny is; Tracy is not). */
    class WinVoice(val kind: String, val name: String, val male: Boolean)
    @Volatile var windowsVoices: List<WinVoice> = emptyList(); private set
    /** The carer chose 男聲 (the Azure WanLung voice); the Windows voice follows the same choice (2026-12-24: "揀選男聲，但仍然出女聲"). */
    fun wantsMale() = voice().id.contains("WanLung")
    private fun windowsVoice(): WinVoice? = windowsVoices.firstOrNull { it.male == wantsMale() } ?: windowsVoices.firstOrNull()
    /** The Windows voice that will be used now, or null. */
    val windowsVoiceName: String? get() = windowsVoice()?.name
    @Volatile var windowsVoiceChecked = false; private set
    private val isWindows = System.getProperty("os.name").lowercase().contains("win")

    fun checkWindowsVoice() {
        if (!isWindows) { windowsVoiceChecked = true; return }
        Thread {
            runCatching {
                val out = powershell(WIN_LIST, 20_000)
                windowsVoices = out?.lines()?.map { it.trim() }?.filter { it.startsWith("onecore:") || it.startsWith("sapi:") }?.map { l ->
                    val kind = l.substringBefore(':'); val rest = l.substringAfter(':')
                    WinVoice(kind, rest.substringBefore('|'), rest.substringAfter('|', "").trim().equals("Male", true) || rest.contains("Danny"))
                }.orEmpty()
            }
            windowsVoiceChecked = true
        }.apply { isDaemon = true }.start()
    }

    /** Text to a WAV with the Windows voice, saved like the others. The text goes in as Base64, so nothing in it is read as a command. */
    private fun windowsWav(text: String, rate: Int): ByteArray? {
        val wv = windowsVoice()
        if (!isWindows || wv == null) return null
        // Keyed by the Windows voice itself: before 2026-12-24 every choice played the first voice found (Tracy).
        val f = File(store.voices, "win-" + wv.name.filter { it.isLetterOrDigit() } + "_" + Tts.cacheKey(voice(), rate, text) + ".wav")
        if (f.exists() && f.length() > 100) return f.readBytes()
        val tmp = File.createTempFile("srh", ".wav").apply { deleteOnExit() }
        val b64 = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
        // Base64 last, so nothing inside it can be taken for one of the other place-holders.
        val script = WIN_SAY.replace("ONERATE", "%.2f".format(java.util.Locale.ROOT, (1.0 + rate / 100.0).coerceIn(0.5, 1.5)))
            .replace("SAPIRATE", (rate / 10).coerceIn(-10, 10).toString())
            .replace("OUTPATH", tmp.absolutePath.replace("'", "''"))
            .replace("VNAME", Base64.getEncoder().encodeToString(wv.name.toByteArray(Charsets.UTF_8))).replace("B64", b64)
        powershell(script, 30_000)
        val bytes = tmp.takeIf { it.length() > 100 }?.readBytes()
        tmp.delete()
        return bytes?.also { runCatching { f.writeBytes(it) } }
    }

    private fun powershell(script: String, timeoutMs: Long): String? {
        val p = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", script).redirectErrorStream(true).start()
        sapi = p
        val out = StringBuilder()
        val reader = Thread { runCatching { p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { out.appendLine(it) } } }.apply { isDaemon = true; start() }
        val ok = p.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!ok) p.destroy()
        reader.join(500); if (sapi === p) sapi = null
        return if (ok) out.toString() else null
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

/** 16-bit mono PCM as a WAV file. */
fun wavOf(pcm: ShortArray, rate: Int): ByteArray {
    val data = ByteArray(pcm.size * 2); pcm.forEachIndexed { i, v -> data[2 * i] = (v.toInt() and 0xff).toByte(); data[2 * i + 1] = ((v.toInt() shr 8) and 0xff).toByte() }
    val b = java.nio.ByteBuffer.allocate(44 + data.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()); b.putInt(36 + data.size); b.put("WAVE".toByteArray()); b.put("fmt ".toByteArray()); b.putInt(16)
    b.putShort(1); b.putShort(1); b.putInt(rate); b.putInt(rate * 2); b.putShort(2); b.putShort(16); b.put("data".toByteArray()); b.putInt(data.size); b.put(data)
    return b.array()
}

/** Trims silence at both ends of a recording (keeps 150 ms either side), so a carer's word starts at once. */
fun trimSilence(pcm: ShortArray, rate: Int = 16000): ShortArray {
    val frame = rate / 50
    val loud = (0 until pcm.size / frame).map { f -> var m = 0; for (i in f * frame until (f + 1) * frame) m = maxOf(m, kotlin.math.abs(pcm[i].toInt())); m }
    val peak = loud.maxOrNull() ?: return pcm
    val th = maxOf(600, peak / 12)
    val first = loud.indexOfFirst { it > th }; val last = loud.indexOfLast { it > th }
    if (first < 0) return pcm
    val a = maxOf(0, (first - 8) * frame); val z = minOf(pcm.size, (last + 9) * frame)
    return pcm.copyOfRange(a, z)
}

// PowerShell for the Windows voice. Written with ¤ for PowerShell's dollar sign (Kotlin would read $ as a template).
private val WIN_LIST = """
try { Add-Type -AssemblyName System.Runtime.WindowsRuntime; ¤null = [Windows.Media.SpeechSynthesis.SpeechSynthesizer,Windows.Media.SpeechSynthesis,ContentType=WindowsRuntime]
  [Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices | Where-Object { ¤_.Language -eq 'zh-HK' } | ForEach-Object { 'onecore:' + ¤_.DisplayName + '|' + ¤_.Gender } } catch {}
try { Add-Type -AssemblyName System.Speech; ¤s = New-Object System.Speech.Synthesis.SpeechSynthesizer
  ¤s.GetInstalledVoices() | Where-Object { ¤_.VoiceInfo.Culture.Name -eq 'zh-HK' } | ForEach-Object { 'sapi:' + ¤_.VoiceInfo.Name + '|' + ¤_.VoiceInfo.Gender } } catch {}
""".replace('¤', '$')

private val WIN_SAY = """
¤t = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('B64')); ¤out = 'OUTPATH'; ¤done = ¤false
¤want = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('VNAME'))
try {
  Add-Type -AssemblyName System.Runtime.WindowsRuntime
  ¤null = [Windows.Media.SpeechSynthesis.SpeechSynthesizer,Windows.Media.SpeechSynthesis,ContentType=WindowsRuntime]
  ¤all = [Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices | Where-Object { ¤_.Language -eq 'zh-HK' }
  ¤v = ¤all | Where-Object { ¤_.DisplayName -eq ¤want } | Select-Object -First 1
  if (-not ¤v) { ¤v = ¤all | Select-Object -First 1 }
  if (¤v) {
    ¤s = New-Object Windows.Media.SpeechSynthesis.SpeechSynthesizer; ¤s.Voice = ¤v; ¤s.Options.SpeakingRate = ONERATE
    ¤m = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { ¤_.Name -eq 'AsTask' -and ¤_.GetParameters().Count -eq 1 -and ¤_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
    ¤task = ¤m.MakeGenericMethod([Windows.Media.SpeechSynthesis.SpeechSynthesisStream]).Invoke(¤null, @(¤s.SynthesizeTextToStreamAsync(¤t)))
    ¤null = ¤task.Wait(20000); ¤st = ¤task.Result
    ¤in = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead(¤st); ¤f = [IO.File]::Create(¤out); ¤in.CopyTo(¤f); ¤f.Close(); ¤done = ¤true
  }
} catch {}
if (-not ¤done) { try {
  Add-Type -AssemblyName System.Speech; ¤s = New-Object System.Speech.Synthesis.SpeechSynthesizer
  ¤all = ¤s.GetInstalledVoices() | Where-Object { ¤_.VoiceInfo.Culture.Name -eq 'zh-HK' }
  ¤v = ¤all | Where-Object { ¤_.VoiceInfo.Name -eq ¤want } | Select-Object -First 1
  if (-not ¤v) { ¤v = ¤all | Select-Object -First 1 }
  if (¤v) { ¤s.SelectVoice(¤v.VoiceInfo.Name); ¤s.Rate = SAPIRATE; ¤s.SetOutputToWaveFile(¤out); ¤s.Speak(¤t); ¤s.Dispose() }
} catch {} }
""".replace('¤', '$')

/**
 * Microphone recording at 16 kHz mono for the speech check. Stops by itself after [endSilenceMs] of quiet once speech has started,
 * after [noSpeechMs] with nothing said, or at [maxMs]; or when [stop] is called (the "說完了" button).
 */
class Recorder {
    @Volatile private var stopFlag = false
    @Volatile var level = 0f; private set
    /** The carer's chosen microphone (a Java Sound mixer name), or null for Windows' default. */
    @Volatile var microphone: String? = null
    /** Loudest 20 ms of the last recording (0..1 of full scale) and whether speech was found in it: to tell "too quiet" from silence. */
    @Volatile var lastPeak = 0f; private set
    @Volatile var lastSpoke = false; private set
    fun stop() { stopFlag = true }

    private val info = DataLine.Info(TargetDataLine::class.java, FORMAT)
    fun available(): Boolean = runCatching { AudioSystem.isLineSupported(info) }.getOrDefault(false)
    /** Every input that can record (names as Windows gives them). */
    fun microphones(): List<String> = AudioSystem.getMixerInfo().filter { runCatching { AudioSystem.getMixer(it).isLineSupported(info) }.getOrDefault(false) }
        .map { it.name }.distinct()
    private fun open(): TargetDataLine? {
        microphone?.let { name ->
            val mi = AudioSystem.getMixerInfo().firstOrNull { it.name == name }
            if (mi != null) runCatching { val m = AudioSystem.getMixer(mi); if (m.isLineSupported(info)) return m.getLine(info) as TargetDataLine }
        }
        return runCatching { AudioSystem.getLine(info) as TargetDataLine }.getOrNull()
    }

    /**
     * Blocking: call on a background thread. Returns the samples, or null if the microphone could not be opened.
     * Speech is told from the room by a noise floor learnt as it goes (the quietest tenth of the frames so far), not from the first
     * 200 ms alone: he may start speaking at once, and the old fixed floor then hid his voice. The threshold is low (about -42 dBFS),
     * as his voice is quiet and many laptop microphones are too. Quiet recordings are raised to a normal level before the
     * recogniser hears them (at most 10 times), which helps it most with soft, slurred speech (2026-12-24: "收音不清楚").
     */
    fun record(endSilenceMs: Int = 2500, noSpeechMs: Int = 15000, maxMs: Int = 12000): ShortArray? {
        stopFlag = false
        val line = open() ?: return null
        return try {
            line.open(FORMAT); line.start()
            val out = ArrayList<Short>(16000 * 8); val buf = ByteArray(640)   // 20 ms frames
            val levels = ArrayList<Double>(800)
            var ms = 0; var spoke = false; var quiet = 0; var floor = 0.0; var peak = 0.0; var loud = 0
            while (!stopFlag && ms < maxOf(maxMs, noSpeechMs)) {
                val n = line.read(buf, 0, buf.size); if (n <= 0) continue
                var sum = 0.0
                for (i in 0 until n / 2) { val s = ((buf[2 * i + 1].toInt() shl 8) or (buf[2 * i].toInt() and 0xff)).toShort(); out += s; sum += s.toDouble() * s }
                val rms = sqrt(sum / (n / 2)); ms += 20
                if (ms <= 60) continue   // the first frames after opening are often clicks or zeros
                levels += rms
                if (levels.size % 10 == 1) floor = levels.sorted()[levels.size / 10]
                level = (rms / 4000.0).coerceAtMost(1.0).toFloat()
                peak = maxOf(peak, rms)
                // three frames in a row above the threshold: a click or a knock is not speech
                if (rms > maxOf(260.0, floor * 3.0)) loud++ else loud = 0
                if (loud >= 3) { spoke = true; quiet = 0 } else if (loud == 0) quiet += 20
                if (spoke && quiet >= endSilenceMs) break
                if (!spoke && ms >= noSpeechMs) break
                if (spoke && ms >= maxMs) break
            }
            lastPeak = (peak / 32768.0).toFloat(); lastSpoke = spoke
            louder(out.toShortArray())
        } catch (_: Throwable) { null } finally { runCatching { line.stop(); line.close() }; level = 0f }
    }

    /** Raise a quiet recording so its loudest part is at about 70% of full scale (gain at most 10). */
    private fun louder(pcm: ShortArray): ShortArray {
        val peak = pcm.maxOfOrNull { kotlin.math.abs(it.toInt()) } ?: return pcm
        if (peak < 200) return pcm
        val g = (23000.0 / peak).coerceIn(1.0, 10.0)
        if (g < 1.2) return pcm
        return ShortArray(pcm.size) { (pcm[it] * g).toInt().coerceIn(-32768, 32767).toShort() }
    }

    companion object { val FORMAT = AudioFormat(16000f, 16, 1, true, false) }
}

/** The Azure speech check for one recording: transcription by the carer's Azure resource, judged offline by the shared SpeechJudge. */
fun azureScorer(sound: Sound) = AzureScorer(Http, sound.creds())
