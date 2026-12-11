package srh.core

import java.io.File
import kotlin.test.*

/**
 * Item-specific cues: a cue is offered only when the item has a sensible answer for it, and the answer never gives the word away.
 * Also writes the full audit (every item x every cue kind, before and after) to core/build/cue-audit.tsv.
 */
class ItemCuesTest {
    private val dir = File("../content")
    private val bank by lazy { Bank.default(emptyList(), File(dir, "pack/bank_ext.tsv").readText(), File(dir, "phrases.tsv").readText(), true) }
    private val lex by lazy { bank.lexicon() }
    private fun engine(id: String, lang: Lang) = SessionEngine(Classifier(lex), lex, listOf(id), Settings(lang, lang, lang), skipErrorless = setOf(id), spacing = emptyList())
    /** Every step the Hint button gives for one item, in order. */
    private fun ladder(id: String, lang: Lang): List<Pair<Cue, List<String>>> {
        val e = engine(id, lang); val out = mutableListOf<Pair<Cue, List<String>>>()
        while (true) { val p = e.current()!!; out += p.cue to p.lines; if (!e.canCue()) break; e.giveCue() }
        return out
    }

    @Test fun thursdayHasNoUseOrPlaceButComesAfterWednesday() {
        assertNull(ItemCues.get("thursday", CueKind.USE)); assertNull(ItemCues.get("thursday", CueKind.PLACE))
        val clue = ItemCues.get("thursday", CueKind.CLUE)!!
        assertEquals("order", clue.key); assertTrue("星期三" in clue.yue && "Wednesday" in clue.en, clue.en)
        assertEquals("一星期入面嘅一日", ItemCues.get("thursday", CueKind.GROUP)!!.yue)
        for (lang in Lang.values()) {
            val cues = ladder("thursday", lang).map { it.first }
            assertFalse(Cue.FEATURE_USE in cues || Cue.FEATURE_PLACE in cues, "$cues")
            assertTrue(Cue.FEATURE_CLUE in cues && Cue.SEMANTIC in cues, "$cues")
        }
        assertEquals(listOf("the day after Wednesday"), ladder("thursday", Lang.EN).first { it.first == Cue.FEATURE_CLUE }.second)
        assertEquals("Th…", ItemCues.firstSound("Thursday", Lang.EN)); assertEquals("星", ItemCues.firstSound("星期四", Lang.YUE)); assertEquals("b…", ItemCues.firstSound("杯", Lang.YUE, "bui1")); assertEquals("gw…", ItemCues.firstSound("瓜", Lang.YUE, "gwaa1"))
        // the self-cueing card asks only what can be answered: group, what comes before, first sound
        assertEquals(listOf(CueKind.GROUP, CueKind.CLUE, CueKind.FIRST_SOUND), ItemCues.selfQuestions("thursday").map { it.kind })
    }

    /**
     * Referee (Dec 2026): a one-character word's first-sound cue was its Jyutping onset ("b…"), which means nothing to most readers. On their
     * own the person now gets a common character that sounds the same, said and shown (杯: 好似「背」); with a carer the onset stays, for the carer.
     */
    @Test fun aOneCharacterWordGetsASoundAlikeWhenAlone() {
        assertEquals("好似「背」", ItemCues.firstSound("杯", Lang.YUE, "bui1", carerPresent = false))
        assertEquals("b…", ItemCues.firstSound("杯", Lang.YUE, "bui1", carerPresent = true))
        assertEquals("好似「住」", ItemCues.firstSound("豬", Lang.YUE, "zyu1", carerPresent = false))
        // no sound-alike: the onset, alone or not; longer words keep their first character
        assertEquals("l…", ItemCues.firstSound("靚", Lang.YUE, "leng3", carerPresent = false))
        // the exact homophone 畢 bat1 would say 筆 bat1 outright: the cue is 拔 bat6 (same onset and rhyme, another tone)
        assertEquals("好似「拔」", ItemCues.firstSound("筆", Lang.YUE, "bat1", carerPresent = false))
        assertEquals("星", ItemCues.firstSound("星期四", Lang.YUE, "sing1 kei4 sei3", carerPresent = false))
        assertTrue(ItemCues.isSoundAlikeCue("好似「背」")); assertFalse(ItemCues.isSoundAlikeCue("b…"))
        // the naming ladder: alone, the first-sound step is the sound-alike; together, the onset
        val id = bank.words.first { it.yue == "杯" }.id
        fun firstSoundStep(carer: Boolean): List<String> {
            val e = SessionEngine(Classifier(lex), lex, listOf(id), Settings(Lang.YUE, Lang.YUE, Lang.YUE), skipErrorless = setOf(id), spacing = emptyList(), carerPresent = carer)
            while (true) { val p = e.current()!!; if (p.cue == Cue.FIRST_SOUND || p.cue == Cue.FIRST_SYLLABLE) return p.lines; if (!e.canCue()) fail("no first-sound step"); e.giveCue() }
        }
        assertEquals(listOf("好似「背」"), firstSoundStep(false))
        assertEquals(listOf("b…"), firstSoundStep(true))
    }

