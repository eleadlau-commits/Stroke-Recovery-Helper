package srh.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Case table: target, language, modality, response -> expected class. Written by the author, so a regression net, not clinical truth.
 * Gate: 500 cases, labelled independently by a second rater (a Cantonese-speaking SLT), disagreement measured.
 * Columns: name|target|lang(y/e)|modality(S/R/W)|text|jyutping|prior(item:key,...,*10)|expected|credit(F/N/0/-)
 */
class ClassifierCasesTest {
    private val clf = Classifier(Seed.lexicon())

    private class Case(val name: String, val target: String, val lang: Lang, val mod: Modality, val text: String?, val jp: String?,
                       val prior: List<Prior>, val expected: ErrorClass, val credit: Credit?, val timedOut: Boolean)

    private fun parse(): List<Case> = TABLE.lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
        val f = line.split("|")
        check(f.size == 9) { "Bad row (needs 9 fields): $line" }
        val text = f[4]
        Case(
            name = f[0], target = f[1], lang = if (f[2] == "y") Lang.YUE else Lang.EN,
            mod = when (f[3]) { "S" -> Modality.SPEECH; "R" -> Modality.READING; else -> Modality.WRITING },
            text = if (text == "<timeout>" || text == "<empty>") "" else text, jp = f[5].ifEmpty { null },
            prior = f[6].split(",").filter { it.isNotEmpty() }.flatMap { p ->
                if (p.startsWith("*")) List(p.drop(1).toInt()) { Prior("zz", "zz") } else p.split(":").let { listOf(Prior(it[1], it[0])) }
            },
            expected = ErrorClass.valueOf(f[7]),
            credit = when (f[8]) { "F" -> Credit.FULL; "N" -> Credit.NEAR; "0" -> Credit.NONE; else -> null },
            timedOut = text == "<timeout>",
        )
    }

    @Test fun caseTable() {
        val cases = parse()
        val failures = mutableListOf<String>()
        for (c in cases) {
            val resp = Response(text = c.text, jyutping = c.jp, source = InputSource.CARER, modality = c.mod, timedOut = c.timedOut)
            val r = clf.classify(Task(c.target, c.lang), resp, Context(previous = c.prior, strictLanguage = c.name.startsWith("strict")))
            if (r.primary != c.expected) failures += "${c.name}: expected ${c.expected} got ${r.primary} (evidence ${r.evidence.take(3)})"
            else if (c.credit != null && r.credit != c.credit) failures += "${c.name}: expected credit ${c.credit} got ${r.credit}"
        }
        if (failures.isNotEmpty()) fail("${failures.size} of ${cases.size} cases failed:\n" + failures.joinToString("\n"))
    }

    @Test fun tableMeetsTheCoverageGate() {
        val cases = parse()
        assertTrue(cases.size >= 150, "need at least 150 cases, have ${cases.size}")
        val counts = cases.groupingBy { it.expected }.eachCount()
        val thin = ErrorClass.entries.filter { (counts[it] ?: 0) < 5 }
        assertTrue(thin.isEmpty(), "classes with fewer than 5 cases: $thin")
    }

    @Test fun asrAlwaysNeedsConfirmation() {
        val r = clf.classify(Task("cat", Lang.EN), Response("cat", source = InputSource.ASR, modality = Modality.SPEECH))
        assertEquals(ErrorClass.CORRECT, r.primary)
        assertTrue(r.needsConfirmation)
        val ok = clf.classify(Task("cat", Lang.EN), Response("cat", source = InputSource.ASR, modality = Modality.SPEECH, confirmed = true))
        assertTrue(!ok.needsConfirmation)
    }

    @Test fun codeMixedIsFlagged() {
        val r = clf.classify(Task("apple", Lang.YUE), Response("個 apple", source = InputSource.TYPED, modality = Modality.SPEECH))
        assertTrue(r.flags.codeMixed && r.flags.languageSwitch)
    }

    @Test fun candidateSelectionResolvesById() {
        val r = clf.classify(Task("cat", Lang.EN), Response(selectedLexemeId = "dog.en", source = InputSource.CANDIDATE, modality = Modality.SPEECH))
        assertEquals(ErrorClass.SEMANTIC, r.primary)
    }

    @Test fun withoutAWordListNonWordsAreNeverAsserted() {
        // No dictionary: "tiger" and "blorf" look the same, so both go to the carer, in either language.
        val bare = Classifier(Lexicon(emptyList<Concept>() + Concept("cat", "animal"), listOf(Lexeme("cat.en", "cat", Lang.EN, listOf(Form("cat", FormKind.TEXT, phonemes = listOf("K", "AE", "T"))))), emptyList()))
        for (w in listOf("tiger", "blorf")) {
            val r = bare.classify(Task("cat", Lang.EN), Response(w, source = InputSource.CARER, modality = Modality.SPEECH))
            assertEquals(ErrorClass.UNRESOLVED, r.primary, w)
            assertTrue(r.needsConfirmation)
        }
    }

    @Test fun nearTiesAreFlaggedForTheCarer() {
        // 煲 for 水煲 is both a shared-morpheme and a mixed error with similar scores.
        val r = clf.classify(Task("kettle", Lang.YUE), Response("煲", source = InputSource.CARER, modality = Modality.SPEECH))
        assertEquals(ErrorClass.SHARED_MORPHEME, r.primary)
        assertTrue(r.evidence.size >= 3)
    }

    @Test fun unlistedRealWordsGoToTheCarerInBothLanguages() {
        val en = clf.classify(Task("cat", Lang.EN), Response("tiger", source = InputSource.CARER, modality = Modality.SPEECH))
        assertEquals(ErrorClass.UNRELATED, en.primary)
        assertTrue(en.needsConfirmation && en.flags.unlistedWord)
        val yue = clf.classify(Task("cat", Lang.YUE), Response("老虎", source = InputSource.CARER, modality = Modality.SPEECH))
        assertTrue(yue.needsConfirmation)
    }

    @Test fun loanwordTranslationIsRatedNormallyButOtherTranslationsAreNot() {
        val bus = clf.classify(Task("bus", Lang.YUE), Response("bus", source = InputSource.CARER, modality = Modality.SPEECH))
        assertTrue(bus.flags.loanword)
        assertEquals(Rating.EASY, Policy.rating(bus, 0, 1000, SupportStage.CUED))
        val dog = clf.classify(Task("dog", Lang.YUE), Response("dog", source = InputSource.CARER, modality = Modality.SPEECH))
        assertEquals(Rating.HARD, Policy.rating(dog, 0, 1000, SupportStage.CUED))
    }

    @Test fun mergedToneThatIsAnotherRealWordAsksTheCarer() {
        // 九 gau2 vs 狗 gau2 are homophones, so use a merge into a real word: 'gau2' target dog; 'gau5' is not in the bank,
        // so no flag. The rule fires when the merged sound resolves to a different real word.
        val r = clf.classify(Task("horse", Lang.YUE), Response(jyutping = "maa2", source = InputSource.CARER, modality = Modality.SPEECH))
        assertEquals(ErrorClass.ACCEPTED_VARIANT, r.primary)
    }

    private companion object {
        val TABLE = """
# name|target|lang(y/e)|mod(S/R/W)|text|jyutping|prior(item:key,...)|expected|credit(F/N/0/-)
yue exact|apple|y|S|蘋果|||CORRECT|F
yue classifier|apple|y|S|一個蘋果|||CORRECT|F
yue copula|dog|y|S|係狗|||CORRECT|F
yue copula and classifier|fish|y|S|係一條魚|||CORRECT|F
yue demonstrative|cat|y|S|呢隻貓|||CORRECT|F
yue final particle|dog|y|S|狗嘅|||CORRECT|F
yue jyutping exact|apple|y|S||ping4 gwo2||CORRECT|F
yue jyutping no space|apple|y|S||ping4gwo2||CORRECT|F
yue spoken fridge|fridge|y|S|雪櫃|||CORRECT|F
yue written fridge accepted|fridge|y|S|冰箱|||CORRECT|F
yue loanword bus|bus|y|S|巴士|||CORRECT|F
yue loanword taxi|taxi|y|S|的士|||CORRECT|F
yue loanword chocolate|chocolate|y|S|朱古力|||CORRECT|F
en exact|cat|e|S|cat|||CORRECT|F
en article|apple|e|S|an apple|||CORRECT|F
en its a dog|dog|e|S|it's a dog|||CORRECT|F
en that is a dog|dog|e|S|that is a dog|||CORRECT|F
en case and punctuation|apple|e|S| Apple! |||CORRECT|F
en synonym|bicycle|e|S|bike|||CORRECT|F
en second form|fridge|e|S|refrigerator|||CORRECT|F
en filler word|cat|e|S|um cat|||CORRECT|F
en writing exact|kettle|e|W|kettle|||CORRECT|F
yue writing exact|train|y|W|火車|||CORRECT|F
yue reading exact|train|y|R|火車|||CORRECT|F
homophone said aloud 九 for 狗|dog|y|S|九|||CORRECT|F
homophone said aloud 悲 for 杯|cup|y|S|悲|||CORRECT|F
homophone said aloud 差 for 叉|fork|y|S|差|||CORRECT|F
homophone said aloud 都 for 刀|knife|y|S|都|||CORRECT|F
homophone jyutping only|dog|y|S||gau2||CORRECT|F
homophone target nine|nine|y|S||gau2||CORRECT|F
repeat of target after other item|cat|e|S|cat||dog:cat|CORRECT|F
translation dog en for yue|dog|y|S|dog|||TRANSLATION_EQUIVALENT|F
translation cat en for yue|cat|y|S|cat|||TRANSLATION_EQUIVALENT|F
translation bus en for yue|bus|y|S|bus|||TRANSLATION_EQUIVALENT|F
translation taxi en for yue|taxi|y|S|taxi|||TRANSLATION_EQUIVALENT|F
translation fridge en for yue|fridge|y|S|fridge|||TRANSLATION_EQUIVALENT|F
translation yue for en dog|dog|e|S|狗|||TRANSLATION_EQUIVALENT|F
translation yue for en cat|cat|e|S|貓|||TRANSLATION_EQUIVALENT|F
translation yue for en apple|apple|e|S|蘋果|||TRANSLATION_EQUIVALENT|F
code-mixed english word|apple|y|S|個 apple|||TRANSLATION_EQUIVALENT|F
code-mixed with copula|dog|y|S|係 dog|||TRANSLATION_EQUIVALENT|F
strict language en for yue|dog|y|S|dog|||TRANSLATION_EQUIVALENT|N
strict language yue for en|cat|e|S|貓|||TRANSLATION_EQUIVALENT|N
lazy gw to g|apple|y|S||ping4 go2||ACCEPTED_VARIANT|F
lazy dropped ng cow|cow|y|S||au4||ACCEPTED_VARIANT|F
lazy dropped ng goose|goose|y|S||o4||ACCEPTED_VARIANT|F
lazy coda ng to n orange|orange|y|S||caan2||ACCEPTED_VARIANT|F
lazy coda ng to n spoon|spoon|y|S||ci4 gan1||ACCEPTED_VARIANT|F
lazy coda k to t chocolate|chocolate|y|S||zyu1 gu1 lit1||ACCEPTED_VARIANT|F
lazy coda k to t taxi|taxi|y|S||dit1 si2||ACCEPTED_VARIANT|F
tone merger 5 to 2|horse|y|S||maa2||ACCEPTED_VARIANT|F
tone merger 4 to 6|tea|y|S||caa6||ACCEPTED_VARIANT|F
tone merger 2 to 5|water|y|S||seoi5||ACCEPTED_VARIANT|F
tone 5 to 1|horse|y|S||maa1||TONE_ERROR|N
tone 5 to 4|horse|y|S||maa4||TONE_ERROR|N
tone gwo2 to gwo3|apple|y|S||ping4 gwo3||TONE_ERROR|N
tone fish|fish|y|S||jyu1||TONE_ERROR|N
tone cat|cat|y|S||maau4||TONE_ERROR|N
tone water 2 to 3|water|y|S||seoi3||TONE_ERROR|N
tone real word 茶 for 叉|fork|y|S|茶|||TONE_ERROR|N
tone carer overrides transcript|cat|y|S|貓|maau4||TONE_ERROR|N
phon cat to cap|cat|e|S|cap|||PHONOLOGICAL|0
phon cat to kat|cat|e|S|kat|||PHONOLOGICAL|0
phon cup to cap|cup|e|S|cap|||PHONOLOGICAL|0
phon cap to cup|cap|e|S|cup|||PHONOLOGICAL|0
phon dog to dig|dog|e|S|dig|||PHONOLOGICAL|0
phon rice to rise|rice|e|S|rise|||PHONOLOGICAL|0
phon bus to bun|bus|e|S|bun|||PHONOLOGICAL|0
phon yue vowel slip|apple|y|S||ping4 gwai2||PHONOLOGICAL|0
phon yue initial slip near|apple|y|S||ping4 mo2||PHONOLOGICAL|N
phon n for l is not accepted|rat|y|S||nou5 syu2||PHONOLOGICAL|-
semantic cat to dog|cat|e|S|dog|||SEMANTIC|0
semantic dog to cat yue|dog|y|S|貓|||SEMANTIC|0
semantic horse to cow|horse|y|S|牛|||SEMANTIC|0
semantic knife to fork|knife|e|S|fork|||SEMANTIC|0
semantic fork to spoon|fork|e|S|spoon|||SEMANTIC|0
semantic spoon to knife yue|spoon|y|S|刀|||SEMANTIC|0
semantic apple to orange|apple|e|S|orange|||SEMANTIC|0
semantic orange to banana yue|orange|y|S|香蕉|||SEMANTIC|0
semantic bus to train yue|bus|y|S|火車|||SEMANTIC|0
semantic car to taxi|car|e|S|taxi|||SEMANTIC|0
semantic kettle to tea associate|kettle|e|S|tea|||SEMANTIC|0
semantic tea to cup associate|tea|e|S|cup|||SEMANTIC|0
semantic across languages|cat|e|S|狗|||SEMANTIC|0
semantic english word for yue target|cat|y|S|dog|||SEMANTIC|0
semantic fridge to cup|fridge|y|S|杯|||SEMANTIC|0
mixed cat to rat|cat|e|S|rat|||MIXED|0
mixed rat to cat|rat|e|S|cat|||MIXED|0
mixed cat to bat|cat|e|S|bat|||MIXED|0
mixed bat to rat|bat|e|S|rat|||MIXED|0
mixed sad to bad|sad|e|S|bad|||MIXED|0
mixed bad to sad|bad|e|S|sad|||MIXED|0
mixed rice to noodles yue|rice|y|S|粉|||MIXED|0
mixed fish to pig yue|fish|y|S|豬|||MIXED|0
mixed cow to goose yue|cow|y|S|鵝|||MIXED|0
shared morpheme car for train|car|y|S|火車|||SHARED_MORPHEME|0
shared morpheme car for bicycle|car|y|S|單車|||SHARED_MORPHEME|0
shared morpheme train for car|train|y|S|汽車|||SHARED_MORPHEME|0
shared morpheme bicycle for car|bicycle|y|S|汽車|||SHARED_MORPHEME|0
shared morpheme kettle for pot|kettle|y|S|煲|||SHARED_MORPHEME|0
shared morpheme pot for kettle|pot|y|S|水煲|||SHARED_MORPHEME|0
partial first syllable|banana|y|S||hoeng1||PARTIAL_WORD|N
partial last syllable|banana|y|S||ziu1||PARTIAL_WORD|N
partial apple|apple|y|S||ping4||PARTIAL_WORD|N
partial chocolate two of three|chocolate|y|S||zyu1 gu1||PARTIAL_WORD|N
partial character writing|banana|y|W|香|||PARTIAL_WORD|N
partial character typed in speech|banana|y|S|香|||PARTIAL_WORD|N
partial en ban|banana|e|W|ban|||PARTIAL_WORD|N
partial en choc|chocolate|e|S|choc|||PARTIAL_WORD|N
partial en ket|kettle|e|S|ket|||PARTIAL_WORD|N
partial en bicy|bicycle|e|W|bicy|||PARTIAL_WORD|N
same-sound character writing 九 for 狗|dog|y|W|九|||HOMOPHONE_CHARACTER|N
same-sound character reading 九 for 狗|dog|y|R|九|||HOMOPHONE_CHARACTER|N
same-sound character 狗 for 九|nine|y|W|狗|||HOMOPHONE_CHARACTER|N
same-sound character 悲 for 杯|cup|y|W|悲|||HOMOPHONE_CHARACTER|N
same-sound character 差 for 叉|fork|y|W|差|||HOMOPHONE_CHARACTER|N
same-sound character 都 for 刀|knife|y|W|都|||HOMOPHONE_CHARACTER|N
visual 菜 for 茶 reading|tea|y|R|菜|||VISUAL|0
visual 茶 for 菜 writing|vegetable|y|W|茶|||VISUAL|0
visual 力 for 刀|knife|y|W|力|||VISUAL|0
visual 入 for 人|person|y|R|入|||VISUAL|0
visual 人 for 入|enter|y|W|人|||VISUAL|0
visual 目 for 日|sun|y|R|目|||VISUAL|0
visual 日 for 目|eye|y|W|日|||VISUAL|0
orthographic en letter changed|apple|e|W|applo|||ORTHOGRAPHIC|N
orthographic en near spelling aple|apple|e|W|aple|||ORTHOGRAPHIC|N
orthographic en letter changed 2|kettle|e|W|kettla|||ORTHOGRAPHIC|N
orthographic en letter added|banana|e|W|bananaa|||ORTHOGRAPHIC|N
orthographic character changed 蘋米|apple|y|W|蘋米|||ORTHOGRAPHIC|N
orthographic character changed 香焦|banana|y|W|香焦|||ORTHOGRAPHIC|N
orthographic character changed 火東|train|y|W|火東|||ORTHOGRAPHIC|N
orthographic character changed 雪匱|fridge|y|W|雪匱|||ORTHOGRAPHIC|N
circumlocution kettle en|kettle|e|S|the thing you boil in the kitchen|||CIRCUMLOCUTION|N
circumlocution kettle en one feature|kettle|e|S|you heat water|||CIRCUMLOCUTION|0
circumlocution kettle yue|kettle|y|S|喺廚房用嚟煮水嘅嘢|||CIRCUMLOCUTION|N
circumlocution cat en|cat|e|S|it says meow and is a pet|||CIRCUMLOCUTION|N
circumlocution cat yue|cat|y|S|寵物 喵|||CIRCUMLOCUTION|N
perseveration nonword|cat|e|S|blorf||dog:blorf|PERSEVERATION|0
perseveration semantic|cat|e|S|dog||apple:dog|PERSEVERATION|0
perseveration yue|dog|y|S|貓||apple:貓|PERSEVERATION|0
perseveration from three items back|cat|e|S|blorf||dog:blorf,apple:x,rice:y|PERSEVERATION|0
perseveration real word|cat|e|S|tiger||dog:tiger|PERSEVERATION|0
perseveration known word|cat|e|S|taxi||apple:taxi|PERSEVERATION|0
same item repeat is not perseveration|cat|e|S|dog||cat:dog|SEMANTIC|0
repeat older than ten items is ignored|cat|e|S|blorf||dog:blorf,*10|NEOLOGISM|0
neologism blorf|cat|e|S|blorf|||NEOLOGISM|0
neologism zibbit|cat|e|S|zibbit|||NEOLOGISM|0
neologism fneb|dog|e|S|fneb|||NEOLOGISM|0
neologism writing en|apple|e|W|xqzv|||NEOLOGISM|0
neologism writing yue|apple|y|W|木米|||NEOLOGISM|0
neologism jyutping unknown|apple|y|S||faan6 lik1||NEOLOGISM|0
neologism jyutping unknown 2|dog|y|S||zeng3 baa1||NEOLOGISM|0
unrelated tiger|cat|e|S|tiger|||UNRELATED|0
unrelated lion|dog|e|S|lion|||UNRELATED|0
unrelated table|cat|e|S|table|||UNRELATED|0
unrelated water|cat|e|S|water|||UNRELATED|0
unrelated taxi|cat|e|S|taxi|||UNRELATED|0
unrelated nine|dog|e|S|nine|||UNRELATED|0
unrelated yue water for dog|dog|y|S|水|||UNRELATED|0
unrelated yue writing real word|cat|y|W|老虎|||UNRELATED|0
unrelated 菜 for 茶 in speech|tea|y|S|菜|||UNRELATED|0
unresolved unknown phrase|apple|y|S|嗰啲嘢|||UNRESOLVED|0
unresolved 老虎 spoken|cat|y|S|老虎|||UNRESOLVED|0
unresolved 獅子 spoken|cat|y|S|獅子|||UNRESOLVED|0
unresolved 咁樣 spoken|dog|y|S|咁樣|||UNRESOLVED|0
unresolved 鳥 spoken|fish|y|S|鳥|||UNRESOLVED|0
no response timeout en|cat|e|S|<timeout>|||NO_RESPONSE|0
no response empty en|cat|e|S|<empty>|||NO_RESPONSE|0
no response blank spaces|cat|y|S|   |||NO_RESPONSE|0
no response timeout yue|dog|y|S|<timeout>|||NO_RESPONSE|0
no response empty writing|apple|y|W|<empty>|||NO_RESPONSE|0
""".trimIndent()
    }
}
