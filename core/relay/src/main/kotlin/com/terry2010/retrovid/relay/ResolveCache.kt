package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.AppClock
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.model.SystemAppClock

/** In-memory resolve cache keyed by pageUrl, TTL 1h (desktop http.rs 3600s). */
class ResolveCache(
    private val clock: AppClock = SystemAppClock,
    var ttlMs: Long = Constants.RESOLVE_CACHE_TTL_MS,
) {
    private data class Entry(
        val video: RemoteVideo,
        val atMs: Long,
    )

    private val entries = java.util.concurrent.ConcurrentHashMap<String, Entry>()

    @Synchronized
    fun get(pageUrl: String): RemoteVideo? {
        val e = entries[pageUrl] ?: return null
        if (clock.nowMs() - e.atMs >= ttlMs) {
            entries.remove(pageUrl)
            return null
        }
        return e.video
    }

    @Synchronized
    fun put(
        pageUrl: String,
        video: RemoteVideo,
    ) {
        entries[pageUrl] = Entry(video, clock.nowMs())
    }

    @Synchronized
    fun remove(pageUrl: String): RemoteVideo? = entries.remove(pageUrl)?.video

    /** Invalidate only one site (when that site's proxy changes). */
    @Synchronized
    fun clearSite(site: Site) {
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.value.video.entry.site == site) it.remove()
        }
    }

    @Synchronized
    fun clearAll() {
        entries.clear()
    }

    @Synchronized
    fun size(): Int = entries.size

    @Synchronized
    fun update(
        pageUrl: String,
        video: RemoteVideo,
    ) {
        entries[pageUrl] = Entry(video, clock.nowMs())
    }
}
