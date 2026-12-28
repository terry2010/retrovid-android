package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.RemoteEntry
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory result graph (desktop OnlineState) used by /online/enqueue/{oid}
 * and /online/related/{oid}. Bounded LRU (Android hardening vs unbounded
 * desktop registry); restart simply loses search results (pages can re-search).
 */
class OnlineStore(
    private val capacity: Int = 256,
) {
    data class Item(
        val oid: Long,
        val entry: RemoteEntry,
        var lastAccessMs: Long,
    )

    private val nextId = AtomicLong(1)
    private val map = LinkedHashMap<Long, Item>(16, 0.75f, true)

    @Synchronized
    fun register(
        entry: RemoteEntry,
        nowMs: Long = System.currentTimeMillis(),
    ): Long {
        val id = nextId.getAndIncrement()
        map[id] = Item(id, entry, nowMs)
        while (map.size > capacity) {
            val eldest = map.entries.iterator().next()
            map.remove(eldest.key)
        }
        return id
    }

    @Synchronized
    fun registerAll(
        entries: List<RemoteEntry>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<Long> = entries.map { register(it, nowMs) }

    @Synchronized
    fun get(oid: Long): RemoteEntry? = map[oid]?.entry

    @Synchronized
    fun size(): Int = map.size

    @Synchronized
    fun clear() {
        map.clear()
    }

    /** Remove entries older than ttl; returns removed count. */
    @Synchronized
    fun evictOlderThan(
        nowMs: Long,
        ttlMs: Long,
    ): Int {
        val before = map.size
        map.entries.removeIf { nowMs - it.value.lastAccessMs > ttlMs }
        return before - map.size
    }
}
