package srh.placement

import srh.core.*
import kotlin.random.Random

/**
 * First-run placement assessment, run by the carer (Together mode). About 10 to 15 minutes, adaptive, stops early when a part is too hard.
 * Not a diagnosis and not a test of the person: it only picks starting levels and a sensible home layout. The patient only ever sees pictures and calm prompts.
 */
enum class Domain(val label: String) {
    NAMING("Naming"), COMPREHENSION("Understanding words"), REPETITION("Repeating words"), READING("Reading words"),
    WRITING("Writing words"), YESNO("Yes / No answers"), SPAN("Memory for a sequence"),
    SCANNING("Visual scanning"), PATTERN("Patterns and sequences"),
}
enum class StepKind { JUDGED, PICK, YESNO, SPAN }

/** One thing to show. For JUDGED steps the carer taps what happened; PICK, YESNO and SPAN are scored by the app. */
class Step(
    val domain: Domain, val lang: Lang, val kind: StepKind, val concept: String, val number: Int, val of: Int,
    /** PICK: pictures to choose from. SPAN: the pictures to tap (the sequence is shown first, in `sequence`). */
    val options: List<String> = emptyList(), val sequence: List<String> = emptyList(),
    /** YESNO: the word shown with the picture, and whether the right answer is yes. */
    val shownWord: String? = null, val expectedYes: Boolean = false,
    /** Plain instruction for the carer, never shown to the patient. */
    val carerNote: String = "",
    /** YESNO: when the answer is no, the concept whose word is shown instead of the picture's (logged with its closeness). */
    val foil: String? = null,
)

class DomainScore(val domain: Domain, val lang: Lang?, val n: Int, val full: Int, val near: Int, val level: Int, val skipped: Boolean, val reliable: Boolean = true) {
    val score get() = if (n == 0) 0.0 else (full + 0.5 * near) / n
}

class PlacementResult(
    val scores: List<DomainScore>, val homeFocus: String, val matchStart: Int, val matchMax: Int,
    val noSpeech: Boolean, val gentle: Boolean, val audioOnly: Boolean, val startWithCopy: Boolean, val summary: List<String>,
    /** Starting level per game, only for games whose area was tested. */
    val gameLevels: Map<srh.games.Game, Int> = emptyMap(),
) {
    fun level(d: Domain, lang: Lang? = null) = scores.filter { it.domain == d && !it.skipped && (lang == null || it.lang == lang) }.maxOfOrNull { it.level }
}

