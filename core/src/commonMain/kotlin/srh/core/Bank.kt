package srh.core

/** One everyday item (word or phrase). Phrases have category "phrase". Carer-added items use the same class. */
class BankItem(
    val id: String, val category: String, val english: String, val yue: String, val jyutping: String,
    val written: String = "", val emoji: String = "❓", val useYue: String = "", val useEn: String = "",
    val loan: Boolean = false, val phonemes: List<String>? = null,
    val difficulty: Int = 2, val distractors: List<String> = emptyList(),
) { val isPhrase get() = category == "phrase" }

/** Everyday item bank: words and phrases, split into training words and never-trained probe words. */
class Bank(val items: List<BankItem>, probeIds: List<String>? = null, baselineIds: List<String>? = null) {
    val words = items.filter { !it.isPhrase }
    val phrases = items.filter { it.isPhrase }
    /** Every third word is a probe: measured at check-ins, never practised, so change in them shows real carry-over. */
    private val builtin = words.filter { !it.id.startsWith("c_") }
    val probes = probeIds?.filter { id -> words.any { it.id == id } } ?: builtin.filterIndexed { i, _ -> i % 3 == 1 }.map { it.id }
    /** Everything practised: built-in words except probes, plus every word the carer added (ids start with c_). */
    val trainable = words.map { it.id }.filter { it !in probes.toSet() }
    /** Check-in set: the first 40 of every other trained word plus spread across categories (deterministic). */
    val baseline = baselineIds?.filter { id -> words.any { it.id == id } && id !in probes.toSet() } ?: builtin.filterIndexed { i, _ -> i % 3 == 0 }.map { it.id }.take(40)
    fun item(id: String) = items.first { it.id == id }
    fun find(id: String) = items.firstOrNull { it.id == id }

    fun lexicon(realWords: Set<String> = emptySet()): Lexicon {
        val concepts = items.map { b ->
            val feats = buildList {
                if (b.useYue.isNotEmpty() || b.useEn.isNotEmpty()) add(Feature(FeatureKind.USE, mapOf(Lang.YUE to listOf(b.useYue).filter { it.isNotEmpty() }, Lang.EN to listOf(b.useEn).filter { it.isNotEmpty() })))
            }
            Concept(b.id, b.category, feats)
        }
        val lex = items.flatMap { b ->
            val forms = buildList {
                add(Form(b.yue, FormKind.SPOKEN, b.jyutping.ifBlank { null }))
                if (b.written.isNotEmpty()) add(Form(b.written, FormKind.WRITTEN_SWC, null))
            }
            listOf(
                Lexeme("${b.id}.yue", b.id, Lang.YUE, forms, b.loan),
                Lexeme("${b.id}.en", b.id, Lang.EN, listOf(Form(Gloss.strip(b.english), FormKind.TEXT, phonemes = b.phonemes))),   // no carer gloss: matched, shown and spoken bare
            )
        }
        return Lexicon(concepts, lex, emptyList(), realWords = realWords)
    }

    fun registerPictures() { items.forEach { TextBank.extraPictures[it.id] = it.emoji } }

    companion object {
        /** ext = pack format: column 10 is difficulty, 11 frequency, 12 distractor ids (no phonemes). Otherwise column 10 holds phonemes (generated BankData). */
        private fun parse(text: String, phrase: Boolean, ext: Boolean = false) = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { l ->
            val r = l.split("|")
            if (phrase) BankItem(r[0], "phrase", r[3], r[1], r[2], emoji = r[4])
            else BankItem(r[0], r[1], r[2], r[3], r[4], r[5], r[6].ifEmpty { "❓" }, r[7], r[8], r[9] == "1",
                phonemes = if (ext) null else r.getOrNull(10)?.split(" ")?.filter { it.isNotEmpty() },
                difficulty = if (ext) r.getOrNull(10)?.toIntOrNull() ?: 2 else 2,
                distractors = if (ext) r.getOrNull(12)?.split(",")?.filter { it.isNotBlank() } ?: emptyList() else emptyList())
        }
        fun default(extra: List<BankItem> = emptyList(), itemsTsv: String = BankData.ITEMS, phrasesTsv: String = BankData.PHRASES, ext: Boolean = false, probeIds: List<String>? = null, baselineIds: List<String>? = null) =
            Bank(parse(itemsTsv, false, ext) + parse(phrasesTsv, true) + extra, probeIds, baselineIds).also { it.registerPictures() }
    }
}
