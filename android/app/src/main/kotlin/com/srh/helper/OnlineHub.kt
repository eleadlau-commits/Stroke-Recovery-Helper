package com.srh.helper

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import srh.core.Lang
import srh.online.*
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The only place the Android app touches the network or the API key. Everything else goes through [gateway] (module `online`).
 * Settings and key live in their own preferences file, so the backup zip never contains the key.
 */
class OnlineHub(private val app: Context, private val store: Store) {
    private val prefs = app.getSharedPreferences("srh_online", Context.MODE_PRIVATE)
    private val auditFile = File(app.filesDir, "online_audit.jsonl")

    var config: OnlineConfig
        get() = OnlineConfig(
            enabled = prefs.getBoolean("enabled", false),
            features = (prefs.getString("features", "") ?: "").split(',').mapNotNull { id -> Feature.values().firstOrNull { it.id == id } }.toSet(),
            models = Feature.values().mapNotNull { f -> prefs.getString("model_${f.id}", null)?.let { n -> Model.values().firstOrNull { it.name == n }?.let { f to it } } }.toMap(),
            monthlyCallCap = prefs.getInt("cap", 600))
        set(v) { prefs.edit().putBoolean("enabled", v.enabled).putString("features", v.features.joinToString(",") { it.id }).putInt("cap", v.monthlyCallCap)
            .also { e -> Feature.values().forEach { f -> v.models[f]?.let { e.putString("model_${f.id}", it.name) } ?: e.remove("model_${f.id}") } }.apply() }

    /** Conversation difficulty 1 to 3 (see ConversationEngine). */
    var talkLevel: Int
        get() = prefs.getInt("talklevel", 1).coerceIn(1, 3)
        set(v) { prefs.edit().putInt("talklevel", v.coerceIn(1, 3)).apply() }

    /** Carer-approved generated practice sentences. Only these ever reach the patient's Read aloud list. */
    class Approved(val lang: Lang, val kind: String, val text: String)
    fun approved(): List<Approved> = ((Json.parse(prefs.getString("approved", "[]") ?: "[]") as? List<*>) ?: emptyList<Any>()).mapNotNull { (it as? Map<*, *>)?.let { m ->
        Approved(runCatching { Lang.valueOf(m["lang"] as String) }.getOrNull() ?: return@mapNotNull null, m["kind"] as? String ?: "SENTENCE", m["text"] as? String ?: return@mapNotNull null) } }
    fun setApproved(l: List<Approved>) { prefs.edit().putString("approved", Json.write(l.map { mapOf("lang" to it.lang.name, "kind" to it.kind, "text" to it.text) })).apply() }
    var interests: String
        get() = prefs.getString("interests", "") ?: ""
        set(v) { prefs.edit().putString("interests", v).apply() }

