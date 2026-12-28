package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Site
import java.io.File

data class ResolverVersion(
    val name: String,
    val version: String,
    val backend: String,
)

/** Single boundary between online media logic and the resolver implementation. */
interface RemoteResolver {
    suspend fun resolve(pageUrl: String): RemoteVideo

    suspend fun search(
        site: Site,
        query: String,
        limit: Int,
    ): List<RemoteEntry>

    suspend fun related(
        site: Site,
        vid: String,
    ): List<RemoteEntry>

    /** Returns null for a single video; a list for multi-part/playlist URLs (capped). */
    suspend fun expandMulti(url: String): List<RemoteEntry>?

    suspend fun fetchSubtitles(
        pageUrl: String,
        langs: List<String>,
        destDir: File,
        stem: String,
    ): List<File>

    fun version(): ResolverVersion
}

/** Resolver availability for UI (play flavor always includes KotlinResolver). */
interface ResolverProvider {
    fun resolver(): RemoteResolver?
}
