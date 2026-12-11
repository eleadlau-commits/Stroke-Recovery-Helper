package com.srh.helper

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.withContext
import srh.analytics.*
import srh.core.*
import srh.games.Game

/*
 * Carer analytics, laid out like a clinical dashboard: filters on top, then KPI cards with sparklines, short findings,
 * charts (axes, units, 95% bands, tap for the week's numbers), and tables. All arithmetic is in core (srh.analytics,
 * JVM-tested); this file only draws it. Two series colours (validated blue/orange, never red/green); a legend and
 * readout always name the series, so colour is never the only cue.
 */
private val YueColor = Color(0xFF257DE0)
private val EnColor = Color(0xFFF47230)
private val Amber = Color(0xFF9A6700)
private fun langColor(l: Lang) = if (l == Lang.YUE) YueColor else EnColor

private enum class ATab(val label: String) { OVERVIEW("Overview"), CHARTS("Charts"), CHECKINS("Check-ins"), TABLES("Tables"), WORDS("Words"), GAMES("Games"), MAPS("Maps"), EXPORT("Export") }
private enum class Range(val label: String, val weeks: Int?) { W4("4 weeks", 4), W12("12 weeks", 12), ALL("All", null) }

/**
 * Progress tab. Compact header so the data has the screen: one scrollable tab row (8 tabs, clear indicator) and one "Filters" chip that holds the
 * range and the language. [startCheckIn] opens a check-in (offered on the Overview). [startTab]: "checkins" opens that tab (after a check-in).
 */
@Composable fun AnalyticsHome(c: Ctx, startCheckIn: () -> Unit = {}, startTab: String? = null) {
    var range by rememberSaveable { mutableStateOf(Range.W12) }
    var langSel by rememberSaveable { mutableStateOf<Lang?>(null) }
    var tab by rememberSaveable { mutableStateOf(if (startTab == "checkins") ATab.CHECKINS else ATab.OVERVIEW) }
    var filters by remember { mutableStateOf(false) }
    // Read and analysed off the main thread. Two reports: one for the chosen range, one unfiltered (the practice calendar always shows real days).
    val reports by produceState<Pair<Report, Report>?>(null, c.version, range) {
        value = withContext(Dispatchers.IO) {
            val lines = c.log; val now = c.now()
            val tz = java.util.TimeZone.getDefault().getOffset(now).toLong()
            val env = AnalyticsEnv(now, tz, { id -> c.bank.find(id)?.category ?: "other" }, { id, l -> c.wordOf(id, l) }, c.bank.probes.toSet(), c.practiceIds(), tzAt = { java.util.TimeZone.getDefault().getOffset(it).toLong() })
            val from = range.weeks?.let { w -> (Stats.weekStartDay(Stats.week(now, tz) - w + 1) * DAY_MS) - tz } ?: 0L
            val full = Analytics.build(lines, env)
            (if (range.weeks == null) full else Analytics.build(Insights.since(lines, from), env)) to full
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                AssistChip(onClick = { filters = true }, label = { Text(CarerText.tr(range.label) + " · " + CarerText.tr(langSel?.let { if (it == Lang.YUE) "廣東話" else "English" } ?: "Both languages") + " ▾", fontSize = 16.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) })
                DropdownMenu(filters, { filters = false }) {
                    Range.values().forEach { r -> DropdownMenuItem(text = { Text(r.label, fontSize = 16.sp) }, onClick = { range = r; filters = false }, leadingIcon = { if (range == r) LineIcon("✓", 18.dp, CarerInk) }) }
                    HorizontalDivider()
                    listOf<Pair<Lang?, String>>(null to "Both languages", Lang.YUE to "廣東話", Lang.EN to "English").forEach { (l, t) -> DropdownMenuItem(text = { Text(t, fontSize = 16.sp) }, onClick = { langSel = l; filters = false }, leadingIcon = { if (langSel == l) LineIcon("✓", 18.dp, CarerInk) }) }
                }
            }
        }
        ScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp, containerColor = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.primary,
            indicator = { pos -> TabRowDefaults.SecondaryIndicator(with(TabRowDefaults) { Modifier.tabIndicatorOffset(pos[tab.ordinal]) }, height = 3.dp, color = CarerInk) }) {
            ATab.values().forEach { t -> Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.label, fontSize = 16.sp, maxLines = 1, softWrap = false, fontWeight = if (tab == t) FontWeight.Bold else FontWeight.Normal, color = if (tab == t) CarerInk else muted) }) }
        }
        Spacer(Modifier.height(6.dp))
        val rr = reports
        if (rr == null) { Text("Reading the practice log…", fontSize = 16.sp); return@Column }
        val r = rr.first
        val langs = if (langSel == null) Lang.values().toList() else listOf(langSel!!)
        val empty = r.attempts.isEmpty() && r.volume.activeDays == 0
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tab == ATab.OVERVIEW || tab == ATab.CHECKINS) OutlinedButton(onClick = startCheckIn, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { LineIcon("✅", 20.dp, CarerInk); Spacer(Modifier.width(8.dp)); Text("Start a check-in", fontSize = 16.sp) }
                    if (empty && tab != ATab.EXPORT && tab != ATab.MAPS) Text("Nothing in this range yet. Analytics fills in as the patient practises and as check-ins are done.", fontSize = 16.sp)
                    else when (tab) {
                        ATab.OVERVIEW -> OverviewTab(r, langs)
                        ATab.CHARTS -> ChartsTab(r, langs, rr.second, range.weeks)
                        ATab.CHECKINS -> CheckInsTab(r.copyLangs(langs))
                        ATab.TABLES -> TablesTab(r, langs)
                        ATab.WORDS -> WordsTab(r, langs)
                        ATab.GAMES -> GamesTab(r, range.weeks)
                        ATab.MAPS -> MapsTab(c)
                        ATab.EXPORT -> ExportTab(c, r)
                    }
                }
            }
        }
    }
}

