package com.srh.helper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import srh.core.Lang
import srh.maps.*
import kotlin.math.max
import kotlin.math.min

/*
 * Carer "Maps" (Progress > Maps): four pictures of the practice log, every one labelled as an estimate.
 * Rules (referee gate, docs/semantic-map.md): no state or range for a single word or pair; group (region) ranges only, with enough data.
 * Carer grey theme, text 16 sp or more, choice buttons 72 dp tall, no red or green, shapes as well as colour.
 */

private val Navy = Color(0xFF1B2B5B)
private val YueC = Color(0xFF257DE0)
private val EnC = Color(0xFFB4530F)   // darkened so the range band keeps 3:1 contrast
private enum class MapKind(val label: String) { PROFILE("Error profile"), MEANING("Meaning map"), SWAPS("Word swaps"), LANGS("Two languages") }

@Composable private fun Big(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 72.dp), shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) Navy else MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (selected) Navy.copy(alpha = 0.08f) else Color.Transparent)) {
        Text(text, fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = MaterialTheme.colorScheme.onSurface)
    }

@Composable private fun Body(t: String, bold: Boolean = false) = Text(t, fontSize = 16.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal)
@Composable private fun Small(t: String) = Text(t, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f))
@Composable private fun Panel(content: @Composable ColumnScope.() -> Unit) = Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
private fun f2(x: Double) = ((x * 100).toInt() / 100.0).toString()
private fun langName(l: Lang) = if (l == Lang.YUE) "廣東話" else "English"
/** Region (word group) name in the carer language: "food" becomes "Food" or 食物. */
private fun regionName(r: String) = CarerText.tr(r.replace('_', ' ')).replaceFirstChar { it.uppercase() }

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable fun MapsTab(c: Ctx) {
    val rep by produceState<MapsReport?>(null, c.version) {
        value = withContext(Dispatchers.Default) {
            val lines = c.log
            val net = PackStore.get(c.appContext)?.network
            Maps.build(lines, net, { id, l -> net?.indexOf(id)?.let { i -> net.concepts[i].let { if (l == Lang.YUE) it.yue else it.en } }?.takeIf { it.isNotBlank() } ?: c.wordOf(id, l) },
                { id -> c.bank.find(id)?.category ?: "other" }, { id -> c.lex.lexemeFor(id, Lang.YUE)?.forms?.firstNotNullOfOrNull { it.jyutping } })
        }
    }
    var kind by remember { mutableStateOf(MapKind.PROFILE) }
    var lang by remember { mutableStateOf(Lang.YUE) }
    var task by remember { mutableStateOf(MapTask.SAY) }
    var experimental by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Panel { Body("Estimates from practice so far, not a diagnosis.", bold = true)
            Small("They describe patterns in the answers. Single words get raw results only; ranges are given for groups of words, and only with enough data.") }
        // Compact choice row (the four maps used to be big 2 x 2 boxes that pushed the map below the fold).
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MapKind.values().forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k.label, fontSize = 16.sp, fontWeight = if (kind == k) FontWeight.Bold else FontWeight.Normal) }) }
        }
        val r = rep
        if (r == null) { Body("Reading the practice log…"); return@Column }
        if (kind != MapKind.PROFILE) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (kind == MapKind.MEANING || kind == MapKind.SWAPS) Lang.values().forEach { l -> FilterChip(lang == l, { lang = l }, { Text(langName(l), fontSize = 16.sp) }) }
            if (kind == MapKind.MEANING || kind == MapKind.LANGS) {
                FilterChip(task == MapTask.SAY, { task = MapTask.SAY }, { Text("Saying", fontSize = 16.sp) })
                FilterChip(task == MapTask.UNDERSTAND, { task = MapTask.UNDERSTAND }, { Text("Understanding", fontSize = 16.sp) })
            }
        }
        when (kind) {
            MapKind.PROFILE -> {
                Big(if (experimental) "Hide the experimental model strengths" else "Show the experimental model strengths", experimental, Modifier.fillMaxWidth()) { experimental = !experimental }
                Lang.values().forEach { ProfileCard(r.lesion.getValue(it), experimental) }
            }
            MapKind.MEANING -> MeaningCard(r.meaning.getValue(lang to task), r.background)
            MapKind.SWAPS -> SwapsCard(r.confusion, lang, c)
            MapKind.LANGS -> LangsCard(r.overlay.getValue(task), c)
        }
    }
}

