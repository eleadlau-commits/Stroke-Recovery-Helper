package srh.analytics

import srh.core.*
import kotlin.test.*

class AnalyticsTest {
    private val day = DAY_MS
    private val t0 = 20_000L * day  // a Tuesday-ish fixed date
    private var n = 0
    private fun att(concept: String, lang: Lang, at: Long, credit: String, cls: String = if (credit == "FULL") "CORRECT" else "SEMANTIC", cues: Int = 0, mode: String = "TRAIN", stage: String = "CUED", source: String = "CARER", session: String = "s${at / day}", lat: Long = 2000): String =
        "{\"type\":\"attempt\",\"session\":\"$session\",\"id\":${n++},\"concept\":\"$concept\",\"lang\":\"${lang.name}\",\"at\":$at,\"stage\":\"$stage\",\"mode\":\"$mode\",\"source\":\"$source\",\"text\":\"x\",\"jyutping\":null,\"verdict\":null,\"class\":\"$cls\",\"credit\":\"$credit\",\"cues\":$cues,\"latencyMs\":$lat,\"rating\":null,\"classifierSuggested\":null,\"carerOverrode\":false}"
    private fun env(now: Long) = AnalyticsEnv(now, 0, { if (it.startsWith("a")) "food" else "home" }, { id, _ -> id }, setOf("p1", "p2"), listOf("a1", "a2", "a3", "z9"))

    @Test fun wilsonIsSensibleForSmallSamples() {
        val (lo, hi) = Stats.wilson(3, 3); assertTrue(lo < 0.5 && hi == 1.0)
        val (l0, h0) = Stats.wilson(0, 0); assertEquals(0.0, l0); assertEquals(1.0, h0)
        assertTrue(Rate(2, 3).few); assertFalse(Rate(12, 20).few)
    }

    @Test fun trendNeedsSeparatedIntervals() {
        assertEquals(Trend.UNCLEAR, Stats.trend(Rate(2, 5), Rate(4, 5)))
        assertEquals(Trend.UP, Stats.trend(Rate(10, 50), Rate(40, 50)))
        assertEquals(Trend.FLAT, Stats.trend(Rate(20, 40), Rate(24, 40)))
        assertEquals(Trend.DOWN, Stats.trend(Rate(40, 50), Rate(10, 50)))
    }

    @Test fun emaSkipsGaps() = assertEquals(listOf(1.0, null, 2.0), Stats.ema(listOf(1.0, null, 3.0)).let { listOf(it[0], it[1], it[2]!!.let { v -> if (v == 2.0) 2.0 else v }) })

    @Test fun datesAreRightAndWeeksAreMondayBased() {
        assertEquals("1970-01-01", Dates.iso(0)); assertEquals("2024-02-29", Dates.iso(19782)); assertEquals("1 Jan", Dates.short(0))
        // 1970-01-05 was a Monday: epoch day 4 starts a week, day 3 (Sunday) ends the one before
        assertEquals(Stats.week(4 * day, 0), Stats.week(10 * day, 0)); assertEquals(Stats.week(4 * day, 0) - 1, Stats.week(3 * day, 0))
        assertEquals(4L, Stats.weekStartDay(Stats.week(4 * day, 0)))
    }

    @Test fun overridesReplaceTheClassifiersLabel() {
        val lines = listOf(att("a1", Lang.YUE, t0, "NONE"), "{\"type\":\"override\",\"session\":\"s${t0 / day}\",\"id\":0,\"at\":${t0 + 5},\"class\":\"CORRECT\",\"credit\":\"FULL\"}")
        val a = AttemptLog.parse(lines).single(); assertEquals(Credit.FULL, a.credit); assertTrue(a.overridden)
    }

    @Test fun unreadableLinesAreSkipped() = assertEquals(1, AttemptLog.parse(listOf("garbage", "{\"type\":\"attempt\"}", att("a1", Lang.EN, t0, "FULL"))).size)

    @Test fun emptyLogGivesAnHonestEmptyReport() {
        val r = Analytics.build(emptyList(), env(t0))
        assertTrue(r.summary.single().startsWith("Nothing has been practised"))
        assertEquals(0, r.volume.currentStreak); assertTrue(r.words.rows.isEmpty()); assertEquals(4, r.words.untried)
    }