    /**
     * Referee (Dec 2026): 106 of 202 sound-alikes were exact homophones (筆 bat1 -> 畢 bat1, 茶 caa4 -> 查 caa4); said aloud they give the answer,
     * so repeating one was logged as naming with light help. Every first-sound sound-alike now has the same onset and rhyme in ANOTHER tone,
     * never the target's own Jyutping and never a normal tone merger of it (the classifier would accept that as the word).
     */
    @Test fun noFirstSoundSoundAlikeIsAnExactHomophone() {
        val chars: Map<Char, String> = File(dir, "chars_jyutping.tsv").readLines().filter { it.length > 2 && it[1] == '\t' }.associate { it[0] to it.substring(2).trim() }
        var n = 0
        // every row of the table
        for (l in SoundAlikeData.ROWS.lines().filter { it.isNotBlank() }) {
            val (w, jp, a, ajp) = l.split('|')
            assertNotEquals(jp, ajp, "$w $jp: $a $ajp is an exact homophone")
            assertEquals(jp.dropLast(1), ajp.dropLast(1), "$w $jp: $a $ajp is not the same onset and rhyme")
            assertFalse(Jyutping.variantOf(Jyutping.parse(ajp)!!, Jyutping.parse(jp)!!, Rulings.PROVISIONAL.mergedTones), "$w $jp: $a $ajp is a normal tone merger")
            assertEquals(ajp, chars[a[0]], "$a should be read $ajp on its own")
            n++
        }
        assertTrue(n >= 170, "rows: $n")
        // and every first-sound step the person can be shown, alone, for every one-character word of the library
        for (b in bank.words.filter { it.yue.length == 1 && it.jyutping.isNotBlank() }) {
            val line = ItemCues.firstSound(b.yue, Lang.YUE, b.jyutping, carerPresent = false)
            if (!ItemCues.isSoundAlikeCue(line)) continue
            val ajp = ItemCues.soundAlikeJyutping(b.yue, b.jyutping)!!
            assertNotEquals(b.jyutping.split(' ').first(), ajp, "${b.yue} ${b.jyutping}: $line")
        }
    }

    /**
     * A try that follows a sound-alike cue is logged with "hint":"SOUND_ALIKE", and a tone slip after it is kept out of the tone share
     * (counted on its own) and out of the maps' clean tries: the cue's tone may simply have been copied.
     */
    @Test fun toneSlipAfterASoundAlikeIsLoggedAndCountedApart() {
        val id = bank.words.first { it.yue == "杯" }.id
        fun tryAt(carer: Boolean): Pair<Attempt, String> {
            val e = SessionEngine(Classifier(lex), lex, listOf(id), Settings(Lang.YUE, Lang.YUE, Lang.YUE), skipErrorless = setOf(id), spacing = emptyList(), carerPresent = carer, sessionId = "s$carer")
            while (e.current()!!.cue != Cue.FIRST_SYLLABLE) e.giveCue()
            e.record(Verdict.CLOSE, Result(ErrorClass.TONE_ERROR, Credit.NEAR, 1.0, needsConfirmation = false), jyutping = "bui3")
            return e.attempts.single() to e.drainLog().single()
        }
        val (alone, line) = tryAt(false)
        assertEquals(HINT_SOUND_ALIKE, alone.hint); assertTrue("\"hint\":\"SOUND_ALIKE\"" in line, line)
        val (withCarer, carerLine) = tryAt(true)   // the carer saw the onset (b…), not a sound-alike
        assertNull(withCarer.hint); assertFalse("\"hint\"" in carerLine, carerLine)
        // a try answered before the first-sound step: no marker
        val e = SessionEngine(Classifier(lex), lex, listOf(id), Settings(Lang.YUE, Lang.YUE, Lang.YUE), skipErrorless = setOf(id), spacing = emptyList())
        e.record(Verdict.CLOSE, Result(ErrorClass.TONE_ERROR, Credit.NEAR, 1.0, needsConfirmation = false)); assertNull(e.attempts.single().hint)
        val plainTone = e.drainLog().single()

        val r = srh.analytics.Analytics.build(listOf(line, carerLine, plainTone), srh.analytics.AnalyticsEnv(0L))
        val yue = r.errors.first { it.lang == Lang.YUE }
        assertEquals(1, yue.toneAfterSoundAlike)
        assertEquals(2, yue.rows.first { it.bucket == srh.analytics.ErrorBucket.TONE }.count, "only the two tone slips not after a sound-alike")
        assertEquals(2, yue.errors)
        val trials = srh.maps.Trials.read(listOf(line, plainTone))
        assertTrue(trials[0].soundAlike); assertFalse(trials[0].unaided); assertFalse(trials[1].soundAlike)
        // a carer relabel keeps the marker
        val over = "{\"type\":\"override\",\"session\":\"sfalse\",\"id\":1,\"at\":5,\"class\":\"TONE_ERROR\",\"credit\":\"NONE\"}"
        assertEquals(HINT_SOUND_ALIKE, srh.analytics.AttemptLog.parse(listOf(line, over)).single().hint)
    }

