package srh.core

import kotlin.test.*

class SyncMergeTest {
    private fun e(t: Long, v: String?) = SyncEntry(t, v)

    @Test fun newest_edit_wins_per_item_not_wholesale() {
        val a = mapOf("s:minutes" to e(100, "20"), "w:x" to e(50, "x|a|b|c|d|e"), "s:lang" to e(10, "YUE"))
        val b = mapOf("s:minutes" to e(90, "10"), "w:x" to e(80, "x|a|NEW|c|d|e"), "w:y" to e(70, "y|a|b|c|d|e"))
        val m = SyncMerge.merge(a, b)
        assertEquals("20", m["s:minutes"]!!.value)            // this phone is newer
        assertEquals("x|a|NEW|c|d|e", m["w:x"]!!.value)       // the other phone is newer
        assertNotNull(m["w:y"]); assertEquals("YUE", m["s:lang"]!!.value)   // only one side has it: kept
    }

    @Test fun removal_is_a_newer_edit_and_old_removal_loses() {
        val a = mapOf("w:x" to e(200, null), "w:z" to e(10, null))
        val b = mapOf("w:x" to e(100, "x|1"), "w:z" to e(300, "z|1"))
        val m = SyncMerge.merge(a, b)
        assertNull(m["w:x"]!!.value); assertEquals("z|1", m["w:z"]!!.value)
    }

    @Test fun tie_and_unstamped_keep_this_phone_and_merge_is_stable() {
        val a = mapOf("s:lang" to e(0, "YUE")); val b = mapOf("s:lang" to e(0, "EN"), "d:q" to e(0, "1"))
        val m = SyncMerge.merge(a, b)
        assertEquals("YUE", m["s:lang"]!!.value); assertEquals("1", m["d:q"]!!.value)
        assertEquals(m, SyncMerge.merge(m, b))   // merging again changes nothing
    }
}
