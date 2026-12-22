package dev.vibribbonee.roomlight

import android.content.Context
import android.os.Handler

/**
 * Changes the theme at sunset or at the hours the user picked, also for the night with the room light. Only at those moments, so a theme picked by hand stays
 * until the next one.
 *
 * @param mayChange false while the phone should be left alone; then it's tried again later
 */
class TimedTheme(
    private val context: Context, private val prefs: Prefs, private val handler: Handler, private val mayChange: () -> Boolean,
) {
    private val tick = Runnable(::update)

    fun update() {
        pause()
        if (!prefs.theme) return
        val now = System.currentTimeMillis()
        val period = prefs.themeTiming.period(now) ?: return
        var wait = period.until - now + 1000
        if (period.on != prefs.themeWasTime) {
            if (mayChange() && SystemTheme.set(context, prefs.themeTiming.wanted(period))) prefs.themeWasTime = period.on else wait = minOf(wait, 10_000)
        }
        handler.postDelayed(tick, wait)
    }

    fun pause() = handler.removeCallbacks(tick)
}
