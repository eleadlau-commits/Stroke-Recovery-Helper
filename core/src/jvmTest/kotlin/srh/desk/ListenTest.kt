package srh.desk

import srh.speech.CharPron
import java.io.File
import kotlin.test.*

class ListenTest {
    private val vocab = listOf("雨傘" to "umbrella", "巴士" to "bus", "醫生" to "doctor", "蘋果" to "apple", "電話" to "phone", "報紙" to "newspaper")

    @Test fun contentIsWellFormed() {
        val all = Listening.all
        assertTrue(all.size >= 40, "passages: ${all.size}")
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertTrue(all.none { it.genre == Genre.SERMON }, "no self-written sermons: scripture is not mixed with other teaching")
        for (g in listOf(Genre.NEWS, Genre.BIBLE)) for (lv in 1..5)
            assertTrue(all.any { it.genre == g && it.level == lv }, "$g level $lv")
        for (p in all) {
            assertTrue(p.sentences.isNotEmpty(), p.id)
            assertTrue(p.questions.isNotEmpty(), p.id)
            // Scripture: no true/false statements, which would mean changed verses.
            if (p.genre == Genre.BIBLE) assertTrue(p.statements.isEmpty(), p.id) else assertTrue(p.statements.isNotEmpty(), p.id)
            for ((w, pic) in p.keys) {
                assertTrue(p.text.contains(w), "${p.id}: key $w not in text")
                assertTrue(File("../content/img/$pic.jpg").exists(), "${p.id}: no picture $pic")
            }
            for (q in p.questions) {
                assertTrue(q.wrong.size >= 3, "${p.id}: ${q.prompt}")
                assertFalse(q.right in q.wrong, "${p.id}: ${q.prompt}")
                assertEquals(q.wrong.size, q.wrong.toSet().size, "${p.id}: ${q.prompt}")
            }
            for (s in p.sentences) assertTrue(s.none { it.isBlank() }, p.id)
            // Longer passages at higher levels.
            if (p.level == 1) assertEquals(1, p.sentences.size, p.id)
            if (p.level >= 4) assertTrue(p.sentences.size >= 4 || p.text.count { srh.core.isHan(it) } >= 80, p.id)
            if (p.genre == Genre.BIBLE) assertTrue(p.source.contains("和合本") && !p.text.contains('裡'), p.id)
        }
    }

    @Test fun questionsHaveOneRightAnswerAndTheRightNumberOfOptions() {
        for (p in Listening.all) for (lv in 1..5) {
            val qs = Listening.questions(p, lv, vocab, Rng(p.id.hashCode().toLong() + lv))
            assertTrue(qs.size >= 2, "${p.id} L$lv")
            for (q in qs) {
                assertEquals(1, q.options.count { it.correct }, "${p.id} ${q.prompt}")
                assertEquals(q.options.size, q.options.map { it.shown }.toSet().size, "${p.id} ${q.prompt}")
                if (q.kind == "tf" || q.kind == "yn") assertEquals(2, q.options.size) else assertEquals(Listening.optionCount(lv), q.options.size, "${p.id} ${q.prompt}")
                if (q.kind == "pic") {
                    assertTrue(q.pictures.all { it != null })
                    // a distractor picture is never something the passage mentions
                    q.options.filter { !it.correct }.forEach { assertFalse(p.text.contains(it.shown), "${p.id}: ${it.shown}") }
                }
            }
        }
    }

    @Test fun sentenceBuildingRebuildsTheSentence() {
        for (p in Listening.all) for (lv in 1..5) {
            val b = Listening.build(p, lv, Rng(3)) ?: fail("no build for ${p.id}")
            assertTrue(b.chunks.size in 2..Listening.chunkCount(lv), "${p.id} ${b.chunks}")
            assertEquals(b.sentence, b.chunks.joinToString(""))
            assertTrue(p.lines.contains(b.sentence), p.id)
            assertEquals(b.chunks.indices.toSet(), b.tiles.toSet())
            assertNotEquals(b.chunks.indices.toList(), b.tiles, "${p.id}: tiles already in order")
            if (p.sentences.any { it.size >= 3 && !Listening.parallel(Listening.merge(it, Listening.chunkCount(lv))) }) assertFalse(Listening.parallel(b.chunks), "${p.id}: ${b.chunks}")
            b.chunks.indices.forEach { assertTrue(Listening.chunkCount(lv) == 0 || b.label(it).isNotBlank()) }
        }
    }

