package srh.online

import srh.core.Lang
import kotlin.test.*

class TtsTest {
    private val creds = AzureCreds("k".repeat(32), "eastasia")
    private class Fake(val status: Int, val bytes: ByteArray = ByteArray(1000)) : BytesTransport {
        val sent = mutableListOf<Pair<String, String>>(); var headers: Map<String, String> = emptyMap()
        override fun postBytes(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): BytesReply { sent += url to body.decodeToString(); this.headers = headers; return BytesReply(status, bytes) }
    }

    @Test fun ssml_escapes_and_sets_voice_and_speed() {
        val s = Tts.ssml("  fish & <chips>  ", NeuralVoice.EN_SONIA, -20)
        assertEquals("<speak version='1.0' xml:lang='en-GB'><voice name='en-GB-SoniaNeural'><prosody rate='-20%'>fish &amp; &lt;chips&gt;</prosody></voice></speak>", s)
        assertTrue(Tts.ssml("蘋果", NeuralVoice.YUE_HIUMAAN, 0).contains("xml:lang='zh-HK'><voice name='zh-HK-HiuMaanNeural'>蘋果</voice>"))
    }

    @Test fun billable_counts_chinese_twice_and_prosody_markup() {
        assertEquals(4 + 2, Tts.billable("蘋果", NeuralVoice.YUE_HIUMAAN, 0))
        assertEquals(5 + 2, Tts.billable("apple", NeuralVoice.EN_SONIA, 0))
        assertTrue(Tts.billable("apple", NeuralVoice.EN_SONIA, -10) > 30)
    }

    @Test fun cache_key_is_stable_and_distinct() {
        val a = Tts.cacheKey(NeuralVoice.YUE_HIUMAAN, -10, "蘋果")
        assertEquals(a, Tts.cacheKey(NeuralVoice.YUE_HIUMAAN, -10, " 蘋果 "))
        assertNotEquals(a, Tts.cacheKey(NeuralVoice.YUE_WANLUNG, -10, "蘋果"))
        assertNotEquals(a, Tts.cacheKey(NeuralVoice.YUE_HIUMAAN, 0, "蘋果"))
        assertNotEquals(a, Tts.cacheKey(NeuralVoice.YUE_HIUMAAN, -10, "橙"))
        assertTrue(Regex("[a-z0-9_]+").matches(a))
    }

    @Test fun plan_skips_cached_and_respects_allowance() {
        val (now, later) = Tts.plan(listOf("apple", "apple", "pear", "", "banana", "grapes"), NeuralVoice.EN_SONIA, 0, { it == "pear" }, 15)
        assertEquals(listOf("apple", "banana"), now)   // 7 + 8 = 15; grapes (8) waits
        assertEquals(1, later)
    }

    @Test fun synth_sends_ssml_and_counts_chars() {
        val f = Fake(200); var counted = 0
        val out = AzureTts(f, creds, charge = { counted += it }, refund = { counted -= it }).synth("橙", NeuralVoice.YUE_WANLUNG, 0)
        assertEquals(1000, out.size)
        assertEquals("https://eastasia.tts.speech.microsoft.com/cognitiveservices/v1", f.sent[0].first)
        assertEquals(Tts.FORMAT, f.headers["X-Microsoft-OutputFormat"]); assertEquals("application/ssml+xml", f.headers["Content-Type"])
        assertEquals(4, counted)
    }

    @Test fun synth_failures_become_unavailable_and_nothing_sent_over_budget() {
        assertEquals("Azure did not accept the key or region.", assertFailsWith<AzureUnavailable> { AzureTts(Fake(401), creds).synth("a", NeuralVoice.EN_RYAN, 0) }.why)
        assertFailsWith<AzureUnavailable> { AzureTts(Fake(200, ByteArray(10)), creds).synth("a", NeuralVoice.EN_RYAN, 0) }
        val f = Fake(200)
        assertFailsWith<AzureUnavailable> { AzureTts(f, creds, allowed = { false }).synth("a", NeuralVoice.EN_RYAN, 0) }
        assertEquals(0, f.sent.size)
        val off = object : BytesTransport { override fun postBytes(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): BytesReply = throw NoConnection("x") }
        assertEquals("No connection.", assertFailsWith<AzureUnavailable> { AzureTts(off, creds).synth("a", NeuralVoice.EN_RYAN, 0) }.why)
    }

    @Test fun chars_counted_before_send_refunded_only_on_4xx() {
        var n = 0
        fun run(t: BytesTransport) = runCatching { AzureTts(t, creds, charge = { n += it }, refund = { n -= it }).synth("ab", NeuralVoice.EN_RYAN, 0) }
        run(Fake(401)); assertEquals(0, n)
        run(Fake(429)); assertEquals(0, n)
        run(Fake(500)); assertEquals(4, n)
        run(object : BytesTransport { override fun postBytes(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): BytesReply = throw NoConnection("timeout") }); assertEquals(8, n)
    }

    @Test fun voices_per_language() {
        assertEquals(Lang.YUE, NeuralVoice.default(Lang.YUE).lang)
        assertTrue(NeuralVoice.forLang(Lang.EN).all { it.id.startsWith("en-GB-") })
        assertTrue(NeuralVoice.forLang(Lang.YUE).all { it.id.startsWith("zh-HK-") })
    }
}
