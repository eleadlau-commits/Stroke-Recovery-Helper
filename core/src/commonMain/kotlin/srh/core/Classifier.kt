package srh.core

/**
 * Attempt classifier. Every input is resolved to lexemes, then each error class gets an evidence score
 * and the strongest wins (ties keep the order candidates are added, most specific first). Pure and deterministic.
 * Weak evidence stays UNRESOLVED so a carer decides, rather than the app guessing.
 */
class Classifier(private val lex: Lexicon) {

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
        val resolved = resolve(resp, cands, jp).sortedBy { if (it.conceptId == task.conceptId) 0 else 1 }
        val hit = resolved.firstOrNull { it.conceptId == task.conceptId }
        val other = resolved.firstOrNull { it.conceptId != task.conceptId }
        val codeMixed = text.any(::isHan) && text.any(::isLatin)
        val speech = resp.modality == Modality.SPEECH
        val ev = mutableListOf<Pair<ErrorClass, Double>>()
        var flags = Flags(codeMixed = codeMixed)
        var phon: Double? = null
        var matchedForm: FormKind? = null
        var relation: RelKind? = null
        var exactPron: Boolean? = null

        // Pronunciation of the response against the target (Cantonese: Jyutping with tone; English: phonemes or letters).
        val tgtSyls = target.forms.mapNotNull { f -> f.jyutping?.let { Jyutping.parse(it) } }
        if (task.lang == Lang.YUE && (speech || jp != null)) {
            val respVariants = if (jp != null) listOf(jp) else (other ?: hit)?.takeIf { it.lang == Lang.YUE }
                ?.forms?.mapNotNull { f -> f.jyutping?.let { Jyutping.parse(it) } }.orEmpty()
            val pairs = respVariants.flatMap { r -> tgtSyls.map { t -> r to t } }
            if (pairs.isNotEmpty()) {
                phon = pairs.maxOf { (r, t) -> Jyutping.sim(r, t) }
                val exact = pairs.any { (r, t) -> Jyutping.key(r) == Jyutping.key(t) }
                exactPron = exact
                val real = other != null
                if (exact && hit == null) {
                    if (real) { ev += ErrorClass.CORRECT to 0.96; flags = flags.copy2(homophone = true) }
                    else ev += ErrorClass.CORRECT to 1.0
                } else if (!exact && (jp != null || hit == null)) {
                    if (pairs.any { (r, t) -> Jyutping.toneOnly(r, t) }) ev += ErrorClass.TONE_ERROR to 0.9
                    else if (pairs.any { (r, t) -> Jyutping.lazyEquivalent(r, t) }) ev += ErrorClass.ACCEPTED_VARIANT to 0.9
                    else if (phon >= 0.6) ev += ErrorClass.PHONOLOGICAL to (0.5 + 0.4 * phon)
                    if (real) flags = flags.copy2(realWord = true)
                }
            }
        } else if (task.lang == Lang.EN && hit == null) {
            val lang = other?.takeIf { it.lang == Lang.EN }
            val tp = target.forms.firstNotNullOfOrNull { it.phonemes }
            val op = lang?.forms?.firstNotNullOfOrNull { it.phonemes }
            phon = when {
                tp != null && op != null -> seqSim(op, tp) { a, b -> if (a == b) 0.0 else 1.0 }
                resp.modality != Modality.WRITING && (lang != null || other == null) && norm(text).all { it in 'a'..'z' } && norm(text).isNotEmpty() ->
                    seqSim(norm(lang?.canonical ?: text).toList(), norm(target.canonical).toList()) { a, b -> if (a == b) 0.0 else 1.0 }
                else -> null
            }
            if (phon != null && phon >= 0.6) {
                ev += ErrorClass.PHONOLOGICAL to (0.5 + 0.4 * phon)
                if (other != null) flags = flags.copy2(realWord = true)
            }
        }

        if (hit != null) {
            matchedForm = formOf(hit, cands, jp)
            if (hit.lang == task.lang) {
                // An explicit pronunciation that differs from the target overrides a matching transcript.
                if (!(jp != null && exactPron == false)) ev += ErrorClass.CORRECT to 1.0
            } else {
                ev += ErrorClass.TRANSLATION_EQUIVALENT to 0.95
                flags = flags.copy2(languageSwitch = true)
            }
        } else {
            if (other != null) {
                relation = lex.relation(other.conceptId, task.conceptId)
                if (!speech && (other.conceptId in target.visualNeighbors || task.conceptId in other.visualNeighbors)) ev += ErrorClass.VISUAL to 0.8
                if (task.lang == Lang.YUE && sharesMorpheme(target, other)) ev += ErrorClass.SHARED_MORPHEME to (if (relation != null) 0.9 else 0.85)
                if (relation != null && phon != null && phon >= 0.5) ev += ErrorClass.MIXED to (0.6 + 0.4 * phon)
                if (relation != null) ev += ErrorClass.SEMANTIC to 0.7
                ev += ErrorClass.UNRELATED to 0.5
                if (flags.realWord.not() && phon != null && phon >= 0.6) flags = flags.copy2(realWord = true)
            } else {
                val hits = featuresHit(task, norm(text))
                val long = if (text.any(::isHan)) norm(text).length >= 5 else text.split(Regex("\\s+")).size >= 3
                if (hits.isNotEmpty() && (long || hits.size >= 2)) ev += ErrorClass.CIRCUMLOCUTION to minOf(0.85, 0.6 + 0.1 * hits.size)
                if (resp.modality == Modality.WRITING && text.isNotEmpty() && oneCharOff(norm(text), norm(target.canonical))) ev += ErrorClass.ORTHOGRAPHIC to 0.7
                if (phon != null && phon < 0.6) ev += ErrorClass.NEOLOGISM to 0.5
                if (phon == null && resp.modality == Modality.WRITING && text.isNotEmpty()) ev += ErrorClass.NEOLOGISM to 0.45
            }
            if (key.isNotEmpty() && ctx.previousKeys.lastOrNull() == key) {
                ev += ErrorClass.PERSEVERATION to 0.85
                flags = flags.copy2(perseveration = true)
            }
        }
        ev += ErrorClass.UNRESOLVED to 0.3
        if (relation != null && other == null) relation = null

