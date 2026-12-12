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

    /** Appends whole lines. If the last write was cut off (no newline at the end), a newline is added first so two records never merge. */
    @Synchronized fun append(lines: List<String>) {
        if (lines.isEmpty()) return
        val needsNl = logFile.exists() && logFile.length() > 0 && java.io.RandomAccessFile(logFile, "r").use { f -> f.seek(f.length() - 1); f.read() != '\n'.code }
        logFile.appendText((if (needsNl) "\n" else "") + lines.joinToString("\n", postfix = "\n"))
    }
    fun readLog(): List<String> = if (logFile.exists()) logFile.readLines() else emptyList()
    fun logFile() = logFile

    var lang: Lang
        get() = runCatching { Lang.valueOf(prefs.getString("lang", "YUE")!!) }.getOrDefault(Lang.YUE)
        set(v) { prefs.edit().putString("lang", v.name).apply(); touch("s:lang") }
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
    /** A short soft chime on every right answer (owner's request, Dec 2026: on by default). "Nearly" gets a softer single tone; a miss is silent. */
    var dingOn: Boolean
        get() = prefs.getBoolean("dingOn", true)
        set(v) { prefs.edit().putBoolean("dingOn", v).apply() }
    /** After the chime, the voice says 好叻 / Well done. Off by default. */
    var spokenPraise: Boolean
        get() = prefs.getBoolean("spokenPraise", false)
        set(v) { prefs.edit().putBoolean("spokenPraise", v).apply() }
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
    /** How Cantonese is written on patient screens (srh.core.Written). Default: Standard Written Chinese, as E chose. */
    var writtenStyle: WrittenStyle
        get() = runCatching { WrittenStyle.valueOf(prefs.getString("writtenstyle", "STANDARD")!!) }.getOrDefault(WrittenStyle.STANDARD)
        set(v) { prefs.edit().putString("writtenstyle", v.name).apply() }
    /**
     * What the voice says under 書面語 and Both (srh.core.Written.speechTarget): the written form (default, E's decision 2026-12-11), split by
     * task, or the spoken form. Set it through [Ctx.setSpeechTarget] so the screens redraw at once.
     */
    var speechTarget: srh.core.SpeechTarget
        get() = runCatching { srh.core.SpeechTarget.valueOf(prefs.getString("speechtarget", "SHOWN")!!) }.getOrDefault(srh.core.SpeechTarget.SHOWN)
        set(v) { prefs.edit().putString("speechtarget", v.name).apply() }
    /** Language of the carer screens (menus and settings). */
    var carerLang: Lang
        get() = runCatching { Lang.valueOf(prefs.getString("carerlang", "EN")!!) }.getOrDefault(Lang.EN)
        set(v) { prefs.edit().putString("carerlang", v.name).apply() }
    var carerPresent: Boolean
        get() = prefs.getBoolean("carer", false)
        set(v) { prefs.edit().putBoolean("carer", v).apply(); touch("s:carer") }
    /** Say it: the word in the other language as one cue step (for a person with a stronger language). Logged as its own cue kind. */
    var crossLanguageCue: Boolean
        get() = prefs.getBoolean("crosslang", false)
        set(v) { prefs.edit().putBoolean("crosslang", v).apply() }
    /** Say it: reading route. The first showing is read aloud by the person (no automatic voice), and "Read it" is offered as a step. */
    var readingRoute: Boolean
        get() = prefs.getBoolean("readroute", false)
        set(v) { prefs.edit().putBoolean("readroute", v).apply() }
    var minutes: Int
        get() = prefs.getInt("minutes", 15)
        set(v) { prefs.edit().putInt("minutes", v).apply(); touch("s:minutes") }
    var favourites: Set<String>
        get() = prefs.getStringSet("fav", emptySet()) ?: emptySet()
        set(v) { val old = favourites; prefs.edit().putStringSet("fav", v).apply(); touchDiff("f:", old, v) }
    /** Words whose bundled (placeholder) voice the carer flagged as bad: never played. */
    var badVoice: Set<String>
        get() = prefs.getStringSet("badvoice", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("badvoice", v).apply() }
    /** Natural voices the carer flagged as wrong, as "voiceId|wordId" (per voice: a tone may be wrong in one voice only). Skipped for that word. */
    var badNatural: Set<String>
        get() = prefs.getStringSet("badnatural", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("badnatural", v).apply() }
    val bundledPreferred: Set<String> get() = emptySet()
    var disabledCats: Set<String>
        get() = prefs.getStringSet("offcats", emptySet()) ?: emptySet()
        set(v) { val old = disabledCats; prefs.edit().putStringSet("offcats", v).apply(); touchDiff("c:", old, v) }
    fun upsertCustom(item: BankItem) { custom = custom.filter { it.id != item.id } + item }
    fun deleteCustom(id: String) { custom = custom.filter { it.id != id }; photoFile(id).delete(); Lang.values().forEach { audioFile(id, it).delete() }; forgetPhoto(id); favourites = favourites - id; disabled = disabled - id }

    // ---- per-item edit times, so syncing two phones can keep the newer version of each item instead of overwriting one phone with the other ----
    private fun stamps(): MutableMap<String, Long> = runCatching { org.json.JSONObject(prefs.getString("stamps", "{}")!!).let { j -> j.keys().asSequence().associateWith { j.getLong(it) }.toMutableMap() } }.getOrDefault(mutableMapOf())
    private fun touch(vararg keys: String) { if (keys.isEmpty()) return; val m = stamps(); val t = System.currentTimeMillis(); keys.forEach { m[it] = t }; prefs.edit().putString("stamps", org.json.JSONObject(m as Map<*, *>).toString()).apply() }
    private fun touchDiff(prefix: String, old: Set<String>, new: Set<String>) = touch(*((old - new) + (new - old)).map { prefix + it }.toTypedArray())

    /** Current settings and custom words as sync entries, including removals, each with the time it was last edited. */
    fun syncSnapshot(): Map<String, SyncEntry> {
        val st = stamps(); val out = HashMap<String, SyncEntry>()
        fun put(k: String, v: String?) { out[k] = SyncEntry(st[k] ?: 0L, v) }
        put("s:lang", lang.name); put("s:carer", carerPresent.toString()); put("s:minutes", minutes.toString())
        disabled.forEach { put("d:$it", "1") }; favourites.forEach { put("f:$it", "1") }; disabledCats.forEach { put("c:$it", "1") }
        customLines().forEach { (id, line) -> put("w:$id", line) }
        st.forEach { (k, t) -> if (k !in out) out[k] = SyncEntry(t, null) }
        return out
    }

    private fun applySync(m: Map<String, SyncEntry>) {
        fun set(p: String) = m.filter { it.key.startsWith(p) && it.value.value != null }.keys.map { it.removePrefix(p) }.toSet()
        prefs.edit().putString("lang", m["s:lang"]?.value ?: "YUE").putBoolean("carer", m["s:carer"]?.value == "true").putInt("minutes", m["s:minutes"]?.value?.toIntOrNull() ?: 15)
            .putStringSet("disabled", set("d:")).putStringSet("fav", set("f:")).putStringSet("offcats", set("c:"))
            .putString("custom", m.filter { it.key.startsWith("w:") }.values.mapNotNull { it.value }.joinToString("\n"))
            .putString("stamps", org.json.JSONObject(m.mapValues { it.value.stamp } as Map<*, *>).toString()).apply()
    }

    /** Whole library (own words, photos, voices, settings, practice log) as one zip, so a new phone or a reinstall loses nothing. */
    fun exportZip(out: java.io.OutputStream) {
        java.util.zip.ZipOutputStream(out).use { z ->
            fun put(name: String, bytes: ByteArray, time: Long = -1L) { z.putNextEntry(java.util.zip.ZipEntry(name).also { if (time > 0) it.time = time }); z.write(bytes); z.closeEntry() }
            val entries = org.json.JSONObject().also { j -> syncSnapshot().forEach { (k, e) -> j.put(k, org.json.JSONArray().put(e.stamp).put(e.value ?: org.json.JSONObject.NULL)) } }
            put("settings.json", org.json.JSONObject().put("lang", lang.name).put("carer", carerPresent).put("minutes", minutes)
                .put("prefs", prefsJson(prefs, BACKUP_KEYS)).put("online", prefsJson(ctx.getSharedPreferences("srh_online", Context.MODE_PRIVATE), ONLINE_BACKUP_KEYS))
                .put("disabled", org.json.JSONArray(disabled.toList())).put("fav", org.json.JSONArray(favourites.toList())).put("offcats", org.json.JSONArray(disabledCats.toList()))
                .put("custom", prefs.getString("custom", "") ?: "").put("entries", entries).toString().toByteArray())
            photoDir.listFiles()?.forEach { put("photos/${it.name}", it.readBytes(), it.lastModified()) }
            audioDir.listFiles()?.forEach { put("audio/${it.name}", it.readBytes(), it.lastModified()) }
            if (logFile.exists()) put("attempts.jsonl", logFile.readBytes())
        }
    }

    /**
     * Merges a backup or sync file into this phone; it never wipes anything. Settings and custom words: the most recently edited version of each item wins ([SyncMerge]).
     * Photos and voices: a file is replaced only if the incoming one is newer. Practice log: lines this phone lacks are added.
     * A file from an older version (no edit times) can only add items this phone lacks.
     */
    fun importZip(inp: InputStream): Int {
        var n = 0; var entries = 0; var known = 0
        java.util.zip.ZipInputStream(inp).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                entries++
                val name = e.name
                if (name == "settings.json" || name.startsWith("photos/") || name.startsWith("audio/") || name == "attempts.jsonl") known++
                if (name.contains("..")) continue
                val bytes = z.readBytes()
                fun newer(f: File) = !f.exists() || (e.time > 0 && e.time > f.lastModified())
                when {
                    name == "settings.json" -> { val j = org.json.JSONObject(String(bytes))
                        val remote: Map<String, SyncEntry> = j.optJSONObject("entries")?.let { en -> en.keys().asSequence().associate { k -> val a = en.getJSONArray(k); k to SyncEntry(a.getLong(0), if (a.isNull(1)) null else a.getString(1)) } }
                            ?: HashMap<String, SyncEntry>().also { r ->   // older file: no edit times, so it can only add what this phone lacks
                                r["s:lang"] = SyncEntry(0, j.optString("lang", "YUE")); r["s:carer"] = SyncEntry(0, j.optBoolean("carer").toString()); r["s:minutes"] = SyncEntry(0, j.optInt("minutes", 15).toString())
                                fun arr(k: String) = j.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
                                arr("disabled").forEach { r["d:$it"] = SyncEntry(0, "1") }; arr("fav").forEach { r["f:$it"] = SyncEntry(0, "1") }; arr("offcats").forEach { r["c:$it"] = SyncEntry(0, "1") }
                                j.optString("custom").lines().filter { it.isNotBlank() }.forEach { r["w:" + it.substringBefore('|')] = SyncEntry(0, it) } }
                        applySync(SyncMerge.merge(syncSnapshot(), remote))
                        j.optJSONObject("prefs")?.let { applyPrefs(prefs, it, BACKUP_KEYS) }
                        j.optJSONObject("online")?.let { applyPrefs(ctx.getSharedPreferences("srh_online", Context.MODE_PRIVATE), it, ONLINE_BACKUP_KEYS) } }
                    name.startsWith("photos/") -> { val f = File(photoDir, File(name).name); if (newer(f)) { f.writeBytes(bytes); if (e.time > 0) f.setLastModified(e.time); n++ } }
                    name.startsWith("audio/") -> { val f = File(audioDir, File(name).name); if (newer(f)) { f.writeBytes(bytes); if (e.time > 0) f.setLastModified(e.time); n++ } }
                    name == "attempts.jsonl" -> { val have = readLog().toHashSet(); val add = String(bytes).lines().filter { it.isNotBlank() && it !in have }; if (add.isNotEmpty()) append(add) }
                }
            }
        }
        cache.evictAll(); thumbs.evictAll()
        if (entries == 0 || known == 0) throw IllegalArgumentException("That file is not a backup from this app.")
        return n
    }

    fun matchSize(l: Lang) = prefs.getInt("match_${l.name}", 2)
    fun setMatchSize(l: Lang, n: Int) { prefs.edit().putInt("match_${l.name}", n).apply() }
    var disabled: Set<String>
        get() = prefs.getStringSet("disabled", emptySet()) ?: emptySet()
        set(v) { val old = disabled; prefs.edit().putStringSet("disabled", v).apply(); touchDiff("d:", old, v) }

    /** Carer-added words, one per line: id|category|english|cantonese|jyutping|emoji */
    var custom: List<BankItem>
        get() = (prefs.getString("custom", "") ?: "").lines().filter { it.isNotBlank() }.mapNotNull { l ->
            val r = l.split("|"); if (r.size < 6) null else BankItem(r[0], r[1], r[2], r[3], r[4], emoji = r[5])
        }
        set(v) { val old = customLines(); prefs.edit().putString("custom", v.joinToString("\n") { customLine(it) }).apply()
            val now = customLines(); (old.keys + now.keys).filter { old[it] != now[it] }.let { touch(*it.map { id -> "w:$id" }.toTypedArray()) } }
    private fun customLine(it: BankItem) = listOf(it.id, it.category, it.english, it.yue, it.jyutping, it.emoji).joinToString("|") { s -> s.replace("|", " ").replace("\n", " ") }
    private fun customLines(): Map<String, String> = (prefs.getString("custom", "") ?: "").lines().filter { it.isNotBlank() }.associateBy { it.substringBefore('|') }

    fun audioFile(id: String, lang: Lang) = File(audioDir, "${id}_${lang.name}.m4a")
    fun photoFile(id: String) = File(photoDir, "$id.jpg")
    /** A bigger bank can be dropped in as assets/bank.tsv and assets/phrases.tsv (same columns as content/); otherwise the built-in one is used. */
    fun bank(): Bank = runCatching {
        val a = ctx.assets
        val items = a.open("bank.tsv").bufferedReader().use { it.readText() }
        val phrases = a.open("phrases.tsv").bufferedReader().use { it.readText() }
        // before the lexicon is built: written (書面語) forms carry their own Jyutping
        runCatching { srh.core.WrittenJyutping.load(a.open("written_jyutping.tsv").bufferedReader().use { it.readText() }) }
        val sets = runCatching { org.json.JSONObject(a.open("pack.json").bufferedReader().use { it.readText() }).getJSONObject("sets") }.getOrNull()
        fun ids(k: String) = sets?.optJSONArray(k)?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }
        val probes = (ids("probe_a") ?: emptyList()) + (ids("probe_b") ?: emptyList())
        Bank.default(custom, items, phrases, ext = true, probeIds = probes.ifEmpty { null }, baselineIds = ids("baseline"))
    }.also { bankFailed = false }.getOrElse { bankFailed = true; Bank.default(custom) }
    /** True when the bundled word list could not be read and the small built-in fallback is in use (shown to the carer). */
    @Volatile var bankFailed = false
        private set

    /** Decoded pictures, limited by memory size (not by count): about 24 MB for full pictures, 6 MB for Library thumbnails. A missing picture is cached as [NONE]. */
    private val cache = object : android.util.LruCache<String, Any>(24 * 1024 * 1024) { override fun sizeOf(key: String, value: Any) = (value as? Bitmap)?.byteCount ?: 64 }
    private val thumbs = object : android.util.LruCache<String, Any>(6 * 1024 * 1024) { override fun sizeOf(key: String, value: Any) = (value as? Bitmap)?.byteCount ?: 64 }
    private object NONE
    private fun cached(c: android.util.LruCache<String, Any>, k: String, load: () -> Bitmap?): Bitmap? = c.get(k)?.let { it as? Bitmap } ?: if (c.get(k) === NONE) null else load().also { c.put(k, it ?: NONE) }
    private val assetImgs: Set<String> by lazy { runCatching { ctx.assets.list("img")?.map { it.removeSuffix(".jpg") }?.toSet() }.getOrNull() ?: emptySet() }
    private val assetAudio: Set<String> by lazy { runCatching { ctx.assets.list("audio")?.toSet() }.getOrNull() ?: emptySet() }
    fun tag(l: Lang) = if (l == Lang.YUE) "yue" else "en"
    fun assetAudioPath(id: String, l: Lang): String? = "audio/$id.${tag(l)}.m4a".takeIf { "$id.${tag(l)}.m4a" in assetAudio }
    /** The bundled placeholder voice of a word's Standard Written Chinese form (站 for 企), made by tools/written_forms.py. */
    fun writtenAssetAudioPath(id: String): String? = "audio/$id.yue-swc.m4a".takeIf { "$id.yue-swc.m4a" in assetAudio }
    /** The carer's own photo wins, then the bundled picture. */
    fun photo(id: String): Bitmap? = cached(cache, id) {
        photoFile(id).takeIf { it.exists() }?.let { f -> decodeScaled { f.inputStream() } } ?: id.takeIf { it in assetImgs }?.let { decodeScaled { ctx.assets.open("img/$it.jpg") } }
    }
    /** A small picture for lists (about [px] pixels), decoded with a sample size. Call it off the main thread. */
    fun thumb(id: String, px: Int = 160): Bitmap? = cached(thumbs, "$id@$px") {
        photoFile(id).takeIf { it.exists() }?.let { f -> decodeScaled(px) { f.inputStream() } } ?: id.takeIf { it in assetImgs }?.let { decodeScaled(px) { ctx.assets.open("img/$it.jpg") } }
    }
    fun hasRealPicture(id: String) = photoFile(id).exists() || id in assetImgs
    /** The bundled picture only (for showing a second exemplar beside the carer's own photo). */
    fun packPhoto(id: String): Bitmap? = cached(cache, "pack:$id") { id.takeIf { it in assetImgs }?.let { decodeScaled { ctx.assets.open("img/$it.jpg") } } }
    /** Different pictures of the same thing (multiple exemplars): own photo, bundled picture, symbol. */
    fun exemplars(id: String): List<String> = listOfNotNull("own".takeIf { photoFile(id).exists() }, "pack".takeIf { id in assetImgs }, "symbol".takeIf { srh.core.TextBank.picture(id) != "❓" })
    fun forgetPhoto(id: String) { cache.remove(id); thumbs.snapshot().keys.filter { it.startsWith("$id@") }.forEach { thumbs.remove(it) } }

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