class PlacementEngine(
    private val bank: Bank, private val lex: Lexicon, val langs: List<Lang>,
    private val usable: (String) -> Boolean = { true }, seed: Int = 1, private val clock: () -> Long = { 0L }, val sessionId: String = "placement",
    private val include: List<Domain> = Domain.values().toList(),
) {
    private val rnd = Random(seed)
    private val pool = bank.words.filter { usable(it.id) && lex.lexemeFor(it.id, Lang.YUE) != null }
    private val events = mutableListOf<String>()
    private var drained = 0

    private class Part(val domain: Domain, val lang: Lang)
    private val parts: List<Part> = buildList {
        for (d in include) when (d) {
            Domain.NAMING -> langs.forEach { add(Part(d, it)) }
            Domain.SPAN -> add(Part(d, langs.first()))
            else -> add(Part(d, langs.first()))
        }
    }
    private var partIx = 0
    private var stepNo = 0
    private var cur: Step? = null
    private val used = mutableSetOf<String>()
    private val counts = mutableMapOf<Int, IntArray>()   // part index -> [n, full, near]
    private val skipped = mutableSetOf<Int>()
    private val unreliable = mutableSetOf<Int>()
    private var missRun = 0
    private var diff = 2
    private var spanLen = 2; private var spanTry = 0; private var spanBest = 0; private var spanDone = false
    private var yesCorrect = 0

    private fun caps(d: Domain) = when (d) { Domain.NAMING -> 10; Domain.COMPREHENSION -> 8; Domain.REPETITION -> 6; Domain.READING -> 6; Domain.WRITING -> 4; Domain.YESNO -> 8; Domain.SPAN -> 8; Domain.SCANNING -> 5; Domain.PATTERN -> 5 }
    val totalParts get() = parts.size
    val partNumber get() = minOf(partIx + 1, parts.size)
    val finished get() = partIx >= parts.size
    val currentDomain: Domain? get() = parts.getOrNull(partIx)?.domain

    private fun count() = counts.getOrPut(partIx) { IntArray(3) }
    /** After every answer: move on at once when this part is complete or the person has missed three in a row. */
    private fun settle() {
        if (finished) return
        val d = parts[partIx].domain
        if (stepNo >= caps(d) || (missRun >= 3 && d != Domain.YESNO && d != Domain.SPAN) || (d == Domain.SPAN && spanDone)) nextPart()
    }
    private fun nextPart() { partIx++; stepNo = 0; missRun = 0; diff = 2; cur = null; used.clear(); spanLen = 2; spanTry = 0; spanDone = false; yesCorrect = 0 }

    /** Skip the rest of this part (for example writing when the person cannot hold a pen). Scored as not done, never as a failure. */
    fun skipPart() { if (!finished) { skipped += partIx; log("skip", parts[partIx].domain, parts[partIx].lang, null, null); nextPart() } }

    private fun wordLen(id: String, l: Lang) = lex.lexemeFor(id, l)?.canonical?.let { if (l == Lang.YUE) it.count { c -> isHan(c) } else it.count { c -> c.isLetter() } } ?: 1
    private fun sylCount(id: String): Int = lex.lexemeFor(id, Lang.YUE)?.forms?.firstNotNullOfOrNull { it.jyutping }?.let { Jyutping.parse(it)?.size } ?: 1
    private fun pickDistractors(target: String, n: Int): List<String> {
        val cat = lex.concept(target).category
        val seen = mutableSetOf(TextBank.picture(target))
        val same = pool.filter { it.id != target && it.category == cat }.shuffled(rnd)
        val other = pool.filter { it.id != target && it.category != cat }.shuffled(rnd)
        val out = mutableListOf<String>()
        for (b in same.take(2) + other) { if (out.size >= n) break; if (seen.add(TextBank.picture(b.id))) out += b.id }
        return out
    }
    private fun nextWord(pred: (BankItem) -> Boolean, order: Comparator<BankItem>? = null): String? {
        val c = pool.filter { it.id !in used && pred(it) }.let { if (order != null) it.sortedWith(order) else it.shuffled(rnd) }
        return c.firstOrNull()?.id?.also { used += it }
    }

    fun current(): Step? {
        if (finished) return null
        cur?.let { return it }
        var guard = 0
        while (!finished && cur == null && guard++ < 50) {
            val p = parts[partIx]; val cap = caps(p.domain)
            if (stepNo >= cap || (missRun >= 3 && p.domain != Domain.YESNO && p.domain != Domain.SPAN) || (p.domain == Domain.SPAN && spanDone)) { nextPart(); continue }
            val no = stepNo + 1
            cur = when (p.domain) {
                Domain.NAMING -> nextWord({ it.difficulty == diff }) ?: nextWord({ true })
                Domain.COMPREHENSION -> nextWord({ true })
                Domain.REPETITION -> { val want = listOf(1, 1, 2, 2, 3, 4)[stepNo.coerceAtMost(5)]; nextWord({ sylCount(it.id) == want }) ?: nextWord({ true }) }
                Domain.READING -> { val want = listOf(1, 2, 2, 3, 3, 4)[stepNo.coerceAtMost(5)]; nextWord({ wordLen(it.id, p.lang) == want }) ?: nextWord({ true }) }
                Domain.WRITING -> { val want = listOf(1, 2, 2, 3)[stepNo.coerceAtMost(3)]; nextWord({ wordLen(it.id, p.lang) == want }) ?: nextWord({ true }) }
                Domain.YESNO -> nextWord({ true })
                Domain.SCANNING -> nextWord({ true })
                Domain.PATTERN -> nextWord({ true })
                Domain.SPAN -> null
            }?.let { id ->
                when (p.domain) {
                    Domain.NAMING -> Step(p.domain, p.lang, StepKind.JUDGED, id, no, cap, carerNote = "Show the picture and wait about 10 seconds. Tap what happened. No hints.")
                    Domain.COMPREHENSION -> Step(p.domain, p.lang, StepKind.PICK, id, no, cap, options = (pickDistractors(id, 3) + id).shuffled(rnd), carerNote = "The word is spoken; the person points to or taps the picture.")
                    Domain.REPETITION -> Step(p.domain, p.lang, StepKind.JUDGED, id, no, cap, carerNote = "Say the word clearly once and ask them to repeat it. Tap what you heard.")
                    Domain.READING -> Step(p.domain, p.lang, StepKind.JUDGED, id, no, cap, shownWord = lex.lexemeFor(id, p.lang)?.canonical, carerNote = "The written word is shown. Ask them to read it aloud. Tap what you heard.")
                    Domain.WRITING -> Step(p.domain, p.lang, StepKind.JUDGED, id, no, cap, carerNote = "Show the picture. Ask them to write the word (or copy it from the card). Tap what you see; skip if they cannot hold a pen.")
                    Domain.YESNO -> { val yes = listOf(true, false, false, true, true, false, true, false)[stepNo % 8]; val other = pickDistractors(id, 1).first()
                        Step(p.domain, p.lang, StepKind.YESNO, id, no, cap, shownWord = lex.lexemeFor(if (yes) id else other, p.lang)?.canonical, expectedYes = yes, carerNote = "Picture and word are shown. They answer Yes or No.", foil = if (yes) null else other) }
                    Domain.SCANNING -> { val n = listOf(5, 5, 8, 8, 11)[stepNo.coerceAtMost(4)]
                        Step(p.domain, p.lang, StepKind.PICK, id, no, cap, options = (pickDistractors(id, n) + id).shuffled(rnd), carerNote = "Say the word. The person finds the picture among all the others and taps it.") }
                    Domain.PATTERN -> {
                        val others = pickDistractors(id, 3); val b = others.getOrNull(0) ?: id; val c3 = others.getOrNull(1) ?: b
                        val seq = when (stepNo) { 0, 1 -> listOf(id, b, id, b); 2, 3 -> listOf(id, id, b, id, id); else -> listOf(id, b, c3, id, b) }
                        val answer = when (stepNo) { 0, 1 -> id; 2, 3 -> b; else -> c3 }
                        val wrong = (listOf(id, b, c3) + pickDistractors(id, 3)).filter { TextBank.picture(it) != TextBank.picture(answer) }.distinctBy { TextBank.picture(it) }.take(2)
                        Step(p.domain, p.lang, StepKind.PICK, answer, no, cap, options = (wrong + answer).shuffled(rnd), sequence = seq, carerNote = "Point along the row and ask: what comes next? The person taps the picture that fits.") }
                    else -> error("unreachable")
                }
            } ?: if (p.domain == Domain.SPAN) {
                val seq = pool.shuffled(rnd).distinctBy { TextBank.picture(it.id) }.take(maxOf(spanLen + 2, 6)).map { it.id }
                Step(p.domain, p.lang, StepKind.SPAN, seq.first(), no, cap, options = seq.shuffled(rnd), sequence = seq.take(spanLen), carerNote = "Watch the pictures light up, then tap them in the same order.")
            } else { nextPart(); null }
        }
        return cur
    }

    private fun log(type: String, d: Domain, l: Lang?, concept: String?, extra: String?) {
        events += "{\"type\":\"placement\",\"session\":\"$sessionId\",\"event\":\"$type\",\"at\":${clock()},\"domain\":\"$d\"" + (l?.let { ",\"lang\":\"$it\"" } ?: "") + (concept?.let { ",\"concept\":\"$it\"" } ?: "") + (extra?.let { ",$it" } ?: "") + "}"
    }
    private fun finishStep(credit: Credit, extra: String? = null) {
        val s = cur ?: return; val c = count(); c[0]++
        when (credit) { Credit.FULL -> c[1]++; Credit.NEAR -> c[2]++; else -> {} }
        missRun = if (credit == Credit.NONE) missRun + 1 else 0
        // Placement is carer-run, no cues: every item is logged with the carer present, plus how close the wrong options were (schema v2).
        val foils = when { s.kind == StepKind.PICK -> s.options; s.foil != null -> listOf(s.foil); else -> emptyList() }
        val meta = TrialLog.common("NONE", Assist.CARER_PRESENT, true) + (if (foils.isEmpty()) "" else ",\"foils\":${TrialLog.foilsJson(lex, s.concept, foils, s.lang)}")
        log("item", s.domain, s.lang, s.concept, "\"credit\":\"$credit\"" + (extra?.let { ",$it" } ?: "") + ",$meta")
        if (s.domain == Domain.NAMING) diff = if (credit == Credit.FULL) minOf(3, diff + 1) else if (credit == Credit.NONE) maxOf(1, diff - 1) else diff
        stepNo++; cur = null; settle()
    }

    /** JUDGED steps: the carer taps what happened. */
    fun judge(v: Verdict) { if (cur?.kind != StepKind.JUDGED) return
        finishStep(when (v) { Verdict.RIGHT -> Credit.FULL; Verdict.CLOSE -> Credit.NEAR; else -> Credit.NONE }, "\"verdict\":\"$v\"") }
    /** PICK step: the person chose a picture. Returns true when right. */
    fun pick(id: String): Boolean { val s = cur ?: return false; if (s.kind != StepKind.PICK) return false
        val ok = id == s.concept; finishStep(if (ok) Credit.FULL else Credit.NONE, "\"picked\":\"$id\""); return ok }
    /** YESNO step: the person answered. */
    fun yesNo(yes: Boolean): Boolean { val s = cur ?: return false; if (s.kind != StepKind.YESNO) return false
        val ok = yes == s.expectedYes; if (ok) yesCorrect++; finishStep(if (ok) Credit.FULL else Credit.NONE, "\"answeredYes\":$yes"); return ok }
    /** SPAN step: the pictures tapped, in order. Two tries per length; the length goes up after a success. */
    fun span(tapped: List<String>): Boolean { val s = cur ?: return false; if (s.kind != StepKind.SPAN) return false
        val ok = tapped == s.sequence
        log("span", Domain.SPAN, s.lang, null, "\"length\":$spanLen,\"correct\":$ok," + TrialLog.common("NONE", Assist.CARER_PRESENT, true))
        val c = count(); c[0]++
        if (ok) { c[1]++; spanBest = maxOf(spanBest, spanLen); spanLen++; spanTry = 0; if (spanLen > 5) spanDone = true }
        else { spanTry++; if (spanTry >= 2) spanDone = true }
        stepNo++; cur = null; settle(); return ok }

    fun drainLog(): List<String> = events.drop(drained).also { drained = events.size }

    private fun levelOf(score: Double) = when { score < 0.1 -> 0; score < 0.35 -> 1; score < 0.6 -> 2; score < 0.85 -> 3; else -> 4 }

    fun result(): PlacementResult {
        val scores = parts.mapIndexed { i, p ->
            val c = counts[i] ?: IntArray(3); val sk = i in skipped || (c[0] == 0)
            when (p.domain) {
                Domain.SPAN -> DomainScore(p.domain, null, c[0], c[1], 0, if (c[0] == 0) 0 else spanBest.coerceAtLeast(1).let { when { spanBest >= 5 -> 4; spanBest >= 4 -> 3; spanBest >= 3 -> 2; spanBest >= 2 -> 1; else -> 0 } }, sk)
                Domain.YESNO -> { val sc = if (c[0] == 0) 0.0 else c[1].toDouble() / c[0]; DomainScore(p.domain, p.lang, c[0], c[1], 0, levelOf(sc), sk, reliable = c[0] >= 4 && sc >= 0.75) }
                else -> { val s = DomainScore(p.domain, p.lang, c[0], c[1], c[2], 0, sk); DomainScore(p.domain, p.lang, c[0], c[1], c[2], levelOf(s.score), sk) }
            }
        }
        fun lv(d: Domain): Int? = scores.filter { it.domain == d && !it.skipped }.maxOfOrNull { it.level }
        val naming = lv(Domain.NAMING) ?: 0; val comp = lv(Domain.COMPREHENSION) ?: 2; val read = lv(Domain.READING); val span = lv(Domain.SPAN)
        val yn = scores.firstOrNull { it.domain == Domain.YESNO && !it.skipped }
        val ynReliable = yn?.reliable ?: true
        val matchMax = when { comp <= 1 -> 2; comp == 2 -> 3; else -> 4 }
        val noSpeech = naming <= 0 && ynReliable
        val gentle = (span != null && span <= 1) || (naming <= 1 && comp <= 2)
        val audioOnly = read != null && read <= 0 && comp >= 2
        val focus = when { naming <= 1 && comp <= 2 -> "board"; naming >= 3 && (read ?: 0) >= 3 -> "stories"; else -> "words" }
        val scan = lv(Domain.SCANNING); val pat = lv(Domain.PATTERN); val wr = lv(Domain.WRITING)
        fun g(game: srh.games.Game, l: Int?): Pair<srh.games.Game, Int>? = l?.let { game to (1 + (it * (game.maxLevel - 1)) / 4) }
        val gl = listOfNotNull(
            *listOf(srh.games.Game.ACTION, srh.games.Game.CATEGORY, srh.games.Game.LINK, srh.games.Game.WEB, srh.games.Game.YESNO, srh.games.Game.FOLLOW, srh.games.Game.FAMILY, srh.games.Game.SCRIPT).map { g(it, lv(Domain.COMPREHENSION)) }.toTypedArray(),
            *listOf(srh.games.Game.ANSWER, srh.games.Game.STORY, srh.games.Game.SENTENCE, srh.games.Game.ORIENT, srh.games.Game.CALC, srh.games.Game.CLOCK, srh.games.Game.MATCHCLOCK, srh.games.Game.MONEY, srh.games.Game.DESCRIBE).map { g(it, read ?: lv(Domain.COMPREHENSION)?.let { x -> minOf(x, 2) }) }.toTypedArray(),
            *listOf(srh.games.Game.SHOPPING, srh.games.Game.PAIRS, srh.games.Game.SEQUENCE).map { g(it, span) }.toTypedArray(),
            *listOf(srh.games.Game.PATTERN, srh.games.Game.ODD, srh.games.Game.STEPS).map { g(it, pat) }.toTypedArray(),
            g(srh.games.Game.SCAN, scan), g(srh.games.Game.WRITE, wr),
        ).toMap()
        val lines = buildList {
            add("This only sets where to start. It is not a diagnosis, and a tired day can lower every score.")
            scores.filter { !it.skipped }.forEach { add("${it.domain.label}${it.lang?.let { l -> " (${if (l == Lang.YUE) "Cantonese" else "English"})" } ?: ""}: level ${it.level} of 4" + if (!it.reliable) " (answers were not consistent)" else "") }
            scores.filter { it.skipped }.forEach { add("${it.domain.label}: not done") }
            add(when (focus) { "board" -> "Suggested home: Talk board first, with Yes / No answers and 2 pictures at a time. Build up slowly."
                "stories" -> "Suggested home: sentences, stories and writing alongside word practice."
                else -> "Suggested home: word practice with Today, then games." })
            if (noSpeech) add("Say it will use Yes / No questions (no speech needed).")
            if (audioOnly) add("Written words are hidden in Match and Say it; words are heard instead.")
            if (gentle) add("Gentle mode is suggested: shorter rounds and fewer choices.")
        }
        return PlacementResult(scores, focus, matchMax, matchMax, noSpeech, gentle, audioOnly, naming <= 2, lines + (if (gl.isNotEmpty()) listOf("Games will start at level ${gl.values.min()} to ${gl.values.max()} depending on the area (you can change each in Settings > Games).") else emptyList()), gl)
    }

    /** One log line holding the whole result, for monthly comparison in analytics. */
    fun resultLine(): String {
        val r = result()
        val lv = r.scores.joinToString(",") { "\"${it.domain}${it.lang?.let { l -> "_$l" } ?: ""}\":${if (it.skipped) -1 else it.level}" }
        return "{\"type\":\"placementresult\",\"session\":\"$sessionId\",\"at\":${clock()},\"levels\":{$lv},\"focus\":\"${r.homeFocus}\",\"noSpeech\":${r.noSpeech},\"gentle\":${r.gentle},\"audioOnly\":${r.audioOnly}}"
    }
}
