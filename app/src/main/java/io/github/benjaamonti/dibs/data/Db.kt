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
    @Query("UPDATE pending SET lastError = :reason WHERE id = :id") suspend fun setLastError(id: Long, reason: String?)
}

@Database(entities = [PendingRequest::class], version = 4, exportSchema = true)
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

        fun get(ctx: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "app.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build().also { instance = it }
        }
    }
}