    @Test fun wordStatusesAndSuggestions() {
        val lines = ArrayList<String>()
        for (i in 0 until 5) lines += att("a1", Lang.YUE, t0 + i * day, "FULL")                       // secure
        for (i in 0 until 5) lines += att("a2", Lang.YUE, t0 + i * day, "NONE", "PHONOLOGICAL")        // struggling, sound
        for (i in 0 until 2) lines += att("a3", Lang.YUE, t0 + i * day, "NONE")                         // too few to judge
        val w = Analytics.build(lines, env(t0 + 6 * day)).words
        assertEquals(setOf("a1"), w.secure.map { it.concept }.toSet())
        assertEquals(listOf("a2"), w.struggling.map { it.concept })
        assertTrue(w.struggling.single().suggestion!!.contains("first-sound"))
        assertEquals(WordStatus.LEARNING, w.rows.first { it.concept == "a3" }.status)
        assertEquals(1, w.untried)
    }

    @Test fun errorsAreGroupedAndErrorlessAttemptsAreExcluded() {
        val lines = listOf(att("a1", Lang.YUE, t0, "NONE", "SEMANTIC"), att("a1", Lang.YUE, t0 + 1, "NONE", "TONE_ERROR"), att("a1", Lang.YUE, t0 + 2, "FULL"),
            att("a1", Lang.YUE, t0 + 3, "NONE", "NO_RESPONSE", stage = "ERRORLESS"), att("a1", Lang.YUE, t0 + 4, "NONE", "PHONOLOGICAL", mode = "REPEAT"))
        val p = Analytics.build(lines, env(t0 + day)).errors.first { it.lang == Lang.YUE }
        assertEquals(3, p.attempts); assertEquals(2, p.errors)
        assertEquals(setOf(ErrorBucket.SEMANTIC, ErrorBucket.TONE), p.rows.map { it.bucket }.toSet())
    }

    @Test fun generalisationSeparatesPractisedFromProbe() {
        fun ci(mode: String, session: String, at: Long, full: Int, n: Int) = (0 until n).map { att("w$it", Lang.YUE, at, if (it < full) "FULL" else "NONE", mode = mode, stage = "EFFORTFUL", session = session) }
        val lines = ci("BASELINE", "b1", t0, 6, 20) + ci("BASELINE", "b2", t0 + 14 * day, 14, 20) + ci("PROBE", "p1", t0, 5, 20) + ci("PROBE", "p2", t0 + 14 * day, 6, 20)
        val g = Analytics.build(lines, env(t0 + 15 * day)).generalisation.first { it.lang == Lang.YUE }
        assertTrue(g.verdict.contains("Practised words rose; untrained"), g.verdict); assertEquals(1, g.practised.last().listNo)
        val one = Analytics.generalisation(Lang.EN, emptyList()); assertTrue(one.verdict.startsWith("No check-ins"))
    }

    @Test fun checkInsAreNotCountedAsPractice() {
        val lines = (0 until 12).map { att("w$it", Lang.YUE, t0, "FULL", mode = "PROBE", stage = "EFFORTFUL", session = "p") }
        val r = Analytics.build(lines, env(t0 + day)); assertTrue(r.practice.isEmpty()); assertEquals(12, r.attempts.size); assertTrue(r.weekly.getValue(Lang.YUE).isEmpty())
    }

    @Test fun streaksAndVolume() {
        val lines = listOf(0L, 1, 2, 4, 5).map { att("a1", Lang.YUE, t0 + it * day, "FULL") }
        val v = Analytics.build(lines, env(t0 + 5 * day + 3600_000)).volume
        assertEquals(5, v.activeDays); assertEquals(3, v.longestStreak); assertEquals(2, v.currentStreak)
        assertEquals(2, Analytics.build(lines, env(t0 + 6 * day + 3600_000)).volume.currentStreak, "yesterday still counts")
        assertEquals(0, Analytics.build(lines, env(t0 + 9 * day)).volume.currentStreak)
    }

