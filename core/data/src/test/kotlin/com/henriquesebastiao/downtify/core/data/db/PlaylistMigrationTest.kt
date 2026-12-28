package com.henriquesebastiao.downtify.core.data.db

import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistMigrationTest {

    @Test
    fun `version 10 keeps playlists and adds ownership columns`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val name = "playlist-ownership-migration.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        createFromSchema(file, schema = 9, version = 9) { old ->
            old.execSQL(
                "INSERT INTO playlists (name, liked, cover, position, trackIds, favorite, displayName) " +
                    "VALUES ('Mix', 0, '', 0, 'a', 0, '')",
            )
        }
        val db = Room.databaseBuilder(context, DowntifyDatabase::class.java, name)
            .build()
        try {
            db.openHelper.writableDatabase
                .query(
                    "SELECT name, manual, owner, mine, visibility, sharedWithMe, canEditTracks " +
                        "FROM playlists",
                )
                .use {
                    check(it.moveToFirst())
                    assertEquals("Mix", it.getString(0))
                    assertEquals(0, it.getInt(1))
                    assertEquals("", it.getString(2))
                    assertEquals(1, it.getInt(3))
                    assertEquals("private", it.getString(4))
                    assertEquals(0, it.getInt(5))
                    assertEquals(0, it.getInt(6))
                }
            val entity = db.playlists().observeAll().first()
            val model = entity.single().toModel()
            assertFalse(model.manual)
            assertTrue(model.mine)
            assertEquals("private", model.visibility)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun `entity maps all ownership fields to the model`() = runTest {
        val entity = PlaylistEntity(
            name = "Shared",
            liked = false,
            cover = "",
            position = 0,
            trackIds = emptyList(),
            manual = true,
            owner = "alice",
            mine = false,
            visibility = "shared",
            sharedWithMe = true,
            canEditTracks = true,
        )
        val model = entity.toModel()
        assertEquals("Shared", model.name)
        assertTrue(model.manual)
        assertEquals("alice", model.owner)
        assertFalse(model.mine)
        assertEquals("shared", model.visibility)
        assertTrue(model.sharedWithMe)
        assertTrue(model.canEditTracks)
    }
}
