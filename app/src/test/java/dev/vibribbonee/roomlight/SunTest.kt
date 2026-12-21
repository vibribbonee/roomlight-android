package dev.vibribbonee.roomlight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

class SunTest {
    private fun ms(time: String) = Instant.parse(time).toEpochMilli()
    private fun near(expected: String, actual: Long) =
        assertTrue("$expected but was ${Instant.ofEpochMilli(actual)}", abs(ms(expected) - actual) < 5 * 60_000)

    @Test fun `London at midsummer and midwinter`() {
        val sun = Sun(51.5, -0.1)
        val summer = sun.at(ms("2025-06-21T12:00:00Z"))
        assertFalse(summer.down)
        near("2025-06-21T03:43:00Z", summer.since)
        near("2025-06-21T20:21:00Z", summer.until)
        val winter = sun.at(ms("2025-12-21T22:00:00Z"))
        assertTrue(winter.down)
        near("2025-12-21T15:53:00Z", winter.since)
        near("2025-12-22T08:04:00Z", winter.until)
    }

    @Test fun `Sydney is the other way around`() {
        val day = Sun(-33.9, 151.2).at(ms("2025-12-21T02:00:00Z"))
        assertFalse(day.down)
        near("2025-12-20T18:41:00Z", day.since)
        near("2025-12-21T09:05:00Z", day.until)
    }

    @Test fun `never sets in the far north in summer`() {
        val now = ms("2025-06-21T00:00:00Z")
        val sun = Sun(69.6, 18.9).at(now)
        assertFalse(sun.down)
        assertEquals(now + 86_400_000L, sun.until)
    }
}