// ---------------------------------------------------------------- 1. error profile (SP model)
@Composable private fun ProfileCard(p: LesionProfile, experimental: Boolean) = Panel {
    Body("${langName(p.lang)}: mix of naming answers", bold = true)
    val names = if (p.soundMerged) listOf("Right", "Meaning error", "", "Meaning and sound", "Unrelated word", "Sound error (real word or not)")
        else listOf("Right", "Meaning error", "Sound error, real word", "Meaning and sound", "Unrelated word", "Sound error, not a word")
    Body("Answers used: ${p.used}. Not used (no answer, description, unscored, other language): ${p.notUsed}.")
    if (p.minority) Body("Most clean naming answers are not in this mix (omissions and unscored answers are not modelled), so it describes a minority of answers.")
    if (p.mergersDropped > 0) Small("${p.mergersDropped} tone differences that are a normal merger (2/5, 4/6) were left out.")
    names.forEachIndexed { k, nm -> if (nm.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
        Text(nm, fontSize = 16.sp, modifier = Modifier.weight(1.6f))
        Text("${p.counts[k]} (${(100.0 * p.counts[k] / max(1, p.used)).toInt()}%)", fontSize = 16.sp, modifier = Modifier.weight(1f))
        if (p.fitted) Text("model ${(100 * p.predicted!![k]).toInt()}%", fontSize = 16.sp, modifier = Modifier.weight(1f))
    } }
    if (!p.fitted) {
        Body("A model fit needs at least ${LesionProfile.MIN_TRIES} answers with a type (has ${p.used}).")
        Small("Answer types come from the word checker when the answer is typed, picked or heard; a carer tap alone has no type.")
        return@Panel
    }
    Small("\"model\" is the closest mix an approximate naming model (after Foygel and Dell 2000) can produce.")
    if (p.poorFit) Body("The model does not describe this mix well.")
    if (!experimental) return@Panel
    val s = p.s!!; val q = p.p!!
    Body("Experimental, not yet checked against published fits", bold = true)
    Body("Meaning to word: ${f2(s.first)} of typical (95% range ${f2(s.second)} to ${f2(s.third)})")
    Body("Word to sounds: ${f2(q.first)} of typical (95% range ${f2(q.second)} to ${f2(q.third)})")
    Body(when {
        s.third < q.second -> "Finding the word from its meaning looks weaker than turning the word into sounds."
        q.third < s.second -> "Turning the word into sounds looks weaker than finding the word from its meaning."
        s.third < 0.8 && q.third < 0.8 -> "Both steps look weaker than typical, with no clear difference between them."
        else -> "No clear difference between the two steps yet."
    })
    val grid = p.grid!!; val lv = Lesion.LEVELS; val mx = grid.maxOf { it.max() }
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.4f)) {
        val padL = 8f; val w = size.width - padL; val h = size.height; val n = lv.size
        val cw = w / n; val ch = h / n
        for (i in 0 until n) for (j in 0 until n) {   // x = word-to-sounds (p), y = meaning-to-word (s), weak at bottom-left
            val a = (grid[i][j] / mx).toFloat()
            if (a > 0.01f) drawRect(Navy.copy(alpha = 0.08f + 0.8f * a), Offset(padL + j * cw, h - (i + 1) * ch), Size(cw, ch))
        }
        drawRect(Color.Gray, Offset(padL, 0f), Size(w, h), style = Stroke(1f))
        val ti = lv.indexOfFirst { it >= 0.99 }
        drawCircle(Color.Black, radius = min(cw, ch) * 0.7f, center = Offset(padL + (ti + 0.5f) * cw, h - (ti + 0.5f) * ch), style = Stroke(3f))
    }
    Small("Dark area: where the two strengths probably are. Ring: a typical speaker. Left to right: word to sounds, weak to typical. Bottom to top: meaning to word, weak to typical. It describes the mix of errors; it is not a brain location.")
}

// ---------------------------------------------------------------- 2. meaning map
@Composable private fun Legend() = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Small("● right lately"); Small("◐ mixed"); Small("○ not right lately"); Small("□ tried once")
}

