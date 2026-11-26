package io.github.benjaamonti.dibs.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** In-memory database, never the app's real queue. */
@RunWith(AndroidJUnit4::class)
class PendingDaoTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).build()
    private val dao = db.dao()

    @After
    fun close() = db.close()

    @Test
    fun update_changesOnlyThatRequest() = runBlocking {
        dao.insert(PendingRequest(tmdbId = 1399, mediaType = "tv", title = "GoT", posterUrl = null))
        dao.insert(PendingRequest(tmdbId = 1396, mediaType = "tv", title = "BB", posterUrl = null, seasons = "2"))
        val got = dao.getAll().first { it.tmdbId == 1399 }

        dao.update(got.id, "1,3", profileId = 6, rootFolder = "/data/anime", tags = "")
        assertEquals(mapOf(1399 to "1,3", 1396 to "2"), dao.getAll().associate { it.tmdbId to it.seasons })
        assertEquals(Advanced(6, "/data/anime", emptyList()), dao.getAll().first { it.tmdbId == 1399 }.advanced) // "" = no tags, not the default

        dao.update(got.id, null, null, null, null)
        assertEquals(null, dao.getAll().first { it.tmdbId == 1399 }.seasons)
    }

    @Test
    fun refusalIsKept_untilTheSeasonsChange() = runBlocking {
        dao.insert(PendingRequest(tmdbId = 1399, mediaType = "tv", title = "GoT", posterUrl = null))
        val id = dao.getAll().single().id

        dao.setLastError(id, "Seerr respondió 403: Quota exceeded")
        assertEquals("Seerr respondió 403: Quota exceeded", dao.getAll().single().lastError)

        dao.update(id, "1", null, null, null)
        assertEquals(null, dao.getAll().single().lastError)
    }
}
