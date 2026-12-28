package com.henriquesebastiao.downtify.core.data.library

import android.util.Log
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.artistMergeKey
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.ArtistPhotoSessionApi
import com.henriquesebastiao.downtify.core.network.DowntifyApi
import com.henriquesebastiao.downtify.core.network.ImageDownloadResult
import com.henriquesebastiao.downtify.core.network.ImageDownloader
import com.henriquesebastiao.downtify.core.network.NetworkJson
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.core.network.WebApi
import com.henriquesebastiao.downtify.core.network.dto.AlbumCoverUpdateResponseDto
import com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoCandidateDto
import com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto
import com.henriquesebastiao.downtify.core.network.dto.CoverCandidateDto
import com.henriquesebastiao.downtify.core.network.dto.CoverCandidatesDto
import com.henriquesebastiao.downtify.core.network.dto.CoverUpdateResponseDto
import com.henriquesebastiao.downtify.core.network.dto.ErrorResponseDto
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.network.session.WebSessionSource
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Response

/** One candidate image for a track cover or artist photo. */
data class CoverCandidate(
    val source: String,
    val url: String,
    val width: Int?,
    val height: Int?,
    val isDefault: Boolean = false,
)

/** Result of asking the server what images it knows for a track/album/artist. */
sealed interface CoverCandidatesResult {
    data class Ok(val candidates: List<CoverCandidate>) : CoverCandidatesResult
    data object Unsupported : CoverCandidatesResult
    data class Failed(val status: Int?) : CoverCandidatesResult
}

/** Result of applying or removing cover artwork. */
sealed interface CoverEditResult {
    data class Ok(val newRevision: Long? = null) : CoverEditResult
    data object AdminRequired : CoverEditResult
    data object Unsupported : CoverEditResult
    data object WebSessionExpired : CoverEditResult
    data class Failed(val message: String, val status: Int? = null, val code: String? = null) : CoverEditResult
}

/** Progress published while a cover/photo write is in flight. */
data class CoverEditProgress(val busy: Boolean, val message: String? = null)

/** Notification that an artist photo may have changed, carrying the new version if known. */
data class ArtistPhotoChange(val name: String, val version: Long?)

/** In-memory override for an artist photo so versioned URLs refresh immediately. */
private data class ArtistPhotoOverride(val version: Long? = null, val bump: Long = 0L)

/**
 * Admin-only artwork editing: track covers, album covers and artist photos.
 *
 * The fork image adds device-token `/api/v1` routes for track/album covers and
 * artist-photo writes; the stock server only supports artist photos, and those
 * writes need a web session. The repository probes once to detect fork support
 * and prefers a web session for artist photos when one is available.
 */
