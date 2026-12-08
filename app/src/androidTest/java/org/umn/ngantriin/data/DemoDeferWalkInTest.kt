package org.umn.ngantriin.data

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.umn.ngantriin.data.local.NgantriinDatabase
import org.umn.ngantriin.data.local.prefs.UserPreferencesDataStore
import org.umn.ngantriin.data.remote.demo.DemoAdminRemoteDataSource
import org.umn.ngantriin.data.remote.demo.DemoAuthRemoteDataSource
import org.umn.ngantriin.data.remote.demo.DemoBackend
import org.umn.ngantriin.data.remote.demo.DemoQueueRemoteDataSource
import org.umn.ngantriin.data.remote.demo.DemoRestaurantRemoteDataSource
import org.umn.ngantriin.domain.model.QueueStatus
import java.io.File

/** Tunda giliran dan walk-in di mode demo, mengikuti aturan 0024. */
@RunWith(AndroidJUnit4::class)
class DemoDeferWalkInTest {

    private lateinit var database: NgantriinDatabase
    private lateinit var auth: DemoAuthRemoteDataSource
    private lateinit var restaurants: DemoRestaurantRemoteDataSource
    private lateinit var queues: DemoQueueRemoteDataSource
    private lateinit var admin: DemoAdminRemoteDataSource

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        database = Room.inMemoryDatabaseBuilder(instrumentation.targetContext, NgantriinDatabase::class.java).build()
        // Context APK tes tidak punya application context, jadi dibungkus agar DataStore bisa menemukan file.
        val testContext = object : ContextWrapper(instrumentation.context) {
            override fun getApplicationContext(): Context = this
        }
        val preferences = UserPreferencesDataStore(testContext)
        val backend = DemoBackend(database, preferences)
        auth = DemoAuthRemoteDataSource(preferences)
        restaurants = DemoRestaurantRemoteDataSource(
            backend, auth, preferences, File(instrumentation.targetContext.cacheDir, "test-photos")
        )
        queues = DemoQueueRemoteDataSource(backend, auth)
        admin = DemoAdminRemoteDataSource(backend, auth)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun deferMovesBackOnceAndWalkInSkipsCheckIn() = runBlocking {
        val venue = "00000014-0000-4000-8000-000000000000" // buka 24 jam
        val me = auth.signIn("defer@example.com", "")
        val mine = queues.joinQueue(venue, 1, null)

        try {
            queues.deferQueue(mine.id)
            fail("nobody behind yet")
        } catch (expected: IllegalStateException) {
            assertEquals("DEFER_NOT_ALLOWED", expected.message)
        }

        auth.signIn("staff.haka@ngantriin.id", "")
        val walkIn = queues.addWalkIn(venue, 2, "walk-in-71")
        assertEquals(QueueStatus.CHECKED_IN, walkIn.status)
        assertTrue(walkIn.isWalkIn)

        auth.signIn(me.email, "")
        val deferred = queues.deferQueue(mine.id)
        assertEquals(mine.queueNumber, deferred.queueNumber)
        assertEquals(walkIn.ticketSequence, deferred.ticketSequence)
        assertFalse(deferred.canDefer)
    }
}
