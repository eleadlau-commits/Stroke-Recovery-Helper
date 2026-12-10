package com.srh.helper

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import srh.analytics.*
import srh.core.*
import srh.games.Game

/*
 * Carer analytics. Deliberately unlike the patient side: dense, numeric, every percentage next to its count,
 * small samples marked, no colour that says good or bad. All arithmetic is in core (srh.analytics, JVM-tested);
 * this file only lays it out. Two series colours only: Cantonese blue, English orange.
 */
private val YueColor = Color(0xFF2F6690)
private val EnColor = Color(0xFFB8631A)
private fun langColor(l: Lang) = if (l == Lang.YUE) YueColor else EnColor

private enum class ATab(val label: String) { SUMMARY("Summary"), NAMING("Naming"), CHECKINS("Check-ins"), ERRORS("Errors"), WORDS("Words"), GAMES("Games"), PRACTICE("Practice"), EXPORT("Export") }

@Composable fun AnalyticsHome(c: Ctx) {
    val tz = remember { java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong() }
    val report by produceState<Report?>(null, c.version) {
        val lines = c.log; val now = c.now()
        value = withContext(Dispatchers.Default) {
            Analytics.build(lines, AnalyticsEnv(now, tz, { id -> c.bank.find(id)?.category ?: "other" }, { id, l -> c.wordOf(id, l) }, c.bank.probes.toSet(), c.practiceIds()))
        }
    }
    var tab by remember { mutableStateOf(ATab.SUMMARY) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ATab.values().forEach { t -> FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t.label, fontSize = 14.sp) }) }
        }
        Spacer(Modifier.height(6.dp))
        val r = report
        if (r == null) { Text("Reading the practice log…", fontSize = 14.sp); return@Column }
        if (r.attempts.isEmpty() && r.volume.activeDays == 0) { Text("Nothing has been practised yet. Analytics fills in as the patient practises and as check-ins are done.", fontSize = 15.sp); return@Column }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            when (tab) {
                ATab.SUMMARY -> item { SummaryTab(r) }
                ATab.NAMING -> item { NamingTab(r) }
                ATab.CHECKINS -> item { CheckInsTab(r) }
                ATab.ERRORS -> item { ErrorsTab(r) }
                ATab.WORDS -> item { WordsTab(r) }
                ATab.GAMES -> item { GamesTab(r) }
                ATab.PRACTICE -> item { PracticeTab(r) }
                ATab.EXPORT -> item { ExportTab(c, r) }
            }
        }
    }
}

// ---------- small building blocks ----------
private val muted @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f)

@Composable private fun H(t: String) = Text(t.uppercase(), fontSize = 12.sp, color = muted, modifier = Modifier.padding(top = 6.dp))
@Composable private fun Note(t: String) = Text(t, fontSize = 12.sp, color = muted)
@Composable private fun Card(content: @Composable ColumnScope.() -> Unit) = Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}
@Composable private fun Tile(label: String, value: String, sub: String? = null, color: Color? = null, modifier: Modifier = Modifier) = Surface(
    color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp), modifier = modifier) {
    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label, fontSize = 11.sp, color = muted)
        Text(value, fontSize = 20.sp, color = color ?: MaterialTheme.colorScheme.onBackground)
        if (sub != null) Text(sub, fontSize = 11.sp, color = muted)
    }
}
@Composable private fun TRow(vararg cells: String, bold: Boolean = false, weights: List<Float> = cells.map { 1f }) = Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
    cells.forEachIndexed { i, s -> Text(s, fontSize = 13.sp, color = if (bold) muted else MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(weights[i])) }
}