@Suppress("TooManyFunctions")
@Singleton
class CoverEditRepository @Inject constructor(
    private val sessions: SessionStore,
    private val webStore: WebSessionSource,
    private val apis: ApiFactory,
    private val library: LibraryRepository,
    private val downloader: ImageDownloader,
) {
    private val progress = MutableStateFlow(CoverEditProgress(false))
    val coverEditProgress: StateFlow<CoverEditProgress> = progress.asStateFlow()

    private val forkSupported = MutableStateFlow<Boolean?>(null)
    val isForkSupported: StateFlow<Boolean?> = forkSupported.asStateFlow()

    private val _artistPhotoChanged = MutableSharedFlow<ArtistPhotoChange>(extraBufferCapacity = 1)
    val artistPhotoChanged: SharedFlow<ArtistPhotoChange> = _artistPhotoChanged.asSharedFlow()

    private val artistPhotoOverrides = MutableStateFlow<Map<String, ArtistPhotoOverride>>(emptyMap())

    /** Whether a web session cookie is available (stock-server artist photo writes). */
    val hasWebSession: Boolean get() = webStore.current != null

    /** Best-effort probe: the fork answers [DowntifyApi.trackCoverCandidates]; stock 404s. */
    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    suspend fun probe(trackId: String) {
        // Only cache a positive answer; a failed/inconclusive probe is retried
        // the next time the sheet opens or the app restarts.
        if (forkSupported.value == true) return
        val session = sessions.current ?: return
        val api = apis.create(session.baseUrl)
        forkSupported.value = try {
            api.trackCoverCandidates(trackId, limit = 1)
            true
        } catch (e: HttpException) {
            if (e.code() == 404) {
                false
            } else {
                null // Inconclusive; will retry next time the sheet opens.
            }
        } catch (e: IOException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Candidates for a track cover ([C1]). */
    @Suppress("SwallowedException")
    suspend fun trackCoverCandidates(track: Track): CoverCandidatesResult = try {
        withProgress {
            deviceApiCall { api ->
                api.trackCoverCandidates(track.id).toResult()
            }
        }
    } catch (e: IOException) {
        CoverCandidatesResult.Failed(null)
    } catch (e: HttpException) {
        if (e.code() == 404) CoverCandidatesResult.Unsupported else CoverCandidatesResult.Failed(e.code())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        CoverCandidatesResult.Failed(null)
    }

    /**
     * Candidates for an album cover. The fork has no dedicated album lookup, so
     * we ask for the album's first track.
     */
    suspend fun albumCoverCandidates(album: Album): CoverCandidatesResult {
        val track = album.tracks.firstOrNull() ?: return CoverCandidatesResult.Failed(null)
        return trackCoverCandidates(track)
    }

    /** Candidates for a playlist cover, generated from a few of its own songs. */
    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    suspend fun playlistCoverCandidates(playlist: Playlist): CoverCandidatesResult = try {
        val tracks = playlist.trackIds.take(MAX_PLAYLIST_CANDIDATE_TRACKS)
        if (tracks.isEmpty()) return CoverCandidatesResult.Failed(null)
        val all = tracks.flatMap { id ->
            when (val result = trackCoverCandidatesRaw(id)) {
                is CoverCandidatesResult.Ok -> result.candidates
                else -> emptyList()
            }
        }
        val candidates = all.distinctBy { it.url }.take(MAX_PLAYLIST_CANDIDATES).withAppleMusicDefault()
        if (candidates.isEmpty()) CoverCandidatesResult.Failed(null) else CoverCandidatesResult.Ok(candidates)
    } catch (e: IOException) {
        CoverCandidatesResult.Failed(null)
    } catch (e: HttpException) {
        if (e.code() == 404) CoverCandidatesResult.Unsupported else CoverCandidatesResult.Failed(e.code())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        CoverCandidatesResult.Failed(null)
    }

    /** Applies a custom image to a manual playlist's cover. */
    suspend fun updatePlaylistCover(playlist: Playlist, imageBytes: ByteArray, contentType: String): CoverEditResult {
        val body = imageBytes.toRequestBody(contentType.toMediaType())
        return deviceWrite { api ->
            api.updatePlaylistCover(playlist.name, body)
            CoverEditResult.Ok()
        }
    }

    /** Applies a candidate image (already hosted elsewhere) to a manual playlist's cover. */
    suspend fun updatePlaylistCoverFromUrl(playlist: Playlist, url: String): CoverEditResult =
        when (val download = downloader.download(url)) {
            is ImageDownloadResult.Ok -> updatePlaylistCover(playlist, download.bytes, download.contentType)

            is ImageDownloadResult.TooLarge -> CoverEditResult.Failed(
                "Image too large",
                status = 413,
                code = "image_too_large",
            )

            is ImageDownloadResult.UnsupportedFormat -> CoverEditResult.Failed(
                "Not an image",
                status = 415,
                code = "unsupported_format",
            )

            is ImageDownloadResult.Failed -> CoverEditResult.Failed(download.message)
        }

    /** Removes a manual playlist's cover. */
    suspend fun removePlaylistCover(playlist: Playlist): CoverEditResult = deviceWrite { api ->
        api.removePlaylistCover(playlist.name)
        CoverEditResult.Ok()
    }

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private suspend fun trackCoverCandidatesRaw(trackId: String): CoverCandidatesResult {
        val session = sessions.current ?: return CoverCandidatesResult.Failed(null)
        return try {
            CoverCandidatesResult.Ok(
                apis.create(session.baseUrl).trackCoverCandidates(trackId)
                    .items.map { it.toModel() }
                    .withAppleMusicDefault(),
            )
        } catch (e: IOException) {
            CoverCandidatesResult.Failed(null)
        } catch (e: HttpException) {
            if (e.code() == 404) CoverCandidatesResult.Unsupported else CoverCandidatesResult.Failed(e.code())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CoverCandidatesResult.Failed(null)
        }
    }

    /** Candidates for an artist photo from metadata providers. */
    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    suspend fun artistPhotoCandidates(artist: Artist): CoverCandidatesResult = try {
        withProgress {
            webApiCall { api ->
                val search = runCatching { api.searchArtistArt(artist.name) }
                    .getOrElse { emptyList() }
                val spotify = runCatching {
                    api.artistSpotifyCandidate(
                        file = "",
                        kind = "photo",
                        name = artist.name,
                    )
                }.getOrNull()?.takeIf { it.imageUrl.isNotBlank() }
                CoverCandidatesResult.Ok(
                    (search + listOfNotNull(spotify))
                        .distinctBy { it.imageUrl }
                        .map { it.toModel() }
                        .withAppleMusicDefault(),
                )
            }
        }
    } catch (e: IOException) {
        CoverCandidatesResult.Failed(null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        CoverCandidatesResult.Failed(null)
    }

    /** Reads the current artist photo metadata, versioned so edits appear immediately. */
    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    suspend fun artistPhoto(artist: Artist): ArtistPhotoDto? {
        val session = sessions.current ?: return null
        return try {
            apis.createWeb(session.baseUrl).artistArt(artist.name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Builds an authenticated device-token URL for [artist]'s stored photo, or null when there is none. */
    suspend fun artistPhotoUrl(artist: Artist): String? = buildArtistPhotoUrl(artist, retryAllowed = true)

    private suspend fun buildArtistPhotoUrl(artist: Artist, retryAllowed: Boolean): String? {
        val session = sessions.current ?: return null
        val dto = readArtistPhotoWithRetry(artist, retryAllowed) ?: return null
        val key = artistMergeKey(artist.name)
        val override = artistPhotoOverrides.value[key]
        if (!hasArtistPhoto(dto, override)) {
            return null
        }
        val baseVersion = maxOfNonZero(dto.photoVersion, override?.version)
        val bump = override?.bump ?: 0L
        val version = buildVersionString(baseVersion, bump, artist, retryAllowed)
        return if (version.isNullOrBlank()) {
            null
        } else {
            // Remember the server version so a later same-version write can bump the local counter.
            if (override == null && dto.photoVersion > 0L) {
                artistPhotoOverrides.update { it + (key to ArtistPhotoOverride(version = dto.photoVersion, bump = 0L)) }
            }
            ServerUrls.artistPhoto(session.baseUrl, artist.name, version)
        }
    }

    private fun hasArtistPhoto(dto: ArtistPhotoDto, override: ArtistPhotoOverride?): Boolean =
        dto.photoUrl.isNotBlank() || dto.photoVersion > 0L || override?.version != null || override?.bump != 0L

    private suspend fun readArtistPhotoWithRetry(artist: Artist, retryAllowed: Boolean): ArtistPhotoDto? {
        val first = artistPhoto(artist)
        if (first != null || !retryAllowed) return first
        delay(RETRY_DELAY_MS)
        return artistPhoto(artist)
    }

    private suspend fun buildVersionString(
        baseVersion: Long?,
        bump: Long,
        artist: Artist,
        retryAllowed: Boolean,
    ): String? = if (baseVersion != null) {
        if (bump > 0L) "$baseVersion-$bump" else baseVersion.toString()
    } else if (bump > 0L) {
        "bump-$bump"
    } else if (retryAllowed) {
        delay(RETRY_DELAY_MS)
        val retry = artistPhoto(artist)
        if (retry == null || retry.photoUrl.isBlank() || retry.photoVersion <= 0L) {
            null
        } else {
            retry.photoVersion.toString()
        }
    } else {
        null
    }

    /** Applies a candidate or uploaded image to a track ([C2]). */
    suspend fun updateTrackCover(track: Track, imageBytes: ByteArray, contentType: String): CoverEditResult {
        val body = imageBytes.toRequestBody(contentType.toMediaType())
        return deviceWrite { api ->
            val response = api.updateTrackCover(track.id, body)
            if (!response.ok) {
                CoverEditResult.Failed("The server refused the cover update", code = "update_refused")
            } else {
                CoverEditResult.Ok(response.size)
            }
        }
    }

    /** Removes a track cover ([C3]). */
    suspend fun removeTrackCover(track: Track): CoverEditResult = deviceWrite { api ->
        val response = api.removeTrackCover(track.id)
        if (!response.ok) {
            CoverEditResult.Failed("The server refused the cover update", code = "update_refused")
        } else {
            CoverEditResult.Ok()
        }
    }

    /** Applies an image to every track of an album ([C4]). */
    suspend fun updateAlbumCover(album: Album, imageBytes: ByteArray, contentType: String): CoverEditResult {
        if (album.tracks.size > MAX_ALBUM_TRACKS) {
            return CoverEditResult.Failed(
                "Album too large",
                status = 400,
                code = "album_too_large",
            )
        }
        val body = imageBytes.toRequestBody(contentType.toMediaType())
        return deviceWrite { api ->
            val response = api.updateAlbumCover(album.artist, album.title, body)
            when {
                response.updated > 0 -> CoverEditResult.Ok()

                response.failed.isNotEmpty() -> {
                    val first = response.failed.first()
                    CoverEditResult.Failed(
                        first.error,
                        status = first.status.takeIf { it > 0 },
                        code = first.code,
                    )
                }

                else -> CoverEditResult.Failed(
                    "Album not found",
                    status = 400,
                    code = "album_not_found",
                )
            }
        }
    }

    /** Applies a candidate image to an artist photo via device-token fork route ([C5]). */
    suspend fun updateArtistPhotoFromUrlFork(artist: Artist, url: String): CoverEditResult = deviceWrite { api ->
        // The fork's device-token route expects a raw PUT; we don't have a from_url variant there,
        // so download the image bytes and upload them. The server contract says [C5] is RAW body.
        when (val download = downloader.download(url)) {
            is ImageDownloadResult.Ok -> {
                val response = api.updateArtistPhoto(
                    artist.name,
                    download.bytes.toRequestBody(download.contentType.toMediaType()),
                )
                if (!response.ok) {
                    CoverEditResult.Failed(
                        "The server refused the photo update",
                        code = "update_refused",
                    )
                } else {
                    CoverEditResult.Ok(response.photoVersion)
                }
            }

            is ImageDownloadResult.TooLarge -> CoverEditResult.Failed(
                "Image too large",
                status = 413,
                code = "image_too_large",
            )

            is ImageDownloadResult.UnsupportedFormat -> CoverEditResult.Failed(
                "Not an image",
                status = 415,
                code = "unsupported_format",
            )

            is ImageDownloadResult.Failed -> CoverEditResult.Failed(download.message)
        }
    }

    /** Applies a candidate image to an artist photo on the stock server via web session. */
    suspend fun updateArtistPhotoFromUrlStock(artist: Artist, url: String, source: String): CoverEditResult =
        webSessionWrite { api ->
            val response = api.setArtistArtFromUrl(
                mapOf(
                    "name" to artist.name,
                    "kind" to "photo",
                    "image_url" to url,
                    "source" to source,
                ),
            )
            if (response.isSuccessful) {
                CoverEditResult.Ok()
            } else {
                mapWebError(response)
            }
        }

    /** Uploads a custom image as an artist photo. */
    suspend fun uploadArtistPhoto(artist: Artist, imageBytes: ByteArray, contentType: String): CoverEditResult {
        val body = imageBytes.toRequestBody(contentType.toMediaType())
        val result = when {
            forkSupported.value == true -> deviceWrite { api ->
                val response = api.updateArtistPhoto(artist.name, body)
                if (!response.ok) {
                    CoverEditResult.Failed(
                        "The server refused the photo update",
                        code = "update_refused",
                    )
                } else {
                    CoverEditResult.Ok(response.photoVersion)
                }
            }

            webStore.current != null -> webSessionWrite { api ->
                val response = api.uploadArtistArt(artist.name, "photo", "upload", body)
                if (response.isSuccessful) {
                    CoverEditResult.Ok()
                } else {
                    mapWebError(response)
                }
            }

            else -> CoverEditResult.WebSessionExpired
        }
        return result
    }

    /** Removes an artist photo. */
    suspend fun removeArtistPhoto(artist: Artist): CoverEditResult {
        val result = when {
            forkSupported.value == true -> deviceWrite { api ->
                val response = api.removeArtistPhoto(artist.name)
                if (!response.ok) {
                    CoverEditResult.Failed(
                        "The server refused the photo update",
                        code = "update_refused",
                    )
                } else {
                    CoverEditResult.Ok()
                }
            }

            webStore.current != null -> webSessionWrite { api ->
                val response = api.removeArtistArt(artist.name, "photo")
                if (response.isSuccessful) {
                    CoverEditResult.Ok()
                } else {
                    mapWebError(response)
                }
            }

            else -> CoverEditResult.WebSessionExpired
        }
        return result
    }

    /** Bumps the local cover revision for [track] so versioned URLs refresh. */
    suspend fun bumpTrackRevision(track: Track) {
        library.bumpCoverRevision(track.id)
    }

    /** Bumps every track of [album] so the new album cover appears immediately. */
    suspend fun bumpAlbumRevisions(album: Album) {
        library.bumpCoverRevisions(album.tracks.map { it.id })
    }

    /**
     * Records an in-memory version override for [artist]'s photo.
     *
     * When [version] is null (e.g. the stock web-session path) a local counter is bumped
     * so the URL still changes and Coil drops its cache entry.
     */
    suspend fun bumpArtistPhoto(artist: Artist, version: Long? = null) {
        val key = artistMergeKey(artist.name)
        artistPhotoOverrides.update { current ->
            val existing = current[key]
            val newVersion = maxOfNonZero(version, existing?.version)
            val sameVersion = newVersion != null && newVersion == existing?.version
            val newBump = if (version == null || sameVersion) {
                (existing?.bump ?: 0L) + 1L
            } else {
                0L
            }
            current + (key to ArtistPhotoOverride(version = newVersion, bump = newBump))
        }
    }

    /** Notifies observers that [artist]'s photo may have changed, optionally with the new [version]. */
    suspend fun signalArtistPhotoChanged(artist: Artist, version: Long? = null) {
        _artistPhotoChanged.emit(ArtistPhotoChange(artist.name, version))
    }

    /** Downloads and validates a candidate image. */
    suspend fun downloadImageBytes(url: String): ImageDownloadResult = downloader.download(url)

    private suspend fun <T> withProgress(block: suspend () -> T): T {
        progress.value = CoverEditProgress(true)
        return try {
            block()
        } finally {
            progress.value = CoverEditProgress(false)
        }
    }

    private suspend fun <T> deviceApiCall(block: suspend (DowntifyApi) -> T): T {
        val session = sessions.current ?: throw IOException("Not paired")
        val api = apis.create(session.baseUrl)
        return block(api)
    }

    private suspend fun <T> webApiCall(block: suspend (WebApi) -> T): T {
        val session = sessions.current ?: throw IOException("Not paired")
        val api = apis.createWeb(session.baseUrl)
        return block(api)
    }

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private suspend fun deviceWrite(block: suspend (DowntifyApi) -> CoverEditResult): CoverEditResult {
        val session = sessions.current ?: return CoverEditResult.Failed("Not paired")
        return try {
            progress.value = CoverEditProgress(true)
            block(apis.create(session.baseUrl))
        } catch (e: HttpException) {
            mapHttpError(e)
        } catch (e: IOException) {
            CoverEditResult.Failed("Can't reach the server")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Device cover write failed", e)
            CoverEditResult.Failed(e.message ?: "Request failed")
        } finally {
            progress.value = CoverEditProgress(false)
        }
    }

    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    private suspend fun webSessionWrite(block: suspend (ArtistPhotoSessionApi) -> CoverEditResult): CoverEditResult {
        val session = sessions.current ?: return CoverEditResult.Failed("Not paired")
        return try {
            progress.value = CoverEditProgress(true)
            block(apis.createArtistPhotoSession(session.baseUrl))
        } catch (e: HttpException) {
            when (e.code()) {
                401, 403 -> {
                    // The stored browser session is missing or expired: forget it so the UI asks
                    // to sign in again, then retry on the stock path.
                    webStore.clear()
                    CoverEditResult.WebSessionExpired
                }

                else -> mapHttpError(e)
            }
        } catch (e: IOException) {
            CoverEditResult.Failed("Can't reach the server")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Web-session photo write failed", e)
            CoverEditResult.Failed(e.message ?: "Request failed")
        } finally {
            progress.value = CoverEditProgress(false)
        }
    }

    private fun mapHttpError(e: HttpException): CoverEditResult {
        val status = e.code()
        val code = parseErrorCode(e)
        Log.w(TAG, "Cover write failed: HTTP $status (code ${code ?: "unknown"})")
        return when (status) {
            401 -> CoverEditResult.Failed(
                "Sign in to the server again",
                status = status,
                code = code ?: "unauthorized",
            )

            403 -> {
                if (code == "admin_required") {
                    CoverEditResult.AdminRequired
                } else {
                    CoverEditResult.Failed("Forbidden", status = status, code = code)
                }
            }

            404 -> CoverEditResult.Failed(
                "Not found",
                status = status,
                code = code ?: "not_found",
            )

            409 -> if (code == "file_not_writable") {
                CoverEditResult.Failed(
                    "File is locked or read-only",
                    status = status,
                    code = code,
                )
            } else {
                CoverEditResult.Failed("Conflict", status = status, code = code)
            }

            413 -> CoverEditResult.Failed("Image too large", status = status, code = code)

            415, 422 -> CoverEditResult.Failed("Not an image", status = status, code = code)

            else -> CoverEditResult.Failed(
                "HTTP $status",
                status = status,
                code = code,
            )
        }
    }

    private fun mapWebError(response: Response<*>): CoverEditResult {
        val status = response.code()
        val code = parseErrorCode(response)
        Log.w(TAG, "Artist photo write failed: HTTP $status (code ${code ?: "unknown"})")
        return when (status) {
            401, 403 -> {
                // The stored browser session is missing or expired: forget it so the UI asks
                // to sign in again, then retry on the stock path.
                webStore.clear()
                CoverEditResult.WebSessionExpired
            }

            else -> CoverEditResult.Failed(
                "HTTP $status",
                status = status,
                code = code,
            )
        }
    }

    private fun CoverCandidatesDto.toResult(): CoverCandidatesResult =
        CoverCandidatesResult.Ok(items.map { it.toModel() }.withAppleMusicDefault())

    private fun CoverCandidateDto.toModel() = CoverCandidate(
        source = source,
        url = url,
        width = width,
        height = height,
    )

    private fun ArtistPhotoCandidateDto.toModel() = CoverCandidate(
        source = source,
        url = imageUrl,
        width = null,
        height = null,
    )

    /**
     * Moves the Apple Music (`itunes`) candidate to the front, marks it as the
     * default choice, and keeps the server's order for everything else.
     * When no Apple Music candidate is present the list is returned unchanged.
     */
    private fun List<CoverCandidate>.withAppleMusicDefault(): List<CoverCandidate> {
        val defaultIndex = indexOfFirst { it.source.equals("itunes", ignoreCase = true) }
        if (defaultIndex < 0) return this
        return mapIndexed { index, candidate ->
            candidate.copy(isDefault = index == defaultIndex)
        }.let { marked ->
            listOf(marked[defaultIndex]) + marked.filterIndexed { index, _ -> index != defaultIndex }
        }
    }

    private companion object {
        const val TAG = "CoverEditRepository"
        const val MAX_ALBUM_TRACKS = 200
        const val RETRY_DELAY_MS = 250L
        const val MAX_PLAYLIST_CANDIDATE_TRACKS = 5
        const val MAX_PLAYLIST_CANDIDATES = 24
    }
}

private fun parseErrorCode(e: HttpException): String? = e.response()?.let { parseErrorCode(it) }

private fun parseErrorCode(response: Response<*>): String? = runCatching {
    response.errorBody()?.string()?.let { body ->
        NetworkJson.decodeFromString(ErrorResponseDto.serializer(), body).detail?.code
    }
}.getOrNull()

private fun maxOfNonZero(a: Long?, b: Long?): Long? = maxOfNullable(a?.takeIf { it > 0L }, b?.takeIf { it > 0L })

private fun maxOfNullable(a: Long?, b: Long?): Long? = when {
    a == null -> b
    b == null -> a
    else -> maxOf(a, b)
}
