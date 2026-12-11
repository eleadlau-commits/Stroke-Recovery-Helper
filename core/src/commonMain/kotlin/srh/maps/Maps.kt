package srh.maps

import srh.core.Lang
import srh.games.WordNetwork
import srh.map.MapEstimator
import srh.map.PairTrial
import kotlin.math.ln
import kotlin.random.Random

/** What the last few clean tries at a word show. Raw results, not an inferred state (the per-word estimator has not passed its check). */
enum class DotKind { RIGHT_LATELY, MIXED, NOT_RIGHT_LATELY, ONCE }

class MapDot(val concept: String, val word: String, val x: Double, val y: Double, val tries: Int, val right: Int, val kind: DotKind, val region: String)

/** A region (word-network domain such as food or body). [estimate] is the region's typical strength with a 95% range, only when there is enough data. */
class RegionStat(val region: String, val words: Int, val tries: Int, val right: Int, val estimate: Triple<Double, Double, Double>?, val x: Double, val y: Double)

class MeaningMap(val lang: Lang, val task: MapTask, val dots: List<MapDot>, val regions: List<RegionStat>, val offMap: List<String>)

class Swap(val target: String, val response: String, val lang: Lang, val task: MapTask, val count: Int, val linkType: String?, val sameRegion: Boolean)
class ConfusionGraph(val swaps: List<Swap>, val total: Int, val linked: Int, val sameRegion: Int, val pos: Map<String, Pair<Double, Double>>)

enum class Quadrant { BOTH, YUE_ONLY, EN_ONLY, NEITHER }
class LangPair(val concept: String, val yueTries: Int, val yueRight: Int, val enTries: Int, val enRight: Int, val quadrant: Quadrant)
class LanguageOverlay(
    val task: MapTask, val pairs: List<LangPair>, val quadrants: Map<Quadrant, Int>,
    /** Per region: Cantonese and English region stats side by side. */
    val regions: List<Pair<RegionStat?, RegionStat?>>,
    /** Log odds ratio of "mostly right" across languages over paired words, with a 95% bootstrap range; null with fewer than 20 paired words. */
    val overlap: Triple<Double, Double, Double>?,
)

class MapsReport(
    val lesion: Map<Lang, LesionProfile>, val meaning: Map<Pair<Lang, MapTask>, MeaningMap>,
    val confusion: ConfusionGraph, val overlay: Map<MapTask, LanguageOverlay>, val trials: Int,
    /** Every pictured network word's map position (x0, y0, x1, y1, ...), drawn faintly behind the patient's words. */
    val background: FloatArray = FloatArray(0),
)

/**
 * Builds the four carer maps from the practice log. Everything here is labelled as an estimate on screen.
 * Gate rule (docs/semantic-map.md): no state labels or ranges for single words or pairs; region (group) ranges only, and only with enough data.
 */
object Maps {
    const val MIN_REGION_WORDS = 5
    const val MIN_REGION_TRIES = 15
    const val MIN_PAIRS = 20
    private const val LAST = 5

    fun build(lines: List<String>, net: WordNetwork?, word: (String, Lang) -> String?, fallbackRegion: (String) -> String, targetJp: (String) -> String? = { null }): MapsReport {
        val trials = Trials.read(lines)
        val layout = net?.let { SemanticLayout.of(it) }
        fun idx(c: String) = net?.indexOf(c)
        fun region(c: String) = idx(c)?.let { net!!.concepts[it].domain }?.takeIf { it != "?" } ?: fallbackRegion(c)
        fun pos(c: String) = idx(c)?.takeIf { layout!!.placed[it] }?.let { layout!!.x[it] to layout.y[it] }
        val lesion = Lang.values().associateWith { Lesion.fit(trials, it, targetJp) }
        val meaning = HashMap<Pair<Lang, MapTask>, MeaningMap>()
        for (l in Lang.values()) for (t in MapTask.values()) meaning[l to t] = meaningMap(trials, l, t, ::region, ::pos, word)
        val conf = confusion(trials, net, ::region, ::pos)
        val overlay = MapTask.values().associateWith { overlay(trials, it, meaning[Lang.YUE to it]!!, meaning[Lang.EN to it]!!) }
        val bg = if (net == null || layout == null) FloatArray(0) else net.concepts.indices.filter { net.concepts[it].pictured && layout.placed[it] }
            .flatMap { listOf(layout.x[it].toFloat(), layout.y[it].toFloat()) }.toFloatArray()
        return MapsReport(lesion, meaning, conf, overlay, trials.size, bg)
    }

    private fun recent(ts: List<WordTrial>) = ts.sortedBy { it.day }.takeLast(LAST)

