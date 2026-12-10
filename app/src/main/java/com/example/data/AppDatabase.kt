package com.example.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

const val DEFAULT_REPEAT_MODE_ALL = 2 // Matches Player.REPEAT_MODE_ALL

@Entity(tableName = "favorite_tracks")
data class FavoriteTrackEntity(
    @PrimaryKey val trackId: Long,
    val addedAtMs: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "hidden_tracks")
data class HiddenTrackEntity(
    @PrimaryKey val trackId: Long,
    val hiddenAtMs: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "hidden_folders")
data class HiddenFolderEntity(
    @PrimaryKey val folderPath: String,
    val folderName: String,
    val hiddenAtMs: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "excluded_folders")
data class ExcludedFolderEntity(
    @PrimaryKey val folderPath: String,
    val folderName: String = "",
    val excludedAtMs: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(
    tableName = "playlist_track_cross_ref",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["playlistId", "position"])],
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: Long,
    val position: Int,
)

@Immutable
@Entity(tableName = "track_playback_stats")
data class TrackPlaybackStatsEntity(
    @PrimaryKey val trackId: Long,
    val playCount: Int = 0,
    val lastPlayedTimestamp: Long = 0L,
    val totalListeningDurationMs: Long = 0L,
)

@Immutable
@Entity(tableName = "playback_snapshot")
data class PlaybackSnapshotEntity(
    @PrimaryKey val id: Int = 1,
    val lastTrackId: Long? = null,
    val lastQueueTrackIdsCsv: String = "",
    val lastPositionMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis(),
) {
    fun queueIds(): List<Long> {
        if (lastQueueTrackIdsCsv.isBlank()) return emptyList()
        return lastQueueTrackIdsCsv.split(',').mapNotNull { it.toLongOrNull() }
    }
}

@Immutable
@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val replayGainEnabled: Boolean = true,
    val bluetoothAutoResumeEnabled: Boolean = false,
    val autoIgnoreSystemAudioEnabled: Boolean = true,
    val repeatMode: Int = DEFAULT_REPEAT_MODE_ALL,
    val gaplessPlaybackEnabled: Boolean = true,
    val crossfadeDurationSec: Int = 0,
    val playPauseFadeEnabled: Boolean = true,
    val playPauseFadeMs: Int = 350,
    val hasPromptedBackgroundUsage: Boolean = false,
    val coverVisualizerEnabled: Boolean = true,
    val visualizerStyle: String = "BARS",
    val hasInitializedKnownTracks: Boolean = false,
)

@Immutable
@Entity(tableName = "known_tracks")
data class KnownTrackEntity(
    @PrimaryKey val trackId: Long,
    val isNew: Boolean = false,
)

@Immutable
@Entity(tableName = "track_lyric_offsets")
data class TrackLyricOffsetEntity(
    @PrimaryKey val trackId: Long,
    val offsetMs: Long = 0L,
)

@Immutable
@Entity(tableName = "imported_lyrics")
data class ImportedLyricsEntity(
    @PrimaryKey val trackId: Long,
    val lyricsContent: String,
    val isSynced: Boolean,
    val importedAtMs: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "track_overrides")
data class TrackOverrideEntity(
    @PrimaryKey val trackId: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: String?,
    val trackNumber: String?,
    val lyrics: String?,
    val customCoverUri: String?,
)

@Dao
interface FavoriteDao {
    @Query("SELECT trackId FROM favorite_tracks ORDER BY addedAtMs DESC")
    fun observeFavoriteTrackIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(entity: FavoriteTrackEntity)

    @Query("DELETE FROM favorite_tracks WHERE trackId = :trackId")
    suspend fun deleteFavorite(trackId: Long)
}

@Dao
interface HiddenTrackDao {
    @Query("SELECT trackId FROM hidden_tracks ORDER BY hiddenAtMs DESC")
    fun observeHiddenTrackIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHiddenTrack(entity: HiddenTrackEntity)

    @Query("DELETE FROM hidden_tracks WHERE trackId = :trackId")
    suspend fun deleteHiddenTrack(trackId: Long)
}

@Dao
interface HiddenFolderDao {
    @Query("SELECT * FROM hidden_folders ORDER BY folderName COLLATE NOCASE ASC")
    fun observeHiddenFolders(): Flow<List<HiddenFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHiddenFolder(entity: HiddenFolderEntity)

