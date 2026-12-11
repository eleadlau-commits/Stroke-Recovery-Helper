package srh.games

import srh.core.Lang
import java.io.File
import kotlin.random.Random
import kotlin.test.*

class PcaPaceTest {
    private val pack: PackContent by lazy { PackContent.parse(File("../content/pack/pack.json").readText()) }

    @Test fun soundKeysComeFromTheSoundData() {
        assertEquals("AE", Pca.key("apple", Pca.Part.START, Lang.EN))
        assertEquals("2", Pca.key("apple", Pca.Part.BEATS, Lang.EN))
        assertEquals("p", Pca.key("apple", Pca.Part.START, Lang.YUE))     // ping4 gwo2
        assertEquals("o", Pca.key("apple", Pca.Part.RHYME, Lang.YUE))
        assertEquals("4", Pca.key("apple", Pca.Part.TONE, Lang.YUE))
    }

    @Test fun everyPcaQuestionHasExactlyOneRightAnswerOnTheAskedPart() {
        for (lang in Lang.values()) for (level in 1..4) {
            val rng = Random(level * 7 + lang.ordinal); var made = 0
            repeat(60) {
                val q = Pca.question(level, rng, lang, pack.cells) ?: return@repeat
                made++
                if (q.spoken != null) return@repeat
                assertEquals(1, q.answer.size)
                val target = q.item!!
                val part = when { q.prompt.en.startsWith("Which one starts") -> Pca.Part.START; q.prompt.en.startsWith("Which one rhymes") -> Pca.Part.RHYME; q.prompt.en.startsWith("How many") -> Pca.Part.BEATS; else -> Pca.Part.TONE }
                if (part == Pca.Part.BEATS) { assertEquals(Pca.key(target, part, lang), q.options[q.answer[0]].en); return@repeat }
                val k = Pca.key(target, part, lang)
                q.options.forEachIndexed { i, o -> assertEquals(i == q.answer[0], Pca.key(o.key, part, lang) == k, "${q.prompt.en} $target ${o.key}") }
            }
            assertTrue(made > 40, "$lang $level: $made")
        }
    }

    @Test fun paceAlternatesTurnsAndRatesTheMessageNotTheWord() {
        val e = PaceEngine(Lang.EN, listOf("apple", "cup", "dog"), total = 4, seed = 1)
        assertEquals(PaceEngine.Who.PERSON, e.sender); assertFalse(e.revealed)
        e.reveal(); e.done(PaceEngine.Outcome.FIRST_TRY, setOf(PaceEngine.Way.GESTURE))
        assertEquals(PaceEngine.Who.CARER, e.sender); assertFalse(e.revealed)
        e.done(PaceEngine.Outcome.NOT_YET, emptySet())
        e.done(PaceEngine.Outcome.AFTER_QUESTIONS, setOf(PaceEngine.Way.SAID, PaceEngine.Way.DREW)); e.done(PaceEngine.Outcome.FIRST_TRY, emptySet())
        assertTrue(e.finished); assertEquals(2, e.asked); assertEquals(2, e.correct)   // only the person's turns count
        val log = e.drainLog()
        assertEquals(4, log.count { it.contains("\"type\":\"pace\"") })
        assertTrue(log.any { it.contains("\"ways\":\"SAID,DREW\"") })
    }
}
