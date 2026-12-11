package srh.online

import srh.core.*
import srh.speech.FakeSpeechScorer
import kotlin.test.*

class OnlineTest {
    private val on = OnlineConfig(true, Feature.values().toSet())
    private fun gw(llm: LlmClient?, cfg: OnlineConfig = on, audit: AuditSink = MemoryAudit(), names: List<String> = emptyList()) = Gateway(llm, { cfg }, audit, Redactor(names)) { 1_000_000L }

    @Test fun json_roundtrip_and_embedded() {
        val s = Json.write(mapOf("a" to "x\"y\nz", "b" to listOf(1, 2.5, true, null)))
        val m = Json.parse(s) as Map<*, *>
        assertEquals("x\"y\nz", m["a"]); assertEquals(listOf(1L, 2.5, true, null), m["b"])
        assertEquals("好", Json.firstObject("Sure: ```json\n{\"k\":\"好\",\"n\":{\"a\":1}}\n```")!!["k"])
        assertNull(Json.parse("{bad"))
    }

    @Test fun nothing_sent_when_off_or_no_key() {
        val llm = FakeLlm { Online.Ok("{}") }
        assertTrue(gw(llm, OnlineConfig()).ask(Feature.JUDGE, "s", listOf(LlmMessage("user", "x"))) is Online.Disabled)
        assertTrue(gw(llm, OnlineConfig(true, setOf(Feature.DESCRIBE))).ask(Feature.JUDGE, "s", listOf(LlmMessage("user", "x"))) is Online.Disabled)
        assertTrue(gw(null).ask(Feature.JUDGE, "s", listOf(LlmMessage("user", "x"))) is Online.Disabled)
        assertEquals(0, llm.calls.size)
    }

    @Test fun names_removed_audited_and_capped() {
        val llm = FakeLlm { Online.Ok("{}") }; val audit = MemoryAudit()
        val g = gw(llm, on.copy(monthlyCallCap = 2), audit, listOf("Mei"))
        g.ask(Feature.JUDGE, "s", listOf(LlmMessage("user", "mei likes tea")))
        assertEquals("the person likes tea", llm.calls[0].messages[0].text)
        assertEquals(1, audit.entries.size); assertEquals("claude-haiku-5-5", audit.entries[0].model)
        g.ask(Feature.JUDGE, "s", listOf(LlmMessage("user", "b")))
        assertTrue(g.ask(Feature.JUDGE, "s", listOf(LlmMessage("user", "c"))) is Online.Disabled)
        assertEquals(2, llm.calls.size)
        assertEquals("online_call", Json.firstObject(audit.entries[0].toJson())!!.str("type")); assertNotNull(AuditEntry.parse(audit.entries[0].toJson()))
    }

