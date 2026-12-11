package com.srh.helper

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

/** Decodes an MP3 file to 16-bit mono PCM with the phone's own decoder (used to find the pauses in a batch of natural voices). */
object Mp3Decode {
    fun decode(file: File): Pair<ShortArray, Int>? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(file.path)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val c = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!); codec = c
            c.configure(fmt, null, null, 0); c.start()
            val out = java.io.ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inDone = false; var outDone = false; var idle = 0
            while (!outDone && idle < 500) {
                if (!inDone) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = c.getInputBuffer(i)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { c.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                when {
                    o >= 0 -> {
                        idle = 0
                        val buf = c.getOutputBuffer(o)!!
                        val bytes = ByteArray(info.size); buf.position(info.offset); buf.get(bytes); out.write(bytes)
                        c.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                    }
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { val f = c.outputFormat; rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
                    else -> idle++
                }
            }
            val raw = out.toByteArray()
            val frames = raw.size / 2 / channels
            val pcm = ShortArray(frames) { k -> val p = k * 2 * channels; ((raw[p].toInt() and 0xff) or (raw[p + 1].toInt() shl 8)).toShort() }
            return if (pcm.isEmpty()) null else pcm to rate
        } catch (e: Exception) { return null } finally {
            try { codec?.stop() } catch (_: Exception) {}; try { codec?.release() } catch (_: Exception) {}; ex.release()
        }
    }
}
