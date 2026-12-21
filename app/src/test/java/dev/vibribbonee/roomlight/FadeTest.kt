package dev.vibribbonee.roomlight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FadeTest {
    private val fade = Fade().towards(1f, now = 1000, fullMs = 1000)

    @Test fun `rises evenly and stays there`() {
        assertEquals(0f, fade.level(1000), 0.001f)
        assertEquals(0.25f, fade.level(1250), 0.001f)
        assertEquals(1f, fade.level(2000), 0.001f)
        assertEquals(1f, fade.level(999_999), 0.001f)
    }

    @Test fun `turns around from where it is, without a jump`() {
        val back = fade.towards(0f, now = 1500, fullMs = 100)
        assertEquals(0.5f, back.level(1500), 0.001f)
        assertEquals(50L, back.durationMs)
        assertEquals(0f, back.level(1550), 0.001f)
    }

    @Test fun `no fade time means right away`() {
        assertEquals(1f, Fade().towards(1f, 1000, 0).level(1000), 0.001f)
    }

    @Test fun `a clock set back does not leave it stuck`() {
        assertTrue(fade.done(10))
        assertEquals(1f, fade.level(10), 0.001f)
    }
}
