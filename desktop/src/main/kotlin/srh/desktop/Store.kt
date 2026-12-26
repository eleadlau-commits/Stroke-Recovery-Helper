package srh.desktop

import srh.core.Bank
import srh.core.WrittenJyutping
import srh.core.WrittenStyle
import srh.core.Written
import java.io.File
import java.util.Properties

/**
 * Everything kept on the computer, in the user's own folder (%APPDATA%\StrokeRecoveryHelper on Windows): settings, the practice log
 * (one JSON line per answer, same style as the phone app), and the saved natural voices. Nothing leaves the computer except the
 * text of a word for the Azure voice and, when the speech check is on, the recording of one answer (both only with the carer's key).
 */
class Store(val dir: File = defaultDir()) {
    init { dir.mkdirs() }
    val voices = File(dir, "voices").apply { mkdirs() }
    private val settingsFile = File(dir, "settings.properties")
    private val logFile = File(dir, "log.jsonl")
    private val props = Properties().apply { if (settingsFile.exists()) settingsFile.inputStream().use { load(it) } }

    private fun save() = settingsFile.outputStream().use { props.store(it, "Stroke Recovery Helper (Windows)") }
    fun get(k: String, d: String = "") = props.getProperty(k) ?: d
    fun set(k: String, v: String) { props.setProperty(k, v); save() }
    fun int(k: String, d: Int) = get(k).toIntOrNull() ?: d
    fun bool(k: String, d: Boolean) = get(k).let { if (it.isEmpty()) d else it == "true" }

    // Settings (the carer changes them in the carer screen).
    var azureKey get() = get("azure.key"); set(v) = set("azure.key", v.trim())
    var azureRegion get() = get("azure.region", "eastasia"); set(v) = set("azure.region", v.trim().lowercase())
    /** Voice speed as an Azure prosody percentage: 0, -10, -20, -30. Slower is easier to follow and to copy. */
    var voiceRate get() = int("voice.rate", -10); set(v) = set("voice.rate", v.toString())
    var voiceId get() = get("voice.id", "zh-HK-HiuMaanNeural"); set(v) = set("voice.id", v)
    /** Share of the window width used by the content column, from the left edge (0.5 to 0.8). */
    var contentWidth get() = (get("layout.width").toFloatOrNull() ?: 0.6f).coerceIn(0.45f, 0.85f); set(v) = set("layout.width", v.toString())
    var speechCheck get() = bool("speech.check", true); set(v) = set("speech.check", v.toString())
    var colours get() = bool("feedback.colours", true); set(v) = set("feedback.colours", v.toString())
    /** How readily the speech check decides by itself: "loose" (default: fewer self-ratings), "gentle", "standard". */
    /** Play the carer's recordings in the exercises (off until the carer has recorded the words and turns it on). */
    var microphone get() = get("mic.name", "").ifBlank { null }; set(v) = set("mic.name", v.orEmpty())
    var useOwn get() = bool("own.use", false); set(v) = set("own.use", v.toString())
    var speechStrict get() = get("speech.strict", "loose"); set(v) = set("speech.strict", v)
    var chime get() = bool("sound.chime", true); set(v) = set("sound.chime", v.toString())
    /** Off by default (2026-12-23): a normal maximised window keeps the taskbar and the input-method bar in reach. */
    var fullScreen get() = bool("window.fullscreen", false); set(v) = set("window.fullscreen", v.toString())
    var todayNote get() = get("today.note"); set(v) = set("today.note", v)
    fun level(k: String, d: Int = 1) = int("level.$k", d)
    fun setLevel(k: String, v: Int) = set("level.$k", v.toString())
    /** Words practised in the last sessions, so the next session picks others first. */
    var recentWords: List<String> get() = get("naming.recent").split(',').filter { it.isNotBlank() }; set(v) = set("naming.recent", v.takeLast(60).joinToString(","))

    fun append(lines: List<String>) { if (lines.isNotEmpty()) logFile.appendText(lines.joinToString("\n", postfix = "\n")) }
    /** The Windows app's answers from the log, oldest first (for levels and the carer's progress page). */
    fun records(): List<srh.desk.Rec> = if (logFile.exists()) logFile.useLines { srh.desk.Tracker.parse(it) } else emptyList()
    fun logLines(): Int = if (logFile.exists()) logFile.useLines { it.count() } else 0

    companion object {
        fun defaultDir(): File {
            val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
            return if (appData != null) File(appData, "StrokeRecoveryHelper") else File(System.getProperty("user.home"), ".stroke-recovery-helper")
        }
    }
}

/** Read-only content from the app's resources (copied from content/ at build time). */
object Pack {
    fun text(path: String): String? = Pack::class.java.getResourceAsStream("/pack/$path")?.use { it.readBytes().toString(Charsets.UTF_8) }
    fun bytes(path: String): ByteArray? = Pack::class.java.getResourceAsStream("/pack/$path")?.use { it.readBytes() }
    /**
     * The carer's own pictures (2026-12-26: "可否讓我自己尋找影相加入？"): one file per word in %APPDATA%\StrokeRecoveryHelper\pictures,
     * named <id>.img (any format the app can read: JPEG, PNG, WebP, BMP). One there is used instead of the built-in picture, and
     * brings a word without a picture into the activities.
     */
    @Volatile var customDir: java.io.File? = null
    fun customPicture(id: String): java.io.File? = customDir?.let { java.io.File(it, "$id.img") }?.takeIf { it.isFile && it.length() > 0 }
    fun builtInPicture(id: String) = Pack::class.java.getResource("/pack/img/$id.jpg") != null
    fun hasPicture(id: String) = customPicture(id) != null || builtInPicture(id)
    val build: String by lazy { Pack::class.java.getResourceAsStream("/build.txt")?.use { it.readBytes().toString(Charsets.UTF_8).trim() } ?: "local" }

    /** The word bank, with the pack's probe and baseline lists (probe words are never practised). Falls back to the built-in bank. */
    fun bank(): Bank = runCatching {
        Written.style = WrittenStyle.STANDARD
        text("written_jyutping.tsv")?.let { WrittenJyutping.load(it) }
        val items = text("bank.tsv")!!; val phrases = text("phrases.tsv")!!
        val sets = runCatching { (srh.games.Json.parse(text("pack.json")!!) as Map<*, *>)["sets"] as Map<*, *> }.getOrNull()
        fun ids(k: String): List<String>? = (sets?.get(k) as? List<*>)?.map { it.toString() }
        val probes = (ids("probe_a") ?: emptyList()) + (ids("probe_b") ?: emptyList())
        Bank.default(emptyList(), items, phrases, ext = true, probeIds = probes.ifEmpty { null }, baselineIds = ids("baseline"))
    }.getOrElse { Bank.default() }
}
