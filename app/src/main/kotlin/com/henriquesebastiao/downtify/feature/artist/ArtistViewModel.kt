package com.henriquesebastiao.downtify.feature.artist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.catalog.ArtistDiscoverRepository
import com.henriquesebastiao.downtify.core.data.catalog.CatalogRepository
import com.henriquesebastiao.downtify.core.data.catalog.ServerQueueRepository
import com.henriquesebastiao.downtify.core.data.library.ArtistAddsRepository
import com.henriquesebastiao.downtify.core.data.library.ArtistMergeRepository
import com.henriquesebastiao.downtify.core.data.library.CoverEditRepository
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.library.MergeProgress
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.ArtistAdd
import com.henriquesebastiao.downtify.core.model.ArtistAddState
import com.henriquesebastiao.downtify.core.model.ArtistAddStatus
import com.henriquesebastiao.downtify.core.model.ArtistDiscover
import com.henriquesebastiao.downtify.core.model.ArtistFold
import com.henriquesebastiao.downtify.core.model.CatalogSource
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteArtist
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.ServerDownloadProgress
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.core.model.ServerJob
import com.henriquesebastiao.downtify.core.model.StreamVideo
import com.henriquesebastiao.downtify.core.model.TextSearch
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.artistMergeKey
import com.henriquesebastiao.downtify.core.model.deduplicateByVersionKey
import com.henriquesebastiao.downtify.core.model.versionKey
import com.henriquesebastiao.downtify.core.player.NowPlayingRef
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.henriquesebastiao.downtify.core.player.RemotePlayback
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ArtistDiscoverState {
    data object Idle : ArtistDiscoverState
    data object Loading : ArtistDiscoverState
    data class Ready(
        val discover: ArtistDiscover,
        val songs: List<DiscoverSongRow>,
        val albumProgress: Map<String, ServerDownloadProgress?>,
        /** True when every discover top song is in the library and every album is done. */
        val allAdded: Boolean = false,
    ) : ArtistDiscoverState

    data class Failed(val status: Int?) : ArtistDiscoverState
}

data class DiscoverSongRow(val song: RemoteSong, val job: ServerJob?, val isPlaying: Boolean, val isResolving: Boolean)

/** One alias spelling of the current artist, offered for a tag merge. */
data class MergeVariant(val aliasId: String, val aliasName: String, val trackCount: Int)

sealed interface MergeDialogState {
    data object Hidden : MergeDialogState
    data class Confirm(val variant: MergeVariant) : MergeDialogState
}

/** What to tell the user after a merge finishes. */
sealed interface MergeMessage {
    data class Success(val aliasName: String, val canonicalName: String) : MergeMessage
    data class Partial(val aliasName: String, val changed: Int, val failed: Int) : MergeMessage
    data class Failed(val aliasName: String, val failed: Int) : MergeMessage
}

data class ArtistUiState(
    val loading: Boolean = true,
    val artist: Artist? = null,
    /** Every song, album by album (newest album first), in track order. */
    val songs: List<Track> = emptyList(),
    /** Top [TOP_SONGS_COUNT] songs by client-side play count. */
    val topSongs: List<Track> = emptyList(),
    val currentTrackId: String? = null,
    val isPlaying: Boolean = false,
    val isCurrentContext: Boolean = false,
    val likedIds: Set<String> = emptySet(),
    /** Null when the server is library-only: the whole "More from" section is hidden. */
    val discover: ArtistDiscoverState? = null,
    val discoverDownloadBusy: Boolean = false,
    val discoverDownloadError: Boolean = false,
    val discoverAddCompleted: Boolean = false,
    /** Persistent "all discover items are in the library / done" state. */
    val discoverAllAdded: Boolean = false,
    /** Whether this artist has been marked as added locally, or all its discover items are owned. */
    val artistAdded: Boolean = false,
    /** Server-side status for the added-artist row; [ArtistAddStatus.Unknown] when not added. */
    val artistAddStatus: ArtistAddStatus = ArtistAddStatus.Unknown,
    val artistAddPresentTracks: Int = 0,
    val artistAddRequestedTracks: Int = 0,
    val streamVideoId: String? = null,
    val resolvingStreamId: String? = null,
    /** Query for the in-artist search bar. */
    val query: String = "",
    /** Whether the full song list is shown; false shows only [topSongs]. */
    val showAll: Boolean = false,
    /** Whether this artist or any alias in its fold group is loved by the user. */
    val isLoved: Boolean = false,
    /** Only admins see the merge affordance. */
    val isAdmin: Boolean = false,
    /** Alias spellings that could be merged into the canonical name. */
    val mergeVariants: List<MergeVariant> = emptyList(),
    /** Confirm dialog for merging one alias. */
    val mergeDialog: MergeDialogState = MergeDialogState.Hidden,
    /** Progress while a merge is running; null when idle. */
    val mergeProgress: MergeProgress? = null,
    /** Whether a merge request is in flight. */
    val merging: Boolean = false,
    /** One-shot message to show after a merge completes. */
    val mergeMessage: MergeMessage? = null,
    /** Real artist photo URL from the server, or null to fall back to a track cover. */
    val artistPhotoUrl: String? = null,
)

