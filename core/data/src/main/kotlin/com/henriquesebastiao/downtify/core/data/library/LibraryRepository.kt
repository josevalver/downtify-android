package com.henriquesebastiao.downtify.core.data.library

import android.util.Log
import android.util.LruCache
import androidx.room.withTransaction
import com.henriquesebastiao.downtify.core.data.db.AddedArtistEntity
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.data.db.LikeEntity
import com.henriquesebastiao.downtify.core.data.db.LovedArtistEntity
import com.henriquesebastiao.downtify.core.data.db.LyricsOffsetEntity
import com.henriquesebastiao.downtify.core.data.db.PlaylistEntity
import com.henriquesebastiao.downtify.core.data.db.TrackPlayEntity
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.core.data.sync.LibraryLocalStore
import com.henriquesebastiao.downtify.core.data.sync.LibraryRemote
import com.henriquesebastiao.downtify.core.data.sync.LibrarySyncer
import com.henriquesebastiao.downtify.core.data.sync.SyncOutcome
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.Lyrics
import com.henriquesebastiao.downtify.core.model.LyricsTiming
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.DowntifyApi
import com.henriquesebastiao.downtify.core.network.NetworkJson
import com.henriquesebastiao.downtify.core.network.dto.ErrorResponseDto
import com.henriquesebastiao.downtify.core.network.dto.LikeRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistFavoriteRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistRenameRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistTransferRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistVisibilityRequest
import com.henriquesebastiao.downtify.core.network.dto.UserListDto
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import retrofit2.HttpException

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data class Failed(val offline: Boolean) : SyncStatus
}

/** Result of a playlist management operation. */
sealed interface PlaylistManageResult {
    data object Success : PlaylistManageResult
    data class Error(val code: String? = null) : PlaylistManageResult
}