    @Test fun weeklySummaryIsHonestAboutSmallNumbers() {
        val now = t0 + 10 * day; val thisW = Stats.week(now, 0)
        val lines = (0 until 4).map { att("a1", Lang.YUE, Stats.weekStartDay(thisW) * day + it * 1000L + day, "FULL") } + (0 until 4).map { att("a1", Lang.YUE, Stats.weekStartDay(thisW - 1) * day + day + it, "NONE") }
        val s = Analytics.build(lines, env(now)).summary.joinToString("\n")
        assertTrue(s.contains("Too few attempts to say"), s); assertFalse(s.contains("clearly"), s)
        assertTrue(s.contains("No check-in yet"))
    }

    @Test fun summaryCallsRealChangeClearlyHigher() {
        val now = t0 + 10 * day; val thisW = Stats.week(now, 0); val cur = Stats.weekStartDay(thisW) * day; val prev = Stats.weekStartDay(thisW - 1) * day
        val lines = (0 until 40).map { att("a1", Lang.EN, cur + day + it, if (it < 35) "FULL" else "NONE") } + (0 until 40).map { att("a2", Lang.EN, prev + day + it, if (it < 10) "FULL" else "NONE") }
        assertTrue(Analytics.build(lines, env(now)).summary.joinToString("\n").contains("higher than last week"))
    }

    @Test fun selfRatedCaveatAndProbeLeak() {
        val lines = (0 until 12).map { att(if (it < 2) "p1" else "a1", Lang.YUE, t0 + it, "FULL", source = "SELF") }
        val r = Analytics.build(lines, env(t0 + day)); assertNotNull(r.sources.caveat); assertEquals(2, r.probeLeak)
        assertTrue(r.summary.any { it.contains("probe measure") })
    }

    @Test fun exportsAreWellFormed() {
        val lines = listOf(att("a1", Lang.YUE, t0, "NONE", "SEMANTIC"), att("a1", Lang.EN, t0 + 1, "FULL"))
        val r = Analytics.build(lines, AnalyticsEnv(t0 + day, 0, { "food, drink" }, { id, _ -> "say \"$id\"" }, emptySet()))
        val csv = Export.attemptsCsv(r).trim().lines(); assertEquals(3, csv.size)
        assertTrue(csv[1].contains("\"food, drink\"") && csv[1].contains("\"say \"\"a1\"\"\"") && csv[1].contains("SEMANTIC"))
        assertTrue(Export.weeklyCsv(r).lines().size >= 3); assertTrue(Export.wordsCsv(r).startsWith("word,")); assertTrue(Export.reportText(r).contains("# This week"))
    }

    @Test fun cueTrendAndLatencyIgnoreOutliers() {
        val lines = (0 until 20).map { att("a1", Lang.YUE, t0 + it * 1000L, "FULL", cues = if (it < 10) 3 else 0, lat = if (it == 0) 600_000 else 2000) }
        val s = Analytics.build(lines, env(t0 + day)).langs.first { it.lang == Lang.YUE }
        assertEquals(Trend.UP, s.cueTrend); assertEquals(2000L, s.medianLatencyMs)
    }

    @Test fun sparseGamesDoNotCrash() {
        val g = "{\"type\":\"game\",\"session\":\"g\",\"at\":$t0,\"concept\":\"SCAN\",\"lang\":\"YUE\",\"game\":\"SCAN\",\"level\":2,\"correct\":true,\"latencyMs\":900,\"left\":3,\"right\":3,\"leftMs\":4000,\"rightMs\":1500}"
        val r = Analytics.build(listOf(g), env(t0 + day)); assertEquals(1, r.games.first { it.game.name == "SCAN" }.weeks.size); assertEquals(1, r.volume.activeDays)
    }

    private fun mark(event: String, id: String, module: String, at: Long, dur: Long? = null) =
        "{\"type\":\"sessionmark\",\"event\":\"$event\",\"id\":\"$id\",\"module\":\"$module\",\"lang\":\"YUE\",\"at\":$at" + (dur?.let { ",\"durationMs\":$it" } ?: "") + "}"

