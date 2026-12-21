package com.henriquesebastiao.downtify.core.data.library

import android.util.Log
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.artistMergeKey
import com.henriquesebastiao.downtify.core.model.variousArtistsKey
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.DowntifyApi
import com.henriquesebastiao.downtify.core.network.dto.TrackMetadataBatchChanges
import com.henriquesebastiao.downtify.core.network.dto.TrackMetadataBatchRequest
import com.henriquesebastiao.downtify.core.network.dto.TrackMetadataResult
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import retrofit2.HttpException

/** Result of merging one alias spelling into the canonical one. */
data class ArtistMergeResult(val total: Int = 0, val changed: Int = 0, val failures: List<String> = emptyList())

/** Progress of an admin merge: how many tracks are sent and which tracks failed so far. */
data class MergeProgress(val processed: Int, val total: Int, val failures: List<String> = emptyList())

/**
 * Admin-only tag merge: rewrites the album_artist tag of every track whose raw
 * [Track.albumArtist] exactly matches [aliasName] to [canonicalName].
 *
 * Tracks are sent in chunks of 500 to match the server's batch limit. The server
 * broadcasts `library_changed` after any successful edit, which triggers a normal sync.
 */
@Singleton
class ArtistMergeRepository @Inject constructor(
    private val library: LibraryRepository,
    private val sessions: SessionStore,
    private val apis: ApiFactory,
) {
    private val progress = MutableStateFlow<MergeProgress?>(null)
    val mergeProgress: StateFlow<MergeProgress?> = progress.asStateFlow()

    /** Tracks whose raw album artist tag is exactly [aliasName], excluding "Various Artists". */
    fun tracksToMerge(aliasName: String): List<Track> = library.library.value?.tracks.orEmpty()
        .filter { it.albumArtist == aliasName && artistMergeKey(it.albumArtist) != variousArtistsKey }

    /**
     * Sends the metadata batch to rewrite [aliasName] tracks to [canonicalName].
     * Returns the result; progress is published on [mergeProgress].
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun merge(aliasName: String, canonicalName: String): ArtistMergeResult {
        val tracks = tracksToMerge(aliasName)
        if (tracks.isEmpty()) return ArtistMergeResult()

        val api = sessions.current?.let { apis.create(it.baseUrl) } ?: return ArtistMergeResult(
            total = tracks.size,
            failures = listOf("Not paired"),
        )

        val failures = mutableListOf<String>()
        var changed = 0
        val chunks = tracks.chunked(BATCH_SIZE)
        progress.value = MergeProgress(0, tracks.size)

        try {
            chunks.forEachIndexed { index, chunk ->
                val result = editBatch(api, chunk.map { it.id }, canonicalName)
                result.forEach { item ->
                    if (item.ok) {
                        changed++
                    } else {
                        failures += "${item.id}: ${item.error}"
                    }
                }
                progress.value = MergeProgress(
                    processed = ((index + 1) * BATCH_SIZE).coerceAtMost(tracks.size),
                    total = tracks.size,
                    failures = failures,
                )
            }
        } catch (e: CancellationException) {
            progress.value = null
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Merge failed", e)
            failures += e.message ?: "Request failed"
        }

        progress.value = null
        return ArtistMergeResult(total = tracks.size, changed = changed, failures = failures)
    }

    private suspend fun editBatch(api: DowntifyApi, ids: List<String>, canonicalName: String) = try {
        api.editTracksMetadataBatch(
            TrackMetadataBatchRequest(
                trackIds = ids,
                changes = TrackMetadataBatchChanges(albumArtist = canonicalName),
            ),
        ).results
    } catch (e: HttpException) {
        // Whole-batch errors (size/validation) affect every id in the chunk.
        val message = "HTTP ${e.code()}: ${e.message()}"
        ids.map { TrackMetadataResult(id = it, ok = false, status = e.code(), error = message) }
    }

    private companion object {
        const val TAG = "ArtistMergeRepository"
        const val BATCH_SIZE = 500
    }
}