    @Test fun offline_is_reported_not_thrown() {
        val http = object : HttpTransport { override fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int): HttpReply = throw NoConnection("x") }
        assertTrue(ClaudeClient(http, "k").complete(LlmRequest("s", listOf(LlmMessage("user", "hi")), "claude-haiku-5-5")) === Online.Offline)
    }

    @Test fun claude_request_shape_and_reply_parse() {
        var seen: Triple<String, Map<String, String>, String>? = null
        val http = object : HttpTransport { override fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int): HttpReply { seen = Triple(url, headers, body); return HttpReply(200, """{"content":[{"type":"text","text":"hello"}],"stop_reason":"end_turn"}""") } }
        val r = ClaudeClient(http, "sk-test").complete(LlmRequest("sys", listOf(LlmMessage("user", "hi")), "claude-sonnet-5-5"))
        assertEquals("hello", (r as Online.Ok).value)
        assertEquals("https://api.anthropic.com/v1/messages", seen!!.first); assertEquals("sk-test", seen!!.second["x-api-key"]); assertEquals("2023-06-01", seen!!.second["anthropic-version"])
        val b = Json.firstObject(seen!!.third)!!; assertEquals("claude-sonnet-5-5", b.str("model")); assertEquals("sys", b.str("system")); assertFalse(b.containsKey("temperature"))
        val bad = ClaudeClient(object : HttpTransport { override fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int) = HttpReply(401, """{"error":{"message":"nope"}}""") }, "k")
        assertTrue(bad.complete(LlmRequest("s", emptyList(), "m")) is Online.Failed)
        val refused = ClaudeClient(object : HttpTransport { override fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int) = HttpReply(200, """{"content":[],"stop_reason":"refusal"}""") }, "k")
        assertTrue(refused.complete(LlmRequest("s", emptyList(), "m")) is Online.Failed)
    }

    @Test fun judge_parses_and_only_suggests_when_confident() {
        val llm = FakeLlm { Online.Ok("""```json
{"meaning":"SAME","confidence":0.9,"note":"Described a cup."}
```""") }
        val a = (SemanticJudge(gw(llm)).judge("cup 杯", "the thing for tea", Lang.EN) as Online.Ok).value
        assertEquals(Meaning.SAME, a.meaning); assertEquals(Credit.FULL, a.suggestion)
        assertNull(Advisory(Meaning.SAME, 0.4, "").suggestion); assertEquals(Credit.NEAR, Advisory(Meaning.CLOSE, 0.8, "").suggestion); assertNull(Advisory(Meaning.RELATED, 1.0, "").suggestion)
        assertTrue(SemanticJudge(gw(FakeLlm { Online.Ok("not json") })).judge("cup", "x", Lang.EN) is Online.Failed)
        assertTrue(llm.calls[0].messages[0].text.contains("<<<the thing for tea>>>"))
    }

    @Test fun judge_worth_asking_only_when_offline_gave_no_credit() {
        val j = SemanticJudge(gw(null))
        assertTrue(j.worthAsking(Result(ErrorClass.UNRESOLVED, Credit.NONE, 0.5)))
        assertFalse(j.worthAsking(Result(ErrorClass.CORRECT, Credit.FULL, 1.0)))
        assertFalse(j.worthAsking(Result(ErrorClass.PHONOLOGICAL, Credit.NONE, 0.7)))
    }

    @Test fun conversation_keeps_history_logs_meaning_and_survives_offline() {
        var n = 0
        val llm = FakeLlm { if (n++ == 1) Online.Offline else Online.Ok("""{"reply":"茶定咖啡？","gist":"wants a drink","meaning":2,"choices":["茶","咖啡"]}""") }
        val e = ConversationEngine(gw(llm), Scenarios.byId("cafe"), Lang.YUE, 1, "s1", { 5L })
        val t = (e.say("飲", "TYPED") as Online.Ok).value
        assertEquals(2, t.meaning); assertEquals(listOf("茶", "咖啡"), t.choices); assertEquals(1, e.turns)
        assertTrue(e.say("茶", "TYPED") === Online.Offline)
        assertEquals(1, e.turns)                         // offline turn is not counted and not kept
        assertEquals(4, llm.calls[1].messages.size)      // opening, user, partner, user
        val stats = TalkStats.read(e.drainLog()); assertEquals(1, stats.turns); assertEquals(2.0, stats.meanMeaning)
        assertTrue(e.system().contains("never say the person is wrong")); assertTrue(e.system().contains("Hong Kong"))
    }

    @Test fun describe_and_generate_and_summary() {
        val d = (DescribeEngine(gw(FakeLlm { Online.Ok("""{"score":2,"found":["drink","hot"],"prompt":"邊度飲？","feedback":"好呀"}""") })).score("tea", "hot drink", Lang.EN) as Online.Ok).value
        assertEquals(2, d.score); assertEquals(2, d.found.size)
        val g = (ContentGenerator(gw(FakeLlm { Online.Ok("""{"items":["我鍾意飲茶。","佢去街市。"]}""") })).make(DraftKind.SENTENCE, Lang.YUE, 1, listOf("cooking"), listOf("茶")) as Online.Ok).value
        assertEquals(2, g.size); assertTrue(g.none { it.approved })
        assertTrue(SummaryWriter(gw(FakeLlm { Online.Ok("A good week.") })).rewrite(listOf("This week: 3 sessions")) is Online.Ok)
    }

    @Test fun redactor_filters_contact_details_and_custom_words() {
        val r = Redactor(listOf("Mei"), listOf("Auntie Fong", "茶"))
        assertEquals("the person is at [address], [postcode].", r.clean("Mei is at 12 High Street, SW1A 1AA."))
        assertEquals("call [number] or [email]", r.clean("call +44 20 7946 0958 or a.b@mail.co.uk"))
        assertEquals("a personal word came", r.clean("auntie fong came"))
        assertEquals("[address]", r.clean("住喺彌敦道123號"))
        assertEquals("Week 2026-12-11: 20 of 30 named", r.clean("Week 2026-12-11: 20 of 30 named"))   // dates and counts are not phone numbers
        assertEquals("see [link]", r.clean("see https://example.com/x"))
    }

    @Test fun effort_rejected_is_retried_without_it_and_remembered() {
        val bodies = ArrayList<String>()
        val http = object : HttpTransport { override fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int): HttpReply { bodies += body
            return if (body.contains("output_config")) HttpReply(400, """{"error":{"message":"output_config.effort is not supported for this model"}}""") else HttpReply(200, """{"content":[{"type":"text","text":"OK"}]}""") } }
        val c = ClaudeClient(http, "k"); val req = LlmRequest("s", listOf(LlmMessage("user", "x")), "claude-haiku-5-5", 20)
        assertEquals("OK", (c.complete(req) as Online.Ok).value); assertEquals(2, bodies.size)
        assertEquals("OK", (c.complete(req) as Online.Ok).value); assertEquals(3, bodies.size)   // second call goes straight to no-effort
    }

    @Test fun conversation_estimates_never_enter_accuracy_figures() {
        val e = ConversationEngine(gw(FakeLlm { Online.Ok("""{"reply":"ok","gist":"g","meaning":3,"choices":[]}""") }), Scenarios.byId("cafe"), Lang.EN, 1, "s", { 5L })
        e.say("tea", "TYPED"); val lines = e.drainLog()
        assertTrue(lines.single().contains("\"estimate\":true"))
        assertTrue(srh.analytics.AttemptLog.parse(lines).isEmpty())
    }

    @Test fun sync_file_is_encrypted_authenticated_and_needs_the_passphrase() {
        val plain = "settings and words and names".toByteArray()
        val out = java.io.ByteArrayOutputStream(); SyncCrypto.encrypt("correct horse", plain, out); val file = out.toByteArray()
        assertTrue(SyncCrypto.isEncrypted(file)); assertFalse(String(file).contains("names"))
        assertContentEquals(plain, SyncCrypto.decrypt("correct horse", file.inputStream()))
        assertFailsWith<WrongPassphrase> { SyncCrypto.decrypt("correct hors3", file.inputStream()) }
        val tampered = file.copyOf().also { it[it.size - 3] = (it[it.size - 3].toInt() xor 1).toByte() }
        assertFailsWith<WrongPassphrase> { SyncCrypto.decrypt("correct horse", tampered.inputStream()) }
        assertFailsWith<IllegalArgumentException> { SyncCrypto.encrypt("1234", plain, java.io.ByteArrayOutputStream()) }
    }
}