    @Test fun timeOnTaskCapsIgnoresShortAndUnknown() {
        val min = 60_000L
        val lines = listOf(
            mark("start", "a", "match", t0), mark("end", "a", "match", t0 + 5 * min, 5 * min),              // 5 min
            mark("start", "b", "games", t0 + day), mark("end", "b", "games", t0 + day + 90 * min, 90 * min), // capped to 30
            mark("start", "c", "say", t0 + 2 * day), mark("end", "c", "say", t0 + 2 * day + 10_000, 10_000),  // under 30 s: ignored
            mark("start", "d", "chat", t0 + 3 * day))                                                           // no end: unknown
        val v = Analytics.build(lines, env(t0 + 4 * day)).volume
        assertEquals(35 * min, v.totalTimeMs); assertEquals(2, v.timedActivities); assertEquals(1, v.unfinishedStarts)
        assertEquals(mapOf("match" to 5 * min, "games" to 30 * min), v.timeByModule)
        assertEquals(setOf(t0 / day, t0 / day + 1), v.timeByDay.keys)
        assertEquals(2, v.activeDays, "only long-enough pairs make a practised day")
    }

    @Test fun sessionmarksAloneAreNotASessionOrDay() {
        val lines = listOf(mark("start", "c", "say", t0), mark("end", "c", "say", t0 + 10_000, 10_000), mark("start", "d", "chat", t0 + day))
        val r = Analytics.build(lines, env(t0 + 2 * day))
        assertEquals(0, r.volume.activeDays); assertEquals(0, r.volume.currentStreak); assertTrue(r.volume.sessionsByWeek.isEmpty()); assertTrue(r.volume.eventsByWeek.isEmpty())
        assertTrue(r.summary.single().startsWith("Nothing has been practised"))
    }

    @Test fun timeAppearsInSummaryAndReport() {
        val now = t0 + 10 * day + 12 * 3_600_000L
        val lines = listOf(mark("end", "a", "match", now - 3_600_000L, 12 * 60_000L), att("a1", Lang.YUE, now - 3_600_000L, "FULL"))
        val r = Analytics.build(lines, env(now))
        assertTrue(r.summary.any { it.startsWith("Time on task this week: 12 min") }, r.summary.joinToString("\n")); assertTrue(Export.reportText(r).contains("match 12 min"))
    }

    @Test fun differentWordListsAreNotCompared() {
        fun ci(session: String, at: Long, prefix: String, full: Int) = (0 until 20).map { att("$prefix$it", Lang.YUE, at, if (it < full) "FULL" else "NONE", mode = "BASELINE", stage = "EFFORTFUL", session = session) }
        val lines = ci("b1", t0, "w", 4) + ci("b2", t0 + 14 * day, "x", 18)   // big jump, but different 20 words
        val g = Analytics.build(lines, env(t0 + 15 * day)).generalisation.first { it.lang == Lang.YUE }
        assertTrue(g.verdict.contains("not comparable"), g.verdict); assertEquals(listOf(1, 2), g.practised.map { it.listNo })
    }

    /** PR 48 swapped "son" for "teacher" in the check-in set: the two versions are the same list, compared on the 19 words both used. */
    @Test fun changedWordListIsComparedOnSharedWordsOnly() {
        fun ci(session: String, at: Long, swapped: String, named: Set<String>, set: String?) = ((0 until 19).map { "w$it" } + swapped).map { w ->
            att(w, Lang.YUE, at, if (w in named) "FULL" else "NONE", mode = "BASELINE", stage = "EFFORTFUL", session = session).let { if (set == null) it else it.dropLast(1) + ",\"set\":\"$set\"}" }
        }
        val before = ci("b1", t0, "son", (0 until 5).map { "w$it" }.toSet() + "son", null)                       // older log: no set version
        val after = ci("b2", t0 + 14 * day, "teacher", (0 until 12).map { "w$it" }.toSet() + "teacher", "BASELINE:1:0000abcd")
        val g = Analytics.build(before + after, env(t0 + 15 * day)).generalisation.first { it.lang == Lang.YUE }
        assertEquals(listOf(1, 1), g.practised.map { it.listNo }, "one list in two versions")
        assertEquals("BASELINE:1:0000abcd", g.practised.last().set); assertNull(g.practised.first().set)
        val sh = g.practised.last().vs(g.practised.first())
        assertEquals(19, sh.n); assertEquals(5, sh.fullA); assertEquals(12, sh.fullB); assertTrue(sh.differs)
        assertTrue(g.verdict.contains("Practised words rose"), g.verdict)
        // on raw totals (6 then 13) the swapped word would count; on shared words the change is 7 of 19
        assertEquals(7, sh.diff)
        // two logged versions of the same list are one list even with fewer than half the words in common
        val v1 = ci("c1", t0, "son", emptySet(), "BASELINE:2:11111111"); val v2 = ci("c2", t0 + day, "teacher", emptySet(), "BASELINE:2:22222222")
        assertEquals(listOf(1, 1), Analytics.checks(AttemptLog.parse(v1 + v2), Lang.YUE, "BASELINE").map { it.listNo })
        val v3 = ci("c3", t0 + 2 * day, "son", emptySet(), "BASELINE:3:11111111")
        assertEquals(listOf(1, 1, 2), Analytics.checks(AttemptLog.parse(v1 + v2 + v3), Lang.YUE, "BASELINE").map { it.listNo }, "a different logged list is never compared")
    }

