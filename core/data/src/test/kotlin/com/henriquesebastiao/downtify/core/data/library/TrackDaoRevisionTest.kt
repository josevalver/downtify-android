package com.henriquesebastiao.downtify.core.data.library

import androidx.room.Room
import androidx.room.withTransaction
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.data.db.TrackEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackDaoRevisionTest {

    @Test
    fun `batch revision bump updates every listed track inside one transaction`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val name = "revision-bump-test.db"
        context.deleteDatabase(name)
        val db = Room.inMemoryDatabaseBuilder(context, DowntifyDatabase::class.java).build()
        try {
            val tracks = listOf(
                entity("t1", coverRevision = 1),
                entity("t2", coverRevision = 2),
                entity("t3", coverRevision = 0),
                entity("t4", coverRevision = 5),
            )
            db.tracks().upsert(tracks)

            db.withTransaction {
                db.tracks().bumpCoverRevisions(listOf("t1", "t3"))
            }

            assertEquals(2L, db.tracks().byId("t1")?.coverRevision)
            assertEquals(1L, db.tracks().byId("t3")?.coverRevision)
            assertEquals(2L, db.tracks().byId("t2")?.coverRevision)
            assertEquals(5L, db.tracks().byId("t4")?.coverRevision)
        } finally {
            db.close()
        }
    }

    private fun entity(id: String, coverRevision: Long) = TrackEntity(
        id = id,
        file = "$id.flac",
        title = "Song",
        artist = "Artist",
        artists = listOf("Artist"),
        album = "Album",
        albumArtist = "Artist",
        albumId = "alb-$id",
        artistId = "art-$id",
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
        coverRevision = coverRevision,
    )
}
