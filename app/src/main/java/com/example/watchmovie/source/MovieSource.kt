package com.example.watchmovie.source

import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.WatchCatalogSnapshot
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchStreamSource

/** Reusable contract for streaming catalog sources. */
interface MovieSource {
    val sourceKey: String
    val entryUrl: String

    suspend fun resolveDomain(forceRefresh: Boolean = true): DomainResolutionStatus
    suspend fun loadHomeCatalog(forceRefresh: Boolean = true): Result<WatchCatalogSnapshot>
    suspend fun loadCategory(category: WatchCategory, page: Int = 1): Result<List<WatchMediaItem>>
    suspend fun search(query: String, page: Int = 1): Result<List<WatchMediaItem>>
    suspend fun fetchDetail(item: WatchMediaItem): Result<WatchMediaDetail>
    suspend fun resolvePlayableStream(
        candidates: List<WatchStreamSource>,
        pageReferer: String? = null
    ): ResolvedMediaStream? = null
}