    @Test fun csvCellsCannotRunAsFormulas() {
        val r = Analytics.build(listOf(att("a1", Lang.EN, t0, "FULL")), AnalyticsEnv(t0 + day, 0, { "=HYPERLINK(1)" }, { _, _ -> "@SUM(A1)" }, emptySet()))
        val row = Export.attemptsCsv(r).lines()[1]
        assertTrue(row.contains("'=HYPERLINK(1)") && row.contains("'@SUM(A1)"), row); assertFalse(row.contains(",=") || row.contains(",@"))
        assertTrue(Export.wordsCsv(r).contains("'@SUM(A1)"))
    }

    @Test fun practiceAccuracyIsNotCalledProgress() {
        val now = t0 + 10 * day; val thisW = Stats.week(now, 0); val cur = Stats.weekStartDay(thisW) * day; val prev = Stats.weekStartDay(thisW - 1) * day
        val lines = (0 until 40).map { att("a1", Lang.EN, cur + day + it, if (it < 35) "FULL" else "NONE") } + (0 until 40).map { att("a2", Lang.EN, prev + day + it, if (it < 10) "FULL" else "NONE") }
        val s = Analytics.build(lines, env(now)).summary.joinToString("\n")
        assertTrue(s.contains("word mix changes")); assertFalse(s.contains("clearly")); assertFalse(Trend.values().any { it.word == "rising" || it.word == "falling" })
    }

    @Test fun rangeFilterKeepsOverridesAndDropsOldLines() {
        val old = att("a1", Lang.YUE, t0, "NONE"); val recent = att("a1", Lang.YUE, t0 + 10 * day, "NONE")
        val ov = "{\"type\":\"override\",\"session\":\"s${(t0 + 10 * day) / day}\",\"id\":${n - 1},\"at\":${t0 + 11 * day},\"class\":\"CORRECT\",\"credit\":\"FULL\"}"
        val kept = Insights.since(listOf(old, recent, ov), t0 + 5 * day); assertEquals(2, kept.size)
        assertEquals(Credit.FULL, AttemptLog.parse(kept).single().credit); assertEquals(3, Insights.since(listOf(old, recent, ov), 0).size)
    }

    @Test fun kpisHaveSparklinesAndHonestCounts() {
        val now = t0 + 10 * day
        val lines = (0 until 25).map { att("a1", Lang.YUE, now - (it % 5) * day, if (it < 15) "FULL" else "NONE", cues = 1) }
        val r = Analytics.build(lines, env(now)); val k = Insights.kpis(r)
        val y = k.first { it.id == "named-YUE" }; assertEquals("60", y.value); assertTrue(y.sub.startsWith("15 of 25 · 95% CI")); assertEquals(12, y.spark.size); assertNotNull(y.spark.last())
        assertEquals("–", k.first { it.id == "named-EN" }.value); assertEquals("1.0", k.first { it.id == "cues" }.value)
    }

    @Test fun findingsAreShortAndFlagWhatNeedsALook() {
        val empty = Insights.findings(Analytics.build(emptyList(), env(t0))); assertEquals("No practice yet", empty.single().head)
        val now = t0 + 10 * day
        val lines = (0 until 5).map { att("a2", Lang.YUE, now - day + it, "NONE", "PHONOLOGICAL") }
        val f = Insights.findings(Analytics.build(lines, env(now)))
        assertTrue(f.any { it.tone == Tone.WATCH && it.head == "No check-in yet" }); assertTrue(f.any { it.head == "Words to focus on" && it.body.contains("a2") })
        assertTrue(f.all { it.head.length < 80 })
    }
}
