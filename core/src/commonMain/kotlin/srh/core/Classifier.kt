package srh.core

/**
 * Attempt classifier. Every input is resolved to lexemes, then each error class gets an evidence score and the
 * strongest wins (ties keep the order candidates are added, most specific first). Pure and deterministic.
 * Weak, ambiguous or unjudgeable evidence is flagged for a carer instead of guessed.
 */
class Classifier(private val lex: Lexicon, private val rulings: Rulings = Rulings.PROVISIONAL) {

    fun classify(task: Task, resp: Response, ctx: Context = Context()): Result {
        val target = lex.lexemeFor(task.conceptId, task.lang) ?: error("No ${task.lang} lexeme for ${task.conceptId}")
        val text = resp.text?.trim().orEmpty()
        val jp = resp.jyutping?.let { Jyutping.parse(it) }
        val key = when {
            resp.selectedLexemeId != null -> "id:${resp.selectedLexemeId}"
            jp != null -> Jyutping.key(jp)
            else -> norm(text)
        }
        if (resp.timedOut || (text.isEmpty() && jp == null && resp.selectedLexemeId == null)) {
            return Result(ErrorClass.NO_RESPONSE, Credit.NONE, 1.0, key = "")
        }

        val cands = candidates(text)
        val resolved = resolve(resp, cands, jp, task.conceptId)
        val hit = resolved.firstOrNull { it.conceptId == task.conceptId }
        val other = resolved.firstOrNull { it.conceptId != task.conceptId }
        val speech = resp.modality == Modality.SPEECH
        val hasHan = text.any(::isHan)
        var flags = Flags(codeMixed = hasHan && text.any(::isLatin))
        var phon: Double? = null
        var relation: RelKind? = null
        var exactPron: Boolean? = null
        val ev = mutableListOf<Pair<ErrorClass, Double>>()
        val core = cands.getOrElse(1) { cands.firstOrNull().orEmpty() } // text with function words removed

        // 1. Pronunciation against the target (Cantonese: Jyutping with tone; English: phonemes or letters).
        val tgtSyls = target.forms.mapNotNull { f -> f.jyutping?.let { Jyutping.parse(it) } }
        if (task.lang == Lang.YUE && (speech || jp != null)) {
            val respVariants = if (jp != null) listOf(jp) else (other ?: hit)?.takeIf { it.lang == Lang.YUE }
                ?.forms?.mapNotNull { f -> f.jyutping?.let { Jyutping.parse(it) } }.orEmpty()
            val pairs = respVariants.flatMap { r -> tgtSyls.map { t -> r to t } }
            if (pairs.isNotEmpty()) {
                val p = pairs.maxOf { (r, t) -> Jyutping.sim(r, t) }
                phon = p
                val exact = pairs.any { (r, t) -> Jyutping.key(r) == Jyutping.key(t) }
                exactPron = exact
                if (exact && hit == null) {
                    if (other != null) { ev += ErrorClass.CORRECT to 0.96; flags = flags.with(homophone = true) } else ev += ErrorClass.CORRECT to 1.0
                } else if (!exact && (jp != null || hit == null)) {
                    when {
                        pairs.any { (r, t) -> Jyutping.variantOf(r, t, rulings.mergedTones, rulings) } -> ev += ErrorClass.ACCEPTED_VARIANT to 0.9
                        pairs.any { (r, t) -> Jyutping.toneOnly(r, t) } -> ev += ErrorClass.TONE_ERROR to 0.9
                        p >= rulings.phonologicalMin -> ev += ErrorClass.PHONOLOGICAL to (0.5 + 0.4 * p)
                    }
                    if (other != null) flags = flags.with(realWord = true)
                }
                // First or last syllable(s) only: a partial word, not a made-up word.
                if (hit == null && other == null && !exact) {
                    val partial = pairs.any { (r, t) -> r.size < t.size && (t.take(r.size).map { it.sound + it.tone } == r.map { it.sound + it.tone } || t.takeLast(r.size).map { it.sound + it.tone } == r.map { it.sound + it.tone }) }
                    if (partial) ev += ErrorClass.PARTIAL_WORD to 0.88
                }
            }
        } else if (task.lang == Lang.EN && hit == null) {
            val lang = other?.takeIf { it.lang == Lang.EN }
            val tp = target.forms.firstNotNullOfOrNull { it.phonemes }
            val op = lang?.forms?.firstNotNullOfOrNull { it.phonemes }
            val letters = norm(core)
            phon = when {
                tp != null && op != null -> seqSim(op, tp) { a, b -> if (a == b) 0.0 else 1.0 }
                resp.modality != Modality.WRITING && (lang != null || other == null) && letters.isNotEmpty() && letters.all { it in 'a'..'z' } ->
                    seqSim(norm(lang?.canonical ?: core).toList(), norm(target.canonical).toList()) { a, b -> if (a == b) 0.0 else 1.0 }
                else -> null
            }
            if (phon != null && phon >= rulings.phonologicalMin) {
                ev += ErrorClass.PHONOLOGICAL to (0.5 + 0.4 * phon)
                if (other != null) flags = flags.with(realWord = true)
            }
        }
        // Partial written word (leading characters or letters only).
        if (hit == null && other == null && text.isNotEmpty() && !(task.lang == Lang.YUE && !hasHan)) {
            val n = norm(core)
            val full = target.forms.map { norm(it.text) }
            if (n.length >= (if (hasHan) 1 else 2) && full.any { it.length > n.length && it.startsWith(n) } && (hasHan || task.lang == Lang.EN)) ev += ErrorClass.PARTIAL_WORD to 0.88
        }

        // 2. Evidence from what the response resolved to.
        if (hit != null) {
            if (hit.lang == task.lang) {
                if (!(jp != null && exactPron == false)) ev += ErrorClass.CORRECT to 1.0 // explicit different pronunciation overrides a matching transcript
            } else {
                ev += ErrorClass.TRANSLATION_EQUIVALENT to 0.95
                flags = flags.with(languageSwitch = true, loanword = hit.isLoanword || lex.lexemeFor(hit.conceptId, task.lang)?.isLoanword == true)
            }
        } else {
            if (other != null) {
                relation = lex.relation(other.conceptId, task.conceptId)
                if (!speech && (other.conceptId in target.visualNeighbors || task.conceptId in other.visualNeighbors)) ev += ErrorClass.VISUAL to 0.8
                if (!speech && task.lang == Lang.YUE && other.lang == Lang.YUE && sameSound(target, other)) ev += ErrorClass.HOMOPHONE_CHARACTER to 0.85
                if (task.lang == Lang.YUE && other.lang == Lang.YUE && sharesMorpheme(target, other)) ev += ErrorClass.SHARED_MORPHEME to (if (relation != null) 0.9 else 0.85)
                if (relation != null && phon != null && phon >= rulings.mixedMin) ev += ErrorClass.MIXED to (0.6 + 0.4 * phon)
                if (relation != null) ev += ErrorClass.SEMANTIC to 0.7
                ev += ErrorClass.UNRELATED to 0.5
                if (phon != null && phon >= rulings.phonologicalMin) flags = flags.with(realWord = true)
            } else {
                val hits = featuresHit(task, norm(text))
                val long = if (hasHan) norm(text).length >= 5 else text.split(Regex("\\s+")).size >= 3
                if (hits.isNotEmpty() && (long || hits.size >= 2)) ev += ErrorClass.CIRCUMLOCUTION to minOf(0.85, 0.6 + 0.1 * hits.size)
                if (resp.modality == Modality.WRITING && oneCharOff(norm(core), norm(target.canonical))) ev += ErrorClass.ORTHOGRAPHIC to 0.7
                // Real word or made-up word? Only decidable with a word list; otherwise leave it to the carer.
                val judgeable = lex.realWords.isNotEmpty() && (jp != null || !hasHan || resp.modality == Modality.WRITING)
                if (judgeable && (phon == null || phon < rulings.phonologicalMin)) {
                    val wk = if (jp != null) Jyutping.key(jp) else norm(core)
                    if (wk in lex.realWords) { ev += ErrorClass.UNRELATED to 0.5; flags = flags.with(realWord = true, unlistedWord = true) } else ev += ErrorClass.NEOLOGISM to 0.5
                }
            }
            // Perseveration: the same wrong answer as an earlier item (last 10), never a repeat within the item.
            if (key.isNotEmpty() && ctx.previous.takeLast(rulings.perseverationWindow).any { it.key == key && it.conceptId != task.conceptId }) {
                ev += ErrorClass.PERSEVERATION to 0.85
                flags = flags.with(perseveration = true)
            }
        }
        ev += ErrorClass.UNRESOLVED to 0.3

        val ranked = ev.sortedByDescending { it.second }
        val (best, score) = ranked.first()
        val second = ranked.drop(1).firstOrNull { it.first != best && it.first != ErrorClass.UNRESOLVED }
        val ambiguous = best != ErrorClass.CORRECT && second != null && score - second.second < rulings.ambiguityMargin
        val featHits = if (hit == null) featuresHit(task, norm(text)) else emptyList()
        val credit = when (best) {
            ErrorClass.CORRECT, ErrorClass.ACCEPTED_VARIANT -> Credit.FULL
            ErrorClass.TRANSLATION_EQUIVALENT -> if (ctx.strictLanguage) Credit.NEAR else Credit.FULL
            ErrorClass.TONE_ERROR, ErrorClass.PARTIAL_WORD, ErrorClass.HOMOPHONE_CHARACTER, ErrorClass.ORTHOGRAPHIC -> Credit.NEAR
            ErrorClass.PHONOLOGICAL -> if ((phon ?: 0.0) >= rulings.nearCreditMin) Credit.NEAR else Credit.NONE
            ErrorClass.CIRCUMLOCUTION -> if (featHits.size >= rulings.circumlocutionNearHits) Credit.NEAR else Credit.NONE
            else -> Credit.NONE
        }
        val matched = hit ?: other
        return Result(
            primary = best, credit = credit, score = score,
            relation = if (best == ErrorClass.SEMANTIC || best == ErrorClass.MIXED || best == ErrorClass.SHARED_MORPHEME) relation else null,
            matchedLexemeId = matched?.id, matchedConceptId = matched?.conceptId, matchedForm = hit?.let { formOf(it, cands, jp) },
            phonSim = phon, featuresHit = featHits, flags = flags, ambiguous = ambiguous,
            needsConfirmation = (resp.source == InputSource.ASR && !resp.confirmed) || best == ErrorClass.UNRESOLVED || ambiguous || flags.unlistedWord && best == ErrorClass.UNRELATED ||
                (best == ErrorClass.ACCEPTED_VARIANT && other != null), // a merged tone or relaxed sound that is another real word: ask
            key = key, evidence = ranked,
        )
    }

