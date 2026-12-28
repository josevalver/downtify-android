package com.henriquesebastiao.downtify.core.network.dto

import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.LibraryPage
import com.henriquesebastiao.downtify.core.model.LrcParser
import com.henriquesebastiao.downtify.core.model.Lyrics
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.Transcoding
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Wire shapes of the mobile client contract (api_version 1). Unknown fields are
// ignored and missing ones take the defaults below, so additions on the server
// side never break the app.

@Serializable
data class ServerInfoDto(
    @SerialName("server_id") val serverId: String = "",
    val name: String = "",
    val product: String = "",
    val version: String = "",
    @SerialName("api_version") val apiVersion: Int = 0,
    @SerialName("require_sign_in") val requireSignIn: Boolean = false,
    @SerialName("library_only") val libraryOnly: Boolean = false,
    val capabilities: CapabilitiesDto = CapabilitiesDto(),
) {
    fun toModel() = ServerInfo(
        serverId,
        name,
        product,
        version,
        apiVersion,
        requireSignIn,
        capabilities.toModel(),
        libraryOnly,
    )

    companion object {
        fun from(info: ServerInfo) = ServerInfoDto(
            serverId = info.serverId,
            name = info.name,
            product = info.product,
            version = info.version,
            apiVersion = info.apiVersion,
            requireSignIn = info.requireSignIn,
            libraryOnly = info.libraryOnly,
            capabilities = info.capabilities.let { c ->
                CapabilitiesDto(
                    transcoding = TranscodingDto(
                        c.transcoding.available,
                        c.transcoding.formats,
                        c.transcoding.bitrates,
                    ),
                    signedUrls = c.signedUrls,
                    pairing = c.pairing,
                    podcasts = c.podcasts,
                    discover = c.discover,
                    lyrics = c.lyrics,
                    librarySync = c.librarySync,
                    passwordSignIn = c.passwordSignIn,
                    reports = c.reports,
                    artistAdds = c.artistAdds,
                    playlistEditing = c.playlistEditing,
                    playlistDelete = c.playlistDelete,
                )
            },
        )
    }
}

@Serializable
data class CapabilitiesDto(
    val transcoding: TranscodingDto = TranscodingDto(),
    @SerialName("signed_urls") val signedUrls: Boolean = false,
    val pairing: Boolean = false,
    val podcasts: Boolean = false,
    val discover: Boolean = false,
    val lyrics: Boolean = false,
    @SerialName("library_sync") val librarySync: Boolean = false,
    /** Missing on servers older than `POST /api/auth/token`, and false while sign-in is turned off. */
    @SerialName("password_sign_in") val passwordSignIn: Boolean = false,
    /** Missing on servers without a reports queue; default keeps older servers and existing tests working. */
    val reports: Boolean = false,
    /** Missing on servers without the added-artists table; default keeps older servers and tests working. */
    @SerialName("artist_adds") val artistAdds: Boolean = false,
    /** Missing on servers without the fork playlist-management routes. */
    @SerialName("playlist_editing") val playlistEditing: Boolean = false,
    /** Missing on servers without the playlist delete route. */
    @SerialName("playlist_delete") val playlistDelete: Boolean = false,
) {
    fun toModel() = Capabilities(
        transcoding.toModel(),
        signedUrls,
        pairing,
        podcasts,
        discover,
        lyrics,
        librarySync,
        passwordSignIn,
        reports,
        artistAdds,
        playlistEditing,
        playlistDelete,
    )
}

@Serializable
data class TranscodingDto(
    val available: Boolean = false,
    val formats: List<String> = emptyList(),
    val bitrates: List<Int> = emptyList(),
) {
    fun toModel() = Transcoding(available, formats, bitrates)
}

@Serializable
data class PairRequest(
    val code: String,
    @SerialName("device_name") val deviceName: String,
    val platform: String = "android",
)

/** `POST /api/auth/token`: sign in with the account's password instead of a pairing code. */
@Serializable
data class SignInRequest(
    val username: String,
    val password: String,
    @SerialName("device_name") val deviceName: String,
    val platform: String = "android",
)