/** A rate as a bar with its 95% interval as a whisker. The count is always printed beside it. */
@Composable private fun RateBar(r: Rate, color: Color, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)
    Canvas(modifier.height(10.dp)) {
        drawRect(track, size = size)
        if (r.n > 0) {
            drawRect(color.copy(alpha = if (r.few) 0.4f else 0.9f), size = Size(size.width * r.p.toFloat(), size.height))
            val lo = size.width * r.lo.toFloat(); val hi = size.width * r.hi.toFloat(); val m = size.height / 2
            drawLine(Color.Black.copy(alpha = 0.55f), Offset(lo, m), Offset(hi, m), 2f)
        }
    }
}

private class Series(val name: String, val color: Color, val values: List<Double?>, val few: List<Boolean> = values.map { false }, val lo: List<Double?>? = null, val hi: List<Double?>? = null)

/** Weekly points (hollow when the week has few attempts), optional 95% interval bars, and an exponentially smoothed line. */
@Composable private fun LineChart(weeks: List<Long>, series: List<Series>, yMin: Double, yMax: Double, fmt: (Double) -> String, height: Dp = 130.dp) {
    val grid = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.height(height).width(34.dp), verticalArrangement = Arrangement.SpaceBetween) { Text(fmt(yMax), fontSize = 10.sp, color = muted); Text(fmt(yMin), fontSize = 10.sp, color = muted) }
        Canvas(Modifier.weight(1f).height(height)) {
            val n = weeks.size; val w = size.width; val h = size.height
            fun x(i: Int) = if (n <= 1) w / 2 else w * (i + 0.5f) / n
            fun y(v: Double) = h - (((v - yMin) / (yMax - yMin)).coerceIn(0.0, 1.0)).toFloat() * h
            for (t in 0..4) drawLine(grid, Offset(0f, h * t / 4), Offset(w, h * t / 4), 1f)
            for (s in series) {
                val sm = Stats.ema(s.values); var prev: Offset? = null
                for (i in 0 until n) {
                    val v = s.values.getOrNull(i); val m = sm.getOrNull(i)
                    if (m != null) { val p = Offset(x(i), y(m)); prev?.let { drawLine(s.color, it, p, 3f) }; prev = p }
                    if (v != null) {
                        val lo = s.lo?.getOrNull(i); val hi = s.hi?.getOrNull(i)
                        if (lo != null && hi != null) drawLine(s.color.copy(alpha = 0.3f), Offset(x(i), y(hi)), Offset(x(i), y(lo)), 5f)
                        if (s.few.getOrElse(i) { false }) drawCircle(s.color, 5f, Offset(x(i), y(v)), style = Stroke(2f)) else drawCircle(s.color, 5f, Offset(x(i), y(v)))
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 34.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(if (weeks.isEmpty()) "" else Dates.short(Stats.weekStartDay(weeks.first())), fontSize = 10.sp, color = muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { series.forEach { Text("● ${it.name}", fontSize = 10.sp, color = it.color) } }
        Text(if (weeks.isEmpty()) "" else Dates.short(Stats.weekStartDay(weeks.last())), fontSize = 10.sp, color = muted)
    }
}

private fun weekRange(r: Report, last: Int = 26): List<Long> {
    val all = r.weekly.values.flatten().map { it.week } + r.games.flatMap { g -> g.weeks.map { it.week } }
    if (all.isEmpty()) return emptyList()
    val end = Stats.week(r.env.nowMs, r.env.tzOffsetMs); return (maxOf(all.min(), end - last + 1)..end).toList()
}
private fun trendMark(t: Trend) = when (t) { Trend.UP -> "↑ higher later"; Trend.DOWN -> "↓ lower later"; Trend.FLAT -> "→ similar"; Trend.UNCLEAR -> "· too little data" }
private fun cueMark(t: Trend) = when (t) { Trend.UP -> "↓ fewer cues needed later"; Trend.DOWN -> "↑ more cues needed later"; Trend.FLAT -> "→ similar"; Trend.UNCLEAR -> "· too little data" }

// ---------- tabs ----------
@Composable private fun SummaryTab(r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Card { H("This week, in plain words"); r.summary.forEach { Text(it, fontSize = 14.sp) } }
    H("Naming, practised words (cued practice)")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        r.langs.forEach { s -> Tile(s.lang.display(), s.all.label().substringBefore(" ("), "${s.all.k} of ${s.all.n} · ${trendMark(s.trend)}", langColor(s.lang), Modifier.weight(1f)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        r.langs.forEach { s -> Tile("${s.lang.display()} · last 14 days", if (s.recent.n == 0) "—" else "${s.recent.pct}%", if (s.recent.n == 0) "no practice" else "${s.recent.k} of ${s.recent.n}${if (s.recent.few) ", few data" else ""}", null, Modifier.weight(1f)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("Streak", "${r.volume.currentStreak} d", "longest ${r.volume.longestStreak}", null, Modifier.weight(1f))
        Tile("Days practised", "${r.volume.activeDays}", null, null, Modifier.weight(1f))
        Tile("Words secure", "${r.words.secure.size}", "struggling ${r.words.struggling.size}", null, Modifier.weight(1f))
    }
    if (r.volume.timedActivities > 0) {
        val tw = Stats.week(r.env.nowMs, r.env.tzOffsetMs)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Time this week", fmtMinutes(r.volume.timeByWeek[tw] ?: 0L), "last week ${fmtMinutes(r.volume.timeByWeek[tw - 1] ?: 0L)}", null, Modifier.weight(1f))
            Tile("Time, all", fmtMinutes(r.volume.totalTimeMs), "${r.volume.timedActivities} activities", null, Modifier.weight(1f))
        }
    }
    Note("Percentages come with their counts. “Full” means the whole target word, as rated; near-misses are not counted as full. Trends are only called when the 95% intervals separate.")
    r.sources.caveat?.let { Note("⚠ $it") }
}

@Composable private fun NamingTab(r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val weeks = weekRange(r)
    Note("Practice accuracy is a guide, not progress: the same words come round and the app favours weak ones. Check-ins on repeated word lists are the real measure.")
    fun ser(l: Lang, f: (WeekPoint) -> Double?) = weeks.map { w -> r.weekly[l]?.firstOrNull { it.week == w }?.let(f) }
    H("Named in full, per week (dots = weeks, bars = 95% interval, line = smoothed; hollow = under ${Stats.MIN_N} attempts)")
    Card {
        LineChart(weeks, Lang.values().map { l ->
            val pts = weeks.map { w -> r.weekly[l]?.firstOrNull { it.week == w } }
            Series(l.display(), langColor(l), pts.map { it?.rate?.p }, pts.map { it != null && it.n < Stats.MIN_N }, pts.map { it?.rate?.lo }, pts.map { it?.rate?.hi })
        }, 0.0, 1.0, { "${(it * 100).toInt()}%" })
    }
    H("Cues needed per attempt (falling means more independent)")
    Card { LineChart(weeks, Lang.values().map { l -> Series(l.display(), langColor(l), ser(l) { it.meanCues }) }, 0.0, maxOf(1.0, r.weekly.values.flatten().maxOfOrNull { it.meanCues ?: 0.0 } ?: 1.0), { it.toString().take(3) }) }
    r.langs.forEach { Note("${it.lang.display()}: cues ${cueMark(it.cueTrend)} (mean ${it.meanCues?.let { m -> (kotlin.math.round(m * 10) / 10.0).toString() } ?: "n/a"})") }
    H("Median time to a full answer (seconds; includes carer rating time when carer-rated)")
    val maxL = (r.weekly.values.flatten().mapNotNull { it.medianLatencyMs }.maxOrNull() ?: 5000L) / 1000.0
    Card { LineChart(weeks, Lang.values().map { l -> Series(l.display(), langColor(l), ser(l) { it.medianLatencyMs?.let { m -> m / 1000.0 } }) }, 0.0, maxOf(2.0, maxL), { "${it.toInt()}s" }) }
    H("Week by week")
    Card {
        TRow("Week", "Lang", "Tries", "Full", "Cues", "Time", bold = true, weights = listOf(1.2f, 1f, .7f, 1.6f, .7f, .8f))
        Lang.values().flatMap { l -> (r.weekly[l] ?: emptyList()).map { l to it } }.sortedWith(compareByDescending<Pair<Lang, WeekPoint>> { it.second.week }.thenBy { it.first }).take(24).forEach { (l, p) ->
            TRow(Dates.short(p.startDay), if (l == Lang.YUE) "粵" else "EN", "${p.n}", "${p.full}/${p.n} ${p.rate.pct}%${if (p.n < Stats.MIN_N) "*" else ""}", p.meanCues?.let { (kotlin.math.round(it * 10) / 10.0).toString() } ?: "", p.medianLatencyMs?.let { "${it / 1000}s" } ?: "", weights = listOf(1.2f, 1f, .7f, 1.6f, .7f, .8f))
        }
        Note("* under ${Stats.MIN_N} attempts: an impression, not a measure.")
    }
    H("By category (practised words)")
    Card {
        TRow("Category", "Cantonese", "English", bold = true, weights = listOf(1.2f, 1.4f, 1.4f))
        r.categories.take(20).forEach { c -> TRow(c.category, if (c.yue.n == 0) "–" else "${c.yue.pct}% (${c.yue.k}/${c.yue.n})", if (c.en.n == 0) "–" else "${c.en.pct}% (${c.en.k}/${c.en.n})", weights = listOf(1.2f, 1.4f, 1.4f)) }
        Note("Categories with under ${Stats.MIN_N} attempts in a language are not comparable.")
    }
    H("Cantonese against English")
    Card {
        val y = r.langs.first { it.lang == Lang.YUE }; val e = r.langs.first { it.lang == Lang.EN }
        Text(when {
            y.all.n < Stats.MIN_N || e.all.n < Stats.MIN_N -> "Too few attempts in one language to compare."
            y.all.clearlyAbove(e.all) -> "Practice accuracy is higher in Cantonese than English so far (the word mix differs)."
            e.all.clearlyAbove(y.all) -> "Practice accuracy is higher in English than Cantonese so far (the word mix differs)."
            else -> "No clear difference between the languages."
        }, fontSize = 14.sp)
        Note("Different word sets and amounts of practice in each language can create a gap on their own; check-ins on matched lists are the fair comparison.")
    }
}

@Composable private fun CheckInsTab(r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Note("Check-ins use no hints and no teaching, so they are the firm measure. Probe words are never practised: a rise there is the real carry-over signal.")
    r.generalisation.forEach { g ->
        Card {
            Text(g.lang.display(), fontSize = 16.sp, color = langColor(g.lang))
            Text(g.verdict, fontSize = 14.sp)
            for ((title, all) in listOf("Practised words" to g.practised, "Probe words (never practised)" to g.probe)) {
                H(title)
                if (all.isEmpty()) Note("none yet")
                for ((no, list) in all.groupBy { it.listNo }.toSortedMap()) {
                    if (all.any { it.listNo != no }) Note("Word list $no (${list.first().n} words) · only check-ins on the same list are compared")
                    list.forEachIndexed { i, ci ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Dates.short(Stats.day(ci.at, r.env.tzOffsetMs)), fontSize = 13.sp, modifier = Modifier.width(56.dp))
                            RateBar(Rate(ci.full, ci.n), langColor(g.lang), Modifier.weight(1f))
                            Text("  ${ci.full}/${ci.n}" + if (ci.near > 0) " (+${ci.near} near)" else "", fontSize = 13.sp, modifier = Modifier.width(96.dp))
                        }
                        if (i > 0) { val d = ci.full - list[i - 1].full; val need = Progress.changeNeeded(minOf(ci.n, list[i - 1].n))
                            Text("      " + (if (d >= need) "More named than last time" else if (d <= -need) "Fewer named than last time (a bad day can do this)" else "About the same as last time"), fontSize = 12.sp, color = muted) }
                    }
                    if (list.size >= 2) Note("A change of ${Progress.changeNeeded(minOf(list.first().n, list.last().n))} or more words is needed before it counts as more than chance.")
                }
            }
        }
    }
}

@Composable private fun ErrorsTab(r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Note("What the not-fully-correct answers were, as classified and as the carer corrected. Descriptive only; not a diagnosis.")
    r.errors.forEach { p ->
        Card {
            Text("${p.lang.display()}: ${p.errors} of ${p.attempts} attempts were not fully correct", fontSize = 14.sp, color = langColor(p.lang))
            if (p.errors == 0) Note("None yet.")
            p.rows.forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.bucket.label, fontSize = 13.sp, modifier = Modifier.weight(1.3f))
                    RateBar(Rate(row.count, p.errors), langColor(p.lang), Modifier.weight(1f))
                    Text("  ${row.count} (${(row.share * 100).toInt()}%)", fontSize = 13.sp, modifier = Modifier.width(80.dp))
                }
                if (row.earlyShare != null && row.lateShare != null) Note("      earlier ${(row.earlyShare!! * 100).toInt()}% → later ${(row.lateShare!! * 100).toInt()}% of errors")
            }
            if (p.errors in 1 until 2 * Stats.MIN_N) Note("Under ${2 * Stats.MIN_N} errors: shifts between earlier and later are not meaningful yet.")
            if (p.rows.any { it.bucket == ErrorBucket.UNCONFIRMED }) Note("“Not yet confirmed” answers need a carer to confirm or correct them.")
        }
    }
}

