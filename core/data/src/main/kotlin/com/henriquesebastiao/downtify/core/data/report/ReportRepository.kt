package com.henriquesebastiao.downtify.core.data.report

import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.dto.ReportRequestDto
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException

/** The result of asking the server to queue a track report. */
sealed interface ReportResult {
    /** The server queued a new report; [reportId] is its id. */
    data class Sent(val reportId: String) : ReportResult

    /** An open report for this track and user already exists; [reportId] is the existing id. */
    data class Duplicate(val reportId: String) : ReportResult

    /** The report could not be sent; [reason] is a stable code the UI can turn into a message. */
    data class Failed(val reason: String) : ReportResult
}

/**
 * Sends track reports to the server's queue when the paired server supports it.
 * The call is authenticated by the existing [AuthInterceptor] via the device token.
 */
@Singleton
class ReportRepository @Inject constructor(private val sessions: SessionStore, private val apis: ApiFactory) {
    suspend fun send(trackId: String, reason: String, note: String): ReportResult {
        val session = sessions.current ?: return ReportResult.Failed(UNAVAILABLE)
        val body = ReportRequestDto(
            trackId = trackId,
            reason = reason,
            note = note.take(MAX_NOTE_LENGTH),
        )
        return try {
            val response = apis.create(session.baseUrl).createReport(body)
            when (response.code()) {
                HTTP_CREATED -> ReportResult.Sent(response.body()?.id ?: "")
                HTTP_OK -> ReportResult.Duplicate(response.body()?.id ?: "")
                HTTP_NOT_FOUND -> ReportResult.Failed(TRACK_NOT_FOUND)
                HTTP_UNPROCESSABLE -> ReportResult.Failed(INVALID)
                HTTP_TOO_MANY_REQUESTS -> ReportResult.Failed(RATE_LIMITED)
                else -> ReportResult.Failed(UNAVAILABLE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            ReportResult.Failed(NETWORK)
        } catch (_: HttpException) {
            ReportResult.Failed(UNAVAILABLE)
        } catch (_: SerializationException) {
            ReportResult.Failed(UNAVAILABLE)
        }
    }

    private companion object {
        const val MAX_NOTE_LENGTH = 2_000
        const val HTTP_CREATED = 201
        const val HTTP_OK = 200
        const val HTTP_NOT_FOUND = 404
        const val HTTP_UNPROCESSABLE = 422
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val UNAVAILABLE = "unavailable"
        const val TRACK_NOT_FOUND = "track_not_found"
        const val INVALID = "invalid"
        const val RATE_LIMITED = "rate_limited"
        const val NETWORK = "network"
    }
}
