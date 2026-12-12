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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
    val hasKey: Boolean get() = key() != null
    fun keyHint(): String = key()?.takeLast(4)?.let { "…$it" } ?: ""
    fun saveKey(k: String) { val t = k.trim(); if (t.isNotEmpty()) prefs.edit().putString("key", encrypt(t)).apply() }
    fun clearKey() { prefs.edit().remove("key").apply() }
    /** Used by the "Forgot PIN" reset: removes both saved keys and switches every online feature off, so a reset can't open the paid features. */
    fun forgetKeysAndSwitchOff() { prefs.edit().remove("key").remove("az_key").putBoolean("enabled", false).putBoolean("az_on", false).putBoolean("tts_on", false).apply() }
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
    fun ready(f: Feature): Boolean = hasKey && config.allows(f) && callsThisMonth() < config.monthlyCallCap && connected()
    /** Why [ready] is false, in plain words for the carer (null when ready). */
    fun notReadyReason(f: Feature): String? = when {
        !hasKey -> "Add your Anthropic API key first."
        !config.enabled -> "Switch on Claude features first."
        f !in config.features -> "Switch on \"${f.title}\" first."
        callsThisMonth() >= config.monthlyCallCap -> "This month's limit of ${config.monthlyCallCap} calls has been reached."
        !connected() -> "The phone is offline."
        else -> null
    }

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
    val hasAzureKey: Boolean get() = azureKey() != null
    fun azureKeyHint(): String = azureKey()?.takeLast(4)?.let { "…$it" } ?: ""
    fun saveAzureKey(k: String) { val t = k.trim(); if (t.isNotEmpty()) prefs.edit().putString("az_key", encrypt(t)).apply() }
    fun clearAzureKey() { prefs.edit().remove("az_key").putBoolean("az_on", false).apply() }
    private fun azureKey(): String? = testAzureKey ?: prefs.getString("az_key", null)?.let { runCatching { decrypt(it) }.getOrNull() }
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

    // ---- Natural voices (Azure neural text-to-speech, same key). Only written text is sent; the sound is saved here and played offline after. ----
    var ttsOn: Boolean
        get() = prefs.getBoolean("tts_on", hasAzureKey)   // on by default once an Azure key is saved
        set(v) { prefs.edit().putBoolean("tts_on", v).apply() }
    fun ttsVoice(l: Lang): NeuralVoice = NeuralVoice.byId(prefs.getString("tts_voice_${l.name}", null))?.takeIf { it.lang == l } ?: NeuralVoice.default(l)
    fun setTtsVoice(v: NeuralVoice) { prefs.edit().putString("tts_voice_${v.lang.name}", v.id).apply() }
    /**
     * Speaking speed as a percentage (0, -10, -20, -30). Default a little slower than normal. Applied on the phone when playing
     * (pitch kept), not by Azure: the voices are made once at normal speed, so changing speed costs nothing and needs no new download.
     */
    var ttsRate: Int
        get() = prefs.getInt("tts_rate", -10).let { r -> if (r in Tts.RATES) r else -10 }
        set(v) { prefs.edit().putInt("tts_rate", if (v in Tts.RATES) v else -10).apply() }
    /** Stop at this many billable characters a month (Azure's free tier is 500,000), so nothing is ever billed. */
    var ttsBudget: Int
        get() = prefs.getInt("tts_budget", 450_000).coerceIn(10_000, Tts.FREE_CHARS)
        set(v) { prefs.edit().putInt("tts_budget", v.coerceIn(10_000, Tts.FREE_CHARS)).apply() }
    /** Azure's allowance resets by calendar month in UTC, so this counter does too. It counts this phone only: two phones on one key use it twice. */
    private fun utcMonth(): String = java.text.SimpleDateFormat("yyyyMM", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())
    fun ttsCharsThisMonth(): Int = if (prefs.getString("tts_month", "") == utcMonth()) prefs.getInt("tts_chars", 0) else 0
    private fun addTtsChars(n: Int) = synchronized(this) { val cur = ttsCharsThisMonth(); prefs.edit().putString("tts_month", utcMonth()).putInt("tts_chars", (cur + n).coerceAtLeast(0)).commit() }
    fun ttsCharsLeft(): Int = (ttsBudget - ttsCharsThisMonth()).coerceAtLeast(0)

    val voiceDir: File get() = File(app.filesDir, "voices").apply { mkdirs() }
    private fun voiceFile(text: String, l: Lang): File = File(voiceDir, Tts.cacheKey(ttsVoice(l), 0, text) + ".mp3")
    /** The saved natural voice for this text in the carer's chosen voice and speed, or null. Works offline. */
    fun cachedVoice(text: String, l: Lang): File? = voiceFile(text, l).takeIf { it.exists() && it.length() > 200 }
    fun voiceStorageBytes(): Long = voiceDir.listFiles()?.sumOf { it.length() } ?: 0L
    fun deleteVoices() { voiceDir.listFiles()?.forEach { it.delete() } }

    /**
     * Never sent: anything containing the names in the profile or one of the carer's own words (often family names).
     * The carer records those in their own voice instead.
     */
    fun mayVoiceOnline(text: String): Boolean {
        val t = text.lowercase().trim()
        // Profile names: a single Chinese character can be a whole name, so it blocks any text containing it. A single Latin letter cannot.
        val names = listOf(store.patientName, store.carerName).map { it.trim().lowercase() }.filter { it.length >= 2 || (it.length == 1 && it[0].code >= 0x3400) }
        // Carer's own words: blocked wherever they appear, except a one-character word (such as 水), which blocks only itself so it does not silence the whole library.
        val own = store.custom.flatMap { listOf(it.english, it.yue) }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return names.none { t.contains(it) } && own.none { if (it.length >= 2) t.contains(it) else t == it }
    }
    /** Carer switch: fetch a voice that is not downloaded yet when it is first played during practice (shows the online mark). Off by default: "Download voices" covers practice alone. */
    var ttsLive: Boolean
        get() = prefs.getBoolean("tts_live", true)
        set(v) { prefs.edit().putBoolean("tts_live", v).apply() }
    private val inFlight get() = Shared.inFlight
    /** True when a new natural voice can be fetched right now: switched on, key and region, phone online, allowance left. */
    fun canFetchVoice(): Boolean = ttsOn && ttsLive && azureCreds() != null && connected() && ttsCharsLeft() > 0

    private fun tts(): AzureTts? = azureCreds()?.let { cr -> AzureTts(UrlBytesTransport, cr, allowed = { n -> n <= ttsCharsLeft() }, charge = { n -> addTtsChars(n) }, refund = { n -> addTtsChars(-n) }) }

    /**
     * Fetches and saves the natural voice for [text]; returns the file, or null on any failure (the caller falls back to the phone voice).
     * Only one fetch per text at a time: a repeat tap while one is on its way returns null at once and is never sent (or billed) twice.
     */
    fun fetchVoice(text: String, l: Lang, timeoutMs: Int = 15_000): File? {
        if (!ttsOn || !mayVoiceOnline(text)) return null
        cachedVoice(text, l)?.let { return it }
        val t = tts() ?: return null
        val key = Tts.cacheKey(ttsVoice(l), 0, text)
        if (!inFlight.add(key)) {
            // Already being fetched (the session's pre-fetch, or the library download): wait for that one instead of giving up at once,
            // which used to send the play straight to the phone's voice.
            val until = System.currentTimeMillis() + timeoutMs
            while (key in inFlight && System.currentTimeMillis() < until) Thread.sleep(100)
            return cachedVoice(text, l)
        }
        try { return fetchNow(t, text, l, timeoutMs) } finally { inFlight.remove(key) }
    }
    private fun fetchNow(t: AzureTts, text: String, l: Lang, timeoutMs: Int): File? {
        return try {
            val bytes = t.synth(text, ttsVoice(l), 0, timeoutMs)
            val f = voiceFile(text, l); val tmp = File(f.path + ".part")
            tmp.writeBytes(bytes); if (!tmp.renameTo(f)) { tmp.delete(); return null }; f
        } catch (e: AzureUnavailable) { lastVoiceError = e.why; lastBusy = e.why.startsWith("Azure is busy"); null } catch (e: Exception) { lastVoiceError = e.message; lastBusy = false; null }
    }
    @Volatile var lastVoiceError: String? = null
    @Volatile private var lastBusy = false

    /** Carer's "Test voice": one short sample, not saved. Returns the audio file to play, or the reason it failed. */
    fun testVoice(l: Lang): Pair<File?, String> {
        val t = tts() ?: return null to "Add the Azure key and region first (above)."
        val sample = if (l == Lang.YUE) "你好，我哋一齊練習講嘢。" else "Hello. Let's practise some words together."
        return try {
            val f = File(app.cacheDir, "voice_test.mp3"); f.writeBytes(t.synth(sample, ttsVoice(l), 0)); f to "Azure answered. This is how the voice sounds."
        } catch (e: AzureUnavailable) { null to e.why }
    }

    /** Batch download: progress shared with the settings screen. Runs in the app's background until done, cancelled, or the allowance is used. */
    data class VoiceJob(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val failed: Int = 0, val waiting: Int = 0, val message: String? = null)
    // Download state lives at application level (companion): an activity recreated mid-download (rotation, language change) sees the same
    // job and cannot start a second one that would fetch, and bill, the same words twice.
    var voiceJob: VoiceJob
        get() = Shared.voiceJob
        private set(v) { Shared.voiceJob = v }
    private val jobScope get() = Shared.scope
    private var job: kotlinx.coroutines.Job?
        get() = Shared.job
        set(v) { Shared.job = v }
    private object Shared {
        var voiceJob by androidx.compose.runtime.mutableStateOf(VoiceJob())
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        @Volatile var job: kotlinx.coroutines.Job? = null
        val inFlight: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>())
    }

    /** How many of these texts still need downloading, per language, and whether they fit this month. */
    fun voicePlan(texts: Map<Lang, List<String>>): Pair<Int, Int> {
        var left = ttsCharsLeft(); var now = 0; var later = 0
        for ((l, list) in texts) {
            val (n, w) = Tts.plan(list.filter { mayVoiceOnline(it) }, ttsVoice(l), 0, { cachedVoice(it, l) != null }, left)
            now += n.size; later += w; left -= n.sumOf { Tts.billable(it, ttsVoice(l), 0) }
        }
        return now to later
    }

    @Synchronized fun startVoiceDownload(texts: Map<Lang, List<String>>) {
        if (job?.isActive == true) return
        voiceJob = VoiceJob(true, 0, 0, 0, 0)
        job = jobScope.launch {
            var left = ttsCharsLeft()
            val work = ArrayList<Pair<Lang, String>>(); var waiting = 0
            for ((l, list) in texts) {
                val (n, w) = Tts.plan(list.filter { mayVoiceOnline(it) }, ttsVoice(l), 0, { cachedVoice(it, l) != null }, left)
                work += n.map { l to it }; waiting += w; left -= n.sumOf { Tts.billable(it, ttsVoice(l), 0) }
            }
            voiceJob = VoiceJob(true, 0, work.size, 0, waiting)
            var done = 0; var failed = 0; var streak = 0
            // Cantonese first (the patient starts in Cantonese), ~25 words per request (the free tier allows 20 requests a minute).
            val batches = work.groupBy { it.first }.entries.sortedBy { if (it.key == Lang.YUE) 0 else 1 }
                .flatMap { (l, items) -> TtsBatch.groups(items.map { it.second }).map { l to it } }
            for ((l, group) in batches) {
                if (!isActive) break
                if (!connected()) { voiceJob = voiceJob.copy(running = false, message = "Stopped: the phone went offline. It carries on by itself next time on Wi-Fi; finished ones are kept."); return@launch }
                var r = fetchGroup(group, l); var tries = 0
                // On "busy" (429) wait a minute and try the same batch again.
                while (r < 0 && lastBusy && tries < 3 && isActive) { tries++; kotlinx.coroutines.delay(61_000); r = fetchGroup(group, l) }
                if (r < 0) {
                    // The batch could not be split cleanly (or failed): fetch these words one by one, at the same gentle pace.
                    for (t in group) { if (!isActive) break; kotlinx.coroutines.delay(PACE_MS); if (fetchVoice(t, l) != null) { done++; streak = 0 } else { failed++; streak++ }
                        voiceJob = voiceJob.copy(done = done, failed = failed)
                        if (streak >= 5) { voiceJob = voiceJob.copy(running = false, message = "Stopped after repeated errors: ${lastVoiceError ?: "Azure did not answer"}."); return@launch } }
                } else { done += r; failed += group.size - r; streak = 0 }
                voiceJob = voiceJob.copy(done = done, failed = failed)
                kotlinx.coroutines.delay(PACE_MS)   // 15 requests a minute: under the free tier's 20, leaving room for words played during practice
            }
            voiceJob = voiceJob.copy(running = false, message = if (waiting > 0) "Done for this month. $waiting more will fit after the free allowance resets on the 1st." else "Done. These voices now play without internet.")
        }
    }
    /**
     * One request for a whole group: the audio is decoded on the phone, split at the long pauses and cut into one file per word.
     * Returns how many were saved, or -1 if the request failed or the pieces did not match the words (the caller then goes word by word).
     */
    private fun fetchGroup(group: List<String>, l: Lang): Int {
        if (group.size == 1) return if (fetchVoice(group[0], l) != null) 1 else -1
        val t = tts() ?: return -1
        val bytes = try { t.synthBatch(group, ttsVoice(l)) } catch (e: AzureUnavailable) { lastVoiceError = e.why; lastBusy = e.why.startsWith("Azure is busy"); return -1 }
        lastBusy = false
        return try {
            val tmp = File(app.cacheDir, "voice_batch.mp3").apply { writeBytes(bytes) }
            val (pcm, rate) = Mp3Decode.decode(tmp) ?: return -1
            tmp.delete()
            val parts = TtsBatch.split(pcm, rate, group.size) ?: return -1
            val frames = Mp3.frames(bytes)
            var saved = 0
            group.forEachIndexed { i, text ->
                val piece = Mp3.cut(bytes, frames, parts[i].first, parts[i].second)
                if (piece.size > 200) { val f = voiceFile(text, l); val p = File(f.path + ".part"); p.writeBytes(piece); if (p.renameTo(f)) saved++ else p.delete() }
            }
            saved
        } catch (e: Exception) { lastVoiceError = e.message; -1 }
    }

    /** Downloads missing library voices in the background (app start, key saved, switch turned on), so practice uses natural voices without the carer having to tap Download. */
    fun autoDownload(texts: () -> Map<Lang, List<String>>) {
        if (job?.isActive == true || !ttsOn || azureCreds() == null || !connected() || ttsCharsLeft() <= 0) return
        if (ttsWifiOnly && metered()) return
        jobScope.launch { runCatching { val t = texts(); if (voicePlan(t).first > 0) startVoiceDownload(t) } }
    }
    /** Automatic downloads wait for Wi-Fi (or another unmetered network) unless the carer allows mobile data. */
    var ttsWifiOnly: Boolean
        get() = prefs.getBoolean("tts_wifi", true)
        set(v) { prefs.edit().putBoolean("tts_wifi", v).apply() }
    fun metered(): Boolean = (app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.isActiveNetworkMetered ?: true
    /** Playback speed for natural voices (1.0 = normal). */
    fun playbackSpeed(): Float = 1f + ttsRate / 100f
    fun cancelVoiceDownload() { job?.cancel(); voiceJob = voiceJob.copy(running = false, message = "Stopped. Finished voices are kept.") }

    // ---- sync passphrase: kept Keystore-encrypted on this phone (same protection as the API key), never in backups ----
    val hasSyncPass: Boolean get() = prefs.contains("syncpass")
    fun syncPass(): String? = prefs.getString("syncpass", null)?.let { runCatching { decrypt(it) }.getOrNull() }
    fun saveSyncPass(p: String) { if (p.isNotEmpty()) prefs.edit().putString("syncpass", encrypt(p)).apply() }
    fun clearSyncPass() { prefs.edit().remove("syncpass").apply() }

    companion object { private const val ALIAS = "srh_online_key"; const val PACE_MS = 4_000L
        /** Screenshot tests only (Robolectric has no Android Keystore): an Azure key held in memory, never saved or sent. Null in the app. */
        @Volatile internal var testAzureKey: String? = null
        /** Minutes a download of [clips] takes at the free tier's pace. */
        fun minutesFor(clips: Int): Int = (((clips + 24) / 25) * PACE_MS / 60_000L).toInt() + 1 }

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

object UrlBytesTransport : BytesTransport {
    override fun postBytes(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): BytesReply {
        try {
            val c = (URL(url).openConnection() as HttpURLConnection).apply { requestMethod = "POST"; connectTimeout = minOf(10_000, timeoutMs); readTimeout = timeoutMs; doOutput = true; setFixedLengthStreamingMode(body.size); headers.forEach { (k, v) -> setRequestProperty(k, v) } }
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            val bytes = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
            return BytesReply(code, bytes)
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
