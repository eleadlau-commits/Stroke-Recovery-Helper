package srh.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Case table: (target, language, modality, response) -> expected class. Grows toward 500 cases checked by a
 * Cantonese-speaking SLT; today's cases are the author's, so treat them as a regression net, not clinical truth.
 */
class ClassifierCasesTest {
    private val clf = Classifier(Seed.lexicon())

    private class Case(
        val name: String, val target: String, val lang: Lang, val expected: ErrorClass,
        val text: String? = null, val jp: String? = null, val mod: Modality = Modality.SPEECH,
        val src: InputSource = InputSource.CARER, val prev: List<String> = emptyList(),
        val credit: Credit? = null, val timedOut: Boolean = false,
    )

    private val cases = listOf(
        // Correct, any accepted form, both languages
        Case("yue exact text", "apple", Lang.YUE, ErrorClass.CORRECT, "蘋果"),
        Case("yue with classifier", "apple", Lang.YUE, ErrorClass.CORRECT, "一個蘋果"),
        Case("yue exact jyutping", "apple", Lang.YUE, ErrorClass.CORRECT, jp = "ping4 gwo2"),
        Case("yue jyutping no space", "apple", Lang.YUE, ErrorClass.CORRECT, jp = "ping4gwo2"),
        Case("yue spoken fridge", "fridge", Lang.YUE, ErrorClass.CORRECT, "雪櫃"),
        Case("yue written fridge accepted", "fridge", Lang.YUE, ErrorClass.CORRECT, "冰箱"),
        Case("en exact", "cat", Lang.EN, ErrorClass.CORRECT, "cat"),
        Case("en with article", "apple", Lang.EN, ErrorClass.CORRECT, "an apple"),
        Case("en case and punctuation", "apple", Lang.EN, ErrorClass.CORRECT, " Apple! "),
        Case("en synonym", "bicycle", Lang.EN, ErrorClass.CORRECT, "bike"),
        Case("en second form", "fridge", Lang.EN, ErrorClass.CORRECT, "refrigerator"),
        Case("loanword yue", "bus", Lang.YUE, ErrorClass.CORRECT, "巴士"),
        // Translation equivalents and code-mixing: not errors
        Case("english answer when target yue", "dog", Lang.YUE, ErrorClass.TRANSLATION_EQUIVALENT, "dog", credit = Credit.FULL),
        Case("yue answer when target en", "dog", Lang.EN, ErrorClass.TRANSLATION_EQUIVALENT, "狗", credit = Credit.FULL),
        Case("strict language gives near credit", "dog", Lang.YUE, ErrorClass.TRANSLATION_EQUIVALENT, "dog", credit = Credit.NEAR),
        Case("code-mixed english word for yue target", "apple", Lang.YUE, ErrorClass.TRANSLATION_EQUIVALENT, "個 apple"),
        // Tone: sound right, tone wrong
        Case("tone error by jyutping", "horse", Lang.YUE, ErrorClass.TONE_ERROR, jp = "maa1"),
        Case("tone error two syllables", "apple", Lang.YUE, ErrorClass.TONE_ERROR, jp = "ping4 gwo3"),
        Case("tone error on a real word", "fork", Lang.YUE, ErrorClass.TONE_ERROR, "茶", credit = Credit.NEAR),
        // Colloquial variants are accepted
        Case("lazy gw to g", "apple", Lang.YUE, ErrorClass.ACCEPTED_VARIANT, jp = "ping4 go2", credit = Credit.FULL),
        Case("lazy dropped ng initial", "cow", Lang.YUE, ErrorClass.ACCEPTED_VARIANT, jp = "au4", credit = Credit.FULL),
        // Homophone: right sound, other characters, speech only
        Case("homophone in speech", "dog", Lang.YUE, ErrorClass.CORRECT, "九"),
        Case("homophone in writing is wrong", "dog", Lang.YUE, ErrorClass.UNRELATED, "九", mod = Modality.WRITING),
        // Semantic
        Case("coordinate en", "cat", Lang.EN, ErrorClass.SEMANTIC, "dog"),
        Case("coordinate yue", "dog", Lang.YUE, ErrorClass.SEMANTIC, "貓"),
        Case("associate", "kettle", Lang.EN, ErrorClass.SEMANTIC, "tea"),
        Case("english related word for yue target is semantic", "cat", Lang.YUE, ErrorClass.SEMANTIC, "dog"),
        // Mixed: related in sound and meaning
        Case("rat for cat is mixed", "cat", Lang.EN, ErrorClass.MIXED, "rat"),
        // Phonological
        Case("real word sound-alike en", "cat", Lang.EN, ErrorClass.PHONOLOGICAL, "cap"),
        Case("non-word near en", "cat", Lang.EN, ErrorClass.PHONOLOGICAL, "kat"),
        Case("non-word far en", "cat", Lang.EN, ErrorClass.NEOLOGISM, "blorf"),
        // Shared morpheme
        Case("train for car", "car", Lang.YUE, ErrorClass.SHARED_MORPHEME, "火車"),
        Case("bicycle for car", "car", Lang.YUE, ErrorClass.SHARED_MORPHEME, "單車"),
        Case("pot for kettle", "kettle", Lang.YUE, ErrorClass.SHARED_MORPHEME, "煲"),
        // Visual: reading and writing only
        Case("look-alike character in reading", "tea", Lang.YUE, ErrorClass.VISUAL, "菜", mod = Modality.READING),
        Case("same word in speech is just unrelated", "tea", Lang.YUE, ErrorClass.UNRELATED, "菜"),
        // Orthographic: writing near-miss
        Case("one-letter slip en writing", "apple", Lang.EN, ErrorClass.ORTHOGRAPHIC, "applo", mod = Modality.WRITING),
        Case("one wrong character is orthographic", "apple", Lang.YUE, ErrorClass.ORTHOGRAPHIC, "蘋米", mod = Modality.WRITING),
        Case("non-word characters writing", "apple", Lang.YUE, ErrorClass.NEOLOGISM, "木米", mod = Modality.WRITING),
        // Circumlocution earns credit for features
        Case("circumlocution en", "kettle", Lang.EN, ErrorClass.CIRCUMLOCUTION, "the thing you boil in the kitchen"),
        Case("circumlocution yue", "kettle", Lang.YUE, ErrorClass.CIRCUMLOCUTION, "喺廚房用嚟煮水嘅嘢"),
        // Perseveration
        Case("same wrong answer again", "cat", Lang.EN, ErrorClass.PERSEVERATION, "blorf", prev = listOf("blorf")),
        Case("repeat of target is correct", "cat", Lang.EN, ErrorClass.CORRECT, "cat", prev = listOf("cat")),
        // No response, unresolved, ASR confirmation
        Case("timeout", "cat", Lang.EN, ErrorClass.NO_RESPONSE, timedOut = true),
        Case("empty", "cat", Lang.EN, ErrorClass.NO_RESPONSE, ""),
        Case("unknown han in speech needs carer", "apple", Lang.YUE, ErrorClass.UNRESOLVED, "嗰啲嘢"),
    )

