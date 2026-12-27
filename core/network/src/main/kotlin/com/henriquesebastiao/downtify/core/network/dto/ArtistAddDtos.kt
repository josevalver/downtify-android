package com.henriquesebastiao.downtify.core.network.dto

import com.henriquesebastiao.downtify.core.model.ArtistAdd
import com.henriquesebastiao.downtify.core.model.ArtistAddState
import com.henriquesebastiao.downtify.core.model.ArtistAddStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// `GET /api/v1/artists/added`: server-side added-artist rows. Unknown fields are ignored and
// missing optional ones take the defaults below, so server additions never break the app.

@Serializable
data class ArtistAddListDto(val entries: List<ArtistAddDto> = emptyList(), val next: String? = null)

@Serializable
data class ArtistAddDto(
    @SerialName("artist_add_id") val artistAddId: String = "",
    @SerialName("artist_id") val artistId: String = "",
    val name: String = "",
    val state: String = "",
    val status: String = "",
    @SerialName("requested_tracks") val requestedTracks: Int = 0,
    @SerialName("present_tracks") val presentTracks: Int = 0,
    @SerialName("failed_tracks") val failedTracks: Int = 0,
    @SerialName("pending_tracks") val pendingTracks: Int = 0,
) {
    fun toModel() = ArtistAdd(
        artistAddId = artistAddId,
        artistId = artistId,
        name = name,
        state = ArtistAddState.of(state),
        status = ArtistAddStatus.of(status),
        requestedTracks = requestedTracks,
        presentTracks = presentTracks,
        failedTracks = failedTracks,
        pendingTracks = pendingTracks,
    )
}