/** The synced library, playlists and likes, and keeping them in step with the server. */
// Server calls here fail soft: any error leaves the local library as it was.
@Suppress("TooGenericExceptionCaught", "TooManyFunctions")
@Singleton
class LibraryRepository @Inject constructor(
    private val db: DowntifyDatabase,
    private val store: LibraryLocalStore,
    private val sessions: SessionStore,
    private val apis: ApiFactory,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Null until the database was read once. */
    val library: StateFlow<LibrarySnapshot?> = db.tracks().observeAll()
        .distinctUntilChanged()
        .map { rows -> LibrarySnapshot(rows.map { it.toModel() }) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)

    val playlists: StateFlow<List<Playlist>> = db.playlists().observeAll()
        .map { rows -> rows.map { it.toModel() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Liked track ids, most recently liked first. */
    val likedIds: StateFlow<List<String>> = db.likes().observeIds()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Client-side play counts by track id. */
    val plays: StateFlow<Map<String, Int>> = db.trackPlays().observeAll()
        .map { rows -> rows.associate { it.trackId to it.plays } }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Client-side loved artist ids. */
    val lovedArtistIds: StateFlow<Set<String>> = db.lovedArtists().observeIds()
        .map { it.toSet() }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** Client-side added artist ids. */
    val addedArtistIds: StateFlow<Set<String>> = db.addedArtists().observeIds()
        .map { it.toSet() }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    private val status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = status.asStateFlow()
    private val successful = MutableStateFlow(0L)
    val successfulSync: StateFlow<Long> = successful.asStateFlow()

    private val lyricsCache = LruCache<String, Lyrics>(LYRICS_CACHE_SIZE)

    /** Whether [artistId] or any id in its fold group is loved by the user. */
    fun isLoved(artistId: String): Flow<Boolean> = combine(library, lovedArtistIds) { snapshot, loved ->
        val fold = snapshot?.artistFold
        if (fold == null) artistId in loved else fold.isLoved(artistId, loved)
    }

    /** Whether [artistId] or any id in its fold group has been marked as added by the user. */
    fun isArtistAdded(artistId: String): Flow<Boolean> = combine(library, addedArtistIds) { snapshot, added ->
        val fold = snapshot?.artistFold
        if (fold == null) artistId in added else fold.isLoved(artistId, added)
    }

    /** Records another play for [trackId], bumping the client-side play count. */
    suspend fun recordPlay(trackId: String) {
        val current = db.trackPlays().plays(trackId) ?: 0
        db.trackPlays().upsert(TrackPlayEntity(trackId, current + 1, System.currentTimeMillis()))
    }

    /** Loves or unloves the canonical id of [artist] here at once. */
    suspend fun toggleLoved(artist: Artist) {
        val fold = library.value?.artistFold
        val canonicalId = fold?.canonicalId(artist.id) ?: artist.id
        val canonicalName = fold?.displayName(canonicalId)?.ifEmpty { null } ?: artist.name
        val loved = db.lovedArtists().observeIds().first().toSet()
        val groupIds = setOf(canonicalId) + fold?.aliasesOf(canonicalId).orEmpty()
        val isLoved = if (fold != null) fold.isLoved(canonicalId, loved) else canonicalId in loved
        if (isLoved) {
            groupIds.filter { it in loved }.forEach { db.lovedArtists().delete(it) }
        } else {
            db.lovedArtists().upsert(LovedArtistEntity(canonicalId, canonicalName, System.currentTimeMillis()))
        }
    }

    /** Marks the canonical id of [artist] as added to the server. */
    suspend fun markArtistAdded(artist: Artist) {
        val fold = library.value?.artistFold
        val canonicalId = fold?.canonicalId(artist.id) ?: artist.id
        val canonicalName = fold?.displayName(canonicalId)?.ifEmpty { null } ?: artist.name
        db.addedArtists().upsert(AddedArtistEntity(canonicalId, canonicalName, System.currentTimeMillis()))
    }

    /**
     * Pulls the library feed, then playlists and likes. [refresh] asks the server
     * to rescan its folder now (pull to refresh). Returns false when the server
     * couldn't be reached.
     */
    suspend fun sync(refresh: Boolean = false): Boolean {
        val session = sessions.current ?: return false
        val api = apis.create(session.baseUrl)
        status.value = SyncStatus.Syncing
        return try {
            val outcome = LibrarySyncer(store, remoteFor(api)).sync(session.serverId, refresh)
            if (outcome != SyncOutcome.Unchanged) Log.i(TAG, "Library sync: $outcome")
            refreshPlaylists(api)
            refreshLikes(api)
            successful.value += 1
            status.value = SyncStatus.Idle
            true
        } catch (e: CancellationException) {
            status.value = SyncStatus.Idle
            throw e
        } catch (e: HttpException) {
            Log.w(TAG, "Library sync failed", e)
            status.value = SyncStatus.Failed(offline = false)
            false
        } catch (e: Exception) {
            Log.w(TAG, "Library sync failed", e)
            status.value = SyncStatus.Failed(offline = true)
            false
        }
    }

    suspend fun refreshLikes() {
        api(sessions, apis)?.let {
            runCatching { refreshLikes(it) }.onFailure { if (it is CancellationException) throw it }
        }
    }

    suspend fun setPlaylistFavorite(name: String, favorite: Boolean): Boolean {
        val session = sessions.current ?: return false
        val api = apis.create(session.baseUrl)
        return try {
            api.setPlaylistFavorite(PlaylistFavoriteRequest(name, favorite))
            if (sessions.current != session) return false
            refreshPlaylists(api)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Could not change a playlist favorite", error)
            false
        }
    }

    /** Renames a manual playlist owned by this user (or by an admin). */
    suspend fun renamePlaylist(name: String, newName: String): PlaylistManageResult = manage(sessions, apis) {
        it.renamePlaylist(PlaylistRenameRequest(name, newName))
        refreshPlaylists(it)
    }

    /** Deletes a manual playlist owned by this user (or by an admin). */
    suspend fun deletePlaylist(name: String): PlaylistManageResult = manage(sessions, apis) {
        it.deletePlaylist(name)
        refreshPlaylists(it)
    }

    /** Sets a playlist's visibility and shared users/editors. */
    suspend fun setPlaylistVisibility(
        name: String,
        visibility: String,
        sharedWith: List<String>,
        editors: List<String>,
    ): PlaylistManageResult = manage(sessions, apis) {
        it.setPlaylistVisibility(
            PlaylistVisibilityRequest(name, visibility, sharedWith, editors),
        )
        refreshPlaylists(it)
    }

    /** Transfers ownership of a manual playlist to another user (admin only). */
    suspend fun transferPlaylist(name: String, newOwner: String): PlaylistManageResult = manage(sessions, apis) {
        it.transferPlaylist(PlaylistTransferRequest(name, newOwner))
        refreshPlaylists(it)
    }

    /** Usernames available for pickers, or an empty list when the server has no route. */
    @Suppress("SwallowedException")
    suspend fun usernames(): List<String> {
        val api = api(sessions, apis) ?: return emptyList()
        return try {
            api.usernames().usernames
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not load usernames", e)
            emptyList()
        }
    }

    /** Likes or unlikes [trackId] here at once, then on the server; undone if the server says no. */
    suspend fun setLiked(trackId: String, liked: Boolean): Boolean {
        val likes = db.likes()
        if (liked) likes.upsert(listOf(LikeEntity(trackId, (likes.minPosition() ?: 0) - 1))) else likes.delete(trackId)
        val api = api(sessions, apis) ?: return false
        return try {
            api.setLike(LikeRequest(trackId, liked))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not change the like of $trackId", e)
            runCatching { refreshLikes(api) }
            false
        }
    }

    /**
     * `{synced, plain}` lyrics, cached for the session; [Lyrics.Empty] when
     * there are none or the server can't be reached.
     */
    suspend fun lyrics(trackId: String): Lyrics {
        lyricsCache[trackId]?.let { return it }
        val api = api(sessions, apis) ?: return Lyrics.Empty
        return try {
            withContext(Dispatchers.Default) { api.lyrics(trackId).toModel() }.also { lyricsCache.put(trackId, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No lyrics for $trackId", e)
            Lyrics.Empty
        }
    }

    /** How much later than its LRC [trackId]'s synced lyrics run (0 until moved). */
    fun lyricsOffset(trackId: String): Flow<Long> =
        db.lyricsOffsets().observe(trackId).map { it ?: 0L }.distinctUntilChanged()

    /** Moves [trackId]'s lyrics [byMs] later (earlier when negative), within [LyricsTiming.MAX_MS]. */
    suspend fun shiftLyrics(trackId: String, byMs: Long) {
        val offsets = db.lyricsOffsets()
        // Read and write in one transaction, so quick presses add up instead of overwriting each other.
        db.withTransaction {
            val offset = LyricsTiming.clamp((offsets.get(trackId) ?: 0L) + byMs)
            if (offset == 0L) offsets.delete(trackId) else offsets.upsert(LyricsOffsetEntity(trackId, offset))
        }
    }

    /** Puts [trackId]'s lyrics back on their LRC's times. */
    suspend fun resetLyricsOffset(trackId: String) = db.lyricsOffsets().delete(trackId)

    /** Bumps the local cover revision for [trackId] so versioned URLs refresh immediately. */
    suspend fun bumpCoverRevision(trackId: String) = db.tracks().bumpCoverRevision(trackId)

    /** Bumps every track in [trackIds] inside a single transaction. */
    suspend fun bumpCoverRevisions(trackIds: List<String>) = db.withTransaction {
        db.tracks().bumpCoverRevisions(trackIds)
    }

    suspend fun refreshPlaylists() {
        val api = api(sessions, apis) ?: return
        refreshPlaylists(api)
    }

    private suspend fun refreshPlaylists(api: DowntifyApi) {
        val remote = api.playlists()
        db.withTransaction {
            db.playlists().deleteAll()
            db.playlists().upsert(
                remote.mapIndexed { index, p ->
                    PlaylistEntity(
                        name = p.name,
                        liked = p.liked,
                        cover = p.cover,
                        position = index,
                        trackIds = p.trackIds,
                        favorite = p.favorite == true,
                        displayName = p.displayName,
                        favoriteSupported = p.favorite != null,
                        manual = p.manual,
                        owner = p.owner,
                        mine = p.mine,
                        visibility = p.visibility,
                        sharedWithMe = p.sharedWithMe,
                        canEditTracks = p.canEditTracks,
                    )
                },
            )
        }
    }

    private suspend fun refreshLikes(api: DowntifyApi) {
        val ids = api.likes().trackIds
        db.withTransaction {
            db.likes().deleteAll()
            db.likes().upsert(ids.mapIndexed { index, id -> LikeEntity(id, index) })
        }
    }

    private fun remoteFor(api: DowntifyApi) = LibraryRemote { since, refresh ->
        val response = api.library(since, if (refresh) true else null)
        when {
            response.code() == HTTP_NOT_MODIFIED -> null
            response.isSuccessful -> response.body()?.toModel() ?: error("Empty library response")
            else -> throw HttpException(response)
        }
    }

    private companion object {
        const val TAG = "LibraryRepository"
        const val HTTP_NOT_MODIFIED = 304
        const val LYRICS_CACHE_SIZE = 32
    }
}

private fun api(sessions: SessionStore, apis: ApiFactory): DowntifyApi? =
    sessions.current?.let { apis.create(it.baseUrl) }

@Suppress("TooGenericExceptionCaught")
private suspend fun manage(
    sessions: SessionStore,
    apis: ApiFactory,
    block: suspend (DowntifyApi) -> Unit,
): PlaylistManageResult {
    val api = api(sessions, apis) ?: return PlaylistManageResult.Error("not_paired")
    return try {
        block(api)
        PlaylistManageResult.Success
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        PlaylistManageResult.Error(errorCode(e))
    } catch (e: Exception) {
        Log.w("LibraryRepository", "Playlist manage failed", e)
        PlaylistManageResult.Error(null)
    }
}

private fun errorCode(e: HttpException): String? = runCatching {
    e.response()?.errorBody()?.string()?.let { body ->
        NetworkJson.decodeFromString(ErrorResponseDto.serializer(), body).detail?.code
    }
}.getOrNull()
