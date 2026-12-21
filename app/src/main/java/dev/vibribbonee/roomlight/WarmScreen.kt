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
            prefs.keptKelvin = false
        }
    }
    /** The warmth under the user's finger while they drag the slider. */
    private var held: Int? = null
    /** Android takes 3 seconds to ease Night Light in; a new warmth in that time would make it jump. */
    private var easingUntil = 0L

    fun roomChanged(dark: Boolean) {
        if (prefs.warmBySun) return
        val target = if (dark) 1f else 0f
        if (prefs.fade.to == target) return
        prefs.fade = prefs.fade.towards(target, System.currentTimeMillis(), fullMs(target))
        update()
    }

    /** Turned on, or told to follow something else. */
    fun restart() {
        prefs.sunDown = null
        update()
    }

    /**
     * Starts a fade if the sun has set or risen, as if from that moment, so it's right after the screen was off.
     * Returns how long until the next time.
     */
    private fun followSun(now: Long): Long? {
        val (latitude, longitude) = prefs.place ?: return null
        val sun = Sun(latitude.toDouble(), longitude.toDouble()).at(now)
        if (sun.down != prefs.sunDown) {
            prefs.sunDown = sun.down
            val target = if (sun.down) 1f else 0f
            if (prefs.fade.to != target) prefs.fade = prefs.fade.towards(target, sun.since, fullMs(target))
        }
        return sun.until - now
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
        val sunChange = if (prefs.warm && prefs.warmBySun) followSun(now) else null
        show(prefs.fade.level(now), prefs.warmth)
        val fade = prefs.fade
        if (fade.done(now)) {
            if (sunChange != null) handler.postDelayed(tick, sunChange + 1000)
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
        prefs.sunDown = null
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
            if (!on) Settings.Secure.putInt(resolver, ON, 1)
        }
        prefs.shownKelvin = kelvin
    }

    /** Back to normal takes a minute at most: in a bright room there's no reason to wait. */
    private fun fullMs(target: Float): Long {
        val ms = prefs.fadeMinutes * 60_000L
        return if (target == 1f) ms else minOf(ms, 60_000L)
    }

    companion object {
        private const val ON = "night_display_activated"
        private const val KELVIN = "night_display_color_temperature"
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