@Composable private fun MeaningCard(m: MeaningMap, bg: FloatArray) = Panel {
    Body("${langName(m.lang)}, ${if (m.task == MapTask.SAY) "saying" else "understanding"}: ${m.dots.size} words on the map", bold = true)
    if (m.dots.isEmpty()) { Body("No clean tries here yet."); return@Panel }
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val s = size.minDimension
        fun at(x: Double, y: Double) = Offset((x * s).toFloat(), (y * s).toFloat())
        var i = 0; while (i + 1 < bg.size) { drawCircle(Color.Gray.copy(alpha = 0.18f), 1.6f, Offset(bg[i] * s, bg[i + 1] * s)); i += 2 }
        for (d in m.dots) {
            val o = at(d.x, d.y); val r = maxOf(s * 0.012f, 6.dp.toPx())
            when (d.kind) {
                DotKind.RIGHT_LATELY -> drawCircle(Navy, r, o)
                DotKind.MIXED -> { drawArc(Navy, 90f, 180f, true, Offset(o.x - r, o.y - r), Size(2 * r, 2 * r)); drawCircle(Navy, r, o, style = Stroke(2.5f)) }
                DotKind.NOT_RIGHT_LATELY -> drawCircle(Navy, r, o, style = Stroke(3f))
                DotKind.ONCE -> drawRect(Navy, Offset(o.x - r * 0.75f, o.y - r * 0.75f), Size(r * 1.5f, r * 1.5f), style = Stroke(2.5f))
            }
        }
        val paint = android.graphics.Paint().apply { textSize = 16.sp.toPx(); color = ink.toArgb(); isAntiAlias = true; typeface = android.graphics.Typeface.DEFAULT_BOLD; textAlign = android.graphics.Paint.Align.CENTER }
        // Region names: a label that would overlap one already drawn is skipped (it is still listed below the map).
        val placed = ArrayList<android.graphics.RectF>()
        for (rg in m.regions.sortedByDescending { it.words }) if (rg.x >= 0) {
            val t = regionName(rg.region); val w = paint.measureText(t); val cx = (rg.x * s).toFloat(); val cy = (rg.y * s).toFloat() - s * 0.03f
            val box = android.graphics.RectF(cx - w / 2 - 4f, cy - paint.textSize, cx + w / 2 + 4f, cy + 4f)
            if (placed.none { android.graphics.RectF.intersects(it, box) }) { placed += box; drawContext.canvas.nativeCanvas.drawText(t, cx, cy, paint) }
        }
    }
    Legend()
    Small("Words close together on the map mean similar things (from the word network's word vectors). Grey dots are words not tried yet.")
    Body("Regions, lowest estimate first", bold = true)
    val sorted = m.regions.sortedWith(compareBy<RegionStat> { it.estimate == null }.thenBy { it.estimate?.first ?: 0.0 })
    for (rg in sorted) {
        Body("${regionName(rg.region)}: ${rg.words} words, ${rg.right} of ${rg.tries} tries right")
        Small(rg.estimate?.let { "Estimate ${f2(it.first)} (95% range ${f2(it.second)} to ${f2(it.third)})" }
            ?: "Not enough for an estimate yet (needs ${Maps.MIN_REGION_WORDS} words and ${Maps.MIN_REGION_TRIES} clean tries)")
    }
    if (m.offMap.isNotEmpty()) Small("Not on the map (own words or not in the word network): ${m.offMap.take(12).joinToString(", ")}${if (m.offMap.size > 12) "…" else ""}")
}

// ---------------------------------------------------------------- 3. word swaps
@Composable private fun SwapsCard(g: ConfusionGraph, lang: Lang, c: Ctx) = Panel {
    val sw = g.swaps.filter { it.lang == lang }
    val total = sw.sumOf { it.count }
    Body("${langName(lang)}: ${total} swaps on clean tries (one word given or picked instead of another)", bold = true)
    if (sw.isEmpty()) { Body("No swaps recorded yet. Swaps come from wrong pictures picked and from typed or heard answers the word checker recognised."); return@Panel }
    Body("${sw.filter { it.linkType != null }.sumOf { it.count }} between words linked in the word network; ${sw.filter { it.sameRegion }.sumOf { it.count }} within the same region.")
    val shown = sw.take(20); val ids = shown.flatMap { listOf(it.target, it.response) }.distinct().filter { it in g.pos }
    if (ids.size >= 2) {
        val xs = ids.map { g.pos.getValue(it).first }; val ys = ids.map { g.pos.getValue(it).second }
        val x0 = xs.min(); val x1 = xs.max(); val y0 = ys.min(); val y1 = ys.max()
        val ink = MaterialTheme.colorScheme.onSurface
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.2f)) {
            val pad = maxOf(60f, 48.dp.toPx())
            fun at(id: String): Offset { val (x, y) = g.pos.getValue(id)
                return Offset(pad + ((x - x0) / max(1e-6, x1 - x0) * (size.width - 2 * pad)).toFloat(), pad + ((y - y0) / max(1e-6, y1 - y0) * (size.height - 2 * pad)).toFloat()) }
            for (s in shown) if (s.target in g.pos && s.response in g.pos) {
                val a = at(s.target); val b = at(s.response)
                drawLine(Navy.copy(alpha = 0.75f), a, b, strokeWidth = 2f + 2f * min(s.count, 5), pathEffect = if (s.linkType == null) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null)
                drawCircle(Navy, 9f, b, style = Stroke(3f))
            }
            val paint = android.graphics.Paint().apply { textSize = 16.sp.toPx(); color = ink.toArgb(); isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER }
            val placed = ArrayList<android.graphics.RectF>()
            for (id in ids) { val o = at(id); drawCircle(Navy, 6.dp.toPx(), o)
                val t = c.wordOf(id, lang); val w = paint.measureText(t); val box = android.graphics.RectF(o.x - w / 2 - 4f, o.y - 8.dp.toPx() - paint.textSize, o.x + w / 2 + 4f, o.y - 8.dp.toPx() + 4f)
                if (placed.none { android.graphics.RectF.intersects(it, box) }) { placed += box; drawContext.canvas.nativeCanvas.drawText(t, o.x, o.y - 8.dp.toPx(), paint) } }
        }
        Small("Lines join a word to what was given instead (ring = the answer given). Solid: linked in the word network. Dashed: not linked in the word network (which is incomplete). Thicker: more often. A picture picked once out of 3 or 4 may be a guess.")
    }
    for (s in shown) Body("${c.wordOf(s.target, lang)} → ${c.wordOf(s.response, lang)} ${if (s.count == 1) "once" else "×${s.count}"} · ${if (s.task == MapTask.SAY) "saying" else "picture"} · ${s.linkType?.replace('_', ' ')?.let { "linked ($it)" } ?: "not linked in the word network"}")
}

