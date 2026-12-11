package srh.core

/** One synced setting or word: when it was last edited, and its value (null = it was removed, kept so the removal also syncs). */
class SyncEntry(val stamp: Long, val value: String?) {
    override fun equals(other: Any?) = other is SyncEntry && other.stamp == stamp && other.value == value
    override fun hashCode() = stamp.hashCode() * 31 + (value?.hashCode() ?: 0)
}

/**
 * Merges the settings and custom words of two phones item by item: the most recently edited version of each item wins, removals included.
 * Keys: "s:lang", "s:carer", "s:minutes", "w:<word id>" (custom word line), "d:<id>" (word switched off), "f:<id>" (favourite), "c:<group>" (group switched off).
 * A tie keeps this phone's version. Items only one phone has are kept (union), so nothing is lost by syncing.
 */
object SyncMerge {
    fun merge(local: Map<String, SyncEntry>, remote: Map<String, SyncEntry>): Map<String, SyncEntry> {
        val out = HashMap(local)
        for ((k, r) in remote) { val l = local[k]; if (l == null || r.stamp > l.stamp) out[k] = r }
        return out
    }
}