// ---------- small building blocks ----------
/** A scrolling row with a fade on the right edge, so it is clear there is more to swipe to. */
@Composable private fun FadeRow(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth()) {
    content()
    Box(Modifier.align(Alignment.CenterEnd).width(28.dp).height(40.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))))
}
private val muted @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f)

/** The check-in tab shows only the languages selected. */
private class Shown(val generalisation: List<Generalisation>, val env: AnalyticsEnv)
private fun Report.copyLangs(l: List<Lang>) = Shown(generalisation.filter { it.lang in l }, env)

@Composable private fun Section(t: String, sub: String? = null) = Column(Modifier.padding(top = 8.dp)) {
    Text(t, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    if (sub != null) Text(sub, fontSize = 16.sp, color = muted)
    HorizontalDivider(Modifier.padding(top = 4.dp), color = muted.copy(alpha = 0.3f))
}
@Composable private fun H(t: String) = Text(t, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = muted, modifier = Modifier.padding(top = 6.dp))
@Composable private fun Note(t: String) = Text(t, fontSize = 16.sp, color = muted)
@Composable private fun Card(content: @Composable ColumnScope.() -> Unit) = Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}
@Composable private fun Tile(label: String, value: String, sub: String? = null, color: Color? = null, modifier: Modifier = Modifier) = Surface(
    color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp), modifier = modifier) {
    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label, fontSize = 16.sp, color = muted)
        Text(value, fontSize = 20.sp, color = color ?: MaterialTheme.colorScheme.onBackground)
        if (sub != null) Text(sub, fontSize = 16.sp, color = muted)
    }
}
/** Table row: first column left, the rest right-aligned so numbers line up. Odd rows are shaded. */
@Composable private fun TRow(vararg cells: String, bold: Boolean = false, weights: List<Float> = cells.map { 1f }, shade: Boolean = false) = Row(
    Modifier.fillMaxWidth().then(if (shade) Modifier.background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f)) else Modifier).padding(vertical = 3.dp, horizontal = 2.dp)) {
    // Header labels are held at about 16 dp on screen at large font sizes so short headings such as "Cues" are not cut.
    val hs = (16f * minOf(1f, 1f / androidx.compose.ui.platform.LocalDensity.current.fontScale)).sp
    cells.forEachIndexed { i, s -> Text(s, fontSize = if (bold) hs else 16.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, color = if (bold) muted else MaterialTheme.colorScheme.onBackground, textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
        maxLines = if (bold) 1 else 2, softWrap = !bold, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(weights[i])) }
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

// ---------- charts ----------
/** One week on a chart: value, optional 95% band, hollow when under MIN_N attempts, optional volume bar. */
private class Pt(val v: Double?, val lo: Double? = null, val hi: Double? = null, val few: Boolean = false, val bar: Double? = null)
private class Ser(val name: String, val color: Color, val pts: List<Pt>)

/**
 * Weekly chart: y axis with units, light grid, 95% band, smoothed line, points (hollow = few attempts), optional volume bars on the
 * baseline. Tap a week to read its exact numbers under the chart.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable private fun Chart(weeks: List<Long>, series: List<Ser>, yMin: Double, yMax: Double, fmt: (Double) -> String, height: Dp = 130.dp, detail: (Int) -> String) {
    var sel by remember { mutableStateOf<Int?>(null) }
    val grid = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f); val axis = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f)
    val surface = MaterialTheme.colorScheme.surface
    val n = weeks.size
    val barMax = series.flatMap { it.pts }.mapNotNull { it.bar }.maxOrNull() ?: 0.0
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(height).pointerInput(n) { detectTapGestures { o -> if (n > 0) { val i = (o.x / (size.width.toFloat() / n)).toInt().coerceIn(0, n - 1); sel = if (sel == i) null else i } } }) {
            val pad = 10.dp.toPx(); val w = size.width; val ph = size.height - 2 * pad
            fun x(i: Int) = if (n <= 1) w / 2 else w * (i + 0.5f) / n
            fun y(v: Double) = pad + ph * (1f - ((v - yMin) / (yMax - yMin)).coerceIn(0.0, 1.0).toFloat())
            for (t in 0..4) drawLine(if (t == 4) axis else grid, Offset(0f, pad + ph * t / 4), Offset(w, pad + ph * t / 4), if (t == 4) 2f else 1f)
            sel?.let { drawLine(axis, Offset(x(it), pad), Offset(x(it), pad + ph), 2f) }
            if (barMax > 0) for (s in series) s.pts.forEachIndexed { i, p -> p.bar?.let { b ->
                val bw = minOf(w / n * 0.4f, 10.dp.toPx()); val bh = (b / barMax).toFloat() * ph * 0.22f
                drawRect(s.color.copy(alpha = 0.22f), Offset(x(i) - bw / 2 + (if (series.size > 1) (if (s === series.first()) -bw / 2 else bw / 2) else 0f), pad + ph - bh), Size(bw, bh))
            } }
            for (s in series) {
                // 95% band over runs of consecutive weeks; a lone week gets a vertical bar
                var run = ArrayList<Int>()
                fun flush() {
                    if (run.size == 1) { val i = run[0]; drawLine(s.color.copy(alpha = 0.3f), Offset(x(i), y(s.pts[i].hi!!)), Offset(x(i), y(s.pts[i].lo!!)), 5f) }
                    else if (run.size > 1) { val p = Path(); run.forEachIndexed { k, i -> if (k == 0) p.moveTo(x(i), y(s.pts[i].hi!!)) else p.lineTo(x(i), y(s.pts[i].hi!!)) }; run.reversed().forEach { i -> p.lineTo(x(i), y(s.pts[i].lo!!)) }; p.close(); drawPath(p, s.color.copy(alpha = 0.16f)) }
                    run = ArrayList()
                }
                for (i in 0 until n) { val p = s.pts.getOrNull(i); if (p?.v != null && p.lo != null && p.hi != null) run.add(i) else flush() }
                flush()
                val sm = Stats.ema(s.pts.map { it.v }); var prev: Offset? = null
                for (i in 0 until n) sm.getOrNull(i)?.let { m -> val o = Offset(x(i), y(m)); prev?.let { drawLine(s.color, it, o, 3f) }; prev = o }
                for (i in 0 until n) { val p = s.pts.getOrNull(i) ?: continue; val v = p.v ?: continue
                    drawCircle(surface, 6.5f, Offset(x(i), y(v)))
                    if (p.few) drawCircle(s.color, 5f, Offset(x(i), y(v)), style = Stroke(2f)) else drawCircle(s.color, 5f, Offset(x(i), y(v))) }
            }
        }
        // y-axis labels sit inside the plot, just above their gridline (three of them, so they never overlap at large text)
        val padDp = 10.dp; val phDp = height - padDp * 2
        val lh = with(androidx.compose.ui.platform.LocalDensity.current) { (16.sp * 1.3f).toDp() }
        for (i in listOf(0, 2, 4)) Text(fmt(yMin + (yMax - yMin) * (4 - i) / 4.0), fontSize = 16.sp, color = muted, maxLines = 1, softWrap = false, modifier = Modifier.align(Alignment.TopStart).offset(x = 2.dp, y = padDp + phDp * i / 4 + (if (i == 0) 1.dp else -lh)))
    }
    // x axis: up to four dates, each centred under its week (the same x as the points); a label that would overlap the previous one is skipped.
    if (n > 0) {
        val step = maxOf(1, kotlin.math.ceil(n / 4.0).toInt())
        val ticks = (0 until n step step).toList()
        androidx.compose.ui.layout.Layout(content = { ticks.forEach { Text(Dates.short(Stats.weekStartDay(weeks[it])), fontSize = 16.sp, color = muted, maxLines = 1, softWrap = false) } }, modifier = Modifier.fillMaxWidth()) { ms, cs ->
            val w = cs.maxWidth; val ps = ms.map { it.measure(androidx.compose.ui.unit.Constraints()) }
            layout(w, ps.maxOfOrNull { it.height } ?: 0) {
                var right = Int.MIN_VALUE
                ps.forEachIndexed { k, pl -> val cx = if (n <= 1) w / 2f else w * (ticks[k] + 0.5f) / n
                    val x = (cx - pl.width / 2f).toInt().coerceIn(0, maxOf(0, w - pl.width))
                    if (x > right + 6) { pl.place(x, 0); right = x + pl.width } }
            }
        }
    }
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 2.dp)) {
        series.forEach { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).background(it.color, CircleShape)); Spacer(Modifier.width(4.dp)); Text(it.name, fontSize = 16.sp, color = muted) } }
        Text("○ few attempts", fontSize = 16.sp, color = muted)
    }
    // Week stepper: 48 dp arrows, so the week's numbers can be read without hitting a narrow column on the chart.
    Row(verticalAlignment = Alignment.CenterVertically) {
        val prevD = CarerText.tr("Earlier week"); val nextD = CarerText.tr("Later week")
        IconButton(enabled = n > 0 && (sel ?: n) > 0, onClick = { sel = ((sel ?: n) - 1).coerceAtLeast(0) }, modifier = Modifier.semantics { contentDescription = prevD }) { LineIcon("‹", 24.dp, MaterialTheme.colorScheme.onBackground) }
        Text(sel?.let { detail(it) } ?: "Tap a week, or use the arrows, for its numbers.", fontSize = 16.sp, color = if (sel == null) muted else MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        IconButton(enabled = n > 0 && (sel ?: -1) < n - 1, onClick = { sel = ((sel ?: -1) + 1).coerceAtMost(n - 1) }, modifier = Modifier.semantics { contentDescription = nextD }) { LineIcon("›", 24.dp, MaterialTheme.colorScheme.onBackground) }
    }
}

@Composable private fun Spark(values: List<Double?>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(36.dp)) {
        val pts = values.mapIndexedNotNull { i, v -> v?.let { i to it } }
        if (pts.isEmpty()) return@Canvas
        val lo = pts.minOf { it.second }; val hi = pts.maxOf { it.second }; val n = values.size
        fun o(i: Int, v: Double) = Offset(if (n <= 1) size.width / 2 else size.width * i / (n - 1), if (hi == lo) size.height / 2 else size.height - 6f - (size.height - 12f) * ((v - lo) / (hi - lo)).toFloat())
        for (k in 1 until pts.size) drawLine(color, o(pts[k - 1].first, pts[k - 1].second), o(pts[k].first, pts[k].second), 5f, androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(color, 7f, o(pts.last().first, pts.last().second))
    }
}

@Composable private fun KpiCard(k: Kpi, modifier: Modifier) = Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, shape = RoundedCornerShape(8.dp), modifier = modifier) {
    Column(Modifier.padding(10.dp)) {
        Text(k.label, fontSize = 16.sp, color = muted, maxLines = 2)
        Row(verticalAlignment = Alignment.Bottom) { Text(k.value, fontSize = 26.sp, fontWeight = FontWeight.SemiBold); if (k.unit.isNotEmpty() && k.value != "–") Text(k.unit, fontSize = 16.sp, color = muted, modifier = Modifier.padding(bottom = 4.dp)) }
        Spark(k.spark, k.lang?.let { langColor(it) } ?: MaterialTheme.colorScheme.onBackground)
        Text(k.sub, fontSize = 16.sp, color = muted)
    }
}

@Composable private fun FindingRow(f: Finding) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(if (f.tone == Tone.WATCH) "◆" else "•", color = if (f.tone == Tone.WATCH) Amber else muted, fontSize = 16.sp, modifier = Modifier.width(18.dp))
    Column {
        if (f.tone == Tone.WATCH) Text("WORTH A LOOK", fontSize = 16.sp, color = Amber, fontWeight = FontWeight.Bold)
        Text(f.head, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        if (f.body.isNotBlank()) Text(f.body, fontSize = 16.sp, color = muted)
    }
}

// ---------- tabs ----------
@Composable private fun OverviewTab(r: Report, langs: List<Lang>) {
    Section("Key measures", "Within the selected range. Percentages come with counts; sparklines are weekly, last 12 weeks.")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Insights.kpis(r).filter { it.lang?.let { l -> l in langs } ?: true }.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { KpiCard(it, Modifier.weight(1f)) }; if (row.size == 1) Spacer(Modifier.weight(1f)) }
        }
    }
    Section("Key findings", "Short, with counts. “Worth a look” is a prompt to check, not a judgement.")
    Card { Insights.findings(r).forEach { FindingRow(it) } }
    var open by remember { mutableStateOf(false) }
    Section("Weekly narrative")
    TextButton(onClick = { open = !open }) { Text(if (open) "Hide" else "Show the full written summary", fontSize = 16.sp) }
    if (open) Card { r.summary.forEach { Text(it, fontSize = 16.sp) } }
    Note("Practice accuracy is a guide, not progress: the same words come round and the app favours weak ones. Check-ins on repeated word lists are the real measure.")
}

private fun pct(p: Double) = "${(p * 100).toInt()}%"

/** Weeks shown on the charts: the range chosen (4 or 12), or for "All" every week since the first practice (at most two years). */
private fun chartWeeks(r: Report, n: Int?): List<Long> {
    val end = Stats.week(r.env.nowMs, r.env.tz(r.env.nowMs))
    val first = r.weekly.values.flatten().minOfOrNull { it.week } ?: end
    val count = n ?: (end - first + 1).toInt().coerceIn(1, 104)
    return Insights.weeks(r.env, count).let { w -> w.filter { it >= first }.ifEmpty { w } }
}

@Composable private fun ChartsTab(r: Report, langs: List<Lang>, full: Report, n: Int?) {
    val weeks = remember(r, n) { chartWeeks(r, n) }
    fun pt(l: Lang, w: Long) = r.weekly[l]?.firstOrNull { it.week == w }
    Section("Naming accuracy", "Share of attempts named in full, per week. Shaded band: 95% interval. Bars: attempts that week. Same 0–100% scale in each panel.")
    langs.forEach { l ->
        Card {
            Text(l.display(), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Chart(weeks, listOf(Ser(l.display(), langColor(l), weeks.map { w -> pt(l, w)?.let { p -> Pt(p.rate.p, p.rate.lo, p.rate.hi, p.n < Stats.MIN_N, p.n.toDouble()) } ?: Pt(null) })), 0.0, 1.0, ::pct) { i ->
                val p = pt(l, weeks[i]); if (p == null) "Week of ${Dates.short(Stats.weekStartDay(weeks[i]))}: no practice" else "Week of ${Dates.short(p.startDay)}: ${p.full} of ${p.n} = ${p.rate.pct}% (95% ${pct(p.rate.lo)}–${pct(p.rate.hi)})" + (if (p.n < Stats.MIN_N) " · few attempts" else "")
            }
        }
    }
    Section("Cues per attempt", "Mean number of cues used. Falling means more independent.")
    val maxCue = maxOf(1.0, r.weekly.values.flatten().maxOfOrNull { it.meanCues ?: 0.0 } ?: 1.0).let { kotlin.math.ceil(it) }
    Card {
        Chart(weeks, langs.map { l -> Ser(l.display(), langColor(l), weeks.map { w -> Pt(pt(l, w)?.meanCues, few = (pt(l, w)?.n ?: 0) < Stats.MIN_N) }) }, 0.0, maxCue, { it.toString().take(3) }, 110.dp) { i ->
            "Week of ${Dates.short(Stats.weekStartDay(weeks[i]))}: " + langs.joinToString(" · ") { l -> pt(l, weeks[i])?.let { p -> "${l.display()} ${p.meanCues?.let { m -> (kotlin.math.round(m * 10) / 10.0).toString() } ?: "–"} cues (${p.n} attempts)" } ?: "${l.display()} –" }
        }
    }
    Section("Time to a full answer", "Median seconds. Includes carer rating time when carer-rated.")
    val maxT = maxOf(2.0, (r.weekly.values.flatten().mapNotNull { it.medianLatencyMs }.maxOrNull() ?: 4000L) / 1000.0).let { kotlin.math.ceil(it) }
    Card {
        Chart(weeks, langs.map { l -> Ser(l.display(), langColor(l), weeks.map { w -> Pt(pt(l, w)?.medianLatencyMs?.let { it / 1000.0 }, few = (pt(l, w)?.n ?: 0) < Stats.MIN_N) }) }, 0.0, maxT, { "${it.toInt()}s" }, 110.dp) { i ->
            "Week of ${Dates.short(Stats.weekStartDay(weeks[i]))}: " + langs.joinToString(" · ") { l -> "${l.display()} ${pt(l, weeks[i])?.medianLatencyMs?.let { (it / 1000.0).toString().take(4) + "s" } ?: "–"}" }
        }
    }
    Section("Error mix", "What the not-fully-correct answers were, as classified and corrected. Descriptive, not a diagnosis.")
    ErrorsBlock(r, langs)
    Section("Practice calendar", "Each square a day, last 12 weeks (whatever range is chosen); darker = more activity.")
    Heatmap(full)
}

@Composable private fun Heatmap(r: Report) {
    val v = r.volume; val end = Stats.week(r.env.nowMs, r.env.tz(r.env.nowMs))
    Card {
        val ink = MaterialTheme.colorScheme.onBackground
        // Row height follows the label's font size (16 sp at the phone's text size), so the day letters are never clipped.
        val rowH = with(androidx.compose.ui.platform.LocalDensity.current) { maxOf(20.dp, (16.sp.toDp() * 1.35f)) }
        val days = if (CarerText.lang == Lang.YUE) listOf("一", "二", "三", "四", "五", "六", "日") else listOf("M", "T", "W", "T", "F", "S", "S")
        Row { Column { days.forEach { Text(it, fontSize = 16.sp, color = muted, modifier = Modifier.height(rowH)) } }
            Spacer(Modifier.width(4.dp))
            Canvas(Modifier.weight(1f).height(rowH * 7)) {
                val cell = size.width / 12; val h = rowH.toPx(); val sq = minOf(cell, h)
                for (wi in 0 until 12) for (d in 0 until 7) {
                    val day = Stats.weekStartDay(end - 11 + wi) + d; val n = v.perDay[day] ?: 0
                    drawRect(ink.copy(alpha = if (n == 0) 0.06f else (0.2f + 0.7f * minOf(1f, n / 25f))), Offset(wi * cell, d * h), Size(sq - 2f, h - 2f))
                }
            }
        }
    }
}

@Composable private fun TablesTab(r: Report, langs: List<Lang>) {
    val wts = listOf(1.5f, .5f, 1.7f, .7f, .8f)
    Section("Week by week", "Named: named in full of all tries. * under ${Stats.MIN_N} attempts: an impression, not a measure.")
    Card {
        TRow("Week", "", "Named", "Cues", "Time", bold = true, weights = wts)
        langs.flatMap { l -> (r.weekly[l] ?: emptyList()).map { l to it } }.sortedWith(compareByDescending<Pair<Lang, WeekPoint>> { it.second.week }.thenBy { it.first }).take(30).forEachIndexed { i, (l, p) ->
            TRow(Dates.short(p.startDay), if (l == Lang.YUE) "粵" else "EN", "${p.full}/${p.n} ${p.rate.pct}%${if (p.n < Stats.MIN_N) "*" else ""}", p.meanCues?.let { (kotlin.math.round(it * 10) / 10.0).toString() } ?: "", p.medianLatencyMs?.let { "${it / 1000}s" } ?: "", weights = wts, shade = i % 2 == 1)
        }
    }
    Section("By category", "Categories under ${Stats.MIN_N} attempts in a language are not comparable.")
    Card {
        TRow("Category", "Cantonese", "English", bold = true, weights = listOf(1.2f, 1.4f, 1.4f))
        r.categories.take(25).forEachIndexed { i, c -> TRow(c.category, if (c.yue.n == 0 || Lang.YUE !in langs) "–" else "${c.yue.pct}% (${c.yue.k}/${c.yue.n})", if (c.en.n == 0 || Lang.EN !in langs) "–" else "${c.en.pct}% (${c.en.k}/${c.en.n})", weights = listOf(1.2f, 1.4f, 1.4f), shade = i % 2 == 1) }
    }
    Section("Cantonese against English")
    Card {
        val y = r.langs.first { it.lang == Lang.YUE }; val e = r.langs.first { it.lang == Lang.EN }
        Text(when {
            y.all.n < Stats.MIN_N || e.all.n < Stats.MIN_N -> "Too few attempts in one language to compare."
            y.all.clearlyAbove(e.all) -> "Practice accuracy is higher in Cantonese than English so far (the word mix differs)."
            e.all.clearlyAbove(y.all) -> "Practice accuracy is higher in English than Cantonese so far (the word mix differs)."
            else -> "No clear difference between the languages."
        }, fontSize = 16.sp)
        Note("Different word sets and amounts of practice can create a gap on their own; check-ins on matched lists are the fair comparison.")
    }
    Section("Who rated the answers")
    Card {
        val s = r.sources
        listOf("Carer" to s.carer, "Patient (self-rated)" to s.self, "Speech check" to s.auto, "Other" to s.other).filter { it.second > 0 }.forEach { (n, k) -> Row(verticalAlignment = Alignment.CenterVertically) { Text(n, fontSize = 16.sp, modifier = Modifier.weight(1.2f)); RateBar(Rate(k, s.total), MaterialTheme.colorScheme.primary, Modifier.weight(1f)); Text("  $k", fontSize = 16.sp, modifier = Modifier.width(60.dp)) } }
        s.caveat?.let { Note("⚠ $it") }
    }
    Section("Time on task", "From activity start/end marks: each capped at 30 minutes, under 30 seconds ignored.")
    Card {
        val v = r.volume; val end = Stats.week(r.env.nowMs, r.env.tz(r.env.nowMs))
        TRow("Week", "Sessions", "Days", "Events", "Time", bold = true, weights = listOf(1.2f, 1.1f, .8f, 1f, 1f))
        (end downTo maxOf(end - 11, v.sessionsByWeek.keys.minOrNull() ?: end)).forEachIndexed { i, w -> TRow(Dates.short(Stats.weekStartDay(w)), "${v.sessionsByWeek[w] ?: 0}", "${v.daysByWeek[w] ?: 0}", "${v.eventsByWeek[w] ?: 0}", v.timeByWeek[w]?.let { fmtMinutes(it) } ?: "–", weights = listOf(1.2f, 1.1f, .8f, 1f, 1f), shade = i % 2 == 1) }
        if (v.unfinishedStarts > 0) Note("${v.unfinishedStarts} activities have no end recorded and are not counted.")
        v.timeByModule.entries.sortedByDescending { it.value }.forEach { Note("${it.key}: ${fmtMinutes(it.value)}") }
    }
}

private enum class WSort(val label: String) { WORST("Needs most work"), TRIES("Most tries"), ALPHA("A–Z") }

@Composable private fun WordsTab(r: Report, langs: List<Lang>) {
    val w = r.words; var sort by remember { mutableStateOf(WSort.WORST) }; var all by remember { mutableStateOf(false) }
    // Three tiles side by side; at large font sizes they stack so "Struggling" is not broken mid-word.
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.1f) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("Secure", "${w.secure.count { it.lang in langs }}", "last 3 full, no cues", null, Modifier.fillMaxWidth())
        Tile("Struggling", "${w.struggling.count { it.lang in langs }}", "≤ 2 of last 5", null, Modifier.fillMaxWidth())
        Tile("Not tried", "${w.untried}", "in practice set", null, Modifier.fillMaxWidth())
    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("Secure", "${w.secure.count { it.lang in langs }}", "last 3 full, no cues", null, Modifier.weight(1f))
        Tile("Struggling", "${w.struggling.count { it.lang in langs }}", "≤ 2 of last 5", null, Modifier.weight(1f))
        Tile("Not tried", "${w.untried}", "in practice set", null, Modifier.weight(1f))
    }
    Section("Suggested next", "Struggling words, worst first, with a suggestion by main error type.")
    Card {
        val st = w.struggling.filter { it.lang in langs }
        if (st.isEmpty()) Note("No struggling words flagged. A word needs at least 3 tries before it is judged.")
        st.take(12).forEach { x ->
            Text("${r.env.word(x.concept, x.lang)} · ${x.lang.display()} · ${x.recentFull} of last ${x.recent} · ${x.attempts} tries", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Note(listOfNotNull(x.topError?.label, x.suggestion).joinToString(" · ") { CarerText.tr(it) })
        }
    }
    val stale = w.secure.filter { it.stale && it.lang in langs }
    if (stale.isNotEmpty()) { Section("Secure but unseen for 3+ weeks", "Worth a recheck."); Card { Text(stale.joinToString(", ") { r.env.word(it.concept, it.lang) }, fontSize = 16.sp) } }
    Section("All words")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { WSort.values().forEach { FilterChip(selected = sort == it, onClick = { sort = it }, label = { Text(it.label, fontSize = 16.sp) }) } }
    val rows = w.rows.filter { it.lang in langs }.let { l -> when (sort) {
        WSort.WORST -> l.sortedWith(compareBy({ it.status.ordinal.let { o -> 3 - o } }, { it.recentFull.toDouble() / it.recent }, { -it.attempts }))
        WSort.TRIES -> l.sortedByDescending { it.attempts }
        WSort.ALPHA -> l.sortedBy { r.env.word(it.concept, it.lang) } } }
    Card {
        val cw = listOf(1.6f, .5f, .7f, .9f, 1.3f)
        TRow("Word", "", "Tries", "Last 5", "Status", bold = true, weights = cw)
        rows.take(if (all) rows.size else 40).forEachIndexed { i, x -> TRow(r.env.word(x.concept, x.lang), if (x.lang == Lang.YUE) "粵" else "EN", "${x.attempts}", "${x.recentFull}/${x.recent}", x.status.label, weights = cw, shade = i % 2 == 1) }
        if (rows.size > 40 && !all) TextButton(onClick = { all = true }) { Text("Show all ${rows.size}") }
        if (rows.isEmpty()) Note("No words practised in this range.")
    }
    Note("Judged from cued and effortful practice only, with carer corrections applied. Few tries means a word stays “learning”.")
}

@Composable private fun GamesTab(r: Report, n: Int?) {
    val played = r.games.filter { it.weeks.isNotEmpty() }
    if (played.isEmpty()) Note("No games played in this range.")
    val weeks = remember(r, n) { chartWeeks(r, n) }
    played.forEach { g ->
        Section(if (CarerText.lang == Lang.YUE) g.game.title.yue else g.game.title.en, g.game.domain)
        Card {
            Text("Level ${g.firstLevel ?: 1} → ${g.lastLevel ?: 1} (best ${g.maxLevel ?: 1})" + if (g.sessions > 0) " over ${g.sessions} session${if (g.sessions == 1) "" else "s"}" else "", fontSize = 16.sp)
            Chart(weeks, listOf(Ser("right answers", YueColor, weeks.map { w -> g.weeks.firstOrNull { it.week == w }?.let { Pt(it.rate.p, it.rate.lo, it.rate.hi, it.n < Stats.MIN_N, it.n.toDouble()) } ?: Pt(null) })), 0.0, 1.0, ::pct, 100.dp) { i ->
                g.weeks.firstOrNull { it.week == weeks[i] }?.let { "Week of ${Dates.short(Stats.weekStartDay(it.week))}: ${it.correct} of ${it.n} right = ${it.rate.pct}%, mean level ${(kotlin.math.round(it.meanLevel * 10) / 10.0)}" } ?: "Week of ${Dates.short(Stats.weekStartDay(weeks[i]))}: not played"
            }
            Note(g.note)
            g.sideGapNote?.let { Text(it, fontSize = 16.sp) }
            if (g.game == Game.SCAN) {
                val sw = g.weeks.filter { it.leftMs != null && it.rightMs != null }.takeLast(6)
                if (sw.isNotEmpty()) { TRow("Week", "Left", "Right", bold = true); sw.forEachIndexed { i, it -> TRow(Dates.short(Stats.weekStartDay(it.week)), "${it.leftMs!! / 1000.0}s", "${it.rightMs!! / 1000.0}s", shade = i % 2 == 1) }; Note("Median seconds to clear each side. A persistent one-sided gap is worth mentioning to the therapist; one slow round is not.") }
            }
        }
    }
}

@Composable private fun CheckInsTab(r: Shown) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Note("Check-ins use no hints and no teaching, so they are the firm measure. Probe words are never practised: a rise there is the real carry-over signal.")
    r.generalisation.forEach { g ->
        Card {
            Text("● " + CarerText.tr(g.lang.display()), fontSize = 16.sp)
            Text(g.verdict, fontSize = 16.sp)
            for ((title, all) in listOf("Practised words" to g.practised, "Probe words (never practised)" to g.probe)) {
                H(title)
                if (all.isEmpty()) Note("none yet")
                for ((no, list) in all.groupBy { it.listNo }.toSortedMap()) {
                    if (list.any { it.near > 0 }) Note("“+n” = n more named nearly (not counted as full)")
                    if (all.any { it.listNo != no }) Note("Word list $no (${list.first().n} words) · only check-ins on the same list are compared")
                    if (list.map { it.items }.distinct().size > 1) Note("The words on this list changed between app versions: each check-in is compared with the one before on the words both used.")
                    list.forEachIndexed { i, ci ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Dates.short(Stats.day(ci.at, r.env.tz(ci.at))), fontSize = 16.sp, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 72.dp).padding(end = 6.dp))
                            RateBar(Rate(ci.full, ci.n), langColor(g.lang), Modifier.weight(1f))
                            Text("  ${ci.full}/${ci.n}" + if (ci.near > 0) " +${ci.near}" else "", fontSize = 16.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(104.dp))
                        }
                        if (i > 0) { val sh = ci.vs(list[i - 1]); val d = sh.diff; val need = sh.need
                            Text(if (d >= need) "More named than last time" else if (d <= -need) "Fewer named than last time (a bad day can do this)" else "About the same as last time", fontSize = 16.sp, color = muted, modifier = Modifier.padding(start = 24.dp))
                            if (sh.differs) Text("On the ${sh.n} words both used: ${sh.fullA} then ${sh.fullB}", fontSize = 16.sp, color = muted, modifier = Modifier.padding(start = 24.dp)) }
                    }
                    if (list.size >= 2) Note("A change of ${list.last().vs(list.first()).need} or more words is needed before it counts as more than chance.")
                }
            }
        }
    }
}