// ---------------------------------------------------------------- 4. two languages
@Composable private fun LangsCard(o: LanguageOverlay, c: Ctx) = Panel {
    Body("${if (o.task == MapTask.SAY) "Saying" else "Understanding"}: ${o.pairs.size} words tried at least twice in both languages", bold = true)
    val q = o.quadrants
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuadBox("Mostly right in both", q.getValue(Quadrant.BOTH), Modifier.weight(1f)); QuadBox("廣東話 only", q.getValue(Quadrant.YUE_ONLY), Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuadBox("English only", q.getValue(Quadrant.EN_ONLY), Modifier.weight(1f)); QuadBox("Neither", q.getValue(Quadrant.NEITHER), Modifier.weight(1f))
    }
    Small("\"Mostly right\" = more than half of the last 5 clean tries. A word right in one language but not the other may mean the word is hard to find in that language, or that the language was weaker before the stroke.")
    val one = o.pairs.filter { it.quadrant == Quadrant.YUE_ONLY || it.quadrant == Quadrant.EN_ONLY }
    if (one.isNotEmpty()) Body("One language only: " + one.take(15).joinToString(", ") { "${c.wordOf(it.concept, Lang.YUE)} / ${c.wordOf(it.concept, Lang.EN)} (${if (it.quadrant == Quadrant.YUE_ONLY) "粵" else "EN"})" })
    Body(o.overlap?.let { ov ->
        "Same words hard in both languages: log odds ${f2(ov.first)} (95% range ${f2(ov.second)} to ${f2(ov.third)}). " + when {
            ov.second > 0 -> "Above zero: the same words tend to be hard in both languages. Some of this is expected anyway, because common, easy words are easy in both."
            ov.third < 0 -> "Below zero: the two languages tend to be hard on different words."
            else -> "The range includes zero: no clear pattern yet." }
    } ?: "Overlap needs at least ${Maps.MIN_PAIRS} words tried in both languages (has ${o.pairs.size}).")
    Body("Regions side by side", bold = true)
    Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1.1f)); Text("廣東話", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Spacer(Modifier.width(6.dp)); Text("English", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)) }
    for ((y, e) in o.regions) {
        val name = regionName((y ?: e)!!.region)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontSize = 16.sp, modifier = Modifier.weight(1.1f))
            RangeBar(y?.estimate, YueC, Modifier.weight(1f)); Spacer(Modifier.width(6.dp)); RangeBar(e?.estimate, EnC, Modifier.weight(1f))
        }
    }
    Small("Bar: region estimate (dot) with its 95% range (band); a dash where there is not enough data.")
}

@Composable private fun QuadBox(label: String, n: Int, modifier: Modifier) = Surface(modifier.heightIn(min = 72.dp), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
    Column(Modifier.padding(10.dp)) { Text("$n", fontSize = 22.sp, fontWeight = FontWeight.Bold); Text(label, fontSize = 16.sp) }
}

@Composable private fun RangeBar(e: Triple<Double, Double, Double>?, color: Color, modifier: Modifier) {
    if (e == null) { Text("—", fontSize = 16.sp, modifier = modifier); return }
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Canvas(modifier.height(16.dp)) {
        drawRect(track, size = size)
        drawRect(color.copy(alpha = 0.6f), Offset(size.width * e.second.toFloat(), 0f), Size(size.width * (e.third - e.second).toFloat(), size.height))
        drawRect(color, Offset(size.width * e.second.toFloat(), 0f), Size(size.width * (e.third - e.second).toFloat(), size.height), style = Stroke(1.5.dp.toPx()))   // solid outline keeps 3:1 contrast
        drawCircle(color, size.height / 2.2f, Offset(size.width * e.first.toFloat(), size.height / 2))
    }
}