    private fun Flags.with(codeMixed: Boolean? = null, languageSwitch: Boolean? = null, homophone: Boolean? = null, realWord: Boolean? = null, perseveration: Boolean? = null, loanword: Boolean? = null, unlistedWord: Boolean? = null) =
        Flags(codeMixed ?: this.codeMixed, languageSwitch ?: this.languageSwitch, homophone ?: this.homophone, realWord ?: this.realWord, perseveration ?: this.perseveration, loanword ?: this.loanword, unlistedWord ?: this.unlistedWord)

    /** Lexemes of the first candidate that matches anything, plus the target concept if a later candidate finds it. */
    private fun resolve(resp: Response, cands: List<String>, jp: List<Syl>?, targetConcept: String): List<Lexeme> {
        resp.selectedLexemeId?.let { return listOfNotNull(lex.lexeme(it)) }
        val found = cands.map { lex.find(it) }.toMutableList()
        if (jp != null) found += lex.findJyutping(jp)
        val first = found.firstOrNull { it.isNotEmpty() } ?: return emptyList()
        val target = found.flatten().filter { it.conceptId == targetConcept }
        return (first + target).distinct()
    }

    /** [whole text, text without function words, ...script runs of short code-mixed answers, ...Chinese core after stripping]. Index 1 is the cleaned text. */
    internal fun candidates(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val f = lex.fillers
        val tokens = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val kept = tokens.filter { t -> t.lowercase().replace("'", "").replace("’", "") !in f.english }.ifEmpty { tokens }
        val cleaned = kept.joinToString(" ")
        val out = LinkedHashSet<String>()
        out += text; out += cleaned
        out += cleaned.split(Regex("\\s+")).filter { it.any(::isHan) }.map { stripHan(it) }.filter { it.isNotEmpty() }
        val runs = runs(cleaned)
        if (runs.size in 2..3 && cleaned.any(::isHan) && cleaned.any(::isLatin)) out += runs.map { if (it.any(::isHan)) stripHan(it) else it }
        return out.toList()
    }

