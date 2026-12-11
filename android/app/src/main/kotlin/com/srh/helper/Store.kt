package com.srh.helper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import srh.core.*
import java.io.File
import java.io.InputStream

/** All on-device storage: log, settings, carer-added words, photos, voices. Nothing leaves the phone. */
class Store(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("srh", Context.MODE_PRIVATE)
    private val logFile = File(ctx.filesDir, "attempts.jsonl")
    val photoDir: File = (ctx.getExternalFilesDir("photos") ?: File(ctx.filesDir, "photos")).also { it.mkdirs() }
    val audioDir: File = (ctx.getExternalFilesDir("audio") ?: File(ctx.filesDir, "audio")).also { it.mkdirs() }

    fun append(lines: List<String>) { if (lines.isNotEmpty()) logFile.appendText(lines.joinToString("\n", postfix = "\n")) }
    fun readLog(): List<String> = if (logFile.exists()) logFile.readLines() else emptyList()
    fun logFile() = logFile

    var lang: Lang
        get() = runCatching { Lang.valueOf(prefs.getString("lang", "YUE")!!) }.getOrDefault(Lang.YUE)
        set(v) { prefs.edit().putString("lang", v.name).apply() }
    /** Folder the carer picked (Drive, OneDrive, local) for syncing the backup zip between phones. Empty = not set. */
    var syncUri: String
        get() = prefs.getString("syncuri", "") ?: ""
        set(v) { prefs.edit().putString("syncuri", v).apply() }
    var pin: String
        get() = prefs.getString("pin", "") ?: ""
        set(v) { prefs.edit().putString("pin", v).apply() }
    var hintSeen: Boolean
        get() = prefs.getBoolean("hintseen", false)
        set(v) { prefs.edit().putBoolean("hintseen", v).apply() }
    /** When on, the app opens straight into patient mode (no "who is using it" screen). */
    var lockPatient: Boolean
        get() = prefs.getBoolean("lockpatient", false)
        set(v) { prefs.edit().putBoolean("lockpatient", v).apply() }
    /** Slow gradient drift on the patient home. On by default; the carer can choose "Still background" (also always off under reduce-motion). */
    var driftOn: Boolean
        get() = prefs.getBoolean("driftOn", true)
        set(v) { prefs.edit().putBoolean("driftOn", v).apply() }
    var patientName: String
        get() = prefs.getString("pname", "") ?: ""
        set(v) { prefs.edit().putString("pname", v).apply() }
    var carerName: String
        get() = prefs.getString("cname", "") ?: ""
        set(v) { prefs.edit().putString("cname", v).apply() }
    var hand: Hand
        get() = runCatching { Hand.valueOf(prefs.getString("hand", "EITHER")!!) }.getOrDefault(Hand.EITHER)
        set(v) { prefs.edit().putString("hand", v.name).apply() }
    /** Accessibility for the patient side. */
    var textScale: Float
        get() = prefs.getFloat("textscale", 1f)
        set(v) { prefs.edit().putFloat("textscale", v).apply() }
    var tileScale: Float
        get() = prefs.getFloat("tilescale", 1f)
        set(v) { prefs.edit().putFloat("tilescale", v).apply() }
    var highContrast: Boolean
        get() = prefs.getBoolean("hicontrast", false)
        set(v) { prefs.edit().putBoolean("hicontrast", v).apply() }
    /** Ignore repeat taps within this many ms (tremor or spasticity). 0 = off. */
    var tapGuardMs: Int
        get() = prefs.getInt("tapguard", 0)
        set(v) { prefs.edit().putInt("tapguard", v).apply() }
    /** Hide written words on the patient side where the word is shown as text: for reading difficulty or low vision. Audio plays instead. */
    var audioOnly: Boolean
        get() = prefs.getBoolean("audioonly", false)
        set(v) { prefs.edit().putBoolean("audioonly", v).apply() }
    /** Neglect support: a bright bar on this edge of every activity screen as a place to start looking. 0 = off, 1 = left, 2 = right. */
    var anchorBar: Int
        get() = prefs.getInt("anchorbar", 0)
        set(v) { prefs.edit().putInt("anchorbar", v).apply() }
    /** Say it without speech: yes/no questions instead of naming. */
    var noSpeech: Boolean
        get() = prefs.getBoolean("nospeech", false)
        set(v) { prefs.edit().putBoolean("nospeech", v).apply() }
    /** Suggested home layout from the placement assessment: "board", "words" or "stories". Read by the patient home. */
    var homeFocus: String
        get() = prefs.getString("homefocus", "words") ?: "words"
        set(v) { prefs.edit().putString("homefocus", v).apply() }
    /** Most pictures shown at once in Match (2 to 4). */
    var matchMax: Int
        get() = prefs.getInt("matchmax", 4).coerceIn(2, 4)
        set(v) { prefs.edit().putInt("matchmax", v.coerceIn(2, 4)).apply() }
    /** Language of the carer screens (menus and settings). */
    var carerLang: Lang
        get() = runCatching { Lang.valueOf(prefs.getString("carerlang", "EN")!!) }.getOrDefault(Lang.EN)
        set(v) { prefs.edit().putString("carerlang", v.name).apply() }
    var carerPresent: Boolean
        get() = prefs.getBoolean("carer", false)
        set(v) { prefs.edit().putBoolean("carer", v).apply() }
    var minutes: Int
        get() = prefs.getInt("minutes", 15)
        set(v) { prefs.edit().putInt("minutes", v).apply() }
    var favourites: Set<String>
        get() = prefs.getStringSet("fav", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("fav", v).apply() }
    /** Words whose bundled (placeholder) voice the carer flagged as bad: never played. */
    var badVoice: Set<String>
        get() = prefs.getStringSet("badvoice", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("badvoice", v).apply() }
    val bundledPreferred: Set<String> get() = emptySet()
    var disabledCats: Set<String>
        get() = prefs.getStringSet("offcats", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("offcats", v).apply() }
    fun upsertCustom(item: BankItem) { custom = custom.filter { it.id != item.id } + item }
    fun deleteCustom(id: String) { custom = custom.filter { it.id != id }; photoFile(id).delete(); Lang.values().forEach { audioFile(id, it).delete() }; forgetPhoto(id); favourites = favourites - id; disabled = disabled - id }

    /** Whole library (own words, photos, voices, settings, practice log) as one zip, so a new phone or a reinstall loses nothing. */
    fun exportZip(out: java.io.OutputStream) {
        java.util.zip.ZipOutputStream(out).use { z ->
            fun put(name: String, bytes: ByteArray) { z.putNextEntry(java.util.zip.ZipEntry(name)); z.write(bytes); z.closeEntry() }
            put("settings.json", org.json.JSONObject().put("lang", lang.name).put("carer", carerPresent).put("minutes", minutes)
                .put("disabled", org.json.JSONArray(disabled.toList())).put("fav", org.json.JSONArray(favourites.toList())).put("offcats", org.json.JSONArray(disabledCats.toList()))
                .put("custom", prefs.getString("custom", "") ?: "").toString().toByteArray())
            photoDir.listFiles()?.forEach { put("photos/${it.name}", it.readBytes()) }
            audioDir.listFiles()?.forEach { put("audio/${it.name}", it.readBytes()) }
            if (logFile.exists()) put("attempts.jsonl", logFile.readBytes())
        }
    }
    fun importZip(inp: InputStream): Int {
        var n = 0
        java.util.zip.ZipInputStream(inp).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name
                if (name.contains("..")) continue
                val bytes = z.readBytes()
                when {
                    name == "settings.json" -> { val j = org.json.JSONObject(String(bytes))
                        fun set(k: String) = j.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
                        prefs.edit().putString("lang", j.optString("lang", "YUE")).putBoolean("carer", j.optBoolean("carer")).putInt("minutes", j.optInt("minutes", 15))
                            .putStringSet("disabled", set("disabled")).putStringSet("fav", set("fav")).putStringSet("offcats", set("offcats")).putString("custom", j.optString("custom")).apply() }
                    name.startsWith("photos/") -> { File(photoDir, File(name).name).writeBytes(bytes); n++ }
                    name.startsWith("audio/") -> { File(audioDir, File(name).name).writeBytes(bytes); n++ }
                    name == "attempts.jsonl" -> { val have = readLog().toHashSet(); val add = String(bytes).lines().filter { it.isNotBlank() && it !in have }; if (add.isNotEmpty()) append(add) }
                }
            }
        }
        synchronized(cache) { cache.clear() }
        return n
    }

    fun matchSize(l: Lang) = prefs.getInt("match_${l.name}", 2)
    fun setMatchSize(l: Lang, n: Int) { prefs.edit().putInt("match_${l.name}", n).apply() }
    var disabled: Set<String>
        get() = prefs.getStringSet("disabled", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("disabled", v).apply() }

    /** Carer-added words, one per line: id|category|english|cantonese|jyutping|emoji */
    var custom: List<BankItem>
        get() = (prefs.getString("custom", "") ?: "").lines().filter { it.isNotBlank() }.mapNotNull { l ->
            val r = l.split("|"); if (r.size < 6) null else BankItem(r[0], r[1], r[2], r[3], r[4], emoji = r[5])
        }
        set(v) { prefs.edit().putString("custom", v.joinToString("\n") { listOf(it.id, it.category, it.english, it.yue, it.jyutping, it.emoji).joinToString("|") { s -> s.replace("|", " ").replace("\n", " ") } }).apply() }

    fun audioFile(id: String, lang: Lang) = File(audioDir, "${id}_${lang.name}.m4a")
    fun photoFile(id: String) = File(photoDir, "$id.jpg")
    /** A bigger bank can be dropped in as assets/bank.tsv and assets/phrases.tsv (same columns as content/); otherwise the built-in one is used. */
    fun bank(): Bank = runCatching {
        val a = ctx.assets
        val items = a.open("bank.tsv").bufferedReader().use { it.readText() }
        val phrases = a.open("phrases.tsv").bufferedReader().use { it.readText() }
        val sets = runCatching { org.json.JSONObject(a.open("pack.json").bufferedReader().use { it.readText() }).getJSONObject("sets") }.getOrNull()
        fun ids(k: String) = sets?.optJSONArray(k)?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }
        val probes = (ids("probe_a") ?: emptyList()) + (ids("probe_b") ?: emptyList())
        Bank.default(custom, items, phrases, ext = true, probeIds = probes.ifEmpty { null }, baselineIds = ids("baseline"))
    }.getOrElse { Bank.default(custom) }

    private val cache = object : LinkedHashMap<String, Bitmap?>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap?>?) = size > 24 }
    private val assetImgs: Set<String> by lazy { runCatching { ctx.assets.list("img")?.map { it.removeSuffix(".jpg") }?.toSet() }.getOrNull() ?: emptySet() }
    private val assetAudio: Set<String> by lazy { runCatching { ctx.assets.list("audio")?.toSet() }.getOrNull() ?: emptySet() }
    fun tag(l: Lang) = if (l == Lang.YUE) "yue" else "en"
    fun assetAudioPath(id: String, l: Lang): String? = "audio/$id.${tag(l)}.m4a".takeIf { "$id.${tag(l)}.m4a" in assetAudio }
    /** The carer's own photo wins, then the bundled picture. */
    fun photo(id: String): Bitmap? = synchronized(cache) {
        if (cache.containsKey(id)) cache[id] else (photoFile(id).takeIf { it.exists() }?.let { f -> decodeScaled { f.inputStream() } }
            ?: id.takeIf { it in assetImgs }?.let { decodeScaled { ctx.assets.open("img/$it.jpg") } }).also { cache[id] = it }
    }
    fun hasRealPicture(id: String) = photoFile(id).exists() || id in assetImgs
    fun forgetPhoto(id: String) = synchronized(cache) { cache.remove(id) }

    /** Save a picked photo scaled to ~1024 px with the camera rotation applied. */
    fun savePhoto(id: String, open: () -> InputStream?): Boolean {
        val raw = decodeScaled(open) ?: return false
        val rot = open()?.use { runCatching { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }.getOrNull() } ?: ExifInterface.ORIENTATION_NORMAL
        val deg = when (rot) { ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f }
        val bmp = if (deg == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(deg) }, true)
        photoFile(id).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        forgetPhoto(id)
        return true
    }
}

/** Decode a photo no larger than ~1024 px on its longest side, so a 12 MP photo cannot exhaust memory. */
fun decodeScaled(open: () -> InputStream?): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2
    return open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
}
