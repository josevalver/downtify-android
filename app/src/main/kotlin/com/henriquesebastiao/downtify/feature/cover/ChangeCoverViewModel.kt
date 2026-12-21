package com.henriquesebastiao.downtify.feature.cover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.library.CoverCandidate
import com.henriquesebastiao.downtify.core.data.library.CoverCandidatesResult
import com.henriquesebastiao.downtify.core.data.library.CoverEditRepository
import com.henriquesebastiao.downtify.core.data.library.CoverEditResult
import com.henriquesebastiao.downtify.core.data.podcasts.PodcastSubscriptionRepository
import com.henriquesebastiao.downtify.core.data.podcasts.SignInResult
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.Track
import dagger.hilt.android.lifecycle.HiltViewModel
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
        val candidate: CoverCandidate?,
        val busy: Boolean = false,
        val error: SignInError? = null,
    ) : ChangeCoverUiState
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
    private val subscriptions: PodcastSubscriptionRepository,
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
            }
            handleResult(result, current)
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
            }
            handleResult(result, current)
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
            }
            handleResult(result, current)
        }
    }

    fun signInWebSession(username: String, password: String) {
        val current = _uiState.value as? ChangeCoverUiState.WebSignIn ?: return
        _uiState.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            val result = subscriptions.signIn(username, password)
            val error = when (result) {
                is SignInResult.Success -> {
                    // Retry the pending artist photo operation.
                    applyCandidateToArtist(current.pending.artist, current.candidate)
                        .let { handleResult(it, current.pending) }
                    return@launch
                }

                is SignInResult.WrongPassword -> SignInError.WrongPassword

                is SignInResult.RateLimited -> SignInError.RateLimited(result.retryAfterSeconds)

                is SignInResult.SignInDisabled -> SignInError.Disabled

                is SignInResult.Error -> SignInError.Failed(result.status)

                else -> SignInError.Failed(null)
            }
            _uiState.value = current.copy(busy = false, error = error)
        }
    }

    private suspend fun applyCandidateToTrack(track: Track, candidate: CoverCandidate): CoverEditResult {
        val bytes = downloadImageBytes(candidate.url)
        if (bytes == null) return CoverEditResult.Failed("Could not download the image")
        val result = repository.updateTrackCover(track, bytes, guessContentType(bytes))
        if (result is CoverEditResult.Ok) repository.bumpTrackRevision(track)
        return result
    }

    private suspend fun applyCandidateToAlbum(album: Album, candidate: CoverCandidate): CoverEditResult {
        val bytes = downloadImageBytes(candidate.url)
        if (bytes == null) return CoverEditResult.Failed("Could not download the image")
        val result = repository.updateAlbumCover(album, bytes, guessContentType(bytes))
        if (result is CoverEditResult.Ok) repository.bumpAlbumRevisions(album)
        return result
    }

    private suspend fun applyCandidateToArtist(artist: Artist, candidate: CoverCandidate?): CoverEditResult {
        if (candidate == null) return CoverEditResult.Failed("No image selected")
        val result = when {
            repository.hasWebSession -> repository.updateArtistPhotoFromUrlStock(
                artist,
                candidate.url,
                candidate.source,
            )

            repository.isForkSupported.value == true -> repository.updateArtistPhotoFromUrlFork(artist, candidate.url)

            else -> repository.updateArtistPhotoFromUrlStock(artist, candidate.url, candidate.source)
        }
        return if (result is CoverEditResult.AdminRequired) {
            _uiState.value = ChangeCoverUiState.WebSignIn(
                pending = CoverEditTarget.Artist(artist),
                candidate = candidate,
            )
            result
        } else {
            result
        }
    }

    private suspend fun ensureForkSupported(target: CoverEditTarget): Boolean {
        val firstTrack = when (target) {
            is CoverEditTarget.Track -> target.track
            is CoverEditTarget.Album -> target.album.tracks.firstOrNull()
            is CoverEditTarget.Artist -> null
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
        }
        _uiState.value = when (result) {
            is CoverCandidatesResult.Ok -> ChangeCoverUiState.Ready(result.candidates)

            is CoverCandidatesResult.Unsupported -> ChangeCoverUiState.Unsupported

            is CoverCandidatesResult.Failed -> ChangeCoverUiState.Ready(
                candidates = emptyList(),
                serverMessage = "Could not load suggestions",
            )
        }
    }

    private suspend fun handleResult(result: CoverEditResult, target: CoverEditTarget) {
        when (result) {
            is CoverEditResult.Ok -> {
                if (target is CoverEditTarget.Track) repository.bumpTrackRevision(target.track)
                if (target is CoverEditTarget.Album) repository.bumpAlbumRevisions(target.album)
                _uiState.value = ChangeCoverUiState.Hidden
            }

            is CoverEditResult.AdminRequired -> _uiState.value = ChangeCoverUiState.AdminRequired

            is CoverEditResult.Unsupported -> _uiState.value = ChangeCoverUiState.Unsupported

            is CoverEditResult.Failed -> {
                _uiState.value = ChangeCoverUiState.Ready(
                    candidates = (_uiState.value as? ChangeCoverUiState.Ready)?.candidates ?: emptyList(),
                    serverMessage = result.message,
                )
            }
        }
    }

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private fun downloadImageBytes(url: String): ByteArray? = try {
        java.net.URL(url).openStream().use { it.readBytes() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun guessContentType(bytes: ByteArray): String = when {
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "image/jpeg"

        bytes.size >= 8 && bytes.copyOf(8).contentEquals(
            byteArrayOf(
                0x89.toByte(),
                0x50.toByte(),
                0x4E.toByte(),
                0x47.toByte(),
                0x0D.toByte(),
                0x0A.toByte(),
                0x1A.toByte(),
                0x0A.toByte(),
            ),
        ) -> "image/png"

        bytes.size >= 4 &&
            bytes.copyOf(
                4,
            ).contentEquals(byteArrayOf(0x52.toByte(), 0x49.toByte(), 0x46.toByte(), 0x46.toByte())) -> "image/webp"

        else -> "image/jpeg"
    }
}
