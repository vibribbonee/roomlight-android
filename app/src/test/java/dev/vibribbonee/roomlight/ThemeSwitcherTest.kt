package dev.vibribbonee.roomlight

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeSwitcherTest {
    private var time = 0L
    private val tasks = mutableListOf<Pair<Long, () -> Unit>>()
    private val applied = mutableListOf<Boolean>()
    private var canApply = true

    private fun switcher(dark: Boolean?, delayLight: Long = 1000, margin: Int = 50) = ThemeSwitcher(
        threshold = 20, margin = margin, delayDarkMs = 1000, delayLightMs = delayLight, dark = dark,
        after = { ms, block -> (time + ms to block).let { tasks += it; { tasks -= it } } },
        apply = { if (canApply) applied += it; canApply },
    )

    private fun pass(ms: Long) {
        time += ms
        tasks.filter { it.first <= time }.forEach { tasks -= it; it.second() }
    }

    @Test fun `goes dark after the whole delay`() {
        val s = switcher(dark = false)
        s.onLight(5f); pass(600)
        s.onLight(4f); pass(399)
        assertEquals(emptyList<Boolean>(), applied)
        pass(1)
        assertEquals(listOf(true), applied)
    }

    @Test fun `a short shadow changes nothing`() {
        val s = switcher(dark = false)
        s.onLight(5f); pass(900)
        s.onLight(100f); pass(900)
        s.onLight(5f); pass(900)
        assertEquals(emptyList<Boolean>(), applied)
    }

    @Test fun `a passing headlight does not restart the delay`() {
        val s = switcher(dark = false)
        s.onLight(5f); pass(500)
        s.onLight(100f); pass(200)
        s.onLight(5f); pass(300)
        assertEquals(listOf(true), applied)
        assertEquals(0, tasks.size)
    }

    @Test fun `never changes to the wrong side during a flash`() {
        val s = switcher(dark = false)
        s.onLight(5f); pass(900)
        s.onLight(100f); pass(5000)
        assertEquals(emptyList<Boolean>(), applied)
        assertEquals(0, tasks.size)
    }

    @Test fun `light just above the threshold keeps it dark`() {
        val s = switcher(dark = true)
        s.onLight(25f); pass(5000)
        assertEquals(emptyList<Boolean>(), applied)
        s.onLight(31f); pass(1000)
        assertEquals(listOf(false), applied)
    }

    @Test fun `going light has its own delay and margin`() {
        val s = switcher(dark = true, delayLight = 200, margin = 100)
        s.onLight(39f); pass(5000)
        assertEquals(emptyList<Boolean>(), applied)
        s.onLight(41f); pass(200)
        assertEquals(listOf(false), applied)
        s.onLight(5f); pass(900)
        assertEquals(listOf(false), applied)
        pass(100)
        assertEquals(listOf(false, true), applied)
    }

    @Test fun `waking up changes it right away`() {
        val s = switcher(dark = false)
        s.onLight(5f, now = true)
        assertEquals(listOf(true), applied)
        assertEquals(0, tasks.size)
    }

    @Test fun `a theme picked by hand stays while the room stays the same`() {
        val s = switcher(dark = true)
        s.onLight(5f, now = true); pass(5000)
        assertEquals(emptyList<Boolean>(), applied)
    }

    @Test fun `the first reading ever sets the theme`() {
        switcher(dark = null).onLight(300f, now = true)
        assertEquals(listOf(false), applied)
    }

    @Test fun `tries again by itself in steady light`() {
        val s = switcher(dark = false)
        canApply = false
        s.onLight(5f, now = true); pass(1000)
        canApply = true
        pass(1000)
        assertEquals(listOf(true), applied)
        assertEquals(0, tasks.size)
    }

    @Test fun `tries again if the theme could not be changed`() {
        val s = switcher(dark = false)
        canApply = false
        s.onLight(5f); pass(1000)
        canApply = true
        s.onLight(5f); pass(1000)
        assertEquals(listOf(true), applied)
        assertEquals(true, s.dark)
    }
}
