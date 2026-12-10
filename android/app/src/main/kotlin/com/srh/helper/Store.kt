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
    var carerPresent: Boolean
        get() = prefs.getBoolean("carer", false)
        set(v) { prefs.edit().putBoolean("carer", v).apply() }
    var minutes: Int
        get() = prefs.getInt("minutes", 15)
        set(v) { prefs.edit().putInt("minutes", v).apply() }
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
        Bank.default(custom, items, phrases)
    }.getOrElse { Bank.default(custom) }

    private val cache = object : LinkedHashMap<String, Bitmap?>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap?>?) = size > 24 }
    fun photo(id: String): Bitmap? = synchronized(cache) {
        if (cache.containsKey(id)) cache[id] else photoFile(id).takeIf { it.exists() }?.let { decodeScaled { it.inputStream() } }.also { cache[id] = it }
    }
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
