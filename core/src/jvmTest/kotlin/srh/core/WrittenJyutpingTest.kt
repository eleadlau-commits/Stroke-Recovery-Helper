package srh.core

import java.io.File
import kotlin.test.*

/**
 * Under 書面語 a word is shown, given Jyutping and read aloud in its written form (站 zaam6), never with the spoken word's reading (企 kei5).
 * The Jyutping of written forms comes from content/pack/written_jyutping.tsv (tools/written_forms.py).
 */
class WrittenJyutpingTest {
    private val dir = File("../content")
    private val table = WrittenJyutping.parse(File(dir, "pack/written_jyutping.tsv").readText())
    private val chars: Map<Char, String> = File(dir, "chars_jyutping.tsv").readLines().filter { it.length > 2 && it[1] == '\t' }.associate { it[0] to it.substring(2).trim() }
    private val bank by lazy { WrittenJyutping.load(File(dir, "pack/written_jyutping.tsv").readText()); Bank.default(emptyList(), File(dir, "pack/bank_ext.tsv").readText(), File(dir, "phrases.tsv").readText(), true) }

    /**
     * Readings a written form may use beyond the one-per-character table (chars_jyutping.tsv keeps only the commonest reading): readings the
     * bank's own spoken words already use for that character, and these written-style ones, checked by hand.
     */
    private val written = mapOf('什' to "sam6", '覺' to "gaau3", '聽' to "teng1", '匙' to "ci4", '漂' to "piu3", '莓' to "mui2", '請' to "ceng2")

    @AfterTest fun reset() { Written.style = WrittenStyle.CANTONESE }

    @Test fun everyShownWrittenFormHasJyutpingThatFitsItsCharacters() {
        val known = HashSet<Pair<Char, String>>()
        for (b in bank.items) { val s = b.jyutping.split(' ').filter { it.isNotBlank() }; val h = b.yue.filter { isHan(it) }; if (s.size == h.length) h.toList().zip(s).forEach { known += it } }
        val problems = mutableListOf<String>()
        var n = 0
        for (b in bank.items) {
            val w = bank.writtenOf(b) ?: continue
            n++
            val jp = table[w]
            if (jp == null) { problems += "${b.id}: $w has no Jyutping (run tools/written_forms.py)"; continue }
            val syl = jp.split(' ').filter { it.isNotBlank() }
            val han = w.filter { isHan(it) }
            if (syl.size != han.length) { problems += "${b.id}: $w has ${han.length} characters but Jyutping $jp"; continue }
            assertNotNull(Jyutping.parse(jp), "$w $jp")
            for ((c, s) in han.toList().zip(syl)) if (chars[c] != s && (c to s) !in known && written[c] != s) problems += "${b.id}: $w reads $c as $s (table: ${chars[c]})"
            // the written form's reading is not the spoken word's (the bug: 站 shown with kei5)
            if (w.length == b.yue.length && jp == b.jyutping && w != b.yue) problems += "${b.id}: $w carries the spoken Jyutping $jp"
        }
        assertTrue(n >= 100, "written forms checked: $n")
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test fun standDisplaysAndSpeaksTheWrittenForm() {
        WrittenJyutping.load(File(dir, "pack/written_jyutping.tsv").readText())
        Written.style = WrittenStyle.STANDARD
        Written.form("企", "kei5").let { assertEquals("站", it.text); assertEquals("zaam6", it.jyutping); assertEquals("站", it.voice); assertNull(it.spoken) }
        assertEquals("站", Written.voiceOf("企"))
        assertEquals("我想看電視", Written.voiceOf("我想睇電視"))
        assertEquals("我想看電視", Written.voiceOf(Written.show("我想睇電視")))
        Written.style = WrittenStyle.BOTH
        Written.form("企", "kei5").let { assertEquals("站", it.text); assertEquals("zaam6", it.jyutping); assertEquals("企", it.spoken); assertEquals("kei5", it.spokenJyutping); assertEquals("企", it.voice) }
        assertEquals("企", Written.voiceOf("站".let { Written.show("企") }))
        Written.style = WrittenStyle.CANTONESE
        Written.form("企", "kei5").let { assertEquals("企", it.text); assertEquals("kei5", it.jyutping); assertEquals("企", it.voice) }
        // a word written the same in both styles keeps its own Jyutping
        Written.style = WrittenStyle.STANDARD
        Written.form("蘋果", "ping4 gwo2").let { assertEquals("蘋果", it.text); assertEquals("ping4 gwo2", it.jyutping) }
    }

    @Test fun aPhraseCanSetItsOwnWrittenForm() {
        // 唔該 alone is "thank you" in sentences, but the talk board's p_please means "please": phrases.tsv sets 麻煩你 for it
        val please = bank.item("p_please")
        assertEquals("麻煩你", bank.writtenOf(please))
        assertEquals("謝謝", Written.swc("唔該"))
        Written.style = WrittenStyle.STANDARD
        assertEquals("麻煩你", Written.form(please.yue, please.jyutping, please.written).text)
    }

    @Test fun namingAcceptsTheWrittenFormButNeverAnotherWordsReading() {
        val lex = bank.lexicon()
        val stand = lex.lexemeFor("stand", Lang.YUE)!!
        assertEquals("企", stand.canonical)
        assertTrue(stand.forms.any { it.text == "站" && it.jyutping == "zaam6" && it.kind == FormKind.WRITTEN_SWC }, stand.forms.joinToString { it.text + " " + it.jyutping })
        // 拎 (carry) and 揸 (hold) are both written 拿: neither takes it, so 拿 never scores as the other word
        assertTrue(lex.lexemeFor("carry", Lang.YUE)!!.forms.none { it.text == "拿" })
        assertTrue(lex.lexemeFor("hold", Lang.YUE)!!.forms.none { it.text == "拿" })
    }

    @Test fun writtenConversionsReadNaturally() {
        assertEquals("好，我知道。", Written.swc("好，我知道。"))
        assertEquals("請說慢一點", Written.swc("唔該講慢啲"))
        assertEquals("請等一等", Written.swc("唔該等等"))
        assertEquals("對不起", Written.swc("對唔住"))
        assertEquals("播放中", Written.swc("播放緊"))
    }
}
