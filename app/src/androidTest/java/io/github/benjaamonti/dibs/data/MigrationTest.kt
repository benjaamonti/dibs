package io.github.benjaamonti.dibs.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses its own database file, never the app's real queue. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDb::class.java)

    @Test
    fun migrate1To2_keepsQueuedRows() {
        helper.createDatabase(DB, 1).use {
            it.execSQL("INSERT INTO pending (tmdbId, mediaType, title, posterUrl, createdAt) VALUES (1399, 'tv', 'GoT', NULL, 42)")
        }

        helper.runMigrationsAndValidate(DB, 2, true, AppDb.MIGRATION_1_2).use { db ->
            db.query("SELECT tmdbId, mediaType, title, createdAt, seasons FROM pending").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals(1399, c.getInt(0))
                assertEquals("tv", c.getString(1))
                assertEquals("GoT", c.getString(2))
                assertEquals(42L, c.getLong(3))
                assertTrue("old rows must mean 'all seasons'", c.isNull(4))
            }
        }
    }

    @Test
    fun migrate2To3_keepsQueuedRows() {
        helper.createDatabase(DB, 2).use {
            it.execSQL("INSERT INTO pending (tmdbId, mediaType, title, posterUrl, seasons, createdAt) VALUES (1399, 'tv', 'GoT', NULL, '1,3', 42)")
        }

        helper.runMigrationsAndValidate(DB, 3, true, AppDb.MIGRATION_2_3).use { db ->
            db.query("SELECT tmdbId, seasons, lastError FROM pending").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals(1399, c.getInt(0))
                assertEquals("1,3", c.getString(1))
                assertTrue("old rows have no refusal yet", c.isNull(2))
            }
        }
    }

    @Test
    fun migrate3To4_keepsQueuedRows_withSeerrDefaults() {
        helper.createDatabase(DB, 3).use {
            it.execSQL("INSERT INTO pending (tmdbId, mediaType, title, posterUrl, seasons, lastError, createdAt) VALUES (1399, 'tv', 'GoT', NULL, '1,3', NULL, 42)")
        }

        helper.runMigrationsAndValidate(DB, 4, true, AppDb.MIGRATION_3_4).use { db ->
            db.query("SELECT seasons, profileId, rootFolder, tags FROM pending").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals("1,3", c.getString(0))
                assertTrue("old rows keep Seerr's defaults", c.isNull(1) && c.isNull(2) && c.isNull(3))
            }
        }
    }

    private companion object {
        const val DB = "migration-test"
    }

    @Test
    fun migrate4To5_addsTheRequestsTable_keepsQueuedRows() {
        helper.createDatabase(DB, 4).use {
            it.execSQL("INSERT INTO pending (tmdbId, mediaType, title, posterUrl, createdAt) VALUES (603, 'movie', 'Matrix', NULL, 42)")
        }

        helper.runMigrationsAndValidate(DB, 5, true, AppDb.MIGRATION_4_5).use { db ->
            db.query("SELECT title FROM pending").use { c -> assertEquals(1, c.count) }
            db.execSQL("INSERT INTO remote (tmdbId, mediaType, title, posterUrl, state, seasons, year, requestedAt, requestIds, mediaId) VALUES (603, 'movie', 'Matrix', NULL, 'available', NULL, '1999', 0, '4', 8)")
            db.query("SELECT state FROM remote").use { c -> assertEquals(1, c.count) }
        }
    }

    @Test
    fun migrate5To6_addsTheWatchlistTable() {
        helper.createDatabase(DB, 5).use {
            it.execSQL("INSERT INTO pending (tmdbId, mediaType, title, posterUrl, createdAt) VALUES (603, 'movie', 'Matrix', NULL, 42)")
        }
        helper.runMigrationsAndValidate(DB, 6, true, AppDb.MIGRATION_5_6).use { db ->
            db.query("SELECT title FROM pending").use { c -> assertEquals(1, c.count) }
            db.execSQL("INSERT INTO watchlist (tmdbId, mediaType, title, posterPath, year, pending, addedAt) VALUES (603, 'movie', 'Matrix', NULL, '1999', 'add', 0)")
            db.query("SELECT pending FROM watchlist").use { c -> assertEquals(1, c.count) }
        }
    }
}
