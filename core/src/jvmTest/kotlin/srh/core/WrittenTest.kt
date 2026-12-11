package srh.core

import srh.games.T
import srh.speech.*
import java.io.File
import kotlin.test.*

class WrittenTest {
    @AfterTest fun reset() { Written.style = WrittenStyle.CANTONESE }

    @Test fun everydaySentencesBecomeStandardWrittenChinese() {
        assertEquals("我想看電視", Written.swc("我想睇電視"))
        assertEquals("我們不是", Written.swc("我哋唔係"))
        assertEquals("你吃了飯沒有？", Written.swc("你食咗飯未呀？"))
        assertEquals("它用來做什麼？", Written.swc("佢用嚟做乜嘢？"))
        assertEquals("他們帶了水果給我。", Written.swc("佢哋帶咗生果畀我。", person = true))
        assertEquals("我的頭很痛", Written.swc("我個頭好痛"))
        assertEquals("為什麼要喝水？", Written.swc("點解要飲水？"))
    }

    @Test fun compoundsAreLeftAlone() {
        for (w in listOf("企鵝", "銀行", "食物", "不同", "相同", "電話", "電影", "認識", "蚊帳", "大吃一驚")) assertEquals(w, Written.swc(w), w)
    }

    @Test fun writtenWordsAreNotConvertedAgain() {
        // 返回 is already written Chinese: converting 返 inside it gave 回回 on every Back button
        assertEquals("返回", Written.swc("返回"))
        assertEquals("返回", Written.swc(TextBank.ui("back", Lang.YUE)))
        assertEquals("往返", Written.swc("往返"))
        assertEquals("回家", Written.swc("返屋企"))
        assertEquals("回來", Written.swc("返嚟"))
    }

    @Test fun cantoneseBabyBecomesWritten() {
        assertEquals("嬰兒", Written.swc("BB"))
        assertEquals("嬰兒車", Written.swc("BB車"))
        assertEquals("ABC", Written.swc("ABC"))
    }

    @Test fun lettersInSpellingGamesStayAsTheyAre() {
        Written.style = WrittenStyle.STANDARD
        assertEquals("兒子", srh.games.Cell("", "son", "仔").label(Lang.YUE))
        assertEquals("仔", srh.games.Cell("", "仔", "仔", verbatim = true).label(Lang.YUE))
    }

    @Test fun noUiStringDoublesACharacter() {
        // a conversion that leaves a doubled character (回回) is almost always a rule firing inside a written word
        for (key in TextBank.uiKeys()) {
            val out = Written.swc(TextBank.ui(key, Lang.YUE))
            // reduplicated verbs (看看, 試試) and 剛剛 are fine
            val doubled = out.zipWithNext().any { (a, b) -> a == b && isHan(a) && a !in "看試走聊說猜點謝等剛常" }
            assertFalse(doubled, "$key -> $out")
        }
    }

    @Test fun everyCategoryHasACantoneseName() {
        for (cat in listOf("household", "action", "social", "body", "people", "place", "feeling", "food", "transport", "clothes", "nature", "time"))
            assertTrue(TextBank.category(cat, Lang.YUE).none { it in 'a'..'z' }, cat)
    }

    /** PR 48 changed the content to 新抱 and 煲滾水; the written-Chinese table follows it (仔同媳婦 and 煲開水 no longer occur). */
    @Test fun contentWordingChangesAreConverted() {
        assertEquals("中午，兒子和媳婦帶了我去", Written.swc("中午，仔同新抱帶咗我去"))
        assertEquals("我的媳婦", Written.swc("我嘅新抱"))
        assertTrue(Written.swc("點樣先可以煲滾水？").contains("燒開水"), Written.swc("點樣先可以煲滾水？"))
        assertEquals("我燒開水。", Written.swc("我煲滾水。"))
    }

    @Test fun convertingTwiceChangesNothing() {
        for (s in listOf("我想睇電視", "佢喺邊度？", "你好，想飲啲咩？", "今日好熱，記得飲水", "唔該，幫我埋單。")) {
            val once = Written.swc(s); assertEquals(once, Written.swc(once), s)
        }
    }

    @Test fun displayFollowsTheStyleAndAudioKeepsCantonese() {
        val t = T("我想睇電視", "I want to watch TV")
        assertEquals("我想睇電視", t.of(Lang.YUE))
        Written.style = WrittenStyle.STANDARD
        assertEquals("我想看電視", t.of(Lang.YUE)); assertEquals("我想睇電視", t.said(Lang.YUE))
        assertEquals("我想睇電視", Written.spokenOf(t.of(Lang.YUE)))
        assertEquals("I want to watch TV", t.of(Lang.EN))
        Written.style = WrittenStyle.BOTH
        assertEquals("我想睇電視", Written.spokenLine("我想睇電視")); assertNull(Written.spokenLine("香蕉"))
    }

    @Test fun readingEitherFormCounts() {
        val pron = CharPron.parse(File("../content/chars_jyutping.tsv").readText())
        val spoken = ReadItem("x", Lang.YUE, "我想睇電視", "ngo5 soeng2 tai2 din6 si6")
        val item = ReadItem("x", Lang.YUE, Written.swc(spoken.text), null, spoken)
        assertEquals(1.0, ReadAligner.alignEither(item, "我想看電視", pron).accuracy)
        val s = ReadAligner.alignEither(item, "我想睇電視", pron)
        assertEquals(1.0, s.accuracy); assertEquals("看", s.units[2].text)
    }
}