    @Query("DELETE FROM hidden_folders WHERE folderPath = :folderPath")
    suspend fun deleteHiddenFolder(folderPath: String)
}

@Dao
interface ExcludedFolderDao {
    @Query("SELECT * FROM excluded_folders ORDER BY folderName COLLATE NOCASE ASC, folderPath COLLATE NOCASE ASC")
    fun observeExcludedFolders(): Flow<List<ExcludedFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExcludedFolder(entity: ExcludedFolderEntity)

    @Query("DELETE FROM excluded_folders WHERE folderPath = :folderPath")
    suspend fun deleteExcludedFolder(folderPath: String)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist_track_cross_ref ORDER BY playlistId ASC, position ASC")
    fun observeAllCrossRefs(): Flow<List<PlaylistTrackCrossRef>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistById(playlistId: Long)

    @Query("SELECT MAX(position) FROM playlist_track_cross_ref WHERE playlistId = :playlistId")
    suspend fun getMaxPosition(playlistId: Long): Int?

    @Query("SELECT * FROM playlist_track_cross_ref WHERE playlistId = :playlistId AND trackId = :trackId LIMIT 1")
    suspend fun getCrossRef(playlistId: Long, trackId: Long): PlaylistTrackCrossRef?

    @Query("SELECT * FROM playlist_track_cross_ref WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getCrossRefsForPlaylist(playlistId: Long): List<PlaylistTrackCrossRef>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCrossRef(ref: PlaylistTrackCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCrossRefs(refs: List<PlaylistTrackCrossRef>)

    @Query("DELETE FROM playlist_track_cross_ref WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun deleteCrossRef(playlistId: Long, trackId: Long)

    @Transaction
    suspend fun addTrackIfNotPresent(playlistId: Long, trackId: Long) {
        if (getCrossRef(playlistId, trackId) != null) return
        val nextPos = (getMaxPosition(playlistId) ?: -1) + 1
        insertCrossRef(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = trackId,
                position = nextPos,
            )
        )
    }

    @Transaction
    suspend fun removeTrackAndCompact(playlistId: Long, trackId: Long) {
        deleteCrossRef(playlistId, trackId)
        val remaining = getCrossRefsForPlaylist(playlistId)
        if (remaining.isNotEmpty()) {
            insertCrossRefs(
                remaining.mapIndexed { index, ref -> ref.copy(position = index) }
            )
        }
    }

    @Transaction
    suspend fun reorderTracks(playlistId: Long, fromIndex: Int, toIndex: Int) {
        val current = getCrossRefsForPlaylist(playlistId).toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        insertCrossRefs(
            current.mapIndexed { index, ref -> ref.copy(position = index) }
        )
    }
}

@Dao
interface TrackStatsDao {
    @Query("SELECT * FROM track_playback_stats")
    fun observeAllStats(): Flow<List<TrackPlaybackStatsEntity>>

    @Query("SELECT * FROM track_playback_stats WHERE trackId = :trackId LIMIT 1")
    suspend fun getStatsForTrack(trackId: Long): TrackPlaybackStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStats(entity: TrackPlaybackStatsEntity)

    @Transaction
    suspend fun recordQualifiedPlay(
        trackId: Long,
        playedAtMs: Long,
        listeningDeltaMs: Long,
    ) {
        val current = getStatsForTrack(trackId)
        val updated = if (current == null) {
            TrackPlaybackStatsEntity(
                trackId = trackId,
                playCount = 1,
                lastPlayedTimestamp = playedAtMs,
                totalListeningDurationMs = listeningDeltaMs.coerceAtLeast(0L),
            )
        } else {
            current.copy(
                playCount = current.playCount + 1,
                lastPlayedTimestamp = playedAtMs,
                totalListeningDurationMs = current.totalListeningDurationMs + listeningDeltaMs.coerceAtLeast(0L),
            )
        }
        upsertStats(updated)
        pruneRecentlyPlayedTimestamps()
    }

