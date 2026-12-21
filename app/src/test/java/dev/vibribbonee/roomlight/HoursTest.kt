package dev.vibribbonee.roomlight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class HoursTest {
    private fun ms(time: String) = Instant.parse(time).toEpochMilli()
    private val night = Hours(21 * 60, 7 * 60, ZoneId.of("UTC"))

    @Test fun `passes midnight`() {
        val evening = Period(true, ms("2025-03-01T21:00:00Z"), ms("2025-03-02T07:00:00Z"))
        assertEquals(evening, night.at(ms("2025-03-01T21:00:00Z")))
        assertEquals(evening, night.at(ms("2025-03-02T03:00:00Z")))
        assertEquals(Period(false, ms("2025-03-02T07:00:00Z"), ms("2025-03-02T21:00:00Z")), night.at(ms("2025-03-02T07:00:00Z")))
    }

    @Test fun `within one day`() {
        val hours = Hours(9 * 60, 17 * 60 + 30, ZoneId.of("UTC"))
        assertTrue(hours.at(ms("2025-03-01T12:00:00Z")).on)
        assertEquals(Period(false, ms("2025-03-01T17:30:00Z"), ms("2025-03-02T09:00:00Z")), hours.at(ms("2025-03-02T01:00:00Z")))
    }

    @Test fun `the same time twice means all day`() {
        assertTrue(Hours(60, 60, ZoneId.of("UTC")).at(ms("2025-03-01T12:00:00Z")).on)
    }

    @Test fun `follows the clock when summer time starts`() {
        val paris = Hours(21 * 60, 7 * 60, ZoneId.of("Europe/Paris"))
        assertEquals(ms("2025-03-30T05:00:00Z"), paris.at(ms("2025-03-29T23:00:00Z")).until)
    }
}