    // ---- API key, encrypted with a non-exportable Android Keystore key ----
    val hasKey: Boolean get() = prefs.contains("key")
    fun keyHint(): String = key()?.takeLast(4)?.let { "…$it" } ?: ""
    fun saveKey(k: String) { val t = k.trim(); if (t.isNotEmpty()) prefs.edit().putString("key", encrypt(t)).apply() }
    fun clearKey() { prefs.edit().remove("key").apply() }
    private fun key(): String? = prefs.getString("key", null)?.let { runCatching { decrypt(it) }.getOrNull() }

    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    private fun encrypt(s: String): String { val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secret()) }; return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP) }
    private fun decrypt(s: String): String { val b = Base64.decode(s, Base64.NO_WRAP); val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, b, 0, 12)) }; return String(c.doFinal(b, 12, b.size - 12)) }

    // ---- audit list: every call, what kind of text, how much ----
    private val sink = object : AuditSink {
        override fun record(e: AuditEntry) { auditFile.appendText(e.toJson() + "\n") }
        override fun thisMonthCount(nowMs: Long) = audit(10_000).count { (nowMs - it.at) < 30L * 24 * 3600 * 1000 }
    }
    fun audit(limit: Int = 50): List<AuditEntry> = if (auditFile.exists()) auditFile.readLines().mapNotNull { AuditEntry.parse(it) }.takeLast(limit).reversed() else emptyList()
    fun clearAudit() { auditFile.delete() }

    // ---- gateway ----
    fun gateway(): Gateway {
        val k = key()
        val llm = if (k != null) ClaudeClient(UrlTransport, k) else null
        return Gateway(llm, { config }, sink, Redactor(listOf(store.patientName, store.carerName), store.custom.flatMap { listOf(it.english, it.yue) }), { System.currentTimeMillis() })
    }

    fun connected(): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val n = cm.activeNetwork ?: return false
        return cm.getNetworkCapabilities(n)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }
    /** True when the patient should be offered this feature right now: switched on, key present, phone online. Never required for anything else. */
    fun ready(f: Feature): Boolean = hasKey && config.allows(f) && connected()

    /** Calls counted against the monthly limit (the same rolling 30 days the gateway uses), and the limit. Test calls count too. */
    fun callsThisMonth(): Int = sink.thisMonthCount(System.currentTimeMillis())

    /**
     * Carer's "Test" button: one tiny call with the model the carer chose for the first switched-on feature (Haiku if none), so it tests what will really be used.
     * Listed in the audit and counted like any other call. The client retries without the effort setting if a model rejects it, and a reply with no text
     * (a model that spent the few tokens thinking) still proves the key and connection work.
     */
    fun test(): Online<String> {
        val k = key() ?: return Online.Disabled("Add a key first.")
        val cfg = config
        val model = (Feature.values().firstOrNull { it in cfg.features }?.let { cfg.model(it) } ?: Model.HAIKU)
        val r = ClaudeClient(UrlTransport, k).complete(LlmRequest("Reply with the single word OK.", listOf(LlmMessage("user", "Connection test")), model.id, 256))
        val ok = r is Online.Ok || (r is Online.Failed && r.message == "Empty reply.")
        sink.record(AuditEntry(System.currentTimeMillis(), cfg.features.firstOrNull() ?: Feature.JUDGE, model.id, 40, "Connection test (no practice data)", if (ok) "ok" else "failed"))
        return if (ok) Online.Ok("OK") else r
    }

    // ---- Azure speech recognition (voice clips are sent to Microsoft when this is on; separate from the Claude features) ----
    var azureOn: Boolean
        get() = prefs.getBoolean("az_on", false)
        set(v) { prefs.edit().putBoolean("az_on", v).apply() }
    var azureRegion: String
        get() = prefs.getString("az_region", "") ?: ""
        set(v) { prefs.edit().putString("az_region", v.trim().lowercase()).apply() }
    val hasAzureKey: Boolean get() = prefs.contains("az_key")
    fun azureKeyHint(): String = azureKey()?.takeLast(4)?.let { "…$it" } ?: ""
    fun saveAzureKey(k: String) { val t = k.trim(); if (t.isNotEmpty()) prefs.edit().putString("az_key", encrypt(t)).apply() }
    fun clearAzureKey() { prefs.edit().remove("az_key").putBoolean("az_on", false).apply() }
    private fun azureKey(): String? = prefs.getString("az_key", null)?.let { runCatching { decrypt(it) }.getOrNull() }
    private fun azureCreds(): AzureCreds? = azureKey()?.let { AzureCreds(it, azureRegion) }?.takeIf { it.valid() }

    /** Free tier is 5 hours a month. Stop at this many minutes (carer-adjustable) so the free tier is never exceeded; the offline check takes over. */
    var azureBudgetMin: Int
        get() = prefs.getInt("az_budget", 270).coerceIn(10, 300)
        set(v) { prefs.edit().putInt("az_budget", v.coerceIn(10, 300)).apply() }
    private fun monthKey(): String = java.text.SimpleDateFormat("yyyyMM", java.util.Locale.US).format(java.util.Date())
    /** Seconds of audio sent to Azure this calendar month (Azure's free quota also resets by calendar month). */
    fun azureSecondsThisMonth(): Int = if (prefs.getString("az_month", "") == monthKey()) prefs.getInt("az_secs", 0) else 0
    private fun addAzureSeconds(sec: Int) { val m = monthKey(); val cur = azureSecondsThisMonth()
        prefs.edit().putString("az_month", m).putInt("az_secs", cur + sec).apply() }
    private val azureAudit = File(app.filesDir, "azure_audit.jsonl")
    /** Latest first: when, seconds of audio sent, and whether Azure answered. Never any text or audio. */
    fun azureCalls(limit: Int = 20): List<Triple<Long, Int, Boolean>> = if (azureAudit.exists()) azureAudit.readLines().takeLast(limit).reversed().mapNotNull { l -> (Json.firstObject(l))?.let { Triple((it["at"] as? Number)?.toLong() ?: 0L, it.int("seconds") ?: 0, it["ok"] == true) } } else emptyList()
    fun clearAzureCalls() { azureAudit.delete() }

    /** The recogniser for this moment, or null: off, no key/region, no connection, or this month's budget used up. */
    fun azureScorer(): srh.speech.SpeechScorer? {
        val creds = azureCreds() ?: return null
        if (!azureOn || !connected() || azureSecondsThisMonth() >= azureBudgetMin * 60) return null
        return AzureScorer(UrlBinaryTransport, creds, allowed = { azureSecondsThisMonth() < azureBudgetMin * 60 }, used = { sec, ok ->
            addAzureSeconds(sec)
            azureAudit.appendText(Json.write(linkedMapOf("type" to "azure_call", "at" to System.currentTimeMillis(), "seconds" to sec, "ok" to ok)) + "\n") })
    }

    /** Carer's "Test" for Azure: sends one second of silence (counts as 1 s of the free hours). Tells key/region problems apart from connection ones. */
    fun azureTest(): String {
        val creds = azureCreds() ?: return "Add the key and region first."
        return try { AzureScorer(UrlBinaryTransport, creds, used = { sec, ok -> addAzureSeconds(sec); azureAudit.appendText(Json.write(linkedMapOf("type" to "azure_call", "at" to System.currentTimeMillis(), "seconds" to sec, "ok" to ok, "test" to true)) + "\n") })
            .recognise(ShortArray(16000), Lang.YUE, emptyList()); "Connected. Azure accepted the key and region." } catch (e: AzureUnavailable) { e.why }
    }

    // ---- sync passphrase: kept Keystore-encrypted on this phone (same protection as the API key), never in backups ----
    val hasSyncPass: Boolean get() = prefs.contains("syncpass")
    fun syncPass(): String? = prefs.getString("syncpass", null)?.let { runCatching { decrypt(it) }.getOrNull() }
    fun saveSyncPass(p: String) { if (p.isNotEmpty()) prefs.edit().putString("syncpass", encrypt(p)).apply() }
    fun clearSyncPass() { prefs.edit().remove("syncpass").apply() }

    private companion object { const val ALIAS = "srh_online_key" }
}

object UrlBinaryTransport : BinaryTransport {
    override fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): HttpReply {
        try {
            val c = (URL(url).openConnection() as HttpURLConnection).apply { requestMethod = "POST"; connectTimeout = 10_000; readTimeout = timeoutMs; doOutput = true; setFixedLengthStreamingMode(body.size); headers.forEach { (k, v) -> setRequestProperty(k, v) } }
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return HttpReply(code, text)
        } catch (e: IOException) { throw NoConnection(e.message ?: "offline") }
    }
}

object UrlTransport : HttpTransport {
    override fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int): HttpReply {
        try {
            val c = (URL(url).openConnection() as HttpURLConnection).apply { requestMethod = "POST"; connectTimeout = 10_000; readTimeout = timeoutMs; doOutput = true; headers.forEach { (k, v) -> setRequestProperty(k, v) } }
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return HttpReply(code, text)
        } catch (e: IOException) { throw NoConnection(e.message ?: "offline") }
    }
}
