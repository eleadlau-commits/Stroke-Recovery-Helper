package srh.games

import srh.core.Lang
import kotlin.random.Random

/**
 * PACE (Promoting Aphasic Communicative Effectiveness), Together mode only. The person and the carer take turns to get a hidden
 * picture across by any means (saying it, gesture, drawing, writing, pointing); the other guesses. What is rated is whether the
 * message got across, and which ways were used, never naming accuracy. The carer models a range of ways on their own turns.
 */
class PaceEngine(
    lang: Lang, private val pool: List<String>, val total: Int = 8, seed: Int = 1, clock: () -> Long = { 0L }, sessionId: String = "pace",
) : GameBase(Game.PACE, lang, 1, clock, sessionId) {
    enum class Who { PERSON, CARER }
    enum class Way { SAID, GESTURE, DREW, WROTE, POINTED, DESCRIBED }
    enum class Outcome { FIRST_TRY, AFTER_QUESTIONS, NOT_YET }
    private val rng = Random(seed)
    private val deck = ArrayDeque(pool.shuffled(rng))
    var turn = 0; private set
    /** Who sends this turn (holds the hidden picture). The person goes first. */
    val sender get() = if (turn % 2 == 0) Who.PERSON else Who.CARER
    var card: String? = deck.removeFirstOrNull(); private set
    /** The picture is face down until the sender is ready, so only they see it. */
    var revealed = false; private set
    private var shownAt = clock()
    override val finished get() = stopped || turn >= total || card == null
    fun reveal() { revealed = true; shownAt = clock() }
    fun done(outcome: Outcome, ways: Set<Way>) {
        val c = card ?: return
        events += "{\"type\":\"pace\",\"session\":\"${sessionId.replace("\"", "")}\",\"at\":${clock()},\"lang\":\"$lang\",\"concept\":\"${c.replace("\"", "")}\",\"sender\":\"$sender\",\"outcome\":\"$outcome\",\"ways\":\"${ways.joinToString(",")}\",\"ms\":${clock() - shownAt}}"
        if (sender == Who.PERSON) { asked++; if (outcome != Outcome.NOT_YET) correct++ }
        turn++; revealed = false
        if (deck.isEmpty()) deck.addAll(pool.shuffled(rng))
        card = deck.removeFirstOrNull()
    }
}
