package srh.analytics

import srh.core.*

/** The weekly plain-language summary for the carer. Says what the data supports and no more. */
object Summary {
    private fun plural(n: Int, w: String) = "$n $w" + if (n == 1) "" else "s"

    fun weekly(r: Report): List<String> {
        val env = r.env; val out = ArrayList<String>()
        val thisW = Stats.week(env.nowMs, env.tzOffsetMs); val lastW = thisW - 1
        val v = r.volume
        val sess = v.sessionsByWeek[thisW] ?: 0; val days = v.daysByWeek[thisW] ?: 0; val prevDays = v.daysByWeek[lastW] ?: 0
        if (r.attempts.isEmpty() && v.activeDays == 0) return listOf("Nothing has been practised yet. Once there is a week of practice this page will summarise it.")
        out += if (sess == 0) "No practice recorded so far this week (last week: ${plural(prevDays, "day")})."
        else "This week: ${plural(sess, "session")} on ${plural(days, "day")} (last week: ${plural(prevDays, "day")}). Current streak ${plural(v.currentStreak, "day")}, longest ${v.longestStreak}."

        val tNow = v.timeByWeek[thisW] ?: 0L; val tPrev = v.timeByWeek[lastW] ?: 0L
        if (v.timedActivities > 0) out += "Time on task this week: ${fmtMinutes(tNow)} (last week ${fmtMinutes(tPrev)}). Each activity is capped at 30 minutes and very short ones are ignored."

        for (l in Lang.values()) {
            val w = r.weekly[l] ?: continue
            val a = w.firstOrNull { it.week == thisW }; val b = w.firstOrNull { it.week == lastW }
            if (a == null || a.n == 0) continue
            val head = "${l.display()} naming: ${a.full} of ${a.n} named in full"
            out += when {
                b == null || b.n == 0 -> "$head. No ${l.display()} practice last week to compare." + if (a.n < Stats.MIN_N) " Few attempts, so treat as an impression." else ""
                a.n < Stats.MIN_N || b.n < Stats.MIN_N -> "$head (last week ${b.full} of ${b.n}). Too few attempts to say whether this changed."
                a.rate.clearlyAbove(b.rate) -> "$head (last week ${b.full} of ${b.n}): higher than last week (practice accuracy; the word mix changes, so this is not progress by itself)."
                b.rate.clearlyAbove(a.rate) -> "$head (last week ${b.full} of ${b.n}): lower than last week (practice accuracy; the word mix changes). A tired week can do this; look at cues and check-ins before worrying."
                else -> "$head (last week ${b.full} of ${b.n}): about the same (within normal week-to-week variation)."
            }
            if (a.meanCues != null && b?.meanCues != null && a.n >= Stats.MIN_N && b.n >= Stats.MIN_N) {
                val d = a.meanCues - b.meanCues
                if (d <= -0.3) out += "  Fewer cues needed than last week."
                else if (d >= 0.3) out += "  More cues needed than last week."
            }
        }

        val last = r.checkIns.maxByOrNull { it.at }
        out += if (last == null) "No check-in yet. A check-in of practised words and probe words gives the firm baseline."
        else { val ago = ((env.nowMs - last.at) / DAY_MS).toInt(); if (ago > 14) "Last check-in was $ago days ago: a repeat is due." else "Last check-in $ago days ago." }
        out += "Check-ins on repeated word lists are the real measure of progress; practice accuracy is only a guide."
        for (g in r.generalisation) if (g.practised.size + g.probe.size >= 2) out += "${g.lang.display()}: ${g.verdict}"

        for (g in r.games) {
            val a = g.weeks.firstOrNull { it.week == thisW } ?: continue
            if (g.sideGapNote != null && g.sideGapNote.contains("slower")) out += "${g.game.title.en}: ${g.sideGapNote}."
            else if (a.n >= Stats.MIN_N) out += "${g.game.title.en}: level ${g.lastLevel ?: 1}, ${a.rate.label()} this week."
        }

        val focus = r.words.struggling.take(3)
        if (focus.isNotEmpty()) out += "Words to focus on: " + focus.joinToString("; ") { "${env.word(it.concept, it.lang)} (${it.lang.display()}, ${it.recentFull} of last ${it.recent})" } + "."
        val secure = r.words.secure.size
        if (secure > 0) out += "$secure word${if (secure == 1) " is" else "s are"} named reliably without cues."
        r.sources.caveat?.let { out += "Note: $it" }
        if (r.probeLeak > 0) out += "Note: ${plural(r.probeLeak, "attempt")} on probe words were practised, so the probe measure is partly contaminated."
        return out
    }
}
