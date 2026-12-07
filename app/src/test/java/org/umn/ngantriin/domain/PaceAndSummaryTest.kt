package org.umn.ngantriin.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import org.umn.ngantriin.domain.model.DailySummary
import org.umn.ngantriin.domain.model.QueueEntry
import org.umn.ngantriin.domain.model.QueueMath
import org.umn.ngantriin.domain.model.QueueStatus
import java.time.Instant
import java.time.ZoneOffset

class PaceAndSummaryTest {

    private val now = Instant.parse("2026-12-07T12:00:00Z")

    private fun entry(n: Int, calledMinutesAgo: Long?, status: QueueStatus = QueueStatus.COMPLETED) = QueueEntry(
        id = "$n", restaurantId = "r", userId = "u$n", queueNumber = "A-$n", ticketSequence = n,
        partySize = 1, status = status, joinedAt = now.minusSeconds(3600),
        calledAt = calledMinutesAgo?.let { now.minusSeconds(it * 60) }
    )

    @Test
    fun `pace follows measured gaps but stays within half and double`() {
        fun calls(gap: Long) = (0..3).map { entry(it, (3 - it) * gap) }
        assertEquals(5, QueueMath.effectiveServiceMinutes(calls(5), 4, now))
        assertEquals(8, QueueMath.effectiveServiceMinutes(calls(15), 4, now))
        assertEquals(2, QueueMath.effectiveServiceMinutes(calls(1), 4, now))
        // Terlalu sedikit sampel: pakai nilai restoran.
        assertEquals(4, QueueMath.effectiveServiceMinutes(calls(9).take(3), 4, now))
    }

    @Test
    fun `summary counts only today`() {
        val entries = listOf(
            entry(1, 1),
            entry(2, null, QueueStatus.CANCELLED),
            entry(3, 1, QueueStatus.EXPIRED),
            entry(4, 1).copy(joinedAt = now.minusSeconds(100_000))
        )
        assertEquals(
            DailySummary(served = 1, cancelled = 1, noShow = 1, peakHour = 11),
            QueueMath.dailySummary(entries, Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC)
        )
    }
}