@Suppress("LongParameterList")
@HiltViewModel
class ArtistViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val library: LibraryRepository,
    private val player: PlayerController,
    private val server: ServerRepository,
    private val discoverRepo: ArtistDiscoverRepository,
    private val catalog: CatalogRepository,
    private val queue: ServerQueueRepository,
    private val remotePlayback: RemotePlayback,
    private val mergeRepo: ArtistMergeRepository,
    private val coverEdit: CoverEditRepository,
    private val artistAdds: ArtistAddsRepository,
) : ViewModel() {
    private val artistId: String = savedState["artistId"] ?: ""

    private val discoverState = MutableStateFlow<ArtistDiscoverState>(ArtistDiscoverState.Idle)
    private var discoverJob: Job? = null

    private val query = savedState.getStateFlow(KEY_QUERY, "")
    private val showAll = savedState.getStateFlow(KEY_SHOW_ALL, false)

    private val mergeDialog = MutableStateFlow<MergeDialogState>(MergeDialogState.Hidden)
    private val mergeMessage = MutableStateFlow<MergeMessage?>(null)
    private val merging = MutableStateFlow(false)
    private val artistPhotoUrl = MutableStateFlow<String?>(null)
    private val photoLoadMutex = Mutex()
    private var photoLoadGeneration = 0L
    private var photoLoadFailed = false
    private var photoLoadRetried = false

    /** Actions for the "More from" section at the bottom of the artist page. */
    val discoverActions = DiscoverActions(
        scope = viewModelScope,
        player = player,
        remotePlayback = remotePlayback,
        catalog = catalog,
        artistIdProvider = { artistId },
        artistNameProvider = { uiState.value.artist?.name },
        discoverProvider = { (uiState.value.discover as? ArtistDiscoverState.Ready)?.discover },
        songsProvider = {
            (uiState.value.discover as? ArtistDiscoverState.Ready)?.discover?.songs.orEmpty()
        },
        songRowsProvider = {
            (uiState.value.discover as? ArtistDiscoverState.Ready)?.songs.orEmpty()
        },
        albumsProvider = {
            (uiState.value.discover as? ArtistDiscoverState.Ready)?.discover?.albums.orEmpty()
        },
        streamVideoIdProvider = { uiState.value.streamVideoId },
        libraryProvider = { library.library.value },
        onRetry = ::loadDiscover,
        onArtistAdded = ::onArtistAdded,
    )

    init {
        viewModelScope.launch {
            val info = server.serverInfo.first { it != null }
            if (info?.libraryOnly == true) return@launch
            val artist = library.library.first { it?.artistsById?.get(artistId) != null }
                ?.artistsById?.get(artistId) ?: return@launch
            if (info?.capabilities?.artistAdds == true) artistAdds.refresh()
            loadDiscover(artist.name)
            resetPhotoLoadState()
            loadArtistPhoto(artist, acceptNull = true)
        }
        viewModelScope.launch {
            coverEdit.artistPhotoChanged.collect { change ->
                val artist = uiState.value.artist
                if (artist != null && artistNameMatches(change.name, artist.name)) {
                    resetPhotoLoadState()
                    loadArtistPhoto(artist, acceptNull = true)
                }
            }
        }
        viewModelScope.launch {
            library.successfulSync.collect { revision ->
                if (revision > 0 && server.serverInfo.value?.capabilities?.artistAdds == true) {
                    artistAdds.refresh()
                }
            }
        }
    }

    /** Refresh the artist photo metadata and the server-side added-artist row when the page returns. */
    fun onResume() {
        val artist = uiState.value.artist ?: return
        if (photoLoadFailed) {
            photoLoadFailed = false
            photoLoadRetried = true
            loadArtistPhoto(artist, acceptNull = false)
        }
        if (server.serverInfo.value?.capabilities?.artistAdds == true) {
            viewModelScope.launch { artistAdds.refresh() }
        }
    }

    /** Called by the header when the current artist photo URL fails to load. */
    fun onPhotoLoadFailed() {
        if (!photoLoadRetried) {
            photoLoadFailed = true
        }
    }

    private fun resetPhotoLoadState() {
        photoLoadFailed = false
        photoLoadRetried = false
    }

    private fun artistNameMatches(a: String, b: String): Boolean = artistMergeKey(a) == artistMergeKey(b)

    private fun findArtistAdd(rows: List<ArtistAdd>, canonicalId: String, artistName: String): ArtistAdd? {
        val direct = rows.firstOrNull { it.artistId == canonicalId }
        if (direct != null) return direct
        val nameKey = artistMergeKey(artistName)
        return rows.firstOrNull { artistMergeKey(it.name) == nameKey }
    }

    private fun loadArtistPhoto(artist: Artist, acceptNull: Boolean) {
        viewModelScope.launch {
            val generation = ++photoLoadGeneration
            val result = photoLoadMutex.withLock {
                coverEdit.artistPhotoUrl(artist)
            }
            if (generation != photoLoadGeneration) return@launch
            val current = artistPhotoUrl.value
            when {
                result != null -> {
                    artistPhotoUrl.value = result
                    photoLoadFailed = false
                }

                acceptNull || current == null -> {
                    artistPhotoUrl.value = result
                }

                else -> {
                    // Keep the previous working URL; don't overwrite it with null on a transient failure.
                }
            }
        }
    }

    /** Persist a marker when "Add artist" is accepted so the check survives a revisit. */
    private fun onArtistAdded() {
        val artist = uiState.value.artist ?: return
        viewModelScope.launch {
            val fold = library.library.value?.artistFold ?: ArtistFold.Empty
            val canonicalId = fold.canonicalId(artist.id)
            val canonicalName = fold.displayName(canonicalId).ifEmpty { artist.name }
            artistAdds.markAdded(canonicalId, canonicalName)
            library.markArtistAdded(artist)
        }
    }

    private data class ArtistLikedAndPlayed(
        val likedIds: Set<String>,
        val plays: Map<String, Int>,
        val lovedIds: Set<String>,
    )

    private data class ArtistLocalState(
        val snapshot: LibrarySnapshot?,
        val likedAndPlayed: ArtistLikedAndPlayed,
        val nowPlaying: NowPlayingRef,
        val discover: ArtistDiscoverState,
        val photoUrl: String? = null,
        val libraryRevision: Long = 0,
        val addedIds: Set<String> = emptySet(),
    )

    private data class ArtistRemoteState(
        val jobs: Map<String, ServerJob>,
        val requestedAlbums: Map<String, List<String>>,
        val resolvingId: String?,
        val serverInfo: ServerInfo?,
        val artistAdds: List<ArtistAdd> = emptyList(),
    )

    private data class ArtistMergeState(
        val dialog: MergeDialogState,
        val progress: MergeProgress?,
        val message: MergeMessage?,
        val isAdmin: Boolean,
        val merging: Boolean,
    )

    private data class LibraryInputs(
        val snapshot: LibrarySnapshot?,
        val likedAndPlayed: ArtistLikedAndPlayed,
        val revision: Long,
        val addedIds: Set<String>,
    )

    private val libraryInputs = combine(
        library.library,
        library.likedIds,
        library.plays,
        library.lovedArtistIds,
        library.successfulSync,
    ) { snapshot, liked, plays, loved, revision ->
        LibraryInputs(
            snapshot,
            ArtistLikedAndPlayed(
                likedIds = liked.toSet(),
                plays = plays,
                lovedIds = loved.toSet(),
            ),
            revision,
            addedIds = emptySet(),
        )
    }

    private val libraryWithAdded = combine(libraryInputs, library.addedArtistIds) { inputs, added ->
        inputs.copy(addedIds = added.toSet())
    }

    private val mergeState = combine(
        mergeDialog,
        mergeRepo.mergeProgress,
        mergeMessage,
        server.isAdmin,
        merging,
    ) { dialog, progress, message, admin, busy ->
        ArtistMergeState(dialog, progress, message, admin, busy)
    }

    private val localState = combine(
        libraryWithAdded,
        player.nowPlaying,
        discoverState,
        artistPhotoUrl,
    ) { library, playing, discover, photo ->
        ArtistLocalState(
            snapshot = library.snapshot,
            likedAndPlayed = library.likedAndPlayed,
            nowPlaying = playing,
            discover = discover,
            photoUrl = photo,
            libraryRevision = library.revision,
            addedIds = library.addedIds,
        )
    }

    val uiState: StateFlow<ArtistUiState> = combine(
        localState,
        combine(
            queue.jobs,
            catalog.requestedAlbums,
            remotePlayback.resolvingId,
            server.serverInfo,
            artistAdds.artistAdds,
        ) { jobs, requested, resolving, info, adds ->
            ArtistRemoteState(jobs, requested, resolving, info, adds)
        },
        query,
        showAll,
        mergeState,
    ) { local, remote, q, all, merge ->
        val artist = local.snapshot?.artistsById?.get(artistId)
        val inAlbums = artist?.albums.orEmpty().flatMap { it.tracks }
        val loose = artist?.tracks.orEmpty().filter { it.albumId.isEmpty() }
        val allSongs = inAlbums + loose
        val libraryOnly = remote.serverInfo?.libraryOnly == true
        val fold = local.snapshot?.artistFold ?: ArtistFold.Empty
        val variants = if (merge.isAdmin) mergeVariants(local.snapshot, local.libraryRevision) else emptyList()
        val canonicalId = fold.canonicalId(artistId)
        val serverRow = if (remote.serverInfo?.capabilities?.artistAdds == true && artist != null) {
            findArtistAdd(remote.artistAdds, canonicalId, artist.name)
        } else {
            null
        }
        val serverAdded = serverRow?.state == ArtistAddState.Added
        var mappedDiscover: ArtistDiscoverState? = null
        ArtistUiState(
            loading = local.snapshot == null,
            artist = artist,
            songs = allSongs,
            topSongs = topSongs(allSongs, local.likedAndPlayed.plays),
            currentTrackId = local.nowPlaying.trackId,
            isPlaying = local.nowPlaying.isPlaying,
            isCurrentContext = local.nowPlaying.context?.let {
                it.type == PlaybackContextType.Artist && fold.sameGroup(artistId, it.refId)
            } == true,
            likedIds = local.likedAndPlayed.likedIds,
            discover = if (libraryOnly || artist == null) {
                null
            } else {
                mapDiscover(
                    local.discover,
                    local.snapshot,
                    remote.jobs,
                    remote.requestedAlbums,
                    local.nowPlaying.streamVideoId,
                    remote.resolvingId,
                    local.nowPlaying.isPlaying,
                )
            }.also { mappedDiscover = it },
            discoverAllAdded = (mappedDiscover as? ArtistDiscoverState.Ready)?.allAdded ?: false,
            artistAdded = serverAdded ||
                local.addedIds.contains(canonicalId) ||
                (mappedDiscover as? ArtistDiscoverState.Ready)?.allAdded == true,
            artistAddStatus = serverRow?.status ?: ArtistAddStatus.Unknown,
            artistAddPresentTracks = serverRow?.presentTracks ?: 0,
            artistAddRequestedTracks = serverRow?.requestedTracks ?: 0,
            streamVideoId = local.nowPlaying.streamVideoId,
            resolvingStreamId = remote.resolvingId,
            query = q,
            showAll = all,
            isLoved = fold.isLoved(artistId, local.likedAndPlayed.lovedIds),
            isAdmin = merge.isAdmin,
            mergeVariants = variants,
            mergeDialog = merge.dialog,
            mergeProgress = merge.progress,
            merging = merge.merging,
            mergeMessage = merge.message,
            artistPhotoUrl = local.photoUrl,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ArtistUiState())

    private fun mapDiscover(
        state: ArtistDiscoverState,
        snapshot: LibrarySnapshot,
        jobs: Map<String, ServerJob>,
        requested: Map<String, List<String>>,
        streamVideoId: String?,
        resolving: String?,
        isPlaying: Boolean,
    ): ArtistDiscoverState = when (state) {
        is ArtistDiscoverState.Idle,
        is ArtistDiscoverState.Loading,
        is ArtistDiscoverState.Failed,
        -> state

        is ArtistDiscoverState.Ready -> {
            val libraryKeys = snapshot.tracks.map { it.versionKey() }.toSet()
            val songs = state.discover.songs
                .filter { it.versionKey() !in libraryKeys }
                .map { song ->
                    DiscoverSongRow(
                        song = song,
                        job = jobs[song.id],
                        isPlaying = streamVideoId != null && streamVideoId == StreamVideo.videoIdOf(song) && isPlaying,
                        isResolving = resolving == song.id,
                    )
                }
            val progress = state.discover.albums.associate { album ->
                album.id to requested[album.id]?.let { ServerDownloadProgress.of(it, jobs) }
            }
            ArtistDiscoverState.Ready(
                discover = state.discover,
                songs = songs,
                albumProgress = progress,
                allAdded = state.discover.songs.isNotEmpty() && songs.isEmpty(),
            )
        }
    }

    fun play(index: Int, shuffle: Boolean = false) {
        val state = uiState.value
        val artist = state.artist ?: return
        player.play(state.songs, index, PlaybackContext(PlaybackContextType.Artist, artist.id, artist.name), shuffle)
    }

    /** Plays the song at [visibleIndex] in the currently visible song list. */
    fun playVisible(visibleIndex: Int) {
        val state = uiState.value
        val visible = visibleSongs(state)
        val track = visible.getOrNull(visibleIndex) ?: return
        val fullIndex = state.songs.indexOfFirst { it.id == track.id }
        if (fullIndex < 0) return
        val artist = state.artist ?: return
        player.play(
            state.songs,
            fullIndex,
            PlaybackContext(PlaybackContextType.Artist, artist.id, artist.name),
        )
    }

    fun playOrPause() {
        if (uiState.value.isCurrentContext) player.togglePlayPause() else play(0)
    }

    fun shuffle() = play(0, shuffle = true)

    fun addToQueue(track: Track) = player.addToQueue(track)

    fun toggleLike(track: Track) {
        viewModelScope.launch { library.setLiked(track.id, track.id !in uiState.value.likedIds) }
    }

    fun onQueryChange(value: String) {
        savedState[KEY_QUERY] = value
    }

    fun toggleShowAll() {
        savedState[KEY_SHOW_ALL] = !showAll.value
    }

    fun toggleLove() {
        val artist = uiState.value.artist ?: return
        viewModelScope.launch { library.toggleLoved(artist) }
    }

    /** Admin action: ask to merge one alias spelling into the canonical one. */
    fun requestMerge(variant: MergeVariant) {
        if (!uiState.value.isAdmin) return
        mergeDialog.value = MergeDialogState.Confirm(variant)
    }

    fun cancelMerge() {
        mergeDialog.value = MergeDialogState.Hidden
    }

    fun clearMergeMessage() {
        mergeMessage.value = null
    }

    /** Admin action: rewrite every alias track's album artist tag to the canonical spelling. */
    fun confirmMerge(variant: MergeVariant) {
        if (!uiState.value.isAdmin) return
        val canonicalName = uiState.value.artist?.name ?: return
        mergeDialog.value = MergeDialogState.Hidden
        if (merging.value) return
        merging.value = true
        viewModelScope.launch {
            try {
                val result = mergeRepo.merge(variant.aliasName, canonicalName)
                mergeMessage.value = when {
                    result.failures.isEmpty() -> MergeMessage.Success(variant.aliasName, canonicalName)
                    result.changed == 0 -> MergeMessage.Failed(variant.aliasName, result.failures.size)
                    else -> MergeMessage.Partial(variant.aliasName, result.changed, result.failures.size)
                }
            } finally {
                merging.value = false
            }
        }
    }

    private var cachedVariantsRevision = -1L
    private var cachedVariants: List<MergeVariant> = emptyList()

    private fun mergeVariants(snapshot: LibrarySnapshot?, revision: Long): List<MergeVariant> {
        if (cachedVariantsRevision == revision) return cachedVariants
        val s = snapshot ?: return emptyList()
        val fold = s.artistFold
        val canonicalId = fold.canonicalId(artistId)
        cachedVariants = fold.aliasesOf(canonicalId).mapNotNull { aliasId ->
            val name = fold.aliasName(aliasId)
            if (name.isEmpty()) return@mapNotNull null
            val count = s.tracks.count { it.albumArtist == name }
            if (count == 0) return@mapNotNull null
            MergeVariant(aliasId, name, count)
        }.sortedBy { it.aliasName }
        cachedVariantsRevision = revision
        return cachedVariants
    }

    class DiscoverActions(
        private val scope: CoroutineScope = CoroutineScope(Job()),
        private val player: PlayerController? = null,
        private val remotePlayback: RemotePlayback? = null,
        private val catalog: CatalogRepository? = null,
        private val artistIdProvider: () -> String = { "" },
        private val artistNameProvider: () -> String? = { null },
        private val discoverProvider: () -> ArtistDiscover? = { null },
        private val songsProvider: () -> List<RemoteSong> = { emptyList() },
        private val songRowsProvider: () -> List<DiscoverSongRow> = { emptyList() },
        private val albumsProvider: () -> List<RemoteAlbum> = { emptyList() },
        private val streamVideoIdProvider: () -> String? = { null },
        private val libraryProvider: () -> LibrarySnapshot? = { null },
        private val onRetry: (String) -> Unit = {},
        private val onArtistAdded: () -> Unit = {},
    ) {
        private val mutableDownloadAllBusy = MutableStateFlow(false)
        val downloadAllBusy = mutableDownloadAllBusy.asStateFlow()
        private val mutableDownloadAllError = MutableStateFlow(false)
        val downloadAllError = mutableDownloadAllError.asStateFlow()
        private val mutableDownloadAllCompleted = MutableStateFlow(false)
        val downloadAllCompleted = mutableDownloadAllCompleted.asStateFlow()

        fun retry() {
            val name = artistNameProvider() ?: return
            onRetry(name)
        }

        fun resetDownloadAllCompleted() {
            mutableDownloadAllCompleted.value = false
        }

        fun playRemote(song: RemoteSong) {
            val playback = remotePlayback ?: return
            val p = player ?: return
            val songs = songsProvider()
            if (songs.isEmpty()) return
            val streamVideoId = streamVideoIdProvider()
            if (streamVideoId != null && streamVideoId == StreamVideo.videoIdOf(song) && p.state.value.isPlaying) {
                p.pause()
                return
            }
            val at = songs.indexOf(song).coerceAtLeast(0)
            scope.launch {
                playback.play(
                    songs,
                    at,
                    PlaybackContext(PlaybackContextType.Artist, artistIdProvider(), artistNameProvider() ?: ""),
                )
            }
        }

        fun download(song: RemoteSong) {
            val repo = catalog ?: return
            scope.launch {
                try {
                    repo.download(listOf(song))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The queue will show no progress; the user can retry from the row menu.
                }
            }
        }

        fun downloadAlbum(album: RemoteAlbum) {
            val repo = catalog ?: return
            val library = libraryProvider() ?: LibrarySnapshot.Empty
            var claimed = library.tracks.map { it.versionKey() }.toSet()
            scope.launch {
                try {
                    repo.downloadAlbum(album) { song ->
                        val key = song.versionKey()
                        val isNew = key !in claimed
                        if (isNew) claimed += key
                        isNew
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Same as [download]: the queue is the source of truth.
                }
            }
        }

        fun downloadAll() {
            val repo = catalog ?: return
            val rows = songRowsProvider()
            val songs = rows.filter { it.job == null }.map { it.song }
            val albums = albumsProvider()
            val library = libraryProvider() ?: LibrarySnapshot.Empty
            val (topSongs, claimedKeys) = songs.deduplicateByVersionKey(library.tracks)
            val discover = discoverProvider()
            val artistMarker = discover?.let {
                RemoteArtist(
                    id = "",
                    name = it.remoteName,
                    coverUrl = it.coverUrl ?: "",
                    url = "",
                    source = CatalogSource.Other,
                )
            }
            if (topSongs.isEmpty() && albums.isEmpty()) {
                mutableDownloadAllCompleted.value = true
                onArtistAdded()
                return
            }
            mutableDownloadAllBusy.value = true
            mutableDownloadAllError.value = false
            mutableDownloadAllCompleted.value = false
            scope.launch {
                try {
                    var markedAdded = false
                    if (topSongs.isNotEmpty()) {
                        val result = repo.download(topSongs, artist = artistMarker)
                        if (result !is ServerResult.Ok) {
                            mutableDownloadAllError.value = true
                            return@launch
                        }
                        markedAdded = markArtistAdded(markedAdded)
                    }
                    var currentClaimed = claimedKeys
                    albums.forEach { album ->
                        val result = repo.downloadAlbum(album, artist = artistMarker) { song ->
                            val key = song.versionKey()
                            val isNew = key !in currentClaimed
                            if (isNew) currentClaimed += key
                            isNew
                        }
                        if (result !is ServerResult.Ok) {
                            mutableDownloadAllError.value = true
                            return@launch
                        }
                        markedAdded = markArtistAdded(markedAdded)
                    }
                    mutableDownloadAllCompleted.value = true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    mutableDownloadAllError.value = true
                } finally {
                    mutableDownloadAllBusy.value = false
                }
            }
        }

        private fun markArtistAdded(alreadyMarked: Boolean): Boolean {
            if (!alreadyMarked) onArtistAdded()
            return true
        }
    }

    private fun visibleSongs(state: ArtistUiState): List<Track> = when {
        state.query.isNotBlank() -> state.songs.filter { it.matchesQuery(state.query) }
        state.showAll -> state.songs
        else -> state.topSongs
    }

    private fun Track.matchesQuery(query: String): Boolean = TextSearch.matches(query, displayTitle, album, artist)

    private fun topSongs(songs: List<Track>, plays: Map<String, Int>): List<Track> = songs.withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<Track>> { plays[it.value.id] ?: 0 }
                .thenBy { it.index },
        )
        .take(TOP_SONGS_COUNT)
        .map { it.value }

    private fun loadDiscover(name: String) {
        if (discoverJob?.isActive == true) return
        discoverActions.resetDownloadAllCompleted()
        discoverState.value = ArtistDiscoverState.Loading
        discoverJob = viewModelScope.launch {
            val result = discoverRepo.moreFrom(name)
            discoverState.value = when (result) {
                is ServerResult.Ok -> ArtistDiscoverState.Ready(result.value, emptyList(), emptyMap())
                is ServerResult.Failed -> ArtistDiscoverState.Failed(result.status)
                ServerResult.Unreachable -> ArtistDiscoverState.Failed(null)
                ServerResult.WebSessionExpired -> ArtistDiscoverState.Failed(401)
                ServerResult.AlreadySubscribed -> ArtistDiscoverState.Failed(null)
                is ServerResult.RateLimited -> ArtistDiscoverState.Failed(null)
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val KEY_QUERY = "artist_query"
        const val KEY_SHOW_ALL = "artist_show_all"
        const val TOP_SONGS_COUNT = 10
    }
}
