package com.henriquesebastiao.downtify.core.model

/** One row from the server's `GET /api/v1/artists/added` table. */
data class ArtistAdd(
    val artistAddId: String,
    val artistId: String,
    val name: String,
    val state: ArtistAddState,
    val status: ArtistAddStatus,
    val requestedTracks: Int,
    val presentTracks: Int,
    val failedTracks: Int,
    val pendingTracks: Int,
)

/** The server always returns `state: "added"` for rows in this table. */
enum class ArtistAddState {
    Added,
    Unknown,
    ;

    companion object {
        fun of(wire: String): ArtistAddState = when (wire) {
            "added" -> Added
            else -> Unknown
        }
    }
}

/** How far the server has got queuing the artist's requested songs. */
enum class ArtistAddStatus {
    Queued,
    Downloading,
    Downloaded,
    SomeFailed,
    Failed,
    Unknown,
    ;

    companion object {
        fun of(wire: String): ArtistAddStatus = when (wire) {
            "queued" -> Queued
            "downloading" -> Downloading
            "downloaded" -> Downloaded
            "some_failed" -> SomeFailed
            "failed" -> Failed
            else -> Unknown
        }
    }
}
