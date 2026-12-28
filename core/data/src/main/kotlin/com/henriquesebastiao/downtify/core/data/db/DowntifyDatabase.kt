package com.henriquesebastiao.downtify.core.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        TrackEntity::class,
        SyncStateEntity::class,
        PlaylistEntity::class,
        LikeEntity::class,
        RecentContextEntity::class,
        PendingListenEntity::class,
        OfflineCollectionEntity::class,
        OfflineFileEntity::class,
        PlaybackStateEntity::class,
        LyricsOffsetEntity::class,
        LyricsTranslationEntity::class,
        TrackPlayEntity::class,
        LovedArtistEntity::class,
        AddedArtistEntity::class,
    ],
    version = 10,
    exportSchema = true,
    // Offline collections, lyrics offsets, loved artists and added artists are the user's choices,
    // not a copy of the server's: migrate, never drop. 3 to 4 is MIGRATION_3_4, written by hand.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
    ],
)
@TypeConverters(Converters::class)
abstract class DowntifyDatabase : RoomDatabase() {
    abstract fun tracks(): TrackDao
    abstract fun playlists(): PlaylistDao
    abstract fun likes(): LikeDao
    abstract fun recents(): RecentContextDao
    abstract fun pendingListens(): PendingListenDao
    abstract fun offline(): OfflineDao
    abstract fun playback(): PlaybackStateDao
    abstract fun lyricsOffsets(): LyricsOffsetDao
    abstract fun lyricsTranslations(): LyricsTranslationDao
    abstract fun trackPlays(): TrackPlayDao
    abstract fun lovedArtists(): LovedArtistDao
    abstract fun addedArtists(): AddedArtistDao
}
