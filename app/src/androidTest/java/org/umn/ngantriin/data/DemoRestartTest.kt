package org.umn.ngantriin.data

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.umn.ngantriin.data.local.NgantriinDatabase
import org.umn.ngantriin.data.local.prefs.UserPreferencesDataStore
import org.umn.ngantriin.data.remote.demo.DemoBackend
import org.umn.ngantriin.domain.model.QueueStatus

/** Ulasan mode contoh harus bertahan setelah proses di-restart (DemoBackend baru, Room yang sama). */
@RunWith(AndroidJUnit4::class)
class DemoRestartTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val database =
        Room.inMemoryDatabaseBuilder(instrumentation.targetContext, NgantriinDatabase::class.java).build()
    private val preferences = UserPreferencesDataStore(object : ContextWrapper(instrumentation.context) {
        override fun getApplicationContext(): Context = this
    })

    @After
    fun tearDown() = database.close()

    @Test
    fun reviewAndRatingSurviveRestart() = runBlocking {
        val venue = "00000014-0000-4000-8000-000000000000" // buka 24 jam
        val first = DemoBackend(database, preferences)
        val ticket = first.joinQueue("restart-user", venue, 1, null)
        listOf(QueueStatus.CHECKED_IN, QueueStatus.TABLE_READY, QueueStatus.COMPLETED)
            .forEach { first.updateStatus(ticket.id, it) }
        first.submitReview("restart-user", ticket.id, venue, 4, "enak")

        val restarted = DemoBackend(database, preferences)
        assertEquals(4, restarted.reviewForQueue(ticket.id)?.rating)
        assertEquals(1, restarted.restaurant(venue).ratingCount)
    }
}