@Composable private fun WordsTab(r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val w = r.words
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("Secure", "${w.secure.size}", "last 3 full, no cues", null, Modifier.weight(1f))
        Tile("Struggling", "${w.struggling.size}", "≤ 2 of last 5", null, Modifier.weight(1f))
        Tile("Not tried", "${w.untried}", "in practice set", null, Modifier.weight(1f))
    }
    H("Suggested next (struggling, worst first)")
    Card {
        if (w.struggling.isEmpty()) Note("No struggling words flagged. A word needs at least 3 tries before it is judged.")
        w.struggling.take(15).forEach { x ->
            Text("${r.env.word(x.concept, x.lang)} · ${x.lang.display()} · ${x.recentFull} of last ${x.recent} · ${x.attempts} tries", fontSize = 14.sp, color = langColor(x.lang))
            Note("   ${x.topError?.label ?: ""}  ${x.suggestion ?: ""}")
        }
    }
    val imp = w.rows.filter { it.status == WordStatus.IMPROVING }
    if (imp.isNotEmpty()) { H("Improving"); Card { imp.forEach { Text("${r.env.word(it.concept, it.lang)} · ${it.lang.display()} · ${it.recentFull} of last ${it.recent}", fontSize = 13.sp) } } }
    val stale = w.secure.filter { it.stale }
    if (stale.isNotEmpty()) { H("Secure but not seen for 3+ weeks: worth a recheck"); Card { Text(stale.joinToString(", ") { r.env.word(it.concept, it.lang) }, fontSize = 13.sp) } }
    H("Secure words")
    Card { Text(if (w.secure.isEmpty()) "None yet." else w.secure.joinToString(", ") { r.env.word(it.concept, it.lang) + if (it.lang == Lang.EN) " (EN)" else "" }, fontSize = 13.sp) }
    Note("Judged from cued and effortful practice only, with carer corrections applied. Few tries means a word stays “learning”.")
}