    /** Every sound-alike: the same syllable (its usual reading, chars_jyutping.tsv), not the word itself, never a one-character word of the library. */
    @Test fun everySoundAlikeSoundsRightAndIsNotATarget() {
        val chars: Map<Char, String> = File(dir, "chars_jyutping.tsv").readLines().filter { it.length > 2 && it[1] == '\t' }.associate { it[0] to it.substring(2).trim() }
        val targets = bank.items.filter { it.yue.length == 1 }.map { it.yue }.toSet()
        val one = bank.words.filter { it.yue.length == 1 && it.jyutping.isNotBlank() }
        var n = 0
        for (b in one) {
            val a = ItemCues.soundAlike(b.yue, b.jyutping) ?: continue
            n++
            assertEquals(1, a.length, a); assertNotEquals(b.yue, a)
            assertFalse(a in targets, "${b.yue}: $a is a word in the library")
            assertEquals(b.jyutping.trimEnd('1', '2', '3', '4', '5', '6'), chars[a[0]]!!.trimEnd('1', '2', '3', '4', '5', '6'), "${b.yue} ${b.jyutping}: $a reads ${chars[a[0]]}")
        }
        assertTrue(n >= 170, "one-character words with a sound-alike: $n of ${one.size}")
    }

    @Test fun anObjectHasEveryCue() {
        for (k in listOf(CueKind.GROUP, CueKind.USE, CueKind.PLACE, CueKind.CLUE, CueKind.CARRIER)) assertNotNull(ItemCues.get("cup", k), "$k")
        val cues = ladder("cup", Lang.YUE).map { it.first }
        assertEquals(listOf(Cue.NONE, Cue.SEMANTIC, Cue.FEATURE_USE, Cue.FEATURE_PLACE, Cue.FEATURE_CLUE, Cue.CARRIER_PHRASE, Cue.FIRST_SYLLABLE, Cue.WRITTEN_FORM, Cue.MODEL), cues)
        assertEquals(4, ItemCues.selfQuestions("cup").size)
    }

    @Test fun everyItemHasCheckedCuesAndALadderThatEndsInTheAnswer() {
        for (b in bank.words) {
            assertTrue(ItemCues.known(b.id), "no cue row for ${b.id}")
            for (lang in Lang.values()) {
                val steps = ladder(b.id, lang)
                val cues = steps.map { it.first }
                assertTrue((if (lang == Lang.YUE) Cue.FIRST_SYLLABLE else Cue.FIRST_SOUND) in cues, "${b.id} $lang $cues")
                assertEquals(listOf(Cue.WRITTEN_FORM, Cue.MODEL), cues.takeLast(2), "${b.id} $lang")
                // every step shows something (only the first, unprompted step is empty)
                steps.drop(1).forEach { (c, lines) -> assertTrue(lines.isNotEmpty() && lines.all { it.isNotBlank() }, "${b.id} $lang $c") }
                assertEquals(cues.size, cues.distinct().size)
                // the first-sound step never shows the whole word (one-character Cantonese words get the Jyutping onset)
                val first = steps.first { it.first == Cue.FIRST_SYLLABLE || it.first == Cue.FIRST_SOUND }.second.single()
                assertTrue(first != (if (lang == Lang.YUE) b.yue else Gloss.strip(b.english)), "${b.id} $lang: $first")
            }
            assertEquals(CueKind.FIRST_SOUND, ItemCues.selfQuestions(b.id).last().kind)
        }
        assertEquals(bank.words.size, ItemCues.ids.size)
    }

    @Test fun noCueGivesTheWordAway() {
        for (b in bank.words) {
            val yue = b.yue; val en = Gloss.strip(b.english).lowercase()
            val enRx = Regex("(?<![a-z])" + Regex.escape(en) + "(s|es|ing|ed|d)?(?![a-z])")
            for (c in ItemCues.of(b.id)) {
                assertFalse(yue in c.yue || yue in c.en, "${b.id} ${c.kind}: ${c.yue}")
                assertFalse(enRx.containsMatchIn(c.en.lowercase()) || enRx.containsMatchIn(c.yue.lowercase()), "${b.id} ${c.kind}: ${c.en}")
            }
        }
        // and the carrier sentence always leaves the gap for the word
        assertTrue(ItemCues.ids.all { id -> ItemCues.get(id, CueKind.CARRIER)?.let { "＿＿" in it.yue && "＿＿" in it.en } ?: true })
    }

