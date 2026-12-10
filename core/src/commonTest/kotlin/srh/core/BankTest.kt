package srh.core

import kotlin.test.*

class BankTest {
    private val bank = Bank.default()
    private val lex = bank.lexicon()

    @Test fun sizeAndIds() {
        assertTrue(bank.words.size >= 120, "words ${bank.words.size}")
        assertTrue(bank.phrases.size >= 20)
        assertEquals(bank.items.size, bank.items.map { it.id }.toSet().size)
        assertTrue(bank.probes.size >= 40, "probes ${bank.probes.size}")
        assertTrue(bank.baseline.size >= 40)
        assertTrue(bank.probes.none { it in bank.trainable })
    }
    @Test fun everyItemUsable() {
        for (b in bank.items) {
            assertNotNull(Jyutping.parse(b.jyutping), "jyutping ${b.id}: ${b.jyutping}")
            assertTrue(b.emoji.isNotBlank() && b.emoji != "❓", b.id)
            assertTrue(b.yue.isNotBlank() && b.english.isNotBlank())
            assertNotNull(lex.lexemeFor(b.id, Lang.YUE)); assertNotNull(lex.lexemeFor(b.id, Lang.EN))
            if (!b.isPhrase) assertTrue(!b.phonemes.isNullOrEmpty(), "phonemes ${b.id}")
        }
    }
    @Test fun jyutpingSyllableCountMatchesCharacters() {
        for (b in bank.words) { val syl = Jyutping.parse(b.jyutping)!!.size; val chars = b.yue.count { isHan(it) }
            if (chars > 0) assertEquals(chars, syl, "${b.id} ${b.yue} ${b.jyutping}") }
    }
    @Test fun bankItemsClassifyCorrect() {
        val clf = Classifier(lex)
        for (b in bank.words.take(60)) {
            val yue = clf.classify(Task(b.id, Lang.YUE), Response(b.yue, source = InputSource.CARER, modality = Modality.SPEECH), Context())
            assertEquals(ErrorClass.CORRECT, yue.primary, "${b.id} yue")
            val en = clf.classify(Task(b.id, Lang.EN), Response(b.english, source = InputSource.CARER, modality = Modality.SPEECH), Context())
            assertEquals(ErrorClass.CORRECT, en.primary, "${b.id} en")
        }
    }
    @Test fun customItemJoinsBank() {
        val b = Bank.default(listOf(BankItem("custom_wife", "people", "Mary", "瑪麗", "maa5 lai6", emoji = "👩")))
        assertNotNull(b.lexicon().lexemeFor("custom_wife", Lang.YUE))
    }
}

class BankExtTest {
    @Test fun parsesPackFormat() {
        val tsv = "apple|food|apple|蘋果|ping4 gwo2||🍎||||2|104|banana,grapes|img/apple.jpg|CC\nbanana|food|banana|香蕉|hoeng1 ziu1||🍌||||1|90|apple|img/banana.jpg|CC\ngrapes|food|grapes|提子|tai4 zi2||🍇||||3|50||img/grapes.jpg|CC"
        val b = Bank.default(emptyList(), tsv, "", true, probeIds = listOf("grapes"), baselineIds = listOf("apple", "grapes"))
        assertEquals(listOf("grapes"), b.probes); assertEquals(listOf("apple"), b.baseline)
        assertEquals(listOf("banana", "grapes"), b.item("apple").distractors); assertEquals(3, b.item("grapes").difficulty)
        assertEquals(listOf("apple", "banana"), b.trainable)
    }
}
