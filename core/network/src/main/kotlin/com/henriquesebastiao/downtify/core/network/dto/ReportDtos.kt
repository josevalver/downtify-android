package com.henriquesebastiao.downtify.core.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// `POST /api/v1/reports`, on servers whose capabilities include reports. Every field has a
// default so the app tolerates extra fields and missing optional ones.

/** Request body for `POST /api/v1/reports`. */
@Serializable
data class ReportRequestDto(@SerialName("track_id") val trackId: String, val reason: String, val note: String = "")

/** Response body for `POST /api/v1/reports`. */
@Serializable
data class ReportResponseDto(val id: String = "", val state: String = "")
