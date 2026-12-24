package com.henriquesebastiao.downtify.core.model

/** A release asset from a GitHub release, after the wire format is parsed and filtered. */
data class AppRelease(
    val id: Long,
    val tag: String,
    val name: String,
    val body: String,
    val publishedAt: String,
    val asset: ReleaseAsset,
) {
    /** The short git sha carried in tags such as `debug-a6abf17`. */
    val tagSha: String? = tag.substringAfter("debug-", "").takeIf { it.isNotBlank() }?.lowercase()
}

/** A single APK asset from a GitHub release. */
data class ReleaseAsset(
    val id: Long,
    val name: String,
    val size: Long,
    val contentType: String,
    val digest: String?,
    val downloadUrl: String,
)

/** Result of comparing a fetched release with the running build. */
sealed interface UpdateCheck {
    /** Nothing to do: either no release, the same commit, or the feature is off. */
    data object UpToDate : UpdateCheck

    /** A newer release exists and has not been skipped. */
    data class Available(val release: AppRelease) : UpdateCheck

    /** The network or the server failed; the caller decides whether to show an error. */
    data class Failed(val reason: String) : UpdateCheck
}

/** Parses the tag for a short sha in `debug-<sha>` form. Returns null when there is no sha. */
fun String.tagSha(): String? = substringAfter("debug-", "").takeIf { it.isNotBlank() }?.lowercase()

/** True when the short sha in the tag differs from the running build's sha. */
fun AppRelease.isNewerThan(gitSha: String): Boolean = tagSha != null && tagSha != gitSha.lowercase()
