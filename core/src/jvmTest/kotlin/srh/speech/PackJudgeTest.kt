package srh.speech

import srh.core.*
import java.io.File
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Real use, 2026-12-22: right names were marked wrong. The offline recogniser often writes Simplified (老师, 肚饿) and those characters
 * had no reading, so the check could not read them; 磅 for the scales was not known. Judged here against the real content pack.
 */
class PackJudgeTest {
    private val root = File("../content")
    private val lex: Lexicon
    private val pron: CharPron
    init {
        WrittenJyutping.load(File(root, "pack/written_jyutping.tsv").readText())
        lex = Bank.default(emptyList(), File(root, "pack/bank_ext.tsv").readText(), File(root, "phrases.tsv").readText(), ext = true).lexicon()
        pron = CharPron.parse(File(root, "chars_jyutping.tsv").readText())
    }
    private val sr = 16000
    private val pcm = ShortArray(sr * 2) { i -> if (i < 6400 || i > sr * 2 - 6400) 0 else (sin(2 * Math.PI * 180 * i / sr) * (0.5 + 0.5 * sin(2 * Math.PI * 4 * i / sr)) * 9000).toInt().toShort() }

    private fun route(id: String, said: String): Route {
        val scorer = object : SpeechScorer { override fun recognise(pcm16kMono: ShortArray, lang: Lang, expected: List<String>) = SpeechHypothesis(said, nBest = listOf(said, said), language = "yue") }
        val st = SpeechStrictness.GENTLE
        return SpeechJudge(lex, scorer, pron, st.policy(), limits = st.limits()).judge(audioOfPcm16(pcm), Task(id, Lang.YUE)).route
    }

    @Test fun simplifiedAndEverydayWordsAreRight() {
        for ((id, said) in listOf("teacher" to "老师", "hungry" to "肚饿", "hungry" to "肚子饿", "headphones" to "耳筒", "headphones" to "耳机",
                "scales" to "磅", "scales" to "秤", "teacher" to "老師", "car" to "车"))
            assertEquals(Route.ACCEPT, route(id, said), "$id '$said'")
    }

    @Test fun unreadableAnswerIsNeverAMiss() {
        assertEquals(Route.SELF_RATE, route("teacher", "ⓧⓧ"))
    }
}