        val ranked = ev.sortedByDescending { it.second }
        val (best, score) = ranked.first()
        val featHits = if (hit == null) featuresHit(task, norm(text)) else emptyList()
        val credit = when (best) {
            ErrorClass.CORRECT, ErrorClass.ACCEPTED_VARIANT -> Credit.FULL
            ErrorClass.TRANSLATION_EQUIVALENT -> if (ctx.strictLanguage) Credit.NEAR else Credit.FULL
            ErrorClass.TONE_ERROR -> Credit.NEAR
            ErrorClass.PHONOLOGICAL -> if ((phon ?: 0.0) >= 0.8) Credit.NEAR else Credit.NONE
            ErrorClass.CIRCUMLOCUTION -> if (featHits.size >= 2) Credit.NEAR else Credit.NONE
            else -> Credit.NONE
        }
        val matched = hit ?: other
        return Result(
            primary = best, credit = credit, score = score,
            relation = if (best == ErrorClass.SEMANTIC || best == ErrorClass.MIXED || best == ErrorClass.SHARED_MORPHEME) relation else null,
            matchedLexemeId = matched?.id, matchedConceptId = matched?.conceptId, matchedForm = matchedForm,
            phonSim = phon, featuresHit = featHits, flags = flags,
            needsConfirmation = (resp.source == InputSource.ASR && !resp.confirmed) || best == ErrorClass.UNRESOLVED,
            key = key, evidence = ranked,
        )
    }

    private fun Flags.copy2(codeMixed: Boolean? = null, languageSwitch: Boolean? = null, homophone: Boolean? = null, realWord: Boolean? = null, perseveration: Boolean? = null) =
        Flags(codeMixed ?: this.codeMixed, languageSwitch ?: this.languageSwitch, homophone ?: this.homophone, realWord ?: this.realWord, perseveration ?: this.perseveration)

    private fun resolve(resp: Response, cands: List<String>, jp: List<Syl>?): List<Lexeme> {
        resp.selectedLexemeId?.let { return listOfNotNull(lex.lexeme(it)) }
        val out = LinkedHashSet<Lexeme>()
        for (c in cands) out += lex.find(c)
        if (jp != null) out += lex.findJyutping(jp)
        return out.toList()
    }

    /** Whole text, text without articles and classifiers, and (for short code-mixed answers) its script runs. */
    private fun candidates(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        out += text
        val noArticles = text.split(Regex("\\s+")).filter { it.lowercase() !in setOf("a", "an", "the") }.joinToString(" ")
        out += noArticles
        for (p in listOf("一個", "呢個", "嗰個", "一隻", "個", "隻")) if (noArticles.startsWith(p) && noArticles.length > p.length) out += noArticles.drop(p.length)
        val runs = runs(text)
        if (runs.size in 2..3) out += runs
        return out.toList()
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

    private fun sharesMorpheme(target: Lexeme, other: Lexeme): Boolean {
        val o = lex.lexemeFor(other.conceptId, Lang.YUE) ?: return false
        if (o.conceptId == target.conceptId) return false
        val tc = target.forms.map { it.text.filter(::isHan) }.filter { it.length >= 2 }
        val oc = o.forms.map { it.text.filter(::isHan) }.filter { it.length >= 1 }
        if (tc.isEmpty()) return false
        // Any character of a target compound appearing in another concept's word (compound or single-character) counts.
        return tc.any { t -> oc.any { w -> w != t && t.any { ch -> ch in w } } } ||
            (oc.filter { it.length >= 2 }.any { w -> target.forms.map { it.text.filter(::isHan) }.any { t -> t != w && w.any { ch -> ch in t } } })
    }

    private fun featuresHit(task: Task, normText: String): List<FeatureKind> {
        if (normText.isEmpty()) return emptyList()
        return lex.concept(task.conceptId).features.filter { f ->
            f.cues.values.flatten().any { cue -> norm(cue).isNotEmpty() && normText.contains(norm(cue)) }
        }.map { it.kind }.distinct()
    }

    private fun oneCharOff(a: String, b: String): Boolean {
        if (a == b || a.isEmpty() || b.isEmpty() || a.length != b.length || a.length < 2) return false
        return a.indices.count { a[it] != b[it] } == 1
    }
}
