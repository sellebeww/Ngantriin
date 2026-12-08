package org.umn.ngantriin.work

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.Outcome
import org.umn.ngantriin.data.local.dao.PendingActionDao
import org.umn.ngantriin.data.local.entity.PendingActionEntity
import java.io.IOException

class OutboxTest {

    private class FakeDao : PendingActionDao {
        val rows = mutableListOf<PendingActionEntity>()
        private var nextId = 1L
        override suspend fun insert(action: PendingActionEntity): Long =
            nextId++.also { rows += action.copy(id = it) }
        override suspend fun all() = rows.toList()
        override suspend fun delete(action: PendingActionEntity) { rows.removeAll { it.id == action.id } }
        override fun observeCount(): Flow<Int> = flowOf(rows.size)
        override suspend fun clear() = rows.clear()
    }

    private val dao = FakeDao()
    private val sent = mutableListOf<PendingAction>()
    private val discarded = mutableListOf<PendingAction>()
    private var failure: Exception? = null

    private val outbox = Outbox(
        dao = dao,
        replay = { action, _ -> failure?.let { throw it }; sent += action },
        discard = { discarded += it },
        schedule = {}
    )

    private suspend fun writeOffline(id: String) = outbox.write(
        PendingAction.LeaveQueue(id), online = { throw IOException() }, offline = { id }
    )

    @Test
    fun offlineWritesSucceedLocallyAndSendInOrderOnceBack() = runTest {
        failure = IOException()
        assertEquals(Outcome.Success("a"), writeOffline("a"))
        writeOffline("b")
        repeat(10) { outbox.flush() }
        assertEquals("network failures never drop an action", 2, dao.rows.size)

        failure = null
        assertTrue(outbox.flush())
        assertTrue(outbox.flush())
        assertEquals(listOf(PendingAction.LeaveQueue("a"), PendingAction.LeaveQueue("b")), sent)
    }

    @Test
    fun serverRejectionDiscardsAndReports() = runTest {
        failure = IOException()
        writeOffline("a")
        failure = IllegalStateException("QUEUE_NOT_CANCELLABLE")

        assertTrue(outbox.flush())
        assertEquals(listOf<PendingAction>(PendingAction.LeaveQueue("a")), discarded)
        assertEquals(AppError.QueueNotCancellable, outbox.rejected.value)
    }

    @Test
    fun newWriteQueuesBehindUnsentOnesInsteadOfOvertaking() = runTest {
        failure = IOException()
        writeOffline("a")
        var wentDirect = false
        outbox.write(PendingAction.LeaveQueue("b"), online = { wentDirect = true }, offline = {})
        assertEquals(false, wentDirect)
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun cancelRemovesAnUnsentAction() = runTest {
        failure = IOException()
        writeOffline("a")
        outbox.cancel { it == PendingAction.LeaveQueue("a") }
        assertTrue(dao.rows.isEmpty())
    }
}
