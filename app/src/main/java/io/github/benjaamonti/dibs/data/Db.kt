package io.github.benjaamonti.dibs.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// Unique index prevents enqueuing the same item twice.
@Entity(tableName = "pending", indices = [Index(value = ["mediaType", "tmdbId"], unique = true)])
data class PendingRequest(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tmdbId: Int,
    val mediaType: String, // "movie" | "tv"
    val title: String,
    val posterUrl: String?,
    val seasons: String? = null, // tv only: null = all seasons, else comma-separated numbers ("1,3")
    val lastError: String? = null, // why Seerr refused it on the last attempt (bad key, quota...), shown in Pending
    val createdAt: Long = System.currentTimeMillis(),
    // Seerr's "Advanced" choices. null = whatever Seerr defaults to when it sends (anime ones included).
    val profileId: Int? = null,
    val rootFolder: String? = null,
    val tags: String? = null, // comma-separated tag ids; "" = no tags
) {
    val advanced get() = Advanced(profileId, rootFolder, tags?.split(",")?.filter { it.isNotEmpty() }?.map(String::toInt))
}

/** The request's quality profile, root folder and tags; a null field leaves Seerr's default. tags: empty = none. */
data class Advanced(val profileId: Int? = null, val rootFolder: String? = null, val tags: List<Int>? = null) {
    val isDefault get() = this == Advanced()
}

/** A request Seerr has for this user: kept here to show what's already asked, and dropped when Seerr drops it. */
@Entity(tableName = "remote", primaryKeys = ["mediaType", "tmdbId"])
data class RemoteRequest(
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val posterUrl: String?,
    val state: String, // "pending" | "approved" | "processing" | "partial" | "available" | "declined"
    val seasons: String? = null, // tv: comma-separated numbers
    val year: String = "",
    val requestedAt: Long = 0, // ms, as Seerr dates it
    val requestIds: String = "", // Seerr's ids of the request(s), comma-separated: what "delete request" needs
    val mediaId: Int = 0, // Seerr's id of the media: what "remove from Radarr/Sonarr" needs
)

/**
 * A title on the user's Seerr watchlist. [pending] is a change made on the phone that Seerr hasn't got yet
 * ("add" | "remove"); null = as Seerr has it. A "remove" row stays until Seerr takes it, hidden from the list.
 */
@Entity(tableName = "watchlist", primaryKeys = ["mediaType", "tmdbId"])
data class WatchlistItem(
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val year: String = "",
    val pending: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
) {
    val shown get() = pending != "remove"
    fun toTmdbItem() = TmdbItem(id = tmdbId, mediaType = mediaType, title = title, posterPath = posterPath, releaseDate = year)
}

@Dao
interface PendingDao {
    @Query("SELECT * FROM pending ORDER BY createdAt") fun observeAll(): Flow<List<PendingRequest>>
    @Query("SELECT * FROM pending ORDER BY createdAt") suspend fun getAll(): List<PendingRequest>
    @Query("SELECT * FROM pending WHERE id = :id") suspend fun get(id: Long): PendingRequest?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(p: PendingRequest): Long
    @Delete suspend fun delete(p: PendingRequest)
    // A different request: the old refusal no longer applies.
    @Query("UPDATE pending SET seasons = :seasons, profileId = :profileId, rootFolder = :rootFolder, tags = :tags, lastError = NULL WHERE id = :id")
    suspend fun update(id: Long, seasons: String?, profileId: Int?, rootFolder: String?, tags: String?)
    @Query("SELECT * FROM remote ORDER BY requestedAt DESC") fun observeRemote(): Flow<List<RemoteRequest>>
    @Query("SELECT * FROM remote") suspend fun getRemote(): List<RemoteRequest>
    @Query("DELETE FROM remote") suspend fun clearRemote()
    @Query("DELETE FROM remote WHERE mediaType = :mediaType AND tmdbId = :tmdbId") suspend fun deleteRemote(mediaType: String, tmdbId: Int)
    @Insert suspend fun insertRemote(rows: List<RemoteRequest>)
    /** Exactly Seerr's list: what it no longer has goes too. */
    @Transaction suspend fun replaceRemote(rows: List<RemoteRequest>) { clearRemote(); insertRemote(rows) }
    @Query("SELECT * FROM watchlist ORDER BY addedAt DESC") fun observeWatchlist(): Flow<List<WatchlistItem>> // "remove" rows too: they count as waiting
    @Query("SELECT * FROM watchlist") suspend fun getWatchlist(): List<WatchlistItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putWatch(item: WatchlistItem)
    @Query("DELETE FROM watchlist WHERE mediaType = :mediaType AND tmdbId = :tmdbId") suspend fun deleteWatch(mediaType: String, tmdbId: Int)
    // Only if the change is still the one sent: the user may have changed his mind while it was on its way.
    @Query("UPDATE watchlist SET pending = NULL WHERE mediaType = :mediaType AND tmdbId = :tmdbId AND pending = 'add'") suspend fun watchAdded(mediaType: String, tmdbId: Int)
    @Query("DELETE FROM watchlist WHERE mediaType = :mediaType AND tmdbId = :tmdbId AND pending = 'remove'") suspend fun watchRemoved(mediaType: String, tmdbId: Int)
    @Query("DELETE FROM watchlist WHERE pending IS NULL") suspend fun clearSyncedWatch()
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertWatch(rows: List<WatchlistItem>)
    /** Seerr's list, keeping the phone's changes that haven't reached it yet. */
    @Transaction suspend fun replaceSyncedWatchlist(rows: List<WatchlistItem>) { clearSyncedWatch(); insertWatch(rows) }
    @Query("UPDATE pending SET lastError = :reason WHERE id = :id") suspend fun setLastError(id: Long, reason: String?)
}

@Database(entities = [PendingRequest::class, RemoteRequest::class, WatchlistItem::class], version = 6, exportSchema = true)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): PendingDao

    companion object {
        @Volatile private var instance: AppDb? = null

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE pending ADD COLUMN seasons TEXT")
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE pending ADD COLUMN lastError TEXT")
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pending ADD COLUMN profileId INTEGER")
                db.execSQL("ALTER TABLE pending ADD COLUMN rootFolder TEXT")
                db.execSQL("ALTER TABLE pending ADD COLUMN tags TEXT")
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
                "CREATE TABLE IF NOT EXISTS `remote` (`tmdbId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, `title` TEXT NOT NULL, `posterUrl` TEXT, `state` TEXT NOT NULL, `seasons` TEXT, `year` TEXT NOT NULL, `requestedAt` INTEGER NOT NULL, `requestIds` TEXT NOT NULL, `mediaId` INTEGER NOT NULL, PRIMARY KEY(`mediaType`, `tmdbId`))"
            )
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
                "CREATE TABLE IF NOT EXISTS `watchlist` (`tmdbId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, `title` TEXT NOT NULL, `posterPath` TEXT, `year` TEXT NOT NULL, `pending` TEXT, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`mediaType`, `tmdbId`))"
            )
        }

        fun get(ctx: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "app.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build().also { instance = it }
        }
    }
}