@Composable private fun GamesTab(r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val played = r.games.filter { it.weeks.isNotEmpty() }
    if (played.isEmpty()) Note("No games played yet.")
    played.forEach { g ->
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${g.game.emoji} ${g.game.title.en}", fontSize = 15.sp); Text(g.game.domain, fontSize = 12.sp, color = muted)
            }
            Text("Level ${g.firstLevel ?: 1} → ${g.lastLevel ?: 1} (best ${g.maxLevel ?: 1}) over ${g.sessions} session${if (g.sessions == 1) "" else "s"}", fontSize = 13.sp)
            val weeks = weekRange(r)
            LineChart(weeks, listOf(Series("right answers", YueColor, weeks.map { w -> g.weeks.firstOrNull { it.week == w }?.rate?.p }, weeks.map { w -> (g.weeks.firstOrNull { it.week == w }?.n ?: 0) < Stats.MIN_N },
                weeks.map { w -> g.weeks.firstOrNull { it.week == w }?.rate?.lo }, weeks.map { w -> g.weeks.firstOrNull { it.week == w }?.rate?.hi })), 0.0, 1.0, { "${(it * 100).toInt()}%" }, 90.dp)
            Note(g.note)
            g.sideGapNote?.let { Text(it, fontSize = 13.sp) }
            if (g.game == Game.SCAN) {
                val sw = g.weeks.filter { it.leftMs != null && it.rightMs != null }.takeLast(6)
                if (sw.isNotEmpty()) { TRow("Week", "Left", "Right", bold = true); sw.forEach { TRow(Dates.short(Stats.weekStartDay(it.week)), "${it.leftMs!! / 1000.0}s", "${it.rightMs!! / 1000.0}s") }; Note("Median seconds to clear each side. A persistent one-sided gap is worth mentioning to the therapist; one slow round is not.") }
            }
        }
    }
}

