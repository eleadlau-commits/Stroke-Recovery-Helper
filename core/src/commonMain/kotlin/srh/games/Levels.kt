package srh.games

import srh.core.Lang

/** Reads the shared append-only log for game events. Tolerant: unreadable lines are skipped. */
object GameLog {
    private fun field(l: String, k: String): String? = Regex("\"$k\":(\"((?:[^\"\\\\]|\\\\.)*)\"|[-0-9.a-z]+)").find(l)?.let { it.groupValues[2].ifEmpty { it.groupValues[1] } }
    class Ev(val type: String, val game: Game, val at: Long, val level: Int, val correct: Boolean?, val latency: Long, val left: Int, val right: Int, val leftMs: Long, val rightMs: Long, val asked: Int)

    fun events(lines: List<String>): List<Ev> = lines.mapNotNull { l ->
        runCatching {
            val t = field(l, "type") ?: return@runCatching null
            if (t != "game" && t != "gamelevel") return@runCatching null
            Ev(t, Game.valueOf(field(l, "game")!!), field(l, "at")?.toLong() ?: 0L, field(l, "level")?.toInt() ?: 1, field(l, "correct")?.toBooleanStrictOrNull(),
                field(l, "latencyMs")?.toLong() ?: 0L, field(l, "left")?.toInt() ?: 0, field(l, "right")?.toInt() ?: 0, field(l, "leftMs")?.toLong() ?: 0L, field(l, "rightMs")?.toLong() ?: 0L, field(l, "asked")?.toInt() ?: 0)
        }.getOrNull()
    }

    /** The level to start each game at: where the last session ended (1 if never played). */
    fun levels(lines: List<String>): Map<Game, Int> = events(lines).filter { it.type == "gamelevel" }.sortedBy { it.at }.associate { it.game to it.level }

    class Summary(
        val game: Game, val sessions: Int, val questions: Int, val correct: Int, val level: Int, val lastAt: Long,
        /** Recent right-rate 0..100, over the last 20 questions. */
        val recentPercent: Int,
        /** Scanning only: average seconds to clear the left and right sides, over the last 10 rounds. */
        val leftSec: Double?, val rightSec: Double?,
    ) {
        /** Plain words for the carer, never shown to the patient. */
        val note: String get() = when {
            questions == 0 -> "Not played yet"
            leftSec != null && rightSec != null && leftSec > rightSec * 1.5 + 1 -> "Left side is taking noticeably longer than the right"
            leftSec != null && rightSec != null && rightSec > leftSec * 1.5 + 1 -> "Right side is taking noticeably longer than the left"
            recentPercent >= 85 -> "Going well; the level will rise"
            recentPercent < 50 -> "Finding this hard; the level will ease"
            else -> "Steady"
        }
    }

    fun summary(lines: List<String>): List<Summary> {
        val ev = events(lines)
        return Game.values().map { g ->
            val mine = ev.filter { it.game == g }
            val q = mine.filter { it.type == "game" }.sortedBy { it.at }
            val lv = mine.filter { it.type == "gamelevel" }.sortedBy { it.at }
            val recent = q.takeLast(20)
            val scan = if (g == Game.SCAN) q.takeLast(10).filter { it.left > 0 && it.right > 0 } else emptyList()
            Summary(g, maxOf(lv.count { it.asked > 0 }, if (q.isEmpty()) 0 else 1), q.size, q.count { it.correct == true }, (lv + q).maxByOrNull { it.at }?.level ?: 1, (q.lastOrNull()?.at ?: 0L),
                if (recent.isEmpty()) 0 else recent.count { it.correct == true } * 100 / recent.size,
                if (scan.isEmpty()) null else scan.map { it.leftMs }.average() / 1000.0, if (scan.isEmpty()) null else scan.map { it.rightMs }.average() / 1000.0)
        }
    }

    /** Games ordered for the patient's home: ones played least recently come first, so the day varies. */
    fun suggestOrder(lines: List<String>, enabled: Set<Game>): List<Game> {
        val last = summary(lines).associate { it.game to it.lastAt }
        return Game.values().filter { it in enabled }.sortedBy { last[it] ?: 0L }
    }

    /**
     * The game for a short "today" round: pick the domain played least recently (ties: the one going worst), then the game in it played least recently.
     * [available] is what can run right now (enabled, and for example enough people photos).
     */
    fun todayPick(lines: List<String>, available: Set<Game>): Game? {
        val sums = summary(lines).filter { it.game in available }
        if (sums.isEmpty()) return null
        val domain = sums.groupBy { it.game.domain }.minWith(compareBy({ (_, v) -> v.maxOf { it.lastAt } }, { (_, v) -> v.filter { it.questions > 0 }.map { it.recentPercent }.average().let { if (it.isNaN()) 100.0 else it } })).value
        return domain.minByOrNull { it.lastAt }?.game
    }
}