    @Query(
        """
        UPDATE track_playback_stats
        SET lastPlayedTimestamp = 0
        WHERE lastPlayedTimestamp > 0
          AND trackId NOT IN (
              SELECT trackId FROM track_playback_stats
              WHERE lastPlayedTimestamp > 0
              ORDER BY lastPlayedTimestamp DESC
              LIMIT 20
          )
        """
    )
    suspend fun pruneRecentlyPlayedTimestamps()

    @Transaction
    suspend fun recordRecentPlay(
        trackId: Long,
        playedAtMs: Long,
    ) {
        val current = getStatsForTrack(trackId)
        val updated = if (current == null) {
            TrackPlaybackStatsEntity(
                trackId = trackId,
                playCount = 0,
                lastPlayedTimestamp = playedAtMs,
                totalListeningDurationMs = 0L,
            )
        } else {
            current.copy(lastPlayedTimestamp = playedAtMs)
        }
        upsertStats(updated)
        pruneRecentlyPlayedTimestamps()
    }

    @Transaction
    suspend fun addListeningDuration(
        trackId: Long,
        listeningDeltaMs: Long,
    ) {
        if (listeningDeltaMs <= 0L) return
        val current = getStatsForTrack(trackId)
        val updated = if (current == null) {
            TrackPlaybackStatsEntity(
                trackId = trackId,
                playCount = 0,
                lastPlayedTimestamp = 0L,
                totalListeningDurationMs = listeningDeltaMs,
            )
        } else {
            current.copy(
                totalListeningDurationMs = current.totalListeningDurationMs + listeningDeltaMs,
            )
        }
        upsertStats(updated)
    }
}

@Dao
interface PlaybackSnapshotDao {
    @Query("SELECT * FROM playback_snapshot WHERE id = 1 LIMIT 1")
    fun observeSnapshot(): Flow<PlaybackSnapshotEntity?>

    @Query("SELECT * FROM playback_snapshot WHERE id = 1 LIMIT 1")
    suspend fun getSnapshot(): PlaybackSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSnapshot(entity: PlaybackSnapshotEntity)
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettings(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(entity: AppSettingsEntity)
}

@Dao
interface TrackLyricOffsetDao {
    @Query("SELECT * FROM track_lyric_offsets")
    fun observeAllOffsets(): Flow<List<TrackLyricOffsetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOffset(entity: TrackLyricOffsetEntity)

    @Query("DELETE FROM track_lyric_offsets WHERE trackId = :trackId")
    suspend fun deleteOffset(trackId: Long)
}

@Dao
interface ImportedLyricsDao {
    @Query("SELECT * FROM imported_lyrics WHERE trackId = :trackId LIMIT 1")
    suspend fun getImportedLyrics(trackId: Long): ImportedLyricsEntity?

    @Query("SELECT * FROM imported_lyrics WHERE trackId = :trackId LIMIT 1")
    fun observeImportedLyrics(trackId: Long): Flow<ImportedLyricsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertImportedLyrics(entity: ImportedLyricsEntity)

    @Query("DELETE FROM imported_lyrics WHERE trackId = :trackId")
    suspend fun deleteImportedLyrics(trackId: Long)
}

@Dao
interface TrackOverrideDao {
    @Query("SELECT * FROM track_overrides")
    fun getAllOverridesFlow(): Flow<List<TrackOverrideEntity>>

    @Query("SELECT * FROM track_overrides")
    suspend fun getAllOverrides(): List<TrackOverrideEntity>

    @Query("SELECT * FROM track_overrides WHERE trackId = :trackId LIMIT 1")
    suspend fun getOverride(trackId: Long): TrackOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(entity: TrackOverrideEntity)
}

@Dao
interface KnownTrackDao {
    @Query("SELECT trackId FROM known_tracks WHERE isNew = 1")
    fun observeNewTrackIds(): Flow<List<Long>>

    @Query("SELECT trackId FROM known_tracks")
    suspend fun getAllKnownTrackIds(): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertKnownTracks(tracks: List<KnownTrackEntity>)

