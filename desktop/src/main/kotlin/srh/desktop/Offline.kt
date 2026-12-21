package srh.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.k2fsa.sherpa.onnx.LibraryUtils
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import srh.core.Lang
import srh.desk.YueIpa
import srh.speech.SpeechHypothesis
import srh.speech.SpeechScorer
import java.io.BufferedInputStream
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.math.abs

/**
 * Sound without an Azure key: an offline Cantonese voice (sherpa-onnx VITS, about 110 MB) and an offline recogniser for the speech
 * check (SenseVoice Cantonese, about 230 MB, the same model as the phone app). Both are downloaded once, on first start, from the
 * sherpa-onnx releases on GitHub into %APPDATA%\StrokeRecoveryHelper\models; after that everything works without the internet.
 * The native library (sherpa-onnx-jni.dll and onnxruntime.dll) is installed with the app.
 */
object Offline {
    class Spec(val key: String, val label: String, val url: String, val dir: String, val files: List<String>, val mb: Int)
    val VOICE = Spec("voice", "粵語聲音", "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-cantonese-hf-xiaomaiiwn.tar.bz2",
        "vits-cantonese-hf-xiaomaiiwn", listOf("vits-cantonese-hf-xiaomaiiwn.onnx", "tokens.txt", "rule.fst"), 108)
    val EAR = Spec("ear", "語音辨識", "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2",
        "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09", listOf("model.int8.onnx", "tokens.txt"), 166)