/** `POST /api/auth/pair` and `POST /api/auth/token`. */
@Serializable
data class PairResponse(
    val token: String,
    val device: DeviceDto,
    val server: PairedServerDto = PairedServerDto(),
    /** Who showed the code or signed in (servers with accounts, 3.2+); the device belongs to them. */
    val user: UserDto? = null,
)

@Serializable
data class UserDto(val username: String = "", val role: String = "")

/** `POST /api/stream/prefetch`: warm the server's stream cache for a video. */
@Serializable
data class PrefetchRequestDto(@SerialName("video_id") val videoId: String)

/** `GET /api/me`. */
@Serializable
data class MeResponse(val user: UserDto? = null)

/** `POST /api/activity/playback`: what this player is doing, for the admins' Activity page. */
@Serializable
data class PlaybackActivityRequest(
    val player: String,
    val state: String,
    val track: ActivityTrackDto = ActivityTrackDto(),
    val position: Int = 0,
)

/** Empty (`{}`) with `stopped`. */
@Serializable
data class ActivityTrackDto(
    @SerialName("track_id") val trackId: String? = null,
    /** A podcast episode's library path, for what has no track id. */
    val file: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val duration: Int? = null,
)

@Serializable
data class DeviceDto(val id: String = "", val name: String = "")

@Serializable
data class PairedServerDto(@SerialName("server_id") val serverId: String = "", val name: String = "")

@Serializable
data class AuthStatusDto(
    @SerialName("require_sign_in") val requireSignIn: Boolean = false,
    @SerialName("signed_in") val signedIn: Boolean = false,
    val via: String? = null,
    val device: DeviceDto? = null,
)

@Serializable
data class LibraryPageDto(
    val cursor: Long = 0,
    val full: Boolean = false,
    val tracks: List<TrackDto> = emptyList(),
    val deleted: List<String> = emptyList(),
) {
    fun toModel() = LibraryPage(cursor, full, tracks.map { it.toModel() }, deleted)
}

@Serializable
data class TrackDto(
    val id: String,
    val file: String = "",
    val title: String = "",
    val artist: String = "",
    val artists: List<String> = emptyList(),
    val album: String = "",
    @SerialName("album_artist") val albumArtist: String = "",
    @SerialName("album_id") val albumId: String = "",
    @SerialName("artist_id") val artistId: String = "",
    @SerialName("track_number") val trackNumber: Int = 0,
    val year: String = "",
    val duration: Double = 0.0,
    val codec: String = "",
    val bitrate: Int = 0,
    @SerialName("sample_rate") val sampleRate: Int = 0,
    val channels: Int = 0,
    val size: Long = 0,
    val added: Long = 0,
    @SerialName("has_cover") val hasCover: Boolean = false,
    val playlists: List<String> = emptyList(),
    @SerialName("cover_revision") val coverRevision: Long = size,
) {
    fun toModel() = Track(
        id = id,
        file = file,
        title = title,
        artist = artist,
        artists = artists,
        album = album,
        albumArtist = albumArtist,
        albumId = albumId,
        artistId = artistId,
        trackNumber = trackNumber,
        year = year,
        duration = duration,
        codec = codec,
        bitrate = bitrate,
        sampleRate = sampleRate,
        channels = channels,
        size = size,
        added = added,
        hasCover = hasCover,
        playlists = playlists,
        coverRevision = coverRevision,
    )
}