class AzureTest {
    private class Fake(val reply: HttpReply?) : BinaryTransport {
        var url = ""; var headers = emptyMap<String, String>(); var size = 0
        override fun post(url: String, headers: Map<String, String>, body: ByteArray, timeoutMs: Int): HttpReply { this.url = url; this.headers = headers; size = body.size; return reply ?: throw NoConnection("x") }
    }
    private val ok = """{"RecognitionStatus":"Success","DisplayText":"蘋果。","NBest":[{"Confidence":0.91,"Lexical":"蘋果","Display":"蘋果。"},{"Confidence":0.4,"Display":"頻果"}]}"""
    private val pcm = ShortArray(24_000)

    @Test fun parses_cantonese_and_builds_request() {
        val f = Fake(HttpReply(200, ok)); var secs = 0
        val h = AzureScorer(f, AzureCreds("K", " EastAsia "), used = { s, _ -> secs = s }).recognise(pcm, Lang.YUE, emptyList())
        assertEquals("蘋果。", h.text); assertEquals(0.91, h.confidence); assertEquals(listOf("蘋果。"), h.nBest)
        assertTrue(f.url.startsWith("https://eastasia.stt.speech.microsoft.com/")); assertTrue("language=zh-HK" in f.url)
        assertEquals("K", f.headers["Ocp-Apim-Subscription-Key"]); assertEquals(44 + 48_000, f.size); assertEquals(2, secs)
        assertTrue("language=en-GB" in AzureScorer.url(AzureCreds("K", "eastasia"), Lang.EN))
    }

    @Test fun no_match_is_empty_text_and_bad_region_refused() {
        val h = AzureScorer(Fake(HttpReply(200, """{"RecognitionStatus":"NoMatch"}""")), AzureCreds("K", "eastasia")).recognise(pcm, Lang.EN, emptyList())
        assertEquals("", h.text)
        val f = Fake(HttpReply(200, ok))
        assertFailsWith<AzureUnavailable> { AzureScorer(f, AzureCreds("K", "evil.com/x#")).recognise(pcm, Lang.EN, emptyList()) }
        assertEquals("", f.url)
    }

    @Test fun errors_and_budget_become_fallback() {
        for (code in listOf(401, 429, 500)) assertFailsWith<AzureUnavailable> { AzureScorer(Fake(HttpReply(code, "")), AzureCreds("K", "eastasia")).recognise(pcm, Lang.YUE, emptyList()) }
        assertFailsWith<AzureUnavailable> { AzureScorer(Fake(null), AzureCreds("K", "eastasia")).recognise(pcm, Lang.YUE, emptyList()) }
        val f = Fake(HttpReply(200, ok))
        assertFailsWith<AzureUnavailable> { AzureScorer(f, AzureCreds("K", "eastasia"), allowed = { false }).recognise(pcm, Lang.YUE, emptyList()) }
        assertEquals("", f.url)
        val off = FakeSpeechScorer("offline word"); var why = ""
        val fb = FallbackScorer({ AzureScorer(Fake(null), AzureCreds("K", "eastasia")) }, { off }, { why = it })
        assertEquals("offline word", fb.recognise(pcm, Lang.EN, emptyList()).text); assertEquals("No connection.", why)
        assertFailsWith<AzureUnavailable> { FallbackScorer({ null }, { null }).recognise(pcm, Lang.EN, emptyList()) }
    }
}