@Composable private fun PracticeTab(r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val v = r.volume; val end = Stats.week(r.env.nowMs, r.env.tzOffsetMs)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("Current streak", "${v.currentStreak} d", null, null, Modifier.weight(1f)); Tile("Longest", "${v.longestStreak} d", null, null, Modifier.weight(1f))
        Tile("Days practised", "${v.activeDays}", v.lastDay?.let { "last ${Dates.short(it)}" }, null, Modifier.weight(1f))
    }
    H("Last 12 weeks (each square a day; darker = more activity)")
    Card {
        val ink = MaterialTheme.colorScheme.onBackground
        Row { Column { listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, fontSize = 9.sp, color = muted, modifier = Modifier.height(16.dp)) } }
            Spacer(Modifier.width(4.dp))
            Canvas(Modifier.weight(1f).height(16.dp * 7)) {
                val cell = size.width / 12; val sq = minOf(cell, 16.dp.toPx())
                for (wi in 0 until 12) for (d in 0 until 7) {
                    val day = Stats.weekStartDay(end - 11 + wi) + d; val n = v.perDay[day] ?: 0
                    drawRect(ink.copy(alpha = if (n == 0) 0.06f else (0.2f + 0.7f * minOf(1f, n / 25f))), Offset(wi * cell, d * 16.dp.toPx()), Size(sq - 2f, 16.dp.toPx() - 2f))
                }
            }
        }
    }
    H("Per week")
    Card {
        TRow("Week", "Sessions", "Days", "Events", "Time", bold = true)
        (end downTo maxOf(end - 11, v.sessionsByWeek.keys.minOrNull() ?: end)).forEach { w -> TRow(Dates.short(Stats.weekStartDay(w)), "${v.sessionsByWeek[w] ?: 0}", "${v.daysByWeek[w] ?: 0}", "${v.eventsByWeek[w] ?: 0}", v.timeByWeek[w]?.let { fmtMinutes(it) } ?: "–") }
        Note("Events are every logged answer in any activity or game. Time is from activity start/end marks: each activity capped at 30 minutes, under 30 seconds ignored" + (if (v.unfinishedStarts > 0) ", and ${v.unfinishedStarts} activities with no end recorded are not counted." else "."))
        if (v.timeByModule.isNotEmpty()) { H("Time by activity"); v.timeByModule.entries.sortedByDescending { it.value }.forEach { TRow(it.key, fmtMinutes(it.value)) } }
    }
    H("Who rated the answers")
    Card {
        val s = r.sources
        listOf("Carer" to s.carer, "Patient (self-rated)" to s.self, "Speech check" to s.auto, "Other" to s.other).filter { it.second > 0 }.forEach { (n, k) -> Row(verticalAlignment = Alignment.CenterVertically) { Text(n, fontSize = 13.sp, modifier = Modifier.weight(1.2f)); RateBar(Rate(k, s.total), YueColor, Modifier.weight(1f)); Text("  $k", fontSize = 13.sp, modifier = Modifier.width(48.dp)) } }
        s.caveat?.let { Note("⚠ $it") }
    }
}

