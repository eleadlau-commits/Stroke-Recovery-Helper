package srh.online

import kotlin.math.max
import kotlin.math.min

/**
 * Many words in one Azure request. The free tier allows only 20 requests a minute, so one word per request makes a library
 * download take over an hour. Instead ~25 words are spoken in one request with a long pause between them; the phone decodes the
 * audio, finds the pauses ([split]) and cuts the MP3 at frame boundaries ([Mp3.cut]) into one small file per word.
 * If the number of pieces found is not exactly the number of words sent, the whole batch is discarded and those words are fetched one by one.
 */
object TtsBatch {
    const val BREAK_MS = 1200
    private const val BREAK = "<break time='${BREAK_MS}ms'/>"
    /** Shortest silence treated as the gap between two words (sentences have pauses of ~300 ms at commas). */
    const val GAP_MS = 650

    fun inner(texts: List<String>): String = texts.joinToString(BREAK) { Tts.esc(Tts.clean(it)) }
    fun ssml(texts: List<String>, v: NeuralVoice): String {
        val loc = if (v.lang == srh.core.Lang.YUE) "zh-HK" else "en-GB"
        return "<speak version='1.0' xml:lang='$loc'><voice name='${v.id}'>${inner(texts)}</voice></speak>"
    }
    fun billable(texts: List<String>): Int = Tts.weight(inner(texts)) + 2

    /** Groups of at most [maxItems] texts and about [maxChars] characters of text, in order. */
    fun groups(texts: List<String>, maxItems: Int = 25, maxChars: Int = 300): List<List<String>> {
        val out = ArrayList<List<String>>(); var cur = ArrayList<String>(); var chars = 0
        for (t in texts) {
            if (cur.isNotEmpty() && (cur.size >= maxItems || chars + t.length > maxChars)) { out += cur; cur = ArrayList(); chars = 0 }
            cur += t; chars += t.length
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    /**
     * Finds [expected] spoken pieces in [pcm] (mono, [rate] Hz) separated by silences of at least [GAP_MS].
     * Returns each piece as (startMs, endMs) with a little padding, never reaching into the next piece; null if the count differs.
     */
    fun split(pcm: ShortArray, rate: Int, expected: Int): List<Pair<Int, Int>>? {
        if (pcm.isEmpty() || expected <= 0) return null
        val win = max(1, rate / 100)                       // 10 ms windows
        val n = pcm.size / win
        val level = IntArray(n) { i -> var m = 0; for (k in i * win until (i + 1) * win) { val a = kotlin.math.abs(pcm[k].toInt()); if (a > m) m = a }; m }
        val peak = level.maxOrNull() ?: 0
        if (peak < 500) return null
        val thr = max(120, peak / 40)                       // about -32 dB below the loudest point
        val voiced = BooleanArray(n) { level[it] > thr }
        val gapWin = GAP_MS / 10
        val spans = ArrayList<IntArray>()                   // [startWin, endWinExclusive]
        var i = 0
        while (i < n) {
            if (!voiced[i]) { i++; continue }
            val s = i; var e = i + 1; var quiet = 0; var j = i + 1
            while (j < n) { if (voiced[j]) { e = j + 1; quiet = 0 } else { quiet++; if (quiet >= gapWin) break }; j++ }
            spans += intArrayOf(s, e); i = e + quiet
        }
        // Drop clicks: pieces shorter than 60 ms.
        val pieces = spans.filter { it[1] - it[0] >= 6 }
        if (pieces.size != expected) return null
        val total = n * 10
        return pieces.mapIndexed { k, p ->
            val prevEnd = if (k == 0) 0 else pieces[k - 1][1] * 10
            val nextStart = if (k == pieces.size - 1) total else pieces[k + 1][0] * 10
            val s = p[0] * 10; val e = p[1] * 10
            max(s - 150, (prevEnd + s) / 2) to min(e + 250, (e + nextStart) / 2)
        }
    }
}

/** Minimal MP3 frame reader: enough to cut a constant-bitrate Azure MP3 into standalone pieces at frame boundaries. */
object Mp3 {
    class Frame(val offset: Int, val length: Int, val startMs: Double, val durMs: Double)
    private val BR1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    private val BR2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
    private val SR = intArrayOf(44100, 48000, 32000)

    /** Layer III frames in order. Skips an ID3v2 tag and any bytes that are not a frame header. */
    fun frames(b: ByteArray): List<Frame> {
        val out = ArrayList<Frame>(); var p = 0; var t = 0.0
        if (b.size > 10 && b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte())
            p = 10 + ((b[6].toInt() and 0x7f) shl 21 or ((b[7].toInt() and 0x7f) shl 14) or ((b[8].toInt() and 0x7f) shl 7) or (b[9].toInt() and 0x7f))
        while (p + 4 <= b.size) {
            val h1 = b[p].toInt() and 0xff; val h2 = b[p + 1].toInt() and 0xff; val h3 = b[p + 2].toInt() and 0xff
            if (h1 != 0xff || (h2 and 0xe0) != 0xe0) { p++; continue }
            val ver = (h2 shr 3) and 3        // 3 = MPEG1, 2 = MPEG2, 0 = MPEG2.5
            val layer = (h2 shr 1) and 3      // 1 = Layer III
            val bri = (h3 shr 4) and 15; val sri = (h3 shr 2) and 3; val pad = (h3 shr 1) and 1
            if (ver == 1 || layer != 1 || bri == 0 || bri == 15 || sri == 3) { p++; continue }
            val rate = SR[sri] / (if (ver == 3) 1 else if (ver == 2) 2 else 4)
            val br = (if (ver == 3) BR1 else BR2)[bri] * 1000
            val spf = if (ver == 3) 1152 else 576
            val len = (spf / 8) * br / rate + pad
            if (len < 4 || p + len > b.size) break
            val dur = spf * 1000.0 / rate
            out += Frame(p, len, t, dur); t += dur; p += len
        }
        return out
    }

    /** The frames that overlap [fromMs, toMs), as a standalone MP3 (it starts in silence, so the bit reservoir does not matter). */
    fun cut(b: ByteArray, fr: List<Frame>, fromMs: Int, toMs: Int): ByteArray {
        val sel = fr.filter { it.startMs + it.durMs > fromMs && it.startMs < toMs }
        if (sel.isEmpty()) return ByteArray(0)
        return b.copyOfRange(sel.first().offset, sel.last().offset + sel.last().length)
    }
}
