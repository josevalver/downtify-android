package com.henriquesebastiao.downtify.feature.cover

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.CoverCandidate
import com.henriquesebastiao.downtify.core.data.library.CoverCandidatesResult
import com.henriquesebastiao.downtify.core.data.library.CoverEditRepository
import com.henriquesebastiao.downtify.core.data.library.CoverEditResult
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.podcasts.PodcastSubscriptionRepository
import com.henriquesebastiao.downtify.core.data.podcasts.SignInResult
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ImageDownloadResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** State of the cover/photo picker. */
sealed interface ChangeCoverUiState {
    data object Hidden : ChangeCoverUiState
    data object Loading : ChangeCoverUiState
    data class Ready(
        val candidates: List<CoverCandidate> = emptyList(),
        val selected: CoverCandidate? = null,
        val serverMessage: String? = null,
    ) : ChangeCoverUiState
    data object Applying : ChangeCoverUiState
    data object AdminRequired : ChangeCoverUiState
    data object Unsupported : ChangeCoverUiState
    data class WebSignIn(
        val pending: CoverEditTarget.Artist,
        val action: PendingAction,
        val busy: Boolean = false,
        val error: SignInError? = null,
    ) : ChangeCoverUiState
}

/** Action to retry after a successful web-session sign-in for artist photos. */
sealed interface PendingAction {
    data class Apply(val candidate: CoverCandidate) : PendingAction
    data class Upload(val bytes: ByteArray, val contentType: String) : PendingAction
    data object Remove : PendingAction
}

/** Web-session sign-in error for stock-server artist photo writes. */
sealed interface SignInError {
    data object WrongPassword : SignInError
    data class RateLimited(val seconds: Int) : SignInError
    data object Disabled : SignInError
    data class Failed(val status: Int?) : SignInError
}

