package com.henriquesebastiao.downtify.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistPhotoHeaderStateTest {

    private val fallback = "https://server/cover.jpg"
    private val v1 = "https://server/photo?v=1"
    private val v2 = "https://server/photo?v=2"

    @Test
    fun `displayUrl prefers current photoUrl`() {
        val state = ArtistPhotoHeaderState()

        assertEquals(v1, state.displayUrl(photoUrl = v1, fallbackUrl = fallback))
    }

    @Test
    fun `displayUrl falls back to last good photo when current photoUrl is null`() {
        val state = ArtistPhotoHeaderState(lastGoodPhotoUrl = v1)

        assertEquals(v1, state.displayUrl(photoUrl = null, fallbackUrl = fallback))
    }

    @Test
    fun `displayUrl falls back to fallbackUrl when nothing else exists`() {
        val state = ArtistPhotoHeaderState()

        assertEquals(fallback, state.displayUrl(photoUrl = null, fallbackUrl = fallback))
    }

    @Test
    fun `displayUrl ignores failed photoUrl and falls back to last good`() {
        val state = ArtistPhotoHeaderState(lastGoodPhotoUrl = v1, failedPhotoUrl = v2)

        assertEquals(v1, state.displayUrl(photoUrl = v2, fallbackUrl = fallback))
    }

    @Test
    fun `displayUrl uses fallback when current photoUrl failed and no last good exists`() {
        val state = ArtistPhotoHeaderState(failedPhotoUrl = v2)

        assertEquals(fallback, state.displayUrl(photoUrl = v2, fallbackUrl = fallback))
    }

    @Test
    fun `success of current photoUrl stores it as last good`() {
        val state = ArtistPhotoHeaderState()

        state.onPhotoSuccess(url = v1, currentPhotoUrl = v1)

        assertEquals(v1, state.lastGoodPhotoUrl)
        assertNull(state.failedPhotoUrl)
    }

    @Test
    fun `success of non current url does not change state`() {
        val state = ArtistPhotoHeaderState()

        state.onPhotoSuccess(url = v1, currentPhotoUrl = v2)

        assertNull(state.lastGoodPhotoUrl)
        assertNull(state.failedPhotoUrl)
    }

    @Test
    fun `error of current photoUrl marks it failed and reports once`() {
        val state = ArtistPhotoHeaderState()

        val reported = state.onPhotoError(url = v1, currentPhotoUrl = v1)

        assertTrue(reported)
        assertEquals(v1, state.failedPhotoUrl)
        assertNull(state.lastGoodPhotoUrl)
    }

    @Test
    fun `repeated error of same photoUrl does not report again`() {
        val state = ArtistPhotoHeaderState(failedPhotoUrl = v1)

        val reported = state.onPhotoError(url = v1, currentPhotoUrl = v1)

        assertFalse(reported)
        assertEquals(v1, state.failedPhotoUrl)
    }

    @Test
    fun `error of different photoUrl reports again`() {
        val state = ArtistPhotoHeaderState(failedPhotoUrl = v1)

        val reported = state.onPhotoError(url = v2, currentPhotoUrl = v2)

        assertTrue(reported)
        assertEquals(v2, state.failedPhotoUrl)
    }
}
