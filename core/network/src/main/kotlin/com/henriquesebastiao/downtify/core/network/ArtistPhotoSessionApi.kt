package com.henriquesebastiao.downtify.core.network

import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Stock-server artist photo writes: these routes need a browser session cookie
 * (admin scope). Kept separate from [WebApi] so the web-session client is used.
 */
interface ArtistPhotoSessionApi {
    @POST("api/artists/art/from_url")
    suspend fun setArtistArtFromUrl(@Body body: Map<String, String>): Response<Unit>

    @POST("api/artists/art/upload")
    suspend fun uploadArtistArt(
        @Query("name") name: String,
        @Query("kind") kind: String,
        @Query("source") source: String,
        @Body body: RequestBody,
    ): Response<Unit>

    @DELETE("api/artists/art")
    suspend fun removeArtistArt(@Query("name") name: String, @Query("kind") kind: String): Response<Unit>
}