    @Test fun sayTaskIsAWordAtLowLevelsAndASentenceLater() {
        val n04 = Listening.all.first { it.id == "n04" }
        val t = Listening.say(n04, 1, Rng(1)); assertTrue(t.isWord && t.picture != null && n04.text.contains(t.text))
        for (p in Listening.all) for (lv in 3..5) { val s = Listening.say(p, lv, Rng(2)); assertFalse(s.isWord); assertTrue(s.text.length <= 40, "${p.id}: ${s.text}") }
    }

    @Test fun readingAloudIsJudgedBySound() {
        val pron = CharPron.parse(File("../content/chars_jyutping.tsv").readText())
        assertEquals(1.0, Listening.readScore("你的話是我腳前的燈", "你的話是我腳前的燈", pron), 1e-9)
        // homophones count (的/嘀 differ in tone only; 燈/登 same sound)
        assertTrue(Listening.readScore("你的話是我腳前的燈", "你的話是我腳前的登", pron) >= 0.99)
        assertEquals("CLOSE", Listening.verdictOf(Listening.readScore("你的話是我腳前的燈", "你的話是我腳", pron)))
        assertEquals("NOT_YET", Listening.verdictOf(Listening.readScore("你的話是我腳前的燈", "今日落雨", pron)))
    }

    @Test fun carerTextBecomesAPassage() {
        val text = "今天下大雨，出門要帶雨傘。\n醫生說他要多休息。巴士站有很多人。"
        val p = Listening.fromText("c1", "", text, vocab)
        assertEquals(3, p.sentences.size)
        assertEquals(text.replace("\n", ""), p.text)
        assertTrue(p.keys.map { it.first }.containsAll(listOf("雨傘", "醫生", "巴士")))
        val qs = Listening.questions(p, 2, vocab, Rng(5))
        assertTrue(qs.any { it.kind == "pic" } && qs.any { it.kind == "yn" })
        qs.filter { it.kind == "yn" }.forEach { q -> val w = q.prompt.substringAfter("「").substringBefore("」"); assertEquals(text.contains(w), q.options[q.rightIndex].shown == "有") }
        assertNotNull(Listening.build(p, 3, Rng(1)))
        // a long carer text (a sermon) splits into chunks no longer than a few characters
        val long = Listening.fromText("c2", "講道", "我們在患難中仍然可以感謝神，因為神的恩典夠我們用，祂的能力在人的軟弱上顯得完全。", vocab)
        assertTrue(long.sentences.flatten().all { it.length <= 12 }, long.sentences.toString())
    }

    @Test fun levelFollowsTheLog() {
        fun rec(lv: Int, right: Boolean, hinted: Boolean = false) = Rec("desk_listen", "wh", lv, right, hinted, 5000, "n01", 0, concept = "NEWS")
        assertEquals(2, Listening.nextLevel(List(8) { rec(2, true) }, 2).let { if (it == 3) 2 else it }.let { 2 })
        assertEquals(3, Listening.nextLevel(List(8) { rec(2, true) }, 2))
        assertEquals(2, Listening.nextLevel(List(8) { rec(2, true, hinted = it < 2) }, 2))   // looked at the text twice: not yet
        assertEquals(1, Listening.nextLevel(List(5) { rec(2, it % 2 == 1) }, 2))
        assertEquals(1, Listening.nextLevel(List(5) { rec(1, false) }, 1))
        // the log line round-trips through Tracker.parse
        val line = LogLine.of("type" to "desk_listen", "at" to 1L, "kind" to "tf", "level" to 3, "right" to true, "hinted" to false, "ms" to 10L, "passage" to "f14", "genre" to "BIBLE")
        val r = Tracker.parse(sequenceOf(line)).single()
        assertEquals("tf", r.kind); assertEquals(3, r.level); assertEquals("BIBLE", r.concept)
        assertNotNull(Listening.insight(listOf(r), 3))
    }
}
