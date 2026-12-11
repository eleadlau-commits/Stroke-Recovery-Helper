package srh.online

/** Outcome of anything that needs the network. The app never blocks on it: every caller has an offline path. */
sealed class Online<out T> {
    class Ok<T>(val value: T) : Online<T>()
    /** Feature switched off, no key, or over the monthly cap: nothing was sent. */
    class Disabled(val why: String) : Online<Nothing>()
    /** No connection: nothing was received. */
    object Offline : Online<Nothing>()
    class Failed(val message: String) : Online<Nothing>()
    fun orNull(): T? = (this as? Ok)?.value
    fun <R> map(f: (T) -> R): Online<R> = when (this) { is Ok -> Ok(f(value)); is Disabled -> this; Offline -> Offline; is Failed -> this }
}

class LlmMessage(val role: String, val text: String)
class LlmRequest(val system: String, val messages: List<LlmMessage>, val model: String, val maxTokens: Int = 600)

/** One call to a language model. Blocking: call it off the main thread. */
interface LlmClient { fun complete(req: LlmRequest): Online<String> }

class HttpReply(val status: Int, val body: String)
/** Platform HTTP. Throws java.io.IOException-like errors as [NoConnection]. */
class NoConnection(msg: String) : Exception(msg)
interface HttpTransport { fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int): HttpReply }

/** Anthropic Messages API over a plain HTTPS POST (no SDK, so the Android app stays small and the transport can be faked). */
class ClaudeClient(private val http: HttpTransport, private val apiKey: String, private val baseUrl: String = "https://api.anthropic.com", private val timeoutMs: Int = 30_000) : LlmClient {
    /** Models that reject the effort setting are remembered, so only the first call to each pays for the retry. */
    private val noEffort = HashSet<String>()

    override fun complete(req: LlmRequest): Online<String> {
        val first = send(req, req.model !in noEffort)
        // Not every model accepts output_config.effort. Retry once without it, so a model choice never makes a call (or the Test button) fail for that reason alone.
        if (first.status == 400 && req.model !in noEffort && Regex("effort|output_config", RegexOption.IGNORE_CASE).containsMatchIn(first.body)) { noEffort += req.model; return read(send(req, false)) }
        return read(first)
    }

    private fun send(req: LlmRequest, effort: Boolean): HttpReply {
        val body = Json.write(linkedMapOf<String, Any?>(
            "model" to req.model, "max_tokens" to req.maxTokens, "system" to req.system).also {
            // Low effort: these are short, latency-sensitive exchanges with a person who is waiting.
            if (effort) it["output_config"] = mapOf("effort" to "low")
            it["messages"] = req.messages.map { m -> mapOf("role" to m.role, "content" to m.text) } })
        return try {
            http.post("$baseUrl/v1/messages", mapOf("x-api-key" to apiKey, "anthropic-version" to "2023-06-01", "content-type" to "application/json"), body, timeoutMs)
        } catch (e: NoConnection) { HttpReply(-1, "") }
    }

    private fun read(reply: HttpReply): Online<String> {
        if (reply.status == -1) return Online.Offline
        val json = Json.parse(reply.body) as? Map<*, *>
        @Suppress("UNCHECKED_CAST") val m = json as? Map<String, Any?>
        if (reply.status !in 200..299 || m == null) {
            val msg = m?.obj("error")?.str("message") ?: "HTTP ${reply.status}"
            return Online.Failed(when (reply.status) { 401 -> "The API key was not accepted."; 429 -> "Too many requests or the account is out of credit. $msg"; else -> msg })
        }
        if (m.str("stop_reason") == "refusal") return Online.Failed("The model declined this request.")
        val text = (m["content"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.takeIf { b -> b["type"] == "text" }?.get("text") as? String }?.joinToString("") 
        return if (text.isNullOrBlank()) Online.Failed("Empty reply.") else Online.Ok(text)
    }
}

/** Scripted client for tests and for the carer's "try it without a key" demo. */
class FakeLlm(private val script: (LlmRequest) -> Online<String>) : LlmClient {
    val calls = ArrayList<LlmRequest>()
    override fun complete(req: LlmRequest): Online<String> { calls += req; return script(req) }
}
