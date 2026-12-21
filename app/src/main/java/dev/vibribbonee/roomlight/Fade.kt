package dev.vibribbonee.roomlight

import kotlin.math.abs

/**
 * A slow change of a level between 0 and 1. It's worked out from the time, so it carries on while the screen is off.
 */
data class Fade(val from: Float = 0f, val to: Float = 0f, val start: Long = 0, val durationMs: Long = 0) {
    /** The second part: the clock was set back. */
    fun done(now: Long) = now >= start + durationMs || now < start

    fun level(now: Long): Float = if (done(now)) to else from + (to - from) * ((now - start) / durationMs.toFloat())

    /** Turns to a new target from wherever it is now. A full fade takes [fullMs], a partial one less. */
    fun towards(target: Float, now: Long, fullMs: Long): Fade {
        val level = level(now)
        return Fade(level, target, now, (fullMs * abs(target - level)).toLong())
    }
}
