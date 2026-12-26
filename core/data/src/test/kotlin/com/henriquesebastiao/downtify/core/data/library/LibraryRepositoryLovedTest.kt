package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.data.db.AddedArtistDao
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.data.db.LovedArtistDao
import com.henriquesebastiao.downtify.core.data.db.TrackEntity
import com.henriquesebastiao.downtify.core.model.Artist
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryRepositoryLovedTest {

    private fun entity(id: String, albumArtist: String, artistId: String) = TrackEntity(
        id = id,
        file = "$albumArtist - $id.flac",
        title = "Song $id",
        artist = albumArtist,
        artists = listOf(albumArtist),
        album = "Album",
        albumArtist = albumArtist,
        albumId = "alb-$id",
        artistId = artistId,
        trackNumber = 1,
        year = "2024",
        duration = 200.0,
        codec = "flac",
        bitrate = 900_000,
        sampleRate = 44_100,
        channels = 2,
        size = 1_000,
        added = 1,
        hasCover = true,
        playlists = emptyList(),
    )

    private fun mockDb(dao: LovedArtistDao): DowntifyDatabase {
        val db = mockk<DowntifyDatabase>()
        every { db.tracks().observeAll() } returns flowOf(
            listOf(
                entity("s1", "Arcangel", "a1"),
                entity("s2", "Arcángel", "a2"),
            ),
        )
        every { db.playlists().observeAll() } returns flowOf(emptyList())
        every { db.likes().observeIds() } returns flowOf(emptyList())
        every { db.trackPlays().observeAll() } returns flowOf(emptyList())
        every { db.lovedArtists() } returns dao
        every { db.addedArtists() } returns mockk<AddedArtistDao>(relaxed = true)
        return db
    }

    @Test
    fun `loved state and toggle use the folded canonical id`() = runTest {
        val dao = mockk<LovedArtistDao>(relaxed = true)
        every { dao.observeIds() } returns flowOf(listOf("a2"))
        val repository = LibraryRepository(mockDb(dao), mockk(), mockk(), mockk(), backgroundScope)
        repository.library.filterNotNull().first()

        assertTrue(repository.isLoved("a1").first())
        assertTrue(repository.isLoved("a2").first())

        val aliasArtist = Artist("a1", "Arcangel", emptyList(), emptyList())
        repository.toggleLoved(aliasArtist)

        coVerify { dao.delete("a2") }
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `loving an alias writes the canonical id and name`() = runTest {
        val dao = mockk<LovedArtistDao>(relaxed = true)
        every { dao.observeIds() } returns flowOf(emptyList())
        val repository = LibraryRepository(mockDb(dao), mockk(), mockk(), mockk(), backgroundScope)
        repository.library.filterNotNull().first()

        assertFalse(repository.isLoved("a1").first())

        val aliasArtist = Artist("a1", "Arcangel", emptyList(), emptyList())
        repository.toggleLoved(aliasArtist)

        coVerify {
            dao.upsert(match { it.artistId == "a2" && it.name == "Arcángel" })
        }
        coVerify(exactly = 0) { dao.delete(any()) }
    }
}