@Composable private fun ExportTab(c: Ctx, r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Note("Files are made on this phone and shared only through the share sheet you choose. They contain names of words and dates, not audio or photos.")
    val stamp = Dates.iso(Stats.day(r.env.nowMs, r.env.tzOffsetMs))
    OutlinedButton(onClick = { shareFile(c, "report-$stamp.pdf", "application/pdf") { writePdf(it, Export.reportText(r)) } }, modifier = Modifier.fillMaxWidth()) { Text("Report (PDF)") }
    OutlinedButton(onClick = { shareFile(c, "attempts-$stamp.csv", "text/csv") { it.writeText("\uFEFF" + Export.attemptsCsv(r)) } }, modifier = Modifier.fillMaxWidth()) { Text("Every attempt (CSV)") }
    OutlinedButton(onClick = { shareFile(c, "weekly-$stamp.csv", "text/csv") { it.writeText("\uFEFF" + Export.weeklyCsv(r)) } }, modifier = Modifier.fillMaxWidth()) { Text("Weekly naming summary (CSV)") }
    OutlinedButton(onClick = { shareFile(c, "words-$stamp.csv", "text/csv") { it.writeText("\uFEFF" + Export.wordsCsv(r)) } }, modifier = Modifier.fillMaxWidth()) { Text("Per-word status (CSV)") }
}

