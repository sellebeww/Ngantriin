package org.umn.ngantriin.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.umn.ngantriin.ui.staff.SettingsForm
import java.time.LocalTime

class SettingsFormTest {
    private val valid = SettingsForm(
        openingTime = "9.00", closingTime = "2100", serviceMinutes = "5",
        capacity = "40", checkInWindow = "15", maxParty = "4"
    )

    @Test
    fun `accepts common clock spellings`() {
        val settings = valid.parse()!!
        assertEquals(LocalTime.of(9, 0), settings.openingTime)
        assertEquals(LocalTime.of(21, 0), settings.closingTime)
    }

    @Test
    fun `rejects values outside the limits`() {
        assertNull(valid.copy(maxParty = "21").parse())
        assertNull(valid.copy(checkInWindow = "0").parse())
        assertNull(valid.copy(capacity = "").parse())
        assertNull(valid.copy(openingTime = "25:00").parse())
    }

    @Test
    fun `24 hours ignores the clock fields`() {
        val settings = valid.copy(open24Hours = true, openingTime = "", closingTime = "").parse()!!
        assertEquals(settings.openingTime, settings.closingTime)
    }
}
