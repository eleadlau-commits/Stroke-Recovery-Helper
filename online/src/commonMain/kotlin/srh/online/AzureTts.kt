package srh.online

import srh.core.Lang

/** HTTP POST whose reply is binary (synthesised audio). Throws [NoConnection] when there is no network. */
class BytesReply(val status: Int, val bytes: ByteArray)
interface BytesTransport { fun postBytes(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): BytesReply }

/**
 * Natural (neural) voices from the carer's own Azure Speech resource. Cantonese is zh-HK, English en-GB.
 * Only the written word or sentence is sent; the audio comes back, is saved on the phone and is played offline from then on.
 */
enum class NeuralVoice(val id: String, val lang: Lang, val label: String) {
    YUE_HIUMAAN("zh-HK-HiuMaanNeural", Lang.YUE, "Woman (HiuMaan)"),
    YUE_WANLUNG("zh-HK-WanLungNeural", Lang.YUE, "Man (WanLung)"),
    YUE_HIUGAAI("zh-HK-HiuGaaiNeural", Lang.YUE, "Woman 2 (HiuGaai)"),
    EN_SONIA("en-GB-SoniaNeural", Lang.EN, "Woman (Sonia)"),
    EN_RYAN("en-GB-RyanNeural", Lang.EN, "Man (Ryan)"),
    EN_LIBBY("en-GB-LibbyNeural", Lang.EN, "Woman 2 (Libby)");
    companion object {
        fun forLang(l: Lang) = values().filter { it.lang == l }
        fun default(l: Lang) = if (l == Lang.YUE) YUE_HIUMAAN else EN_SONIA
        fun byId(id: String?) = values().firstOrNull { it.id == id }
    }
}

object Tts {
    /** Speaking speeds offered to the carer, as Azure prosody percentages. Slower speech is easier to follow after a stroke. */
    val RATES = listOf(0, -10, -20, -30)
    /** Azure's free F0 tier: 0.5 million billable characters a month. */
    const val FREE_CHARS = 500_000
    /** Small 16 kHz mono MP3: about 4 KB a word. Android's MediaPlayer plays it on every supported phone. */
    const val FORMAT = "audio-16khz-32kbitrate-mono-mp3"
    /** Longest text sent in one request (Azure's free tier allows up to 3,000 characters a file). */
    const val MAX_TEXT = 600

    fun url(c: AzureCreds) = "https://${c.region}.tts.speech.microsoft.com/cognitiveservices/v1"

    private fun isHan(ch: Char) = ch in '㐀'..'鿿' || ch in '豈'..'﫿' || ch in '　'..'〿' || ch in '＀'..'￯'

    /** Text tidied for speaking: trimmed, whitespace collapsed, control characters removed. */
    fun clean(text: String): String = text.filter { it >= ' ' || it == '\n' }.replace(Regex("\\s+"), " ").trim()

    internal fun esc(s: String) = buildString { for (ch in s) append(when (ch) { '&' -> "&amp;"; '<' -> "&lt;"; '>' -> "&gt;"; '"' -> "&quot;"; '\'' -> "&apos;"; else -> ch }) }

    /** The SSML body. Only the speak and voice tags are free; the prosody tag (used for slower speech) is billed like text. */
    fun ssml(text: String, v: NeuralVoice, ratePct: Int): String {
        val loc = if (v.lang == Lang.YUE) "zh-HK" else "en-GB"
        return "<speak version='1.0' xml:lang='$loc'><voice name='${v.id}'>${inner(text, ratePct)}</voice></speak>"
    }
    private fun inner(text: String, ratePct: Int): String {
        val body = esc(clean(text))
        return if (ratePct == 0) body else "<prosody rate='${if (ratePct > 0) "+" else ""}$ratePct%'>$body</prosody>"
    }

    /**
     * Billable characters for one request, counted the way Azure counts them: every character inside the voice tag
     * (text, spaces, punctuation and any markup such as prosody), with each Chinese character counted twice. Rounded up a little to stay safe.
     */
    fun billable(text: String, v: NeuralVoice, ratePct: Int): Int {
        return weight(inner(text, ratePct)) + 2
    }
    /** Billable weight of SSML inner text: one per character, two per Chinese character. */
    fun weight(s: String): Int = s.sumOf { if (isHan(it)) 2L else 1L }.toInt()