@Composable private fun ErrorsBlock(r: Report, langs: List<Lang>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    r.errors.filter { it.lang in langs }.forEach { p ->
        Card {
            Text("${p.lang.display()}: ${p.errors} of ${p.attempts} attempts were not fully correct", fontSize = 16.sp)
            if (p.errors == 0) Note("None yet.")
            p.rows.forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.bucket.label, fontSize = 16.sp, modifier = Modifier.weight(1.3f))
                    RateBar(Rate(row.count, p.errors), langColor(p.lang), Modifier.weight(1f))
                    Text("  ${row.count} (${(row.share * 100).toInt()}%)", fontSize = 16.sp, modifier = Modifier.width(104.dp))
                }
                if (row.earlyShare != null && row.lateShare != null) Note("      earlier ${(row.earlyShare!! * 100).toInt()}% → later ${(row.lateShare!! * 100).toInt()}% of errors")
            }
            if (p.errors in 1 until 2 * Stats.MIN_N) Note("Under ${2 * Stats.MIN_N} errors: shifts between earlier and later are not meaningful yet.")
            // a tone slip right after a sound-alike cue (好似「背」, the same syllable in another tone) may be the cue's tone copied: counted apart
            if (p.toneAfterSoundAlike > 0) Note("${p.toneAfterSoundAlike} tone slips right after a sound-alike cue are left out above: the cue's tone may have been copied.")
            if (p.rows.any { it.bucket == ErrorBucket.UNCONFIRMED }) Note("“Not yet confirmed” answers need a carer to confirm or correct them.")
        }
    }
}

