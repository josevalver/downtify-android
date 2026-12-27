package com.henriquesebastiao.downtify.core.data.library

import android.util.Log
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.core.model.ArtistAdd
import com.henriquesebastiao.downtify.core.model.ArtistAddState
import com.henriquesebastiao.downtify.core.model.ArtistAddStatus
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import retrofit2.HttpException

/** Result of asking the server to refresh its added-artists list. */
sealed interface ArtistAddsRefreshResult {
    data object Ok : ArtistAddsRefreshResult
    data class Failed(val status: Int?) : ArtistAddsRefreshResult
}

/**
 * Server-side added-artist rows (`GET /api/v1/artists/added`), on servers that have the feature.
 *
 * The list is cached in memory so the artist page can read it cheaply; [refresh] fetches it
 * again. A local [markAdded] upsert makes the check appear immediately while the server is still
 * queuing songs.
 */
@Singleton
class ArtistAddsRepository @Inject constructor(
    private val sessions: SessionStore,
    private val apis: ApiFactory,
    @ApplicationScope scope: CoroutineScope,
) {
    private val items = MutableStateFlow<List<ArtistAdd>>(emptyList())
    val artistAdds: StateFlow<List<ArtistAdd>> = items.asStateFlow()

    /** The pairing the list belongs to: a change of it clears the cache. */
    val session: StateFlow<Session?> get() = sessions.session

    init {
        scope.launch(Dispatchers.IO) {
            sessions.session.collectLatest { session ->
                items.value = emptyList()
            }
        }
    }

    /** Fetch the latest added-artist rows from the server and replace the cached list. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun refresh(limit: Int = PAGE_LIMIT): ArtistAddsRefreshResult {
        val paired = sessions.current ?: return ArtistAddsRefreshResult.Failed(null)
        return try {
            val remote = apis.create(paired.baseUrl).artistAdds(limit = limit).entries.map { it.toModel() }
            if (sessions.current == paired) items.value = remote
            ArtistAddsRefreshResult.Ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            Log.w(TAG, "Server refused artist_adds list: ${e.code()}")
            ArtistAddsRefreshResult.Failed(e.code())
        } catch (e: IOException) {
            Log.w(TAG, "Could not reach server for artist_adds list", e)
            ArtistAddsRefreshResult.Failed(null)
        } catch (e: Exception) {
            Log.w(TAG, "Could not parse artist_adds list", e)
            ArtistAddsRefreshResult.Failed(null)
        }
    }

    /**
     * Insert or update a local row so the artist page shows the check right after the first
     * batch is accepted. A later [refresh] will replace it with the server's real row.
     */
    fun markAdded(artistId: String, name: String) {
        val existing = items.value.find { it.artistId == artistId }
        if (existing != null && existing.state == ArtistAddState.Added) return
        val row = ArtistAdd(
            artistAddId = existing?.artistAddId ?: "",
            artistId = artistId,
            name = name,
            state = ArtistAddState.Added,
            status = ArtistAddStatus.Queued,
            requestedTracks = existing?.requestedTracks ?: 0,
            presentTracks = existing?.presentTracks ?: 0,
            failedTracks = existing?.failedTracks ?: 0,
            pendingTracks = existing?.pendingTracks ?: 0,
        )
        items.value = listOf(row) + items.value.filter { it.artistId != artistId }
    }

    private companion object {
        const val PAGE_LIMIT = 1_000
        const val TAG = "ArtistAddsRepository"
    }
}