    @Test fun caseTable() {
        val failures = mutableListOf<String>()
        for (c in cases) {
            val strict = c.name.startsWith("strict")
            val resp = Response(text = c.text, jyutping = c.jp, source = c.src, modality = c.mod, timedOut = c.timedOut)
            val r = clf.classify(Task(c.target, c.lang), resp, Context(previousKeys = c.prev, strictLanguage = strict))
            if (r.primary != c.expected) failures += "${c.name}: expected ${c.expected} got ${r.primary} (evidence ${r.evidence.take(3)})"
            else if (c.credit != null && r.credit != c.credit) failures += "${c.name}: expected credit ${c.credit} got ${r.credit}"
        }
        if (failures.isNotEmpty()) fail("${failures.size} of ${cases.size} cases failed:\n" + failures.joinToString("\n"))
    }

    @Test fun asrAlwaysNeedsConfirmation() {
        val r = clf.classify(Task("cat", Lang.EN), Response("cat", source = InputSource.ASR, modality = Modality.SPEECH))
        assertEquals(ErrorClass.CORRECT, r.primary)
        assertTrue(r.needsConfirmation)
        val confirmed = clf.classify(Task("cat", Lang.EN), Response("cat", source = InputSource.ASR, modality = Modality.SPEECH, confirmed = true))
        assertTrue(!confirmed.needsConfirmation)
    }

    @Test fun carerJyutpingOverridesAsrTranscript() {
        // ASR says 貓 but the carer heard a tone slip: carer wins.
        val r = clf.classify(Task("cat", Lang.YUE), Response("貓", jyutping = "maau4", source = InputSource.CARER, modality = Modality.SPEECH))
        assertEquals(ErrorClass.TONE_ERROR, r.primary)
    }

    @Test fun codeMixedIsFlagged() {
        val r = clf.classify(Task("apple", Lang.YUE), Response("個 apple", source = InputSource.TYPED, modality = Modality.SPEECH))
        assertTrue(r.flags.codeMixed && r.flags.languageSwitch)
    }

    @Test fun candidateSelectionResolvesById() {
        val r = clf.classify(Task("cat", Lang.EN), Response(selectedLexemeId = "dog.en", source = InputSource.CANDIDATE, modality = Modality.SPEECH))
        assertEquals(ErrorClass.SEMANTIC, r.primary)
    }
}
