package dev.vibribbonee.roomlight

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import kotlin.math.roundToInt

/** Warms the screen slowly, by moving the warmth of Android's Night Light in small steps. */
class WarmScreen private constructor(context: Context) {
    private val prefs = Prefs(context)
    private val handler = Handler(Looper.getMainLooper())
    private val resolver = context.contentResolver
    private val tick = Runnable(::update)
    private val restore = Runnable {
        if (prefs.keptKelvin) {
            Settings.Secure.putString(resolver, KELVIN, prefs.userKelvin)
            applyWarmth()
            if (Settings.Secure.getString(resolver, NUDGE).length > 1) applyWarmth() // leave it as it was
            prefs.keptKelvin = false
        }
    }
    /** The warmth under the user's finger while they drag the slider. */
    private var held: Int? = null
    /** Android takes 3 seconds to ease Night Light in; a new warmth in that time would make it jump. */
    private var easingUntil = 0L

    fun roomChanged(dark: Boolean) {
        if (prefs.warmTiming.by != Follow.ROOM) return
        val target = if (dark || prefs.warmTiming.nightNow()) 1f else 0f
        if (prefs.fade.to == target) return
        prefs.fade = prefs.fade.towards(target, System.currentTimeMillis(), fullMs(target))
        update()
    }

    /** Turned on, or told to follow something else. */
    fun restart() {
        prefs.warmWasTime = null
        update()
    }

    /**
     * Starts a fade if the sun has set or the hours have begun, or they're over, as if from that moment, so it's right after the screen was off.
     * Returns how long until the next time.
     */
    private fun followTime(now: Long): Long? {
        val period = prefs.warmTiming.period(now) ?: return null
        if (period.on != prefs.warmWasTime) {
            prefs.warmWasTime = period.on
            val target = if (prefs.warmTiming.wanted(period)) 1f else 0f
            if (prefs.fade.to != target) prefs.fade = prefs.fade.towards(target, period.since, fullMs(target))
        }
        return period.until - now
    }

    fun fadeTimeChanged() {
        val fade = prefs.fade
        prefs.fade = fade.towards(fade.to, System.currentTimeMillis(), fullMs(fade.to))
        update()
    }

    /** Shows this warmth until [release], whatever the room is like. */
    fun hold(warmth: Int) {
        held = warmth
        update()
    }

    fun release() {
        if (held == null) return
        held = null
        update()
    }

    fun update() {
        handler.removeCallbacks(tick)
        held?.let { return show(1f, it) }
        val now = System.currentTimeMillis()
        val nextChange = if (prefs.warm) followTime(now) else null
        show(prefs.fade.level(now), prefs.warmth)
        val fade = prefs.fade
        if (fade.done(now)) {
            if (nextChange != null) handler.postDelayed(tick, nextChange + 1000)
            return
        }
        // Steps of about 10 K, too small to see.
        val step = (fade.durationMs / (RANGE * prefs.warmth / 1000f)).toLong().coerceIn(1000, 30_000)
        val left = fade.start + fade.durationMs - now
        handler.postDelayed(tick, maxOf(minOf(step, left), easingUntil - SystemClock.uptimeMillis()))
    }

    /** The screen is off: nothing to show. */
    fun pause() = handler.removeCallbacks(tick)

    fun stop() {
        pause()
        held = null
        prefs.warmWasTime = null
        prefs.fade = Fade()
        show(0f, prefs.warmth)
    }

    private fun show(level: Float, warmth: Int) {
        val kelvin = if (level <= 0f) 0 else (MAX - level * RANGE * warmth / 100f).roundToInt()
        val on = Settings.Secure.getInt(resolver, ON, 0) == 1
        if (prefs.shownKelvin > 0 && !on) {
            // Night Light was turned off by hand: leave it off until the room gets dark again.
            prefs.shownKelvin = 0
            handler.post(restore)
            if (held == null) {
                prefs.fade = Fade()
                return
            }
        }
        val shown = prefs.shownKelvin
        if (kelvin == shown) return
        if (kelvin == 0) {
            Settings.Secure.putInt(resolver, ON, 0)
            handler.postDelayed(restore, EASE_MS)
        } else {
            if (shown == 0) {
                // Keep the user's own warmth, to put back afterwards.
                handler.removeCallbacks(restore)
                if (!prefs.keptKelvin) {
                    prefs.userKelvin = Settings.Secure.getString(resolver, KELVIN)
                    prefs.keptKelvin = true
                }
                Settings.Secure.putInt(resolver, SCHEDULE, 0)
                easingUntil = SystemClock.uptimeMillis() + EASE_MS
            }
            Settings.Secure.putInt(resolver, KELVIN, kelvin)
            applyWarmth()
            if (!on) Settings.Secure.putInt(resolver, ON, 1)
        }
        prefs.shownKelvin = kelvin
    }

    /**
     * Android stores a new warmth but usually doesn't show it. It works the screen's colours out again when the colour
     * correction setting is written, so that gets the same number in another spelling: 0 becomes 00, and 00 becomes 0.
     */
    private fun applyWarmth() {
        val now = Settings.Secure.getString(resolver, NUDGE).orEmpty().ifEmpty { "00" }
        Settings.Secure.putString(resolver, NUDGE, if (now.length > 1) now.drop(1) else "0$now")
    }

    private fun fullMs(target: Float) = (if (target == 1f) prefs.fadeMinutes else prefs.fadeBackMinutes) * 60_000L

    companion object {
        private const val ON = "night_display_activated"
        private const val KELVIN = "night_display_color_temperature"
        private const val NUDGE = "accessibility_display_daltonizer_enabled"
        private const val SCHEDULE = "night_display_auto_mode"
        private const val EASE_MS = 4000L

        private fun id(name: String, type: String) = Resources.getSystem().getIdentifier(name, type, "android")

        private fun limit(name: String, usual: Int) =
            id(name, "integer").let { if (it == 0) usual else Resources.getSystem().getInteger(it) }

        private val MIN = limit("config_nightDisplayColorTemperatureMin", 2596)
        private val MAX = limit("config_nightDisplayColorTemperatureMax", 4082)
        private val RANGE = MAX - MIN

        @SuppressLint("StaticFieldLeak") // the application's context
        private var instance: WarmScreen? = null

        /** One for the service and the settings screen; main thread only. */
        fun get(context: Context) = instance ?: WarmScreen(context.applicationContext).also { instance = it }

        /** Not every device has Night Light. */
        fun available(context: Context) = context.resources.getBoolean(R.bool.assume_night_light) ||
            id("config_nightDisplayAvailable", "bool").let { it != 0 && Resources.getSystem().getBoolean(it) }
    }
}
