package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.dto.AlbumCoverUpdateResponseDto
import com.henriquesebastiao.downtify.core.network.dto.ArtistAddListDto
import com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoCandidateDto
import com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoDto
import com.henriquesebastiao.downtify.core.network.dto.ArtistPhotoUpdateResponseDto
import com.henriquesebastiao.downtify.core.network.dto.AuthStatusDto
import com.henriquesebastiao.downtify.core.network.dto.BlockArtistRequest
import com.henriquesebastiao.downtify.core.network.dto.CoverCandidateDto
import com.henriquesebastiao.downtify.core.network.dto.CoverCandidatesDto
import com.henriquesebastiao.downtify.core.network.dto.CoverUpdateResponseDto
import com.henriquesebastiao.downtify.core.network.dto.DiscoverArtistsDto
import com.henriquesebastiao.downtify.core.network.dto.DiscoverCollectionsDto
import com.henriquesebastiao.downtify.core.network.dto.DiscoverRequest
import com.henriquesebastiao.downtify.core.network.dto.LibraryPageDto
import com.henriquesebastiao.downtify.core.network.dto.LikeRequest
import com.henriquesebastiao.downtify.core.network.dto.LikeResponse
import com.henriquesebastiao.downtify.core.network.dto.LikesDto
import com.henriquesebastiao.downtify.core.network.dto.ListenRequest
import com.henriquesebastiao.downtify.core.network.dto.LoudnessDto
import com.henriquesebastiao.downtify.core.network.dto.LyricsDto
import com.henriquesebastiao.downtify.core.network.dto.MeResponse
import com.henriquesebastiao.downtify.core.network.dto.PairRequest
import com.henriquesebastiao.downtify.core.network.dto.PairResponse
import com.henriquesebastiao.downtify.core.network.dto.PlaybackActivityRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import com.henriquesebastiao.downtify.core.network.dto.PlaylistFavoriteRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistFavoriteResponse
import com.henriquesebastiao.downtify.core.network.dto.PlaylistRenameRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistTransferRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistVisibilityRequest
import com.henriquesebastiao.downtify.core.network.dto.PodcastEpisodeDto
import com.henriquesebastiao.downtify.core.network.dto.PodcastEpisodesDto
import com.henriquesebastiao.downtify.core.network.dto.PodcastPlaybackRequest
import com.henriquesebastiao.downtify.core.network.dto.PodcastShowDto
import com.henriquesebastiao.downtify.core.network.dto.ReportRequestDto
import com.henriquesebastiao.downtify.core.network.dto.ReportResponseDto
import com.henriquesebastiao.downtify.core.network.dto.ServerInfoDto
import com.henriquesebastiao.downtify.core.network.dto.SignInRequest
import com.henriquesebastiao.downtify.core.network.dto.TrackMetadataBatchRequest
import com.henriquesebastiao.downtify.core.network.dto.TrackMetadataBatchResponse
import com.henriquesebastiao.downtify.core.network.dto.UserListDto
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The server routes this app uses — only those in the mobile client contract
 * (`~/git/downtify/docs/mobile-client-contract.md`). Paths are relative so a
 * base URL with a path (a reverse proxy) works.
 */
@Suppress("TooManyFunctions")
interface DowntifyApi {
    @GET("api/server/info")
    suspend fun serverInfo(): ServerInfoDto

    @GET("api/auth/status")
    suspend fun authStatus(): AuthStatusDto

    @POST("api/auth/pair")
    suspend fun pair(@Body body: PairRequest): PairResponse

    @POST("api/auth/token")
    suspend fun signIn(@Body body: SignInRequest): PairResponse

    @GET("api/v1/library")
    suspend fun library(
        @Query("since") since: Long,
        @Query("refresh") refresh: Boolean? = null,
    ): Response<LibraryPageDto>

    @GET("api/v1/playlists")
    suspend fun playlists(): List<PlaylistDto>

