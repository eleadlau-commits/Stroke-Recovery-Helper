package srh.online

/** Everything that can leave the phone, with the plain-language statement the carer sees before switching it on. */
enum class Feature(val id: String, val title: String, val leaves: String, val defaultModel: Model) {
    CONVERSATION("conversation", "Conversation and role-play", "Everything the person says or types in the conversation, and the partner's replies, is sent to Anthropic's Claude. Names in the profile, phone numbers, e-mails and addresses are filtered out first, but a relative's name typed in a sentence can get through. Photos and voice recordings are never sent to Claude.", Model.SONNET),
    DESCRIBE("describe", "Picture description scored on meaning", "The name of the picture (for example \"apple\") and what the person said about it. The picture itself is not sent.", Model.HAIKU),
    JUDGE("judge", "Second opinion on unclear answers", "The target word and the answer the phone heard or the carer typed, only when the offline check cannot decide. It only adds a note; the offline result stays.", Model.HAIKU),
    GENERATE("generate", "Fresh sentences and questions", "The person's level, interests the carer typed, and a few practised words. Nothing the person said. Every item waits for carer approval.", Model.SONNET),
    SUMMARY("summary", "Plain-language progress summary", "The weekly figures and word lists already shown on the Progress page. Words you added yourself (for example family names) are replaced by \"a personal word\" first, but check the lines before you share them. No recordings or answers.", Model.HAIKU),
}

enum class Model(val id: String, val label: String, val short: String) {
    HAIKU("claude-haiku-5-5", "Haiku 5.5 (fast, cheapest)", "Haiku"), SONNET("claude-sonnet-5-5", "Sonnet 5.5 (best balance)", "Sonnet"), OPUS("claude-opus-5-5", "Opus 5.5 (most capable)", "Opus")
}

/** Carer-controlled switches. Everything is off until the carer turns it on and adds a key. */
data class OnlineConfig(
    val enabled: Boolean = false,
    val features: Set<Feature> = emptySet(),
    val models: Map<Feature, Model> = emptyMap(),
    /** Stops runaway spend: calls per calendar month across all features. */
    val monthlyCallCap: Int = 600,
) {
    fun model(f: Feature) = (models[f] ?: f.defaultModel)
    fun allows(f: Feature) = enabled && f in features
}

/** One line in the "what was sent" list the carer can open. */
class AuditEntry(val at: Long, val feature: Feature, val model: String, val chars: Int, val preview: String, val outcome: String) {
    fun toJson() = Json.write(linkedMapOf("type" to "online_call", "at" to at, "feature" to feature.id, "model" to model, "chars" to chars, "preview" to preview, "outcome" to outcome))
    companion object {
        fun parse(line: String): AuditEntry? { val m = Json.firstObject(line) ?: return null
            if (m.str("type") != "online_call") return null
            val f = Feature.values().firstOrNull { it.id == m.str("feature") } ?: return null
            return AuditEntry((m["at"] as? Number)?.toLong() ?: 0L, f, m.str("model") ?: "", m.int("chars") ?: 0, m.str("preview") ?: "", m.str("outcome") ?: "") }
    }
}

interface AuditSink { fun record(e: AuditEntry); fun thisMonthCount(nowMs: Long): Int }
class MemoryAudit : AuditSink {
    val entries = ArrayList<AuditEntry>()
    override fun record(e: AuditEntry) { entries += e }
    override fun thisMonthCount(nowMs: Long) = entries.count { monthOf(it.at) == monthOf(nowMs) }
}
/** Days since epoch / 30: close enough for a spending cap, and needs no calendar library in common code. */
internal fun monthOf(ms: Long) = ms / (30L * 24 * 3600 * 1000)

/**
 * Best-effort removal of personal details before anything is sent. It removes: names the carer entered in the profile, the carer's own custom words
 * ([terms], for example family names), e-mail addresses, web links, phone numbers, UK postcodes and street-style addresses (English and Hong Kong Chinese).
 * It is a filter, not a guarantee: a relative's name or an address the patient types in an unusual form can still get through, and the wording shown to the carer says so.
 */