@Composable private fun ExportTab(c: Ctx, r: Report) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Note("Files are made on this phone and shared only through the share sheet you choose. They contain names of words and dates, not audio or photos.")
    val stamp = Dates.iso(Stats.day(r.env.nowMs, r.env.tz(r.env.nowMs)))
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    // Files are written off the main thread; a failure is said, never a crash.
    fun export(name: String, mime: String, write: (java.io.File) -> Unit) { busy = true; msg = null; scope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching { prepareFile(c, name, write) } }
        busy = false
        ok.onSuccess { f -> runCatching { shareFile(c, f, mime) }.onFailure { msg = "No app on this phone can receive the file." } }.onFailure { msg = "The file could not be made: ${it.message}" }
    } }
    @Composable fun B(label: String, onClick: () -> Unit) = OutlinedButton(enabled = !busy, onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(label, fontSize = 16.sp) }
    B("Report (PDF)") { export("report-$stamp.pdf", "application/pdf") { writePdf(it, Export.reportText(r)) } }
    B("Every attempt (CSV)") { export("attempts-$stamp.csv", "text/csv") { it.writeText("\uFEFF" + Export.attemptsCsv(r)) } }
    B("Weekly naming summary (CSV)") { export("weekly-$stamp.csv", "text/csv") { it.writeText("\uFEFF" + Export.weeklyCsv(r)) } }
    B("Per-word status (CSV)") { export("words-$stamp.csv", "text/csv") { it.writeText("\uFEFF" + Export.wordsCsv(r)) } }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    msg?.let { Text(it, fontSize = 16.sp) }
}

private fun prepareFile(c: Ctx, name: String, write: (java.io.File) -> Unit): java.io.File {
    val ctx = c.appContext
    // keep only the latest export in the cache: earlier ones hold the patient's words and dates
    ctx.cacheDir.listFiles { x -> x.name.matches(Regex("(report|attempts|weekly|words)-.*\\.(pdf|csv)")) }?.forEach { it.delete() }
    return java.io.File(ctx.cacheDir, name).also(write)
}
private fun shareFile(c: Ctx, f: java.io.File, mime: String) {
    val ctx = c.appContext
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