@Serializable
data class CoverCandidateDto(
    val source: String = "",
    val url: String = "",
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class CoverCandidatesDto(val items: List<CoverCandidateDto> = emptyList())

@Serializable
data class CoverUpdateResponseDto(val ok: Boolean = false, val id: String = "", val size: Long = 0)

@Serializable
data class AlbumCoverUpdateResponseDto(
    val updated: Int = 0,
    val failed: List<AlbumCoverUpdateFailureDto> = emptyList(),
)

@Serializable
data class AlbumCoverUpdateFailureDto(
    val id: String = "",
    val error: String = "",
    val status: Int = 0,
    val code: String = "",
)

/** Generic error envelope returned by several server routes. */
@Serializable
data class ErrorResponseDto(val detail: ErrorDetailDto? = null)

@Serializable
data class ErrorDetailDto(val code: String = "", val message: String = "")

@Serializable
data class ArtistPhotoDto(
    @SerialName("photo_url") val photoUrl: String = "",
    @SerialName("photo_version") val photoVersion: Long = 0,
    @SerialName("banner_url") val bannerUrl: String = "",
    @SerialName("banner_version") val bannerVersion: Long = 0,
)

@Serializable
data class ArtistPhotoCandidateDto(
    val source: String = "",
    val name: String = "",
    @SerialName("image_url") val imageUrl: String = "",
)

@Serializable
data class ArtistPhotoUpdateResponseDto(
    val ok: Boolean = false,
    val name: String = "",
    @SerialName("photo_version") val photoVersion: Long = 0,
)

@Serializable
data class PlaylistDto(
    val name: String,
    val liked: Boolean = false,
    val count: Int = 0,
    val cover: String = "",
    @SerialName("track_ids") val trackIds: List<String> = emptyList(),
    val favorite: Boolean? = null,
    @SerialName("display_name") val displayName: String = "",
    val owner: String = "",
    val visibility: String = "private",
    val mine: Boolean = true,
    @SerialName("shared_with_me") val sharedWithMe: Boolean = false,
    @SerialName("can_edit_tracks") val canEditTracks: Boolean = false,
    val manual: Boolean = false,
) {
    fun toModel() = Playlist(
        name = name,
        liked = liked,
        cover = cover,
        trackIds = trackIds,
        favorite = favorite == true,
        displayName = displayName,
        favoriteSupported = favorite != null,
        owner = owner,
        visibility = visibility,
        mine = mine,
        sharedWithMe = sharedWithMe,
        canEditTracks = canEditTracks,
        manual = manual,
    )
}

@Serializable
data class PlaylistFavoriteRequest(val name: String, val favorite: Boolean)

@Serializable
data class PlaylistFavoriteResponse(val name: String = "", val favorite: Boolean = false)

@Serializable
data class LikesDto(@SerialName("track_ids") val trackIds: List<String> = emptyList())

@Serializable
data class LikeRequest(@SerialName("track_id") val trackId: String, val liked: Boolean)

@Serializable
data class LikeResponse(@SerialName("track_id") val trackId: String = "", val liked: Boolean = false)

@Serializable
data class LyricsDto(val synced: String = "", val plain: String = "") {
    fun toModel() = Lyrics(if (synced.isBlank()) emptyList() else LrcParser.parse(synced), plain)
}

@Serializable
data class ListenRequest(
    @SerialName("track_id") val trackId: String,
    @SerialName("play_id") val playId: String,
    /** ISO 8601, UTC. */
    @SerialName("played_at") val playedAt: String,
)

/** `PATCH /api/v1/tracks/metadata/batch`: 1–500 unique track ids, same edits for each. */
@Serializable
data class TrackMetadataBatchRequest(
    @SerialName("track_ids") val trackIds: List<String>,
    val changes: TrackMetadataBatchChanges,
)

/** Metadata fields to rewrite; null fields are omitted from JSON. */
@Serializable
data class TrackMetadataBatchChanges(
    @SerialName("album_artist") val albumArtist: String? = null,
    val artist: String? = null,
    val title: String? = null,
    val album: String? = null,
)

/** Per-track result; failed rows carry the HTTP-like status and error message. */
@Serializable
data class TrackMetadataResult(
    val id: String = "",
    val ok: Boolean = false,
    val status: Int = 0,
    val error: String = "",
)

@Serializable
data class TrackMetadataBatchResponse(val results: List<TrackMetadataResult> = emptyList())

@Serializable
data class PlaylistRenameRequest(val name: String, @SerialName("new_name") val newName: String)

@Serializable
data class PlaylistVisibilityRequest(
    val name: String,
    val visibility: String,
    @SerialName("shared_with") val sharedWith: List<String> = emptyList(),
    val editors: List<String> = emptyList(),
)

@Serializable
data class PlaylistTransferRequest(val name: String, @SerialName("new_owner") val newOwner: String)

@Serializable
data class UserListDto(val usernames: List<String> = emptyList())