    /** Remove a leading copula, numeral or demonstrative, and classifier, and trailing particles. Never empties the word. */
    private fun stripHan(s0: String): String {
        val f = lex.fillers
        var s = s0
        fun dropPrefix(list: List<String>) { for (p in list.sortedByDescending { it.length }) if (s.startsWith(p) && s.length > p.length) { s = s.drop(p.length); return } }
        dropPrefix(f.copulas); dropPrefix(f.numerals); dropPrefix(f.classifiers)
        var changed = true
        while (changed) { changed = false; for (p in f.particles) if (s.endsWith(p) && s.length > p.length) { s = s.dropLast(p.length); changed = true } }
        return s
    }

    private fun runs(text: String): List<String> {
        val out = mutableListOf<String>(); val sb = StringBuilder(); var kind = 0
        fun flush() { if (sb.isNotEmpty()) { out += sb.toString(); sb.clear() } }
        for (c in text) {
            val k = if (isHan(c)) 1 else if (isLatin(c)) 2 else 0
            if (k != kind) flush()
            if (k != 0) sb.append(c)
            kind = k
        }
        flush()
        return out
    }

    private fun formOf(l: Lexeme, cands: List<String>, jp: List<Syl>?): FormKind? {
        val n = cands.map { norm(it) }.toSet()
        l.forms.firstOrNull { norm(it.text) in n }?.let { return it.kind }
        if (jp != null) l.forms.firstOrNull { f -> f.jyutping?.let { Jyutping.parse(it) }?.let { Jyutping.key(it) == Jyutping.key(jp) } == true }?.let { return it.kind }
        return null
    }