class Redactor(private val names: List<String>, private val terms: List<String> = emptyList()) {
    fun clean(s: String): String {
        var out = s
        for (n in names.map { it.trim() }.filter { it.length >= 2 }) out = Regex("(?i)" + Regex.escape(n)).replace(out, "the person")
        for (t in terms.map { it.trim() }.filter { it.length >= 2 }.distinct().sortedByDescending { it.length }) out = Regex("(?i)" + Regex.escape(t)).replace(out, "a personal word")
        out = EMAIL.replace(out, "[email]"); out = URL.replace(out, "[link]")
        out = POSTCODE.replace(out, "[postcode]"); out = STREET.replace(out, "[address]"); out = HK_ADDRESS.replace(out, "[address]")
        out = PHONE.replace(out) { m -> if (m.value.count { it.isDigit() } >= 7 && !DATE.matches(m.value.trim())) "[number]" else m.value }
        return out
    }
    private companion object {
        val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
        val URL = Regex("(?:https?://|www\\.)\\S+")
        val PHONE = Regex("\\+?\\d[\\d \\-().]{5,}\\d")
        val DATE = Regex("\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[/.]\\d{1,2}[/.]\\d{2,4}")
        val POSTCODE = Regex("\\b[A-Za-z]{1,2}\\d[A-Za-z\\d]?\\s*\\d[A-Za-z]{2}\\b")
        val STREET = Regex("\\b\\d{1,5}[A-Za-z]?\\s+(?:[A-Z][A-Za-z']*\\s+){0,3}(?:[Ss]treet|[Ss]t|[Rr]oad|[Rr]d|[Aa]venue|[Aa]ve|[Ll]ane|[Cc]lose|[Dd]rive|[Cc]ourt|[Gg]ardens|[Tt]errace|[Pp]lace|[Cc]rescent|[Ss]quare|[Gg]rove)\\b")
        val HK_ADDRESS = Regex("[\u4e00-\u9fff]{1,12}(?:道|街|路|里|邨|村|苑|大廈|花園)[\u4e00-\u9fff\\d]{0,12}(?:號|樓|室|座)")
    }
}

/**
 * The single door to the network. Every online feature calls through here, so the rules live in one place:
 * off unless enabled, no key means nothing is sent, personal details are filtered out, a monthly cap, and every call is written to the audit list.
 * The offline app never depends on it: callers get [Online.Disabled] or [Online.Offline] and carry on.
 */
class Gateway(
    private val llm: LlmClient?, private val config: () -> OnlineConfig, private val audit: AuditSink,
    private val redactor: Redactor = Redactor(emptyList()), private val now: () -> Long,
) {
    fun available(f: Feature) = llm != null && config().allows(f)

    fun ask(f: Feature, system: String, messages: List<LlmMessage>, maxTokens: Int = 600): Online<String> {
        val cfg = config()
        if (llm == null) return Online.Disabled("No API key has been added.")
        if (!cfg.allows(f)) return Online.Disabled("${f.title} is switched off.")
        val t = now()
        if (audit.thisMonthCount(t) >= cfg.monthlyCallCap) return Online.Disabled("The monthly limit of ${cfg.monthlyCallCap} online calls has been reached.")
        val clean = messages.map { LlmMessage(it.role, redactor.clean(it.text)) }
        val model = cfg.model(f).id
        val chars = system.length + clean.sumOf { it.text.length }
        val r = llm.complete(LlmRequest(system, clean, model, maxTokens))
        audit.record(AuditEntry(t, f, model, chars, clean.lastOrNull()?.text?.take(80).orEmpty(), when (r) { is Online.Ok -> "ok"; is Online.Offline -> "offline"; is Online.Failed -> "failed: " + r.message.take(60); is Online.Disabled -> "disabled" }))
        return r
    }
}