    @Test fun selfCueKindsAreLogged() {
        val e = engine("thursday", Lang.YUE)
        e.selfCue("GROUP"); e.selfCue("CLUE:order"); e.record(Verdict.RIGHT, source = InputSource.SELF)
        val line = e.drainLog().single()
        assertTrue("\"selfCues\":2" in line && "\"selfCueKinds\":[\"GROUP\",\"CLUE:order\"]" in line, line)
    }

    /** The audit for the owner: every item x cue kind, whether it is shown, the answer (also as standard written Chinese) and what changed. */
    @Test fun writeAudit() {
        val old = Written.style
        val rows = mutableListOf(listOf("item", "word yue", "word en", "cue kind", "shown?", "answer yue", "answer yue (written Chinese)", "answer en", "before (yue / en)", "issue / fix"))
        fun swc(s: String) = Written.swc(s, person = true)
        val oldCard = listOf(CueKind.GROUP, CueKind.USE, CueKind.PLACE, CueKind.FIRST_SOUND)
        for (b in bank.words) {
            val f = srh.games.Facets.item(b.id)
            fun facet(lang: Lang) = srh.games.Facets.namingHints(b.id, lang)
            val oldGroup = TextBank.category(b.category, Lang.YUE) + " / " + TextBank.category(b.category, Lang.EN)
            val oldUse = (facet(Lang.YUE)?.use?.let { y -> y + " / " + facet(Lang.EN)?.use } ?: if (b.useYue.isNotEmpty()) b.useYue + " / " + b.useEn else "")
            val oldPlace = facet(Lang.YUE)?.place?.let { y -> y + " / " + facet(Lang.EN)?.place } ?: ""
            val oldCarrier = TextBank.ui(if (b.category == "food") "cue.carrier.food" else "cue.carrier.other", Lang.YUE) + " / " + TextBank.ui(if (b.category == "food") "cue.carrier.food" else "cue.carrier.other", Lang.EN)
            for (k in CueKind.values()) {
                val c = ItemCues.get(b.id, k)
                val before = when (k) { CueKind.GROUP -> oldGroup; CueKind.USE -> oldUse; CueKind.PLACE -> oldPlace; CueKind.CARRIER -> oldCarrier; CueKind.CLUE -> ""
                    CueKind.FIRST_SOUND -> b.yue.take(1) + " / " + Gloss.strip(b.english).take(1).uppercase() + "…" }
                val (shown, ay, ae) = when {
                    k == CueKind.FIRST_SOUND -> Triple(true, ItemCues.firstSound(b.yue, Lang.YUE, b.jyutping), ItemCues.firstSound(b.english, Lang.EN))
                    c != null -> Triple(true, c.yue, c.en)
                    else -> Triple(false, "", "")
                }
                val wasCard = k in oldCard
                val issue = when {
                    k == CueKind.FIRST_SOUND -> listOfNotNull("Cantonese: one-character word, opening sound in Jyutping instead of the whole word".takeIf { ay != before.substringBefore(" / ") }, "English: the first sound, not just the first letter".takeIf { ae != before.substringAfter(" / ") }).joinToString("; ").ifEmpty { "kept" }
                    !shown && (before.isNotEmpty() || wasCard) -> "suppressed: no sensible answer for this item" + (if (before.isNotEmpty()) " (was: $before)" else "") + (if (wasCard) "; question removed from the self-cueing card" else "")
                    !shown -> "none: no sensible answer"
                    k == CueKind.CLUE -> "added: item-specific clue (${c!!.key}); self-card question \"${ItemCues.question(k, c.key, Lang.EN)}\""
                    before.isEmpty() -> "added"
                    before.replace(" ", "").lowercase() == "$ay/$ae".replace(" ", "").lowercase() -> "kept"
                    k == CueKind.GROUP -> "rewritten: natural group words instead of the category label"
                    k == CueKind.CARRIER -> "rewritten: a sentence that fits this item"
                    else -> "rewritten: checked wording"
                } + (if (f != null && !f.yueOk && k in setOf(CueKind.USE, CueKind.PLACE) && before.isNotEmpty()) "; feature-set wording no longer used for naming" else "")
                rows += listOf(b.id, b.yue, Gloss.strip(b.english), k.name + (c?.key?.takeIf { it.isNotEmpty() }?.let { ":$it" } ?: ""), if (shown) "yes" else "no", ay, if (shown) swc(ay) else "", ae, before, issue)
            }
        }
        Written.style = old
        File("build").mkdirs()
        File("build/cue-audit.tsv").writeText(rows.joinToString("\n") { r -> r.joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') } } + "\n")
        assertEquals(bank.words.size * CueKind.values().size + 1, rows.size)
    }
}