    /** Stable file name for one (voice, speed, text): the same word always maps to the same cached file. 64-bit FNV-1a, plus length, in hex. */
    fun cacheKey(v: NeuralVoice, ratePct: Int, text: String): String {
        val s = "${v.id}|$ratePct|${clean(text)}"
        var h = -0x340d631b7bdddcdbL
        for (ch in s) { h = h xor ch.code.toLong(); h *= 0x100000001b3L }
        return "${v.name.lowercase()}_${if (ratePct < 0) "m${-ratePct}" else "$ratePct"}_${h.toULong().toString(16).padStart(16, '0')}${s.length.toString(16)}"
    }

    /**
     * Which of [texts] to download now. Already-cached ones are skipped; the rest are taken in order while they fit in [charsLeft].
     * Returns the texts to fetch now and how many must wait for next month's free allowance.
     */
    fun plan(texts: List<String>, v: NeuralVoice, ratePct: Int, cached: (String) -> Boolean, charsLeft: Int): Pair<List<String>, Int> {
        var left = charsLeft; val now = ArrayList<String>(); var later = 0
        for (t in texts.map { clean(it) }.filter { it.isNotEmpty() && it.length <= MAX_TEXT }.distinct()) {
            if (cached(t)) continue
            val b = billable(t, v, ratePct)
            if (b <= left) { now += t; left -= b } else later++
        }
        return now to later
    }
}

/**
 * Turns one text into audio with the carer's Azure resource. [allowed] is asked with the billable characters before every call
 * (switch, monthly character budget). [charge] is told the characters before anything is sent, so a reply lost to a timeout after Azure
 * made (and billed) the audio is still counted; [refund] gives them back only when Azure clearly refused the request (a 4xx answer).
 * Throws [AzureUnavailable] on any failure, and the caller falls back to the phone's own voice.
 */
class AzureTts(
    private val http: BytesTransport, private val creds: AzureCreds,
    private val allowed: (chars: Int) -> Boolean = { true }, private val charge: (chars: Int) -> Unit = {}, private val refund: (chars: Int) -> Unit = {},
) {
    fun synth(text: String, v: NeuralVoice, ratePct: Int, timeoutMs: Int = 15_000): ByteArray {
        val t = Tts.clean(text)
        if (t.isEmpty() || t.length > Tts.MAX_TEXT) throw AzureUnavailable("Nothing to say.")
        return send(Tts.ssml(t, v, ratePct), Tts.billable(t, v, ratePct), timeoutMs)
    }
    /** Several texts in one request, separated by long pauses (see [TtsBatch]). Counts as one request against the 20-a-minute limit. */
    fun synthBatch(texts: List<String>, v: NeuralVoice, timeoutMs: Int = 30_000): ByteArray {
        if (texts.isEmpty()) throw AzureUnavailable("Nothing to say.")
        return send(TtsBatch.ssml(texts, v), TtsBatch.billable(texts), timeoutMs)
    }
    private fun send(ssml: String, chars: Int, timeoutMs: Int): ByteArray {
        if (!creds.valid()) throw AzureUnavailable("Azure key or region missing.")
        if (!allowed(chars)) throw AzureUnavailable("Natural voice allowance for this month used up.")
        charge(chars)
        val reply = try {
            http.postBytes(Tts.url(creds), mapOf("Ocp-Apim-Subscription-Key" to creds.key, "Content-Type" to "application/ssml+xml",
                "X-Microsoft-OutputFormat" to Tts.FORMAT, "User-Agent" to "StrokeRecoveryHelper"), ssml.encodeToByteArray(), timeoutMs)
        } catch (e: NoConnection) { throw AzureUnavailable("No connection.") }   // may have been made and billed: no refund
        if (reply.status in 400..499) refund(chars)
        return when {
            reply.status in 200..299 && reply.bytes.size > 200 -> reply.bytes
            reply.status in 200..299 -> throw AzureUnavailable("Azure sent back no sound.")
            reply.status == 400 -> throw AzureUnavailable("Azure did not accept this voice or text.")
            reply.status == 401 || reply.status == 403 -> throw AzureUnavailable("Azure did not accept the key or region.")
            reply.status == 429 -> throw AzureUnavailable("Azure is busy or the free quota is reached. Try again later.")
            else -> throw AzureUnavailable("Azure error ${reply.status}.")
        }
    }
}
