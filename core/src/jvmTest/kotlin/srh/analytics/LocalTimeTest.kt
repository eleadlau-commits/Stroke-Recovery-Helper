package srh.analytics

import srh.core.Progress
import kotlin.test.Test
import kotlin.test.assertEquals

/** Day and week numbers follow the offset in force at each timestamp (daylight saving), and practice days count local days. */
class LocalTimeTest {
    private val hour = 3_600_000L

    @Test fun envUsesPerTimestampOffset() {
        val summer = 1_000L * DAY_MS; val winter = 1_100L * DAY_MS
        val env = AnalyticsEnv(winter, 0L, tzAt = { at -> if (at < 1_050L * DAY_MS) hour else 0L })
        assertEquals(hour, env.tz(summer)); assertEquals(0L, env.tz(winter))
        // 23:30 UTC in summer is 00:30 the next local day.
        assertEquals(1_001L, Stats.day(summer + 23 * hour + 30 * 60_000L, env.tz(summer)))
        assertEquals(0L, AnalyticsEnv(0L, 0L).tz(12345L))
    }

    @Test fun practiceDaysAreLocal() {
        val at = 2_000L * DAY_MS + 23 * hour   // 23:00 UTC
        val lines = listOf("{\"type\":\"attempt\",\"concept\":\"apple\",\"lang\":\"EN\",\"at\":$at}")
        assertEquals(listOf(2_000L), Progress.practiceDays(lines))
        assertEquals(listOf(2_001L), Progress.practiceDaysLocal(lines) { 8 * hour })   // Hong Kong: already the next day
    }
}