private fun shareFile(c: Ctx, name: String, mime: String, write: (java.io.File) -> Unit) {
    val ctx = c.appContext
    // keep only the latest export in the cache: earlier ones hold the patient's words and dates
    ctx.cacheDir.listFiles { x -> x.name.matches(Regex("(report|attempts|weekly|words)-.*\\.(pdf|csv)")) }?.forEach { it.delete() }
    val f = java.io.File(ctx.cacheDir, name); write(f)
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Plain paginated text PDF (lines starting "# " are headings). Android's own PdfDocument, no library. */
private fun writePdf(f: java.io.File, text: String) {
    val doc = android.graphics.pdf.PdfDocument(); val w = 595; val h = 842; val m = 40f
    val body = android.graphics.Paint().apply { textSize = 10f; color = 0xFF222222.toInt() }
    val head = android.graphics.Paint(body).apply { textSize = 14f; isFakeBoldText = true }
    fun newPage(no: Int) = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(w, h, no).create())
    var no = 1; var page = newPage(no); var y = m
    for (raw in text.lines()) {
        val isH = raw.startsWith("# "); val p = if (isH) head else body; var s = if (isH) raw.drop(2) else raw
        if (isH) y += 8f
        do {
            var n = p.breakText(s, true, w - 2 * m, null).coerceAtLeast(1)
            if (n < s.length) { val sp = s.lastIndexOf(' ', n); if (sp > n / 2) n = sp + 1 }
            if (y > h - m) { doc.finishPage(page); no++; page = newPage(no); y = m }
            page.canvas.drawText(s.take(n).trimEnd(), m, y, p); y += p.textSize * 1.4f; s = s.drop(n)
        } while (s.isNotEmpty())
    }
    doc.finishPage(page); f.outputStream().use { doc.writeTo(it) }; doc.close()
}
