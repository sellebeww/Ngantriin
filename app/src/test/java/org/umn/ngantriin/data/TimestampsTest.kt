package org.umn.ngantriin.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.umn.ngantriin.data.mapper.parseTimestampOrNull
import java.time.Instant

class TimestampsTest {

    @Test
    fun `postgres timestamptz with an offset parses`() {
        // Bentuk yang dikirim server_now dari queue_position.
        assertEquals(
            Instant.parse("2026-12-19T05:31:46.561180Z"),
            parseTimestampOrNull("2026-12-19T05:31:46.56118+00:00")
        )
    }

    @Test
    fun `garbage yields null instead of epoch`() {
        assertNull(parseTimestampOrNull("not a time"))
    }
}
