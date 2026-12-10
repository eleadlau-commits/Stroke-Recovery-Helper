package com.srh.helper.speech

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Where the speech model lives. The app has no INTERNET permission, so the model is put on the phone once, by either:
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