    /** Shown on the home screen and in the carer screen while downloading. */
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)

    private lateinit var root: File
    fun dir(s: Spec) = File(root, s.dir)
    fun ready(s: Spec) = ::root.isInitialized && s.files.all { File(dir(s), it).let { f -> f.exists() && f.length() > 0 } } && File(dir(s), ".ok").exists()

    /** Load the native library from the app's resources folder (installed app) or sherpa_onnx.native.path (development). */
    val native: Boolean by lazy {
        runCatching {
            val d = System.getProperty("compose.application.resources.dir")?.let { File(it) }?.takeIf { File(it, "sherpa-onnx-jni.dll").exists() }
                ?: System.getProperty("sherpa_onnx.native.path")?.let { File(it) }
                ?: return@runCatching false
            // onnxruntime.dll first, so Windows finds it already loaded when the JNI library needs it.
            listOf("onnxruntime.dll", "onnxruntime_providers_shared.dll").map { File(d, it) }.filter { it.exists() }.forEach { System.load(it.absolutePath) }
            System.setProperty("sherpa_onnx.native.path", d.absolutePath)
            LibraryUtils.load()
            true
        }.getOrDefault(false)
    }

    /** Start the one-time download in the background (does nothing if both are there). */
    fun ensure(store: Store) {
        root = File(store.dir, "models").apply { mkdirs() }
        if (!native || (ready(VOICE) && ready(EAR)) || busy) return
        busy = true
        Thread {
            try {
                for (s in listOf(VOICE, EAR)) if (!ready(s)) fetch(s)
                status = ""
            } catch (e: Throwable) {
                status = "下載未完成：${e.message ?: "請檢查網絡"}。下次開啟程式會再試。"
            } finally { busy = false }
        }.apply { isDaemon = true; name = "models" }.start()
    }

    private val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build()

    private fun fetch(s: Spec) {
        val part = File(root, "${s.key}.tar.bz2.part")
        status = "正在下載${s.label}（只需一次，約 ${s.mb} MB）……"
        val resp = http.send(HttpRequest.newBuilder(URI(s.url)).timeout(Duration.ofMinutes(30)).GET().build(), HttpResponse.BodyHandlers.ofInputStream())
        if (resp.statusCode() !in 200..299) error("HTTP ${resp.statusCode()}")
        val total = resp.headers().firstValueAsLong("content-length").orElse(s.mb * 1_000_000L)
        resp.body().use { inp -> part.outputStream().use { out ->
            val buf = ByteArray(1 shl 16); var got = 0L; var shown = -1
            while (true) { val n = inp.read(buf); if (n < 0) break; out.write(buf, 0, n); got += n
                val pct = (got * 100 / total).toInt(); if (pct != shown) { shown = pct; status = "正在下載${s.label}（只需一次）：$pct%" } }
        } }
        status = "正在安裝${s.label}……"
        val target = dir(s).apply { mkdirs() }
        TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(part.inputStream(), 1 shl 16))).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                val name = e.name.substringAfterLast('/')
                if (!e.isDirectory && name in s.files) File(target, name).outputStream().use { tar.copyTo(it) }
            }
        }
        part.delete()
        File(target, ".ok").writeText("ok")
    }

    // ---- Voice ----
    private var tts: OfflineTts? = null
    /** The corrected lexicon (the model's own misreads many characters), written next to the model from the pack's Jyutping. */
    private fun lexicon(app: App): File {
        val f = File(dir(VOICE), "lexicon-srh.txt")
        if (!f.exists()) {
            val words = app.bank.items.flatMap { b -> listOfNotNull(b.yue to b.jyutping, app.bank.writtenOf(b)?.let { w -> srh.core.WrittenJyutping.of(w)?.let { w to it } }) }
            f.writeText(YueIpa.lexicon(Pack.text("chars_jyutping.tsv").orEmpty(), words).joinToString("\n", postfix = "\n"))
        }
        return f
    }
    @Synchronized fun voice(app: App): OfflineTts? {
        if (!native || !ready(VOICE)) return null
        tts?.let { return it }
        return runCatching {
            val d = dir(VOICE)
            OfflineTts(OfflineTtsConfig.builder().setModel(OfflineTtsModelConfig.builder()
                .setVits(OfflineTtsVitsModelConfig.builder().setModel(File(d, VOICE.files[0]).path).setTokens(File(d, "tokens.txt").path).setLexicon(lexicon(app).path).build())
                .setNumThreads(2).build()).setRuleFsts(File(d, "rule.fst").path).build())
        }.getOrNull().also { tts = it }
    }

    /** Synthesise [text] as a 16-bit mono WAV; [rate] is the carer's speed (-30..0 %), applied as a slower speaking speed. */
    fun speak(app: App, text: String, rate: Int): ByteArray? {
        val t = voice(app) ?: return null
        val speed = (0.85f * (1f + rate / 100f)).coerceIn(0.5f, 1f)   // short words come out rushed at 1.0
        val a = synchronized(this) { t.generate(text, 0, speed) }
        val pad = FloatArray(a.sampleRate / 10)
        return wav(pad + a.samples + pad, a.sampleRate)
    }

    fun wav(s: FloatArray, rate: Int): ByteArray {
        val n = s.size * 2; val out = ByteArray(44 + n); var p = 0
        fun str(t: String) { for (ch in t) out[p++] = ch.code.toByte() }
        fun le(v: Int, b: Int) { for (i in 0 until b) out[p++] = ((v shr (8 * i)) and 0xff).toByte() }
        str("RIFF"); le(36 + n, 4); str("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(rate, 4); le(rate * 2, 4); le(2, 2); le(16, 2); str("data"); le(n, 4)
        for (v in s) le((v.coerceIn(-1f, 1f) * 32767).toInt(), 2)
        return out
    }

    // ---- Ear ----
    private var rec: OfflineRecognizer? = null
    @Synchronized private fun recognizer(): OfflineRecognizer? {
        if (!native || !ready(EAR)) return null
        rec?.let { return it }
        return runCatching {
            val d = dir(EAR)
            OfflineRecognizer(OfflineRecognizerConfig.builder().setOfflineModelConfig(OfflineModelConfig.builder()
                .setSenseVoice(OfflineSenseVoiceModelConfig.builder().setModel(File(d, "model.int8.onnx").path).setLanguage("yue").setInverseTextNormalization(true).build())
                .setTokens(File(d, "tokens.txt").path).setNumThreads(2).build()).build())
        }.getOrNull().also { rec = it }
    }
    fun earReady() = native && ready(EAR)

    /**
     * The offline speech check, as on the phone: two passes on the same model (as recorded, and loudness-normalised with silence
     * padding); passes that disagree lower the judge's confidence. The judge reads Simplified output through its character readings.
     */
    val scorer = object : SpeechScorer {
        override fun recognise(pcm16kMono: ShortArray, lang: Lang, expected: List<String>): SpeechHypothesis {
            val r = recognizer() ?: throw IllegalStateException("no offline recogniser")
            val a = FloatArray(pcm16kMono.size) { pcm16kMono[it] / 32768f }
            val peak = a.maxOfOrNull { abs(it) } ?: 0f
            val gain = if (peak > 1e-4f) 0.7f / peak else 1f
            val pad = FloatArray(4800)
            fun decode(x: FloatArray): String = synchronized(this@Offline) {
                val s = r.createStream()
                try { s.acceptWaveform(x, 16000); r.decode(s); r.getResult(s).text.replace(Regex("<\\|[^|]*\\|>"), "").trim() } finally { s.release() }
            }
            val t1 = decode(a); val t2 = decode(pad + FloatArray(a.size) { a[it] * gain } + pad)
            return SpeechHypothesis(t1, nBest = listOf(t1, t2), language = if (lang == Lang.YUE) "yue" else "en")
        }
    }
}
