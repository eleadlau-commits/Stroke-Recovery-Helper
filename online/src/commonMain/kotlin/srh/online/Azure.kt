package srh.online

import srh.core.Lang
import srh.speech.*

/** Binary HTTP POST (the audio clip). Throws [NoConnection] when there is no network. */
interface BinaryTransport { fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): HttpReply }

/** The carer's own Azure Speech resource: key and region (for example "eastasia"). */
class AzureCreds(val key: String, region: String) {
    val region = region.trim().lowercase()
    /** Region names are letters and digits only; anything else could redirect the request, so it is refused. */
    fun valid() = key.isNotBlank() && Regex("[a-z0-9]{3,30}").matches(region)
}

/** Why Azure could not be used for one clip. The caller falls back to the offline check. */
class AzureUnavailable(val why: String) : Exception(why)

/**
 * Cloud recogniser: Azure AI Speech short-audio REST. Cantonese is zh-HK, English en-GB.
 * It only transcribes; whether the answer matches the target is decided by the same offline judge as before.
 * (Azure's pronunciation scoring is deliberately not used: it is not confirmed for zh-HK.)
 * [allowed] is asked before every call (monthly free-hours budget, switch); [used] is told the seconds sent and whether Azure answered.
 */
class AzureScorer(
    private val http: BinaryTransport, private val creds: AzureCreds,
    private val allowed: () -> Boolean = { true }, private val used: (seconds: Int, ok: Boolean) -> Unit = { _, _ -> },
    private val timeoutMs: Int = 15_000,
) : SpeechScorer {
    override fun recognise(pcm16kMono: ShortArray, lang: Lang, expected: List<String>): SpeechHypothesis {
        if (!creds.valid()) throw AzureUnavailable("Azure key or region missing.")
        if (!allowed()) throw AzureUnavailable("Azure budget for this month used up.")
        val secs = (pcm16kMono.size + 15_999) / 16_000
        val reply = try { http.post(url(creds, lang), mapOf("Ocp-Apim-Subscription-Key" to creds.key, "Content-Type" to "audio/wav; codecs=audio/pcm; samplerate=16000", "Accept" to "application/json"), wav(pcm16kMono), timeoutMs) }
        catch (e: NoConnection) { throw AzureUnavailable("No connection.") }
        used(secs, reply.status in 200..299)
        return when (reply.status) {
            in 200..299 -> parse(reply.body, lang) ?: throw AzureUnavailable("Unreadable reply.")
            401, 403 -> throw AzureUnavailable("Azure did not accept the key or region.")
            429 -> throw AzureUnavailable("Azure free quota reached.")
            else -> throw AzureUnavailable("Azure error ${reply.status}.")
        }
    }

    companion object {
        fun locale(l: Lang) = if (l == Lang.YUE) "zh-HK" else "en-GB"
        fun url(c: AzureCreds, l: Lang) = "https://${c.region}.stt.speech.microsoft.com/speech/recognition/conversation/cognitiveservices/v1?language=${locale(l)}&format=detailed&profanity=raw"

        /** Detailed format (only the best reading is kept: Azure's alternatives are not independent decoding passes, so they must not count as "passes that disagree"): RecognitionStatus plus NBest with Display/Lexical and Confidence. No match is an empty transcript, not an error. */
        fun parse(body: String, lang: Lang): SpeechHypothesis? {
            @Suppress("UNCHECKED_CAST") val m = Json.parse(body) as? Map<String, Any?> ?: return null
            val status = m.str("RecognitionStatus") ?: return null
            val lang2 = if (lang == Lang.YUE) "yue" else "en"
            if (status != "Success") return SpeechHypothesis("", nBest = listOf(""), language = lang2)
            val nb = (m["NBest"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
            val best = nb.firstNotNullOfOrNull { (it["Display"] as? String ?: it["Lexical"] as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } } ?: m.str("DisplayText")?.trim().orEmpty()
            if (best.isEmpty()) return SpeechHypothesis("", nBest = listOf(""), language = lang2)
            return SpeechHypothesis(best, confidence = (nb.firstOrNull()?.get("Confidence") as? Number)?.toDouble(), nBest = listOf(best), language = lang2)
        }

        /** 16 kHz mono 16-bit WAV. */
        fun wav(pcm: ShortArray): ByteArray {
            val n = pcm.size * 2; val out = ByteArray(44 + n); var p = 0
            fun s(t: String) { for (ch in t) out[p++] = ch.code.toByte() }
            fun le(v: Int, b: Int) { for (i in 0 until b) out[p++] = ((v shr (8 * i)) and 0xff).toByte() }
            s("RIFF"); le(36 + n, 4); s("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(16000, 4); le(32000, 4); le(2, 2); le(16, 2); s("data"); le(n, 4)
            for (v in pcm) le(v.toInt(), 2)
            return out
        }
    }
}

/**
 * Tries the cloud recogniser first (when there is one right now), and falls back to the offline engine on any failure.
 * With no offline engine the failure is passed on, and the screen falls back to self-rating.
 */
class FallbackScorer(private val online: () -> SpeechScorer?, private val offline: () -> SpeechScorer?, private val onFallback: (String) -> Unit = {}) : SpeechScorer {
    override fun recognise(pcm16kMono: ShortArray, lang: Lang, expected: List<String>): SpeechHypothesis {
        val on = online()
        if (on != null) try { return on.recognise(pcm16kMono, lang, expected) } catch (e: AzureUnavailable) { onFallback(e.why) } catch (e: NoConnection) { onFallback("No connection.") }
        val off = offline() ?: throw AzureUnavailable("No speech engine available.")
        return off.recognise(pcm16kMono, lang, expected)
    }
}
