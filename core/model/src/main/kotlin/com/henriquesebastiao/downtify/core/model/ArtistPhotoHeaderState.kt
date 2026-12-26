package com.henriquesebastiao.downtify.core.model

/**
 * Pure selection and event handling for the artist header photo.
 *
 * Keeps the previous known-good photo so a new URL can load without showing the
 * fallback placeholder, and records a failed photo URL so the display falls back
 * until the ViewModel signals a change or a retry succeeds.
 */
class ArtistPhotoHeaderState(lastGoodPhotoUrl: String? = null, failedPhotoUrl: String? = null) {
    var lastGoodPhotoUrl: String? = lastGoodPhotoUrl
        private set
    var failedPhotoUrl: String? = failedPhotoUrl
        private set

    /**
     * Returns the URL that should currently be displayed.
     *
     * The current [photoUrl] is preferred. If it is the same as the last known
     * failed URL, the last good photo is shown instead. If there is no good photo,
     * the first-track [fallbackUrl] is used.
     */
    fun displayUrl(photoUrl: String?, fallbackUrl: String?): String? {
        val lastGood = lastGoodPhotoUrl
        val failed = failedPhotoUrl
        return if (photoUrl != null && photoUrl != failed) {
            photoUrl
        } else if (lastGood != null) {
            lastGood
        } else {
            fallbackUrl
        }
    }

    /** Records a successful load of the current photo URL. */
    fun onPhotoSuccess(url: String?, currentPhotoUrl: String?) {
        if (url != null && url == currentPhotoUrl) {
            lastGoodPhotoUrl = url
            failedPhotoUrl = null
        }
    }

    /**
     * Records a final error for the current photo URL.
     *
     * Returns `true` the first time this URL fails, so the caller can notify the
     * ViewModel to schedule a single retry. Subsequent failures of the same URL
     * are silently ignored to avoid a retry loop.
     */
    fun onPhotoError(url: String?, currentPhotoUrl: String?): Boolean {
        if (url == null || url != currentPhotoUrl || failedPhotoUrl == url) return false
        failedPhotoUrl = url
        return true
    }
}