    @Query("UPDATE known_tracks SET isNew = 0 WHERE trackId = :trackId")
    suspend fun clearNewFlag(trackId: Long)
}

@Database(
    entities = [
        FavoriteTrackEntity::class,
        HiddenTrackEntity::class,
        HiddenFolderEntity::class,
        ExcludedFolderEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        TrackPlaybackStatsEntity::class,
        PlaybackSnapshotEntity::class,
        AppSettingsEntity::class,
        TrackLyricOffsetEntity::class,
        ImportedLyricsEntity::class,
        TrackOverrideEntity::class,
        KnownTrackEntity::class,
    ],
    version = 14,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun hiddenTrackDao(): HiddenTrackDao
    abstract fun hiddenFolderDao(): HiddenFolderDao
    abstract fun excludedFolderDao(): ExcludedFolderDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun trackStatsDao(): TrackStatsDao
    abstract fun playbackSnapshotDao(): PlaybackSnapshotDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun trackLyricOffsetDao(): TrackLyricOffsetDao
    abstract fun importedLyricsDao(): ImportedLyricsDao
    abstract fun trackOverrideDao(): TrackOverrideDao
    abstract fun knownTrackDao(): KnownTrackDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_playback_stats` (
                        `trackId` INTEGER NOT NULL,
                        `playCount` INTEGER NOT NULL,
                        `lastPlayedTimestamp` INTEGER NOT NULL,
                        `totalListeningDurationMs` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `excluded_folders` (
                        `folderPath` TEXT NOT NULL,
                        `folderName` TEXT NOT NULL,
                        `excludedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`folderPath`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `excluded_folders` (`folderPath`, `folderName`, `excludedAtMs`)
                    SELECT `folderPath`, `folderName`, `hiddenAtMs` FROM `hidden_folders`
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlists` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlist_track_cross_ref` (
                        `playlistId` INTEGER NOT NULL,
                        `trackId` INTEGER NOT NULL,
                        `position` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `trackId`),
                        FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_playlist_track_cross_ref_playlistId_position`
                    ON `playlist_track_cross_ref` (`playlistId`, `position`)
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_snapshot` (
                        `id` INTEGER NOT NULL,
                        `lastTrackId` INTEGER,
                        `lastQueueTrackIdsCsv` TEXT NOT NULL,
                        `lastPositionMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_settings` (
                        `id` INTEGER NOT NULL,
                        `replayGainEnabled` INTEGER NOT NULL,
                        `bluetoothAutoResumeEnabled` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_lyric_offsets` (
                        `trackId` INTEGER NOT NULL,
                        `offsetMs` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hidden_tracks` (
                        `trackId` INTEGER NOT NULL,
                        `hiddenAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `autoIgnoreSystemAudioEnabled` INTEGER NOT NULL DEFAULT 1"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `repeatMode` INTEGER NOT NULL DEFAULT 2"
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `gaplessPlaybackEnabled` INTEGER NOT NULL DEFAULT 1"
                )
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `crossfadeDurationSec` INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `playPauseFadeEnabled` INTEGER NOT NULL DEFAULT 1"
                )
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `playPauseFadeMs` INTEGER NOT NULL DEFAULT 350"
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `hasPromptedBackgroundUsage` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `imported_lyrics` (
                        `trackId` INTEGER NOT NULL,
                        `lyricsContent` TEXT NOT NULL,
                        `isSynced` INTEGER NOT NULL,
                        `importedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_overrides` (
                        `trackId` INTEGER NOT NULL,
                        `title` TEXT,
                        `artist` TEXT,
                        `album` TEXT,
                        `albumArtist` TEXT,
                        `genre` TEXT,
                        `year` TEXT,
                        `trackNumber` TEXT,
                        `lyrics` TEXT,
                        `customCoverUri` TEXT,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `skipSilenceEnabled` INTEGER NOT NULL DEFAULT 1"
                )
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `coverVisualizerEnabled` INTEGER NOT NULL DEFAULT 1"
                )
                db.execSQL(
                    "ALTER TABLE `app_settings` ADD COLUMN `visualizerStyle` TEXT NOT NULL DEFAULT 'BARS'"
                )
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_settings_new` (
                        `id` INTEGER NOT NULL,
                        `replayGainEnabled` INTEGER NOT NULL,
                        `bluetoothAutoResumeEnabled` INTEGER NOT NULL,
                        `autoIgnoreSystemAudioEnabled` INTEGER NOT NULL,
                        `repeatMode` INTEGER NOT NULL,
                        `gaplessPlaybackEnabled` INTEGER NOT NULL,
                        `crossfadeDurationSec` INTEGER NOT NULL,
                        `playPauseFadeEnabled` INTEGER NOT NULL,
                        `playPauseFadeMs` INTEGER NOT NULL,
                        `hasPromptedBackgroundUsage` INTEGER NOT NULL,
                        `coverVisualizerEnabled` INTEGER NOT NULL,
                        `visualizerStyle` TEXT NOT NULL,
                        `hasInitializedKnownTracks` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `app_settings_new` (
                        `id`, `replayGainEnabled`, `bluetoothAutoResumeEnabled`, `autoIgnoreSystemAudioEnabled`,
                        `repeatMode`, `gaplessPlaybackEnabled`, `crossfadeDurationSec`, `playPauseFadeEnabled`,
                        `playPauseFadeMs`, `hasPromptedBackgroundUsage`, `coverVisualizerEnabled`, `visualizerStyle`,
                        `hasInitializedKnownTracks`
                    )
                    SELECT
                        `id`, `replayGainEnabled`, `bluetoothAutoResumeEnabled`, `autoIgnoreSystemAudioEnabled`,
                        `repeatMode`, `gaplessPlaybackEnabled`, `crossfadeDurationSec`, `playPauseFadeEnabled`,
                        `playPauseFadeMs`, `hasPromptedBackgroundUsage`, `coverVisualizerEnabled`, `visualizerStyle`,
                        0
                    FROM `app_settings`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `app_settings`")
                db.execSQL("ALTER TABLE `app_settings_new` RENAME TO `app_settings`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `known_tracks` (
                        `trackId` INTEGER NOT NULL,
                        `isNew` INTEGER NOT NULL,
                        PRIMARY KEY(`trackId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "sonora_library.db",
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                    )
                    .build()
                    .also { instance = it }
            }
        }
    }
}

class LibraryPreferencesRepository(database: AppDatabase) {
    private val favoriteDao = database.favoriteDao()
    private val hiddenTrackDao = database.hiddenTrackDao()
    private val hiddenFolderDao = database.hiddenFolderDao()
    private val excludedFolderDao = database.excludedFolderDao()
    private val playlistDao = database.playlistDao()
    private val trackStatsDao = database.trackStatsDao()
    private val playbackSnapshotDao = database.playbackSnapshotDao()
    private val appSettingsDao = database.appSettingsDao()
    private val trackLyricOffsetDao = database.trackLyricOffsetDao()
    private val importedLyricsDao = database.importedLyricsDao()
    private val trackOverrideDao = database.trackOverrideDao()
    private val knownTrackDao = database.knownTrackDao()

    val newTrackIds: Flow<Set<Long>> =
        knownTrackDao.observeNewTrackIds().map { it.toSet() }

    val trackOverrides: Flow<Map<Long, TrackOverrideEntity>> =
        trackOverrideDao.getAllOverridesFlow().map { list ->
            list.associateBy { it.trackId }
        }

    val favoriteTrackIds: Flow<Set<Long>> =
        favoriteDao.observeFavoriteTrackIds().map { it.toSet() }

    val hiddenTrackIds: Flow<Set<Long>> =
        hiddenTrackDao.observeHiddenTrackIds().map { it.toSet() }

    val excludedFolders: Flow<List<ExcludedFolderEntity>> =
        excludedFolderDao.observeExcludedFolders()

    val playlists: Flow<List<PlaylistEntity>> =
        playlistDao.observePlaylists()

    val playlistTrackRefs: Flow<List<PlaylistTrackCrossRef>> =
        playlistDao.observeAllCrossRefs()

    val trackStats: Flow<List<TrackPlaybackStatsEntity>> =
        trackStatsDao.observeAllStats()

    val playbackSnapshot: Flow<PlaybackSnapshotEntity?> =
        playbackSnapshotDao.observeSnapshot()

    val appSettings: Flow<AppSettingsEntity> =
        appSettingsDao.observeSettings().map { it ?: AppSettingsEntity() }

    val trackLyricOffsets: Flow<Map<Long, Long>> =
        trackLyricOffsetDao.observeAllOffsets().map { list ->
            list.associate { it.trackId to it.offsetMs }
        }

    suspend fun setFavorite(trackId: Long, isFavorite: Boolean) {
        if (isFavorite) {
            favoriteDao.insertFavorite(FavoriteTrackEntity(trackId = trackId))
        } else {
            favoriteDao.deleteFavorite(trackId = trackId)
        }
    }

    suspend fun hideTrack(trackId: Long) {
        hiddenTrackDao.insertHiddenTrack(HiddenTrackEntity(trackId = trackId))
    }

    suspend fun unhideTrack(trackId: Long) {
        hiddenTrackDao.deleteHiddenTrack(trackId = trackId)
    }

    suspend fun excludeFolder(folderPath: String, folderName: String) {
        val normalized = folderPath.trimEnd('/')
        val resolvedName = folderName.ifBlank {
            normalized.substringAfterLast('/').ifBlank { "Folder" }
        }
        excludedFolderDao.insertExcludedFolder(
            ExcludedFolderEntity(folderPath = normalized, folderName = resolvedName)
        )
    }

    suspend fun includeFolder(folderPath: String) {
        val normalized = folderPath.trimEnd('/')
        excludedFolderDao.deleteExcludedFolder(normalized)
        excludedFolderDao.deleteExcludedFolder(folderPath)
        hiddenFolderDao.deleteHiddenFolder(normalized)
        hiddenFolderDao.deleteHiddenFolder(folderPath)
    }

    suspend fun createPlaylist(name: String): Long {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return -1L
        return playlistDao.insertPlaylist(PlaylistEntity(name = trimmed))
    }

    suspend fun deletePlaylist(playlistId: Long) {
        playlistDao.deletePlaylistById(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long) {
        playlistDao.addTrackIfNotPresent(playlistId, trackId)
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: Long) {
        playlistDao.removeTrackAndCompact(playlistId, trackId)
    }

    suspend fun reorderPlaylistTracks(playlistId: Long, fromIndex: Int, toIndex: Int) {
        playlistDao.reorderTracks(playlistId, fromIndex, toIndex)
    }

    suspend fun recordQualifiedPlay(trackId: Long, playedAtMs: Long, listeningDeltaMs: Long) {
        trackStatsDao.recordQualifiedPlay(trackId, playedAtMs, listeningDeltaMs)
    }

    suspend fun recordRecentPlay(trackId: Long, playedAtMs: Long) {
        trackStatsDao.recordRecentPlay(trackId, playedAtMs)
    }

    suspend fun addListeningDuration(trackId: Long, listeningDeltaMs: Long) {
        trackStatsDao.addListeningDuration(trackId, listeningDeltaMs)
    }

    suspend fun getPlaybackSnapshot(): PlaybackSnapshotEntity? {
        return playbackSnapshotDao.getSnapshot()
    }

    suspend fun savePlaybackSnapshot(
        lastTrackId: Long?,
        queueTrackIds: List<Long>,
        positionMs: Long,
    ) {
        playbackSnapshotDao.upsertSnapshot(
            PlaybackSnapshotEntity(
                id = 1,
                lastTrackId = lastTrackId,
                lastQueueTrackIdsCsv = queueTrackIds.joinToString(","),
                lastPositionMs = positionMs.coerceAtLeast(0L),
                updatedAtMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun getAppSettings(): AppSettingsEntity {
        return appSettingsDao.getSettings() ?: AppSettingsEntity()
    }

    suspend fun setReplayGainEnabled(enabled: Boolean) {
        val current = getAppSettings()
        appSettingsDao.upsertSettings(current.copy(replayGainEnabled = enabled))
    }

    suspend fun setBluetoothAutoResumeEnabled(enabled: Boolean) {
        val current = getAppSettings()
        appSettingsDao.upsertSettings(current.copy(bluetoothAutoResumeEnabled = enabled))
    }

    suspend fun setAutoIgnoreSystemAudioEnabled(enabled: Boolean) {
        val current = getAppSettings()
        appSettingsDao.upsertSettings(current.copy(autoIgnoreSystemAudioEnabled = enabled))
    }

    suspend fun setRepeatMode(repeatMode: Int) {
        val current = getAppSettings()
        if (current.repeatMode == repeatMode) return
        appSettingsDao.upsertSettings(current.copy(repeatMode = repeatMode))
    }

    suspend fun setGaplessPlaybackEnabled(enabled: Boolean) {
        val current = getAppSettings()
        appSettingsDao.upsertSettings(current.copy(gaplessPlaybackEnabled = enabled))
    }

    suspend fun setCrossfadeDurationSec(seconds: Int) {
        val current = getAppSettings()
        val clamped = seconds.coerceIn(0, 12)
        appSettingsDao.upsertSettings(current.copy(crossfadeDurationSec = clamped))
    }

    suspend fun setPlayPauseFadeEnabled(enabled: Boolean) {
        val current = getAppSettings()
        appSettingsDao.upsertSettings(current.copy(playPauseFadeEnabled = enabled))
    }

    suspend fun setPlayPauseFadeMs(durationMs: Int) {
        val current = getAppSettings()
        val clamped = durationMs.coerceIn(0, 800)
        appSettingsDao.upsertSettings(current.copy(playPauseFadeMs = clamped))
    }

    suspend fun markBackgroundUsagePrompted() {
        val current = getAppSettings()
        if (current.hasPromptedBackgroundUsage) return
        appSettingsDao.upsertSettings(current.copy(hasPromptedBackgroundUsage = true))
    }

    suspend fun setCoverVisualizerEnabled(enabled: Boolean) {
        val current = getAppSettings()
        appSettingsDao.upsertSettings(current.copy(coverVisualizerEnabled = enabled))
    }

    suspend fun setVisualizerStyle(style: String) {
        val current = getAppSettings()
        appSettingsDao.upsertSettings(current.copy(visualizerStyle = style))
    }

    suspend fun setTrackLyricOffset(trackId: Long, offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-10_000L, 10_000L)
        if (clamped == 0L) {
            trackLyricOffsetDao.deleteOffset(trackId)
        } else {
            trackLyricOffsetDao.upsertOffset(TrackLyricOffsetEntity(trackId = trackId, offsetMs = clamped))
        }
    }

    suspend fun getImportedLyrics(trackId: Long): ImportedLyricsEntity? {
        return importedLyricsDao.getImportedLyrics(trackId)
    }

    suspend fun saveImportedLyrics(trackId: Long, lyricsContent: String, isSynced: Boolean) {
        importedLyricsDao.upsertImportedLyrics(
            ImportedLyricsEntity(
                trackId = trackId,
                lyricsContent = lyricsContent,
                isSynced = isSynced,
            )
        )
    }

    suspend fun deleteImportedLyrics(trackId: Long) {
        importedLyricsDao.deleteImportedLyrics(trackId)
    }

    suspend fun getAllTrackOverrides(): List<TrackOverrideEntity> {
        return trackOverrideDao.getAllOverrides()
    }

    suspend fun getTrackOverride(trackId: Long): TrackOverrideEntity? {
        return trackOverrideDao.getOverride(trackId)
    }

    suspend fun upsertTrackOverride(entity: TrackOverrideEntity) {
        trackOverrideDao.upsertOverride(entity)
    }

    suspend fun syncKnownTracks(scannedTrackIds: Set<Long>) {
        val settings = getAppSettings()
        val existingIds = knownTrackDao.getAllKnownTrackIds().toSet()

        if (!settings.hasInitializedKnownTracks && existingIds.isEmpty()) {
            if (scannedTrackIds.isNotEmpty()) {
                knownTrackDao.insertKnownTracks(
                    scannedTrackIds.map { id -> KnownTrackEntity(trackId = id, isNew = false) }
                )
            }
            appSettingsDao.upsertSettings(settings.copy(hasInitializedKnownTracks = true))
            return
        }

        if (!settings.hasInitializedKnownTracks) {
            appSettingsDao.upsertSettings(settings.copy(hasInitializedKnownTracks = true))
        }

        val newlyDiscovered = scannedTrackIds - existingIds
        if (newlyDiscovered.isNotEmpty()) {
            knownTrackDao.insertKnownTracks(
                newlyDiscovered.map { id -> KnownTrackEntity(trackId = id, isNew = true) }
            )
        }
    }

    suspend fun markTrackSeen(trackId: Long) {
        knownTrackDao.clearNewFlag(trackId)
    }
}
