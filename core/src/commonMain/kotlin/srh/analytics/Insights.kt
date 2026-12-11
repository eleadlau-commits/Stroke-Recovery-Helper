package srh.analytics

import srh.core.*
import srh.games.Game

/** A headline number with a sparkline, for the overview cards. Values are plain data; layout is the UI's job. */
class Kpi(val id: String, val label: String, val value: String, val unit: String, val sub: String, val spark: List<Double?>, val lang: Lang? = null)

enum class Tone { INFO, WATCH }
/** One short, scannable finding: a bold head and a single sentence. WATCH means worth a look, never "bad". */
class Finding(val tone: Tone, val head: String, val body: String)

object Insights {
    /** Weeks shown in sparklines and charts: the last [n] ending with this week. */
    fun weeks(env: AnalyticsEnv, n: Int = 12): List<Long> = Stats.week(env.nowMs, env.tzOffsetMs).let { end -> ((end - n + 1)..end).toList() }

    /** Only lines at or after [fromMs] (carer corrections are always kept, they refer to earlier attempts). */
    fun since(lines: List<String>, fromMs: Long): List<String> {
        if (fromMs <= 0) return lines
        val at = Regex("\"at\":([0-9]+)")
        return lines.filter { l -> l.contains("\"type\":\"override\"") || (at.find(l)?.groupValues?.get(1)?.toLongOrNull() ?: Long.MAX_VALUE) >= fromMs }
    }

    private fun r1(x: Double) = (kotlin.math.round(x * 10) / 10.0).toString()

    fun kpis(r: Report): List<Kpi> {
        val ws = weeks(r.env); val out = ArrayList<Kpi>()
        for (s in r.langs) {
            val pts = r.weekly[s.lang] ?: emptyList()
            val ci = Stats.wilson(s.all.k, s.all.n)
            out += Kpi("named-${s.lang.name}", "${s.lang.display()} · named in full", if (s.all.n == 0) "–" else "${s.all.pct}", "%",
                if (s.all.n == 0) "no practice in range" else "${s.all.k} of ${s.all.n} · 95% CI ${(ci.first * 100).toInt()}–${(ci.second * 100).toInt()}%" + if (s.all.few) " · few data" else "",
                ws.map { w -> pts.firstOrNull { it.week == w }?.takeIf { it.n > 0 }?.rate?.p?.times(100) }, s.lang)
        }
        val allPts = r.weekly.values.flatten().groupBy { it.week }
        val cuesAll = r.practice.map { it.cues.toDouble() }
        out += Kpi("cues", "Cues per attempt", if (cuesAll.isEmpty()) "–" else r1(cuesAll.average()), "", "lower means more independent",
            ws.map { w -> allPts[w]?.let { v -> v.sumOf { it.meanCues?.times(it.n) ?: 0.0 } / v.sumOf { it.n }.coerceAtLeast(1) } })
        val lat = r.practice.filter { it.full && it.latencyMs in 1..Analytics.LATENCY_CAP }.map { it.latencyMs }
        out += Kpi("latency", "Median time to a full answer", Stats.median(lat)?.let { r1(it / 1000.0) } ?: "–", "s", "includes carer rating time when carer-rated",
            ws.map { w -> Stats.median(r.practice.filter { Stats.week(it.at, r.env.tzOffsetMs) == w && it.full && it.latencyMs in 1..Analytics.LATENCY_CAP }.map { it.latencyMs })?.let { it / 1000.0 } })
        val v = r.volume
        out += Kpi("days", "Days practised", "${v.activeDays}", "", "${v.daysByWeek[ws.lastOrNull() ?: 0L] ?: 0} days this week", ws.map { (v.daysByWeek[it] ?: 0).toDouble() })
        if (v.timedActivities > 0) out += Kpi("time", "Time on task", fmtMinutes(v.totalTimeMs), "", "${v.timedActivities} activities", ws.map { (v.timeByWeek[it] ?: 0L) / 60_000.0 })
        return out
    }

    /** Short, scannable findings. Reads the same data as the weekly prose; every claim carries its count. */
    fun findings(r: Report): List<Finding> {
        val e = r.env; val out = ArrayList<Finding>(); val thisW = Stats.week(e.nowMs, e.tzOffsetMs); val v = r.volume
        if (r.attempts.isEmpty() && v.activeDays == 0) return listOf(Finding(Tone.INFO, "No practice yet", "Findings appear once there is practice to read."))
        val d = v.daysByWeek[thisW] ?: 0
        out += if (d == 0) Finding(Tone.WATCH, "No practice this week", "Last week: ${v.daysByWeek[thisW - 1] ?: 0} days.") else Finding(Tone.INFO, "Practised $d day${if (d == 1) "" else "s"} this week", "Streak ${v.currentStreak}, longest ${v.longestStreak}.")
        for (l in Lang.values()) {
            val w = r.weekly[l] ?: continue; val a = w.firstOrNull { it.week == thisW }; val b = w.firstOrNull { it.week == thisW - 1 }
            if (a == null || a.n == 0) continue
            val cmp = when {
                b == null || b.n == 0 -> "no ${l.display()} practice last week to compare"
                a.n < Stats.MIN_N || b.n < Stats.MIN_N -> "too few attempts to compare with last week (${b.full}/${b.n})"
                a.rate.clearlyAbove(b.rate) -> "higher than last week (${b.full}/${b.n}); practice accuracy, word mix changes"
                b.rate.clearlyAbove(a.rate) -> "lower than last week (${b.full}/${b.n}); practice accuracy, word mix changes"
                else -> "about the same as last week (${b.full}/${b.n})"
            }
            out += Finding(Tone.INFO, "${l.display()}: ${a.full} of ${a.n} named in full", cmp.replaceFirstChar { it.uppercase() } + ".")
        }
        for (s in r.langs) if (s.cueTrend == Trend.UP) out += Finding(Tone.INFO, "${s.lang.display()}: fewer cues needed lately", "Mean cues per attempt are lower in the later half of the range.")
        val last = r.checkIns.maxByOrNull { it.at }
        out += if (last == null) Finding(Tone.WATCH, "No check-in yet", "A check-in on repeated word lists is the firm measure of progress.")
        else ((e.nowMs - last.at) / DAY_MS).toInt().let { ago -> if (ago > 14) Finding(Tone.WATCH, "Check-in due", "Last one was $ago days ago.") else Finding(Tone.INFO, "Last check-in $ago days ago", "") }
        for (g in r.generalisation) if (g.practised.size + g.probe.size >= 2) out += Finding(Tone.INFO, "${g.lang.display()} check-ins", g.verdict)
        for (g in r.games) {
            val gap = g.sideGapNote
            if (gap != null && gap.contains("slower")) out += Finding(Tone.WATCH, "${g.game.title.en}: one side slower", gap + ".")
        }
        val focus = r.words.struggling.take(3)
        if (focus.isNotEmpty()) out += Finding(Tone.WATCH, "Words to focus on", focus.joinToString("; ") { "${e.word(it.concept, it.lang)} (${it.lang.display()}, ${it.recentFull}/${it.recent})" })
        if (r.words.secure.isNotEmpty()) out += Finding(Tone.INFO, "${r.words.secure.size} secure word${if (r.words.secure.size == 1) "" else "s"}", "Named in full without cues on the last three tries.")
        r.sources.caveat?.let { out += Finding(Tone.WATCH, "Mostly self-rated", it) }
        if (r.probeLeak > 0) out += Finding(Tone.WATCH, "Probe words were practised", "${r.probeLeak} attempts, so the probe measure is partly contaminated.")
        return out
    }
}
