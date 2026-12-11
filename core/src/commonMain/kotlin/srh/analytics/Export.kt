package srh.analytics

import srh.core.*

/** CSV and plain-text report. The text feeds the PDF writer on Android. */
object Export {
    /** Quote when needed; neutralise cells a spreadsheet would run as a formula (carer-added words are free text). */
    private fun q(raw: String): String {
        val s = if (raw.isNotEmpty() && raw[0] in "=+-@\t\r") "'" + raw else raw
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
    private fun r3(x: Double) = (kotlin.math.round(x * 1000) / 1000.0).toString()

    fun attemptsCsv(r: Report): String {
        val e = r.env
        val head = "date_time,session,concept,word,category,language,kind,stage,source,error_class,error_group,credit,cues,latency_ms,carer_corrected,hint"
        return (listOf(head) + r.attempts.map { a ->
            listOf(Dates.isoTime(a.at, e.tz(a.at)), a.session, a.concept, e.word(a.concept, a.lang), e.category(a.concept), a.lang.name,
                when { a.mode == "PROBE" -> "probe_checkin"; a.mode == "BASELINE" -> "practised_checkin"; a.stage == "ERRORLESS" -> "errorless"; else -> "practice" },
                a.stage, a.source, a.cls.name, ErrorBucket.of(a.cls)?.name ?: "CORRECT", a.credit.name, a.cues.toString(), a.latencyMs.toString(), a.overridden.toString(), a.hint ?: "").joinToString(",") { q(it) }
        }).joinToString("\n") + "\n"
    }

    fun weeklyCsv(r: Report): String {
        val rows = r.weekly.flatMap { (l, w) -> w.map { p ->
            val ci = Stats.wilson(p.full, p.n)
            listOf(Dates.iso(p.startDay), l.name, p.n.toString(), p.full.toString(), p.near.toString(), r3(p.rate.p), r3(ci.first), r3(ci.second), p.meanCues?.let { r3(it) } ?: "", p.medianLatencyMs?.toString() ?: "", p.independent.toString()).joinToString(",")
        } }
        return (listOf("week_start,language,attempts,full,near,full_rate,ci_low,ci_high,mean_cues,median_latency_ms,full_without_cues") + rows).joinToString("\n") + "\n"
    }

    fun wordsCsv(r: Report): String = (listOf("word,concept,language,attempts,full,recent_full,recent,mean_cues,main_error,status,suggestion") + r.words.rows.map { w ->
        listOf(r.env.word(w.concept, w.lang), w.concept, w.lang.name, w.attempts.toString(), w.full.toString(), w.recentFull.toString(), w.recent.toString(), r3(w.meanCues), w.topError?.name ?: "", w.status.label, w.suggestion ?: "").joinToString(",") { q(it) }
    }).joinToString("\n") + "\n"

    /** Plain-text report (heading lines start with "# "). */
    fun reportText(r: Report): String {
        val e = r.env; val b = StringBuilder()
        fun h(t: String) { b.append("\n# ").append(t).append('\n') }
        b.append("# Practice report, ").append(Dates.iso(Stats.day(e.nowMs, e.tz(e.nowMs)))).append('\n')
        b.append("Counts are shown with every percentage. Small samples are marked and are not read as trends. Not a clinical assessment.\n")
        h("This week"); r.summary.forEach { b.append("- ").append(it).append('\n') }
        h("Time on task")
        b.append("Total ${fmtMinutes(r.volume.totalTimeMs)} over ${r.volume.timedActivities} activities; " + r.volume.timeByModule.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${fmtMinutes(it.value)}" } + "\n")
        h("By language")
        for (s in r.langs) b.append("${s.lang.display()}: ${s.all.label()} named in full; last 14 days ${s.recent.label()}; trend ${s.trend.word}; mean cues ${s.meanCues?.let { r3(it) } ?: "n/a"}; median time ${s.medianLatencyMs?.let { "${it / 1000.0}s" } ?: "n/a"}\n")
        h("Check-ins and carry-over")
        for (g in r.generalisation) {
            b.append("${g.lang.display()}: ${g.verdict}\n")
            for (c in g.practised) b.append("  practised list ${c.listNo}, ${Dates.short(Stats.day(c.at, e.tz(c.at)))}: ${c.full} of ${c.n}${c.set?.let { " (set $it)" } ?: ""}\n")
            for (c in g.probe) b.append("  probe list ${c.listNo}, ${Dates.short(Stats.day(c.at, e.tz(c.at)))}: ${c.full} of ${c.n}${c.set?.let { " (set $it)" } ?: ""}\n")
        }
        h("Error types")
        for (p in r.errors) { b.append("${p.lang.display()}: ${p.errors} not-fully-correct of ${p.attempts}\n"); p.rows.forEach { b.append("  ${it.bucket.label}: ${it.count} (${(it.share * 100).toInt()}%)\n") }
            if (p.toneAfterSoundAlike > 0) b.append("  Tone slips right after a sound-alike cue (not counted above): ${p.toneAfterSoundAlike}\n") }
        h("Categories")
        r.categories.take(15).forEach { b.append("${it.category}: Cantonese ${it.yue.label()}; English ${it.en.label()}\n") }
        h("Games")
        r.games.filter { it.weeks.isNotEmpty() }.forEach { b.append("${it.game.title.en}: level ${it.firstLevel}→${it.lastLevel}, ${it.note}${it.sideGapNote?.let { s -> "; $s" } ?: ""}\n") }
        h("Words")
        b.append("Secure: ${r.words.secure.size}; struggling: ${r.words.struggling.size}; not yet tried: ${r.words.untried}\n")
        r.words.struggling.take(20).forEach { b.append("- ${e.word(it.concept, it.lang)} (${it.lang.display()}): ${it.recentFull} of last ${it.recent}. ${it.suggestion}\n") }
        return b.toString()
    }
}