    private fun meaningMap(all: List<WordTrial>, lang: Lang, task: MapTask, region: (String) -> String, pos: (String) -> Pair<Double, Double>?, word: (String, Lang) -> String?): MeaningMap {
        val ts = all.filter { it.lang == lang && it.task == task }
        val byWord = ts.filter { it.unaided }.groupBy { it.concept }
        val dots = ArrayList<MapDot>(); val off = ArrayList<String>()
        for ((c, list) in byWord) {
            val r = recent(list); val right = r.count { it.correct }
            val kind = when { r.size == 1 -> DotKind.ONCE; right == r.size -> DotKind.RIGHT_LATELY; right == 0 -> DotKind.NOT_RIGHT_LATELY; else -> DotKind.MIXED }
            val p = pos(c); val w = word(c, lang) ?: c
            if (p == null) off += w else dots += MapDot(c, w, p.first, p.second, list.size, list.count { it.correct }, kind, region(c))
        }
        // Region estimates: the semantic-map estimator with each word as an item and the region as its cluster; helped tries are left out inside it.
        val est = MapEstimator().fit(ts.map { PairTrial(it.concept, region(it.concept), it.correct, if (it.task == MapTask.SAY) 1000 else it.options, it.day, it.assist) }, (ts.maxOfOrNull { it.day } ?: 0.0))
        val regions = est.clusters.map { ce ->
            val words = byWord.keys.filter { region(it) == ce.cluster }
            val rd = dots.filter { it.region == ce.cluster }
            val enough = words.size >= MIN_REGION_WORDS && ce.usableTrials >= MIN_REGION_TRIES
            RegionStat(ce.cluster, words.size, words.sumOf { byWord.getValue(it).size }, words.sumOf { w -> byWord.getValue(w).count { it.correct } },
                if (enough) Triple(ce.mean, ce.lo, ce.hi) else null,
                if (rd.isEmpty()) -1.0 else rd.map { it.x }.average(), if (rd.isEmpty()) -1.0 else rd.map { it.y }.average())
        }.sortedBy { it.region }
        return MeaningMap(lang, task, dots.sortedBy { it.concept }, regions, off.sorted())
    }

    private fun confusion(all: List<WordTrial>, net: WordNetwork?, region: (String) -> String, pos: (String) -> Pair<Double, Double>?): ConfusionGraph {
        val sw = all.filter { it.unaided && !it.correct && it.response != null && it.response != it.concept }
            .groupBy { listOf(it.concept, it.response!!, it.lang.name, it.task.name) }
            .map { (k, v) ->
                val a = net?.indexOf(k[0]); val b = net?.indexOf(k[1])
                val type = if (a != null && b != null) net.links(a).firstOrNull { it.other(a) == b }?.type else null
                Swap(k[0], k[1], Lang.valueOf(k[2]), MapTask.valueOf(k[3]), v.size, type, region(k[0]) == region(k[1]))
            }.sortedByDescending { it.count }
        val p = HashMap<String, Pair<Double, Double>>()
        for (s in sw) { pos(s.target)?.let { p[s.target] = it }; pos(s.response)?.let { p[s.response] = it } }
        return ConfusionGraph(sw, sw.sumOf { it.count }, sw.filter { it.linkType != null }.sumOf { it.count }, sw.filter { it.sameRegion }.sumOf { it.count }, p)
    }

    private fun overlay(all: List<WordTrial>, task: MapTask, yue: MeaningMap, en: MeaningMap): LanguageOverlay {
        val clean = all.filter { it.task == task && it.unaided }
        val y = clean.filter { it.lang == Lang.YUE }.groupBy { it.concept }; val e = clean.filter { it.lang == Lang.EN }.groupBy { it.concept }
        val pairs = y.keys.intersect(e.keys).mapNotNull { c ->
            val ry = recent(y.getValue(c)); val re = recent(e.getValue(c))
            if (ry.size < 2 || re.size < 2) return@mapNotNull null
            val okY = ry.count { it.correct } * 2 > ry.size; val okE = re.count { it.correct } * 2 > re.size
            LangPair(c, ry.size, ry.count { it.correct }, re.size, re.count { it.correct },
                when { okY && okE -> Quadrant.BOTH; okY -> Quadrant.YUE_ONLY; okE -> Quadrant.EN_ONLY; else -> Quadrant.NEITHER })
        }.sortedBy { it.concept }
        val q = Quadrant.values().associateWith { k -> pairs.count { it.quadrant == k } }
        val names = (yue.regions.map { it.region } + en.regions.map { it.region }).distinct().sorted()
        val regions = names.map { n -> yue.regions.firstOrNull { it.region == n } to en.regions.firstOrNull { it.region == n } }
        return LanguageOverlay(task, pairs, q, regions, if (pairs.size >= MIN_PAIRS) logOdds(pairs) else null)
    }

    /** Log odds ratio of being mostly right in Cantonese and in English (0.5 added to each cell), with a 95% bootstrap range over words. */
    internal fun logOdds(pairs: List<LangPair>): Triple<Double, Double, Double> {
        fun lor(ps: List<LangPair>): Double {
            val n11 = ps.count { it.quadrant == Quadrant.BOTH } + 0.5; val n10 = ps.count { it.quadrant == Quadrant.YUE_ONLY } + 0.5
            val n01 = ps.count { it.quadrant == Quadrant.EN_ONLY } + 0.5; val n00 = ps.count { it.quadrant == Quadrant.NEITHER } + 0.5
            return ln(n11 * n00 / (n10 * n01))
        }
        val r = Random(7); val boots = DoubleArray(500) { lor(List(pairs.size) { pairs[r.nextInt(pairs.size)] }) }.sorted()
        return Triple(lor(pairs), boots[12], boots[487])
    }
}