    @POST("api/v1/playlists/rename")
    suspend fun renamePlaylist(@Body body: PlaylistRenameRequest)

    @DELETE("api/v1/playlists")
    suspend fun deletePlaylist(@Query("name") name: String)

    @PUT("api/v1/playlists/favorite")
    suspend fun setPlaylistFavorite(@Body body: PlaylistFavoriteRequest): PlaylistFavoriteResponse

    @PUT("api/v1/playlists/cover")
    suspend fun updatePlaylistCover(@Query("name") name: String, @Body body: RequestBody)

    @DELETE("api/v1/playlists/cover")
    suspend fun removePlaylistCover(@Query("name") name: String)

    @POST("api/v1/playlists/visibility")
    suspend fun setPlaylistVisibility(@Body body: PlaylistVisibilityRequest)

    @POST("api/v1/playlists/transfer")
    suspend fun transferPlaylist(@Body body: PlaylistTransferRequest)

    @GET("api/v1/usernames")
    suspend fun usernames(): UserListDto

    @GET("api/v1/likes")
    suspend fun likes(): LikesDto

    @PUT("api/v1/likes")
    suspend fun setLike(@Body body: LikeRequest): LikeResponse

    @GET("api/v1/tracks/{id}/lyrics")
    suspend fun lyrics(@Path("id") trackId: String): LyricsDto

    @GET("api/v1/tracks/{id}/loudness")
    suspend fun loudness(@Path("id") trackId: String): LoudnessDto

    @PATCH("api/v1/tracks/metadata/batch")
    suspend fun editTracksMetadataBatch(@Body body: TrackMetadataBatchRequest): TrackMetadataBatchResponse

    @GET("api/me")
    suspend fun me(): MeResponse

    @POST("api/activity/playback")
    suspend fun reportPlayback(@Body body: PlaybackActivityRequest): Response<Unit>

    @POST("api/discover/listens")
    suspend fun reportListen(@Body body: ListenRequest): Response<Unit>

    // Track reports (servers with `capabilities.reports`; stock servers answer 404).

    @POST("api/v1/reports")
    suspend fun createReport(@Body body: ReportRequestDto): Response<ReportResponseDto>

    // Cover editing (fork image only; stock servers answer 404 and the UI hides the editors).

    @GET("api/v1/tracks/{id}/cover/candidates")
    suspend fun trackCoverCandidates(@Path("id") trackId: String, @Query("limit") limit: Int = 12): CoverCandidatesDto

    @PUT("api/v1/tracks/{id}/cover")
    suspend fun updateTrackCover(@Path("id") trackId: String, @Body body: RequestBody): CoverUpdateResponseDto

    @DELETE("api/v1/tracks/{id}/cover")
    suspend fun removeTrackCover(@Path("id") trackId: String): CoverUpdateResponseDto

    @PUT("api/v1/albums/cover")
    suspend fun updateAlbumCover(
        @Query("album_artist") albumArtist: String,
        @Query("album") album: String,
        @Body body: RequestBody,
    ): AlbumCoverUpdateResponseDto

    // Artist photo (fork image has device-token wrappers; stock server uses web-session routes).

    @GET("api/v1/artists/{name}/photo")
    suspend fun artistPhoto(@Path("name") name: String): ArtistPhotoDto

    @PUT("api/v1/artists/{name}/photo")
    suspend fun updateArtistPhoto(@Path("name") name: String, @Body body: RequestBody): ArtistPhotoUpdateResponseDto

    @DELETE("api/v1/artists/{name}/photo")
    suspend fun removeArtistPhoto(@Path("name") name: String): ArtistPhotoUpdateResponseDto

    // Added artists (servers with `capabilities.artist_adds`; stock servers answer 404).

    @GET("api/v1/artists/added")
    suspend fun artistAdds(
        @Query("limit") limit: Int? = null,
        @Query("before") before: String? = null,
    ): ArtistAddListDto
}