@HiltViewModel
class ChangeCoverViewModel @Inject constructor(
    private val repository: CoverEditRepository,
    private val library: LibraryRepository,
    private val subscriptions: PodcastSubscriptionRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _uiState = MutableStateFlow<ChangeCoverUiState>(ChangeCoverUiState.Hidden)
    val uiState: StateFlow<ChangeCoverUiState> = _uiState.asStateFlow()

    private var target: CoverEditTarget? = null

    fun open(newTarget: CoverEditTarget) {
        if (target == newTarget && _uiState.value != ChangeCoverUiState.Hidden) return
        target = newTarget
        _uiState.value = ChangeCoverUiState.Loading
        viewModelScope.launch {
            if (!ensureForkSupported(newTarget)) return@launch
            loadCandidates(newTarget)
        }
    }

    fun dismiss() {
        target = null
        _uiState.value = ChangeCoverUiState.Hidden
    }

    fun selectCandidate(candidate: CoverCandidate?) {
        val current = _uiState.value
        if (current is ChangeCoverUiState.Ready) {
            _uiState.value = current.copy(selected = candidate)
        }
    }

    fun upload(bytes: ByteArray, contentType: String) {
        val current = target ?: return
        _uiState.value = ChangeCoverUiState.Applying
        viewModelScope.launch {
            val result = when (current) {
                is CoverEditTarget.Track -> repository.updateTrackCover(current.track, bytes, contentType)
                is CoverEditTarget.Album -> repository.updateAlbumCover(current.album, bytes, contentType)
                is CoverEditTarget.Artist -> repository.uploadArtistPhoto(current.artist, bytes, contentType)
                is CoverEditTarget.Playlist -> repository.updatePlaylistCover(current.playlist, bytes, contentType)
            }
            val action = if (current is CoverEditTarget.Artist) {
                PendingAction.Upload(bytes, contentType)
            } else {
                null
            }
            handleResult(result, current, action)
        }
    }

    fun remove() {
        val current = target ?: return
        _uiState.value = ChangeCoverUiState.Applying
        viewModelScope.launch {
            val result = when (current) {
                is CoverEditTarget.Track -> repository.removeTrackCover(current.track)
                is CoverEditTarget.Album -> return@launch
                is CoverEditTarget.Artist -> repository.removeArtistPhoto(current.artist)
                is CoverEditTarget.Playlist -> repository.removePlaylistCover(current.playlist)
            }
            val action = if (current is CoverEditTarget.Artist) PendingAction.Remove else null
            handleResult(result, current, action)
        }
    }

    fun apply() {
        val current = target ?: return
        val state = _uiState.value as? ChangeCoverUiState.Ready ?: return
        val candidate = state.selected ?: return
        _uiState.value = ChangeCoverUiState.Applying
        viewModelScope.launch {
            val result = when (current) {
                is CoverEditTarget.Track -> applyCandidateToTrack(current.track, candidate)
                is CoverEditTarget.Album -> applyCandidateToAlbum(current.album, candidate)
                is CoverEditTarget.Artist -> applyCandidateToArtist(current.artist, candidate)
                is CoverEditTarget.Playlist -> applyCandidateToPlaylist(current.playlist, candidate)
            }
            val action = if (current is CoverEditTarget.Artist) PendingAction.Apply(candidate) else null
            handleResult(result, current, action)
        }
    }

    fun signInWebSession(username: String, password: String) {
        val current = _uiState.value as? ChangeCoverUiState.WebSignIn ?: return
        _uiState.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            val result = subscriptions.signIn(username, password)
            val error = when (result) {
                is SignInResult.Success -> {
                    // Retry the pending artist photo operation now that the web session is fresh.
                    val retry = when (val action = current.action) {
                        is PendingAction.Apply -> applyCandidateToArtist(
                            current.pending.artist,
                            action.candidate,
                        )

                        is PendingAction.Upload -> repository.uploadArtistPhoto(
                            current.pending.artist,
                            action.bytes,
                            action.contentType,
                        )

                        is PendingAction.Remove -> repository.removeArtistPhoto(current.pending.artist)
                    }
                    handleResult(retry, current.pending, current.action)
                    return@launch
                }

                is SignInResult.WrongPassword -> SignInError.WrongPassword

                is SignInResult.RateLimited -> SignInError.RateLimited(result.retryAfterSeconds)

                is SignInResult.SignInDisabled -> SignInError.Disabled

                is SignInResult.Error -> SignInError.Failed(result.status)

                is SignInResult.NoServer -> SignInError.Failed(null)
            }
            _uiState.value = current.copy(busy = false, error = error)
        }
    }

    private suspend fun applyCandidateToTrack(track: Track, candidate: CoverCandidate): CoverEditResult =
        when (val download = repository.downloadImageBytes(candidate.url)) {
            is ImageDownloadResult.Ok -> {
                val result = repository.updateTrackCover(track, download.bytes, download.contentType)
                if (result is CoverEditResult.Ok) repository.bumpTrackRevision(track)
                result
            }

            is ImageDownloadResult.TooLarge -> CoverEditResult.Failed(
                context.getString(R.string.cover_change_file_too_large),
                status = 413,
                code = "image_too_large",
            )

            is ImageDownloadResult.UnsupportedFormat -> CoverEditResult.Failed(
                context.getString(R.string.cover_change_candidate_unsupported),
                status = 415,
                code = "unsupported_format",
            )

            is ImageDownloadResult.Failed -> CoverEditResult.Failed(download.message)
        }

    private suspend fun applyCandidateToAlbum(album: Album, candidate: CoverCandidate): CoverEditResult =
        when (val download = repository.downloadImageBytes(candidate.url)) {
            is ImageDownloadResult.Ok -> {
                val result = repository.updateAlbumCover(album, download.bytes, download.contentType)
                if (result is CoverEditResult.Ok) repository.bumpAlbumRevisions(album)
                result
            }

            is ImageDownloadResult.TooLarge -> CoverEditResult.Failed(
                context.getString(R.string.cover_change_file_too_large),
                status = 413,
                code = "image_too_large",
            )

            is ImageDownloadResult.UnsupportedFormat -> CoverEditResult.Failed(
                context.getString(R.string.cover_change_candidate_unsupported),
                status = 415,
                code = "unsupported_format",
            )

            is ImageDownloadResult.Failed -> CoverEditResult.Failed(download.message)
        }

    private suspend fun applyCandidateToArtist(artist: Artist, candidate: CoverCandidate?): CoverEditResult {
        if (candidate == null) return CoverEditResult.Failed("No image selected")
        return when {
            repository.isForkSupported.value == true -> repository.updateArtistPhotoFromUrlFork(artist, candidate.url)

            repository.hasWebSession -> repository.updateArtistPhotoFromUrlStock(
                artist,
                candidate.url,
                candidate.source,
            )

            else -> repository.updateArtistPhotoFromUrlStock(artist, candidate.url, candidate.source)
        }
    }

    private suspend fun applyCandidateToPlaylist(
        playlist: com.henriquesebastiao.downtify.core.model.Playlist,
        candidate: CoverCandidate,
    ): CoverEditResult = when (val download = repository.downloadImageBytes(candidate.url)) {
        is ImageDownloadResult.Ok -> repository.updatePlaylistCover(playlist, download.bytes, download.contentType)

        is ImageDownloadResult.TooLarge -> CoverEditResult.Failed(
            context.getString(R.string.cover_change_file_too_large),
            status = 413,
            code = "image_too_large",
        )

        is ImageDownloadResult.UnsupportedFormat -> CoverEditResult.Failed(
            context.getString(R.string.cover_change_candidate_unsupported),
            status = 415,
            code = "unsupported_format",
        )

        is ImageDownloadResult.Failed -> CoverEditResult.Failed(download.message)
    }

    private suspend fun ensureForkSupported(target: CoverEditTarget): Boolean {
        val firstTrack = when (target) {
            is CoverEditTarget.Track -> target.track

            is CoverEditTarget.Album -> target.album.tracks.firstOrNull()

            is CoverEditTarget.Artist -> target.artist.tracks.firstOrNull()

            is CoverEditTarget.Playlist -> target.playlist.trackIds.firstOrNull()?.let { id ->
                library.library.value?.tracks?.firstOrNull { it.id == id }
            }
        }
        if (firstTrack != null) {
            repository.probe(firstTrack.id)
        }
        val supported = repository.isForkSupported.value
        if (supported == false && target !is CoverEditTarget.Artist) {
            _uiState.value = ChangeCoverUiState.Unsupported
            return false
        }
        return true
    }

    private suspend fun loadCandidates(target: CoverEditTarget) {
        val result = when (target) {
            is CoverEditTarget.Track -> repository.trackCoverCandidates(target.track)
            is CoverEditTarget.Album -> repository.albumCoverCandidates(target.album)
            is CoverEditTarget.Artist -> repository.artistPhotoCandidates(target.artist)
            is CoverEditTarget.Playlist -> repository.playlistCoverCandidates(target.playlist)
        }
        _uiState.value = when (result) {
            is CoverCandidatesResult.Ok -> {
                val default = result.candidates.firstOrNull { it.isDefault }
                ChangeCoverUiState.Ready(
                    candidates = result.candidates,
                    selected = default,
                )
            }

            is CoverCandidatesResult.Unsupported -> ChangeCoverUiState.Unsupported

            is CoverCandidatesResult.Failed -> ChangeCoverUiState.Ready(
                candidates = emptyList(),
                serverMessage = context.getString(R.string.cover_change_candidates_failed),
            )
        }
    }

    private suspend fun handleResult(
        result: CoverEditResult,
        target: CoverEditTarget,
        pendingAction: PendingAction? = null,
    ) {
        when (result) {
            is CoverEditResult.Ok -> {
                if (target is CoverEditTarget.Track) repository.bumpTrackRevision(target.track)
                if (target is CoverEditTarget.Album) repository.bumpAlbumRevisions(target.album)
                if (target is CoverEditTarget.Artist) {
                    repository.bumpArtistPhoto(target.artist, result.newRevision)
                    repository.signalArtistPhotoChanged(target.artist, result.newRevision)
                }
                if (target is CoverEditTarget.Playlist) library.refreshPlaylists()
                _uiState.value = ChangeCoverUiState.Hidden
            }

            is CoverEditResult.AdminRequired -> _uiState.value = ChangeCoverUiState.AdminRequired

            is CoverEditResult.Unsupported -> _uiState.value = ChangeCoverUiState.Unsupported

            is CoverEditResult.WebSessionExpired -> {
                if (target is CoverEditTarget.Artist && pendingAction != null) {
                    _uiState.value = ChangeCoverUiState.WebSignIn(
                        pending = target,
                        action = pendingAction,
                    )
                } else {
                    _uiState.value = ChangeCoverUiState.Ready(
                        candidates = (_uiState.value as? ChangeCoverUiState.Ready)?.candidates ?: emptyList(),
                        serverMessage = context.getString(R.string.cover_change_unauthorized),
                    )
                }
            }

            is CoverEditResult.Failed -> {
                _uiState.value = ChangeCoverUiState.Ready(
                    candidates = (_uiState.value as? ChangeCoverUiState.Ready)?.candidates ?: emptyList(),
                    serverMessage = failedMessage(result, target),
                )
            }
        }
    }

    private fun failedMessage(result: CoverEditResult.Failed, target: CoverEditTarget): String = when {
        result.status == 401 ->
            context.getString(R.string.cover_change_unauthorized)

        result.status == 400 && result.code == "album_too_large" ->
            context.getString(R.string.cover_change_album_too_large)

        result.status == 400 && (result.code == "album_not_found" || result.code == "not_found") &&
            target is CoverEditTarget.Album ->
            context.getString(R.string.cover_change_album_not_found)

        result.status == 409 || result.code == "file_not_writable" ->
            context.getString(R.string.cover_change_file_not_writable)

        result.status == 413 || result.code == "image_too_large" ->
            context.getString(R.string.cover_change_file_too_large)

        result.status == 415 || result.status == 422 || result.code == "unsupported_format" ->
            context.getString(R.string.cover_change_candidate_unsupported)

        result.status != null -> context.getString(
            if (target is CoverEditTarget.Artist) {
                R.string.cover_change_failed_photo_with_code
            } else {
                R.string.cover_change_failed_with_code
            },
            result.status,
            result.code ?: "unknown",
        )

        else -> result.message
    }
}
