package com.henriquesebastiao.downtify.core.model

/**
 * Builds the text the user shares when reporting a problem with a track.
 * Pure logic: no Android imports, so it lives in `:core:model` and is easy
 * to unit-test. Missing or blank fields are left out instead of showing
 * placeholders.
 */
fun buildReportText(
    track: Track,
    reasonLabel: String,
    serverUrl: String?,
    username: String?,
    note: String = "",
): String = buildString {
    appendLine("Downtify report: $reasonLabel")
    appendLine()
    appendLine("Track: ${track.displayTitle} — ${track.displayArtist}")
    if (track.album.isNotBlank()) {
        appendLine("Album: ${track.album}")
    }
    appendLine("File: ${track.file}")
    appendLine("Track ID: ${track.id}")
    if (!serverUrl.isNullOrBlank()) {
        appendLine("Server: $serverUrl")
    }
    if (!username.isNullOrBlank()) {
        appendLine("User: $username")
    }
    if (note.isNotBlank()) {
        appendLine()
        appendLine("Note: $note")
    }
}.trimEnd()