    private fun sameSound(target: Lexeme, other: Lexeme): Boolean {
        val t = target.forms.mapNotNull { f -> f.jyutping?.let { Jyutping.parse(it) }?.let(Jyutping::key) }.toSet()
        return other.forms.any { f -> f.jyutping?.let { Jyutping.parse(it) }?.let(Jyutping::key) in t }
    }

    /** A shared character between two different Chinese words where at least one is a compound (火車/汽車, 煲/水煲). */
    private fun sharesMorpheme(target: Lexeme, other: Lexeme): Boolean {
        if (other.conceptId == target.conceptId) return false
        val ts = target.forms.map { it.text.filter(::isHan) }.filter { it.isNotEmpty() }
        val os = other.forms.map { it.text.filter(::isHan) }.filter { it.isNotEmpty() }
        return ts.any { t -> os.any { w -> w != t && (t.length >= 2 || w.length >= 2) && t.any { ch -> ch in w } } }
    }

    private fun featuresHit(task: Task, normText: String): List<FeatureKind> {
        if (normText.isEmpty()) return emptyList()
        return lex.concept(task.conceptId).features.filter { f ->
            f.cues.values.flatten().any { cue -> norm(cue).isNotEmpty() && normText.contains(norm(cue)) }
        }.map { it.kind }.distinct()
    }

    /** Exactly one character inserted, dropped or changed (min word length 2 for Chinese, 3 for letters). */
    private fun oneCharOff(a: String, b: String): Boolean {
        if (a == b || a.isEmpty() || b.isEmpty() || kotlin.math.abs(a.length - b.length) > 1) return false
        if (maxOf(a.length, b.length) < (if (a.any(::isHan)) 2 else 3)) return false
        if (a.length == b.length) return a.indices.count { a[it] != b[it] } == 1
        val (s, l) = if (a.length < b.length) a to b else b to a
        return l.indices.any { l.removeRange(it, it + 1) == s }
    }
}