/** Decode a photo no larger than about [max] px (default 1024) on its longest side, so a 12 MP photo cannot exhaust memory. */
fun decodeScaled(open: () -> InputStream?): Bitmap? = decodeScaled(1024, open)
fun decodeScaled(max: Int, open: () -> InputStream?): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
    return open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
}

/** Settings copied into a backup (and restored from one): profile, accessibility, practice options (the PIN and lock are left out, so a backup file never holds the PIN; restore with the lock off), flagged voices. Never API keys. */
private val BACKUP_KEYS = listOf("pname", "cname", "hand", "textscale", "tilescale", "hicontrast", "tapguard", "audioonly", "anchorbar", "nospeech", "matchmax", "driftOn", "dingOn", "spokenPraise",
    "readroute", "crosslang", "badvoice", "badnatural", "homefocus", "writtenstyle", "speechtarget", "speechstrict", "carerlang", "hintseen", "match_YUE", "match_EN")
/** From the online settings file: approved generated sentences, interests and conversation level. The keys themselves stay out. */
private val ONLINE_BACKUP_KEYS = listOf("approved", "interests", "talklevel")

private fun prefsJson(p: android.content.SharedPreferences, keys: List<String>): org.json.JSONObject = org.json.JSONObject().also { j ->
    val all = p.all
    for (k in keys) { val v = all[k] ?: continue
        j.put(k, when (v) {
            is Boolean -> org.json.JSONArray().put("b").put(v); is Int -> org.json.JSONArray().put("i").put(v); is Long -> org.json.JSONArray().put("l").put(v)
            is Float -> org.json.JSONArray().put("f").put(v.toDouble()); is String -> org.json.JSONArray().put("s").put(v)
            is Set<*> -> org.json.JSONArray().put("set").put(org.json.JSONArray(v.map { it.toString() })); else -> continue })
    }
}

private fun applyPrefs(p: android.content.SharedPreferences, j: org.json.JSONObject, keys: List<String>) {
    val e = p.edit()
    for (k in keys) { val a = j.optJSONArray(k) ?: continue
        runCatching { when (a.getString(0)) {
            "b" -> e.putBoolean(k, a.getBoolean(1)); "i" -> e.putInt(k, a.getInt(1)); "l" -> e.putLong(k, a.getLong(1)); "f" -> e.putFloat(k, a.getDouble(1).toFloat())
            "s" -> e.putString(k, a.getString(1)); "set" -> e.putStringSet(k, a.getJSONArray(1).let { s -> (0 until s.length()).map { s.getString(it) }.toSet() })
        } }
    }
    e.apply()
}
