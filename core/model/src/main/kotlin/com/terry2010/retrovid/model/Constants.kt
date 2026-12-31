package com.terry2010.retrovid.model

object Constants {
    /** HLS segment duration: all keyframe expressions and playlists derive from this. */
    const val SEG_SECS = 4
    const val SEG_SECS_D: Double = 4.0
    const val MAX_ACTIVE_PRODUCERS = 4
    const val MAX_FROZEN_PRODUCERS = 8
    const val ACTIVE_WINDOW_MS = 90_000L
    const val SWEEP_INTERVAL_MS = 3_000L
    const val HEARTBEAT_INTERVAL_MS = 30_000L
    const val SEGMENT_WAIT_LIMIT_MS = 90_000L
    const val SEGMENT_POLL_MS = 120L
    const val REMOTE_PLAYLIST_WAIT_TIMEOUT_MS = 30_000L
    const val LOCAL_PLAYLIST_WAIT_TIMEOUT_MS = 12_000L
    const val RELAY_SESSION_IDLE_TTL_MS = 15 * 60_000L
    const val RESOLVE_CACHE_TTL_MS = 60 * 60_000L
    const val PREVIEW_HEARTBEAT_STALE_MS = 120_000L
    const val CACHE_CAP_BYTES = 8L * 1024 * 1024 * 1024
    const val CACHE_SWEEP_THROTTLE_MS = 300_000L
    const val FAILED_SESSION_EVICT_MS = 60_000L
    const val FAR_FUTURE_SEGMENTS = 45
    const val REMOTE_DETECT_MIN_DURATION_SECS = 4.0
    const val STREAM_CACHE_VERSION = "a2"
    const val PROBE_TIMEOUT_MS = 15_000L
    const val REMOTE_FRAME_TIMEOUT_MS = 30_000L
    const val LOCAL_FRAME_TIMEOUT_MS = 15_000L
    const val RELAY_WINDOW_BYTES = 1024 * 1024
    const val MAX_RELAY_BYTES = 512L * 1024 * 1024
    const val SEARCH_LIMIT = 8
    const val RELATED_LIMIT = 12
    const val MAX_FILENAME_LEN = 180
    const val MAX_SESSIONS_WAIT_MS = 90_000L
    const val MAX_SUBTITLE_FILE_BYTES: Int = 16 * 1024 * 1024
    const val MAX_PRESET_FILE_BYTES: Int = 512 * 1024
    const val MAX_LOG_LINE_CHARS: Int = 4096
}
