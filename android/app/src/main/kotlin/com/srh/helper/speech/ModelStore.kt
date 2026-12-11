package com.srh.helper.speech

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Where the speech model lives. The app does not download it itself, so the model is put on the phone once, by either:
 *  1. adb push to  /sdcard/Android/data/com.srh.helper/files/models/sensevoice/   (see docs/speech.md), or
 *  2. "Import model" in the Speech check screen, which copies the same folder from the phone's storage into the app's private folder.
 * The folder holds model.int8.onnx and tokens.txt from sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.
 */
object ModelStore {
    const val MODEL = "model.int8.onnx"
    const val TOKENS = "tokens.txt"

    private fun candidates(ctx: Context): List<File> = listOfNotNull(
        File(ctx.filesDir, "models/sensevoice"),
        ctx.getExternalFilesDir(null)?.let { File(it, "models/sensevoice") },
    )

    /** The folder with a complete model, or null. */
    fun find(ctx: Context): File? = candidates(ctx).firstOrNull { File(it, MODEL).length() > 1_000_000 && File(it, TOKENS).length() > 0 }

    /** Where the model is downloaded from (opens in the phone's browser; the app itself has no internet access). Check it is still current. */
    const val DOWNLOAD_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2"

    /**
     * Unpack MODEL and TOKENS from the downloaded .tar.bz2 the person picked. Slow for 150 MB (about half a minute), so call off the main thread.
     * Returns an error message or null on success.
     */
    fun importArchive(ctx: Context, archive: Uri): String? {
        val dest = File(ctx.filesDir, "models/sensevoice").apply { mkdirs() }
        val found = HashSet<String>()
        try {
            ctx.contentResolver.openInputStream(archive)!!.buffered(1 shl 20).use { raw ->
                org.apache.commons.compress.archivers.tar.TarArchiveInputStream(org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(raw)).use { tar ->
                    while (true) {
                        val e = tar.nextEntry ?: break
                        val name = e.name.substringAfterLast('/')
                        if (e.isDirectory || name !in setOf(MODEL, TOKENS)) continue
                        File(dest, "$name.part").outputStream().use { tar.copyTo(it, 1 shl 20) }
                        File(dest, "$name.part").renameTo(File(dest, name)); found += name
                        if (found.size == 2) break
                    }
                }
            }
        } catch (e: Exception) { return "Could not read that file: ${e.message}. Pick the .tar.bz2 you downloaded." }
        return if (found.size == 2) null else "That file does not contain $MODEL and $TOKENS."
    }

    /** Copy MODEL and TOKENS from a folder the person picked (Storage Access Framework tree). Returns an error message or null on success. */
    fun importFrom(ctx: Context, tree: Uri): String? {
        val doc = androidx.documentfile.provider.DocumentFile.fromTreeUri(ctx, tree) ?: return "Could not open that folder."
        val dest = File(ctx.filesDir, "models/sensevoice").apply { mkdirs() }
        for (name in listOf(MODEL, TOKENS)) {
            val src = doc.findFile(name) ?: return "Missing $name in the folder you picked."
            try {
                ctx.contentResolver.openInputStream(src.uri)!!.use { input -> File(dest, "$name.part").outputStream().use { input.copyTo(it, 1 shl 20) } }
                File(dest, "$name.part").renameTo(File(dest, name))
            } catch (e: Exception) { return "Copy failed: ${e.message}" }
        }
        return null
    }
}
