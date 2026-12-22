package dev.vibribbonee.roomlight

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** What the dark theme or the warm screen goes by. Stored by position. */
enum class Follow { ROOM, SUN, HOURS }

class Prefs(context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = store.getBoolean(ENABLED, true)
        set(value) = store.edit { putBoolean(ENABLED, value) }

    var theme: Boolean
        get() = store.getBoolean(THEME, true)
        set(value) = store.edit { putBoolean(THEME, value) }

    var warm: Boolean
        get() = store.getBoolean(WARM, false)
        set(value) = store.edit { putBoolean(WARM, value) }

    val themeTiming = Timing(THEME)
    val warmTiming = Timing(WARM)

    /** What a part of the app follows, and the hours for [Follow.HOURS] in minutes after midnight. */
    inner class Timing(private val part: String) {
        var by: Follow
            get() = Follow.entries.getOrElse(store.getInt(part + BY, 0)) { Follow.ROOM }
            set(value) = store.edit { putInt(part + BY, value.ordinal) }
        /** With [Follow.ROOM]: also on at night, whatever the room is like. [Follow.ROOM] here means not. */
        var night: Follow
            get() = Follow.entries.getOrElse(store.getInt(part + NIGHT, 0)) { Follow.ROOM }
            set(value) = store.edit { putInt(part + NIGHT, value.ordinal) }
        var from: Int
            get() = store.getInt(part + FROM, 21 * 60)
            set(value) = store.edit { putInt(part + FROM, value) }
        var to: Int
            get() = store.getInt(part + TO, 7 * 60)
            set(value) = store.edit { putInt(part + TO, value) }

        /** The time it goes by, or the night with [Follow.ROOM]. Null if there's none, or the place isn't known. */
        fun period(now: Long): Period? = when (if (by == Follow.ROOM) night else by) {
            Follow.ROOM -> null
            Follow.SUN -> place?.let { Sun(it.first.toDouble(), it.second.toDouble()).at(now) }
            Follow.HOURS -> Hours(from, to).at(now)
        }

        /** Whether it should be on when [period] begins or ends. */
        fun wanted(period: Period) = period.on || by == Follow.ROOM && roomDark == true

        fun nightNow() = by == Follow.ROOM && period(System.currentTimeMillis())?.on == true
    }

    /** Whether anything goes by the room's light. */
    val needsLight get() = theme && themeTiming.by == Follow.ROOM || warm && warmTiming.by == Follow.ROOM

    /** Rough latitude and longitude. */
    var place: Pair<Float, Float>?
        get() = if (store.contains(PLACE)) Pair(store.getFloat(PLACE, 0f), store.getFloat("longitude", 0f)) else null
        set(value) = store.edit {
            if (value == null) return@edit
            putFloat(PLACE, value.first)
            putFloat("longitude", value.second)
        }

    // The room

    /** In lux: the room counts as dark below this. */
    var threshold: Int
        get() = store.getInt(THRESHOLD, 20)
        set(value) = store.edit { putInt(THRESHOLD, value.coerceIn(1, MAX_THRESHOLD)) }

    /** How much brighter than [threshold] it has to get to count as light again, in percent. */
    var margin: Int
        get() = store.getInt(MARGIN, 50)
        set(value) = store.edit { putInt(MARGIN, value) }

    var delaySeconds: Int
        get() = store.getInt(DELAY, 30)
        set(value) = store.edit { putInt(DELAY, value) }

    var delayLightSeconds: Int
        get() = store.getInt(DELAY_LIGHT, 30)
        set(value) = store.edit { putInt(DELAY_LIGHT, value) }

    /** Match the room without the delay just after the screen turns on. */
    var atWake: Boolean
        get() = store.getBoolean(AT_WAKE, true)
        set(value) = store.edit { putBoolean(AT_WAKE, value) }

    var waitInPocket: Boolean
        get() = store.getBoolean(WAIT_IN_POCKET, true)
        set(value) = store.edit { putBoolean(WAIT_IN_POCKET, value) }

    /** Which side of the threshold the room was last on; null before the first reading. */
    var roomDark: Boolean?
        get() = maybe("roomDark")
        set(value) = maybe("roomDark", value)

    // When to leave things alone

    /** Only change just after the screen turns on, never while the phone is in use. */
    var onlyOnWake: Boolean
        get() = store.getBoolean(ONLY_ON_WAKE, false)
        set(value) = store.edit { putBoolean(ONLY_ON_WAKE, value) }

    var waitSideways: Boolean
        get() = store.getBoolean(WAIT_SIDEWAYS, true)
        set(value) = store.edit { putBoolean(WAIT_SIDEWAYS, value) }

    var waitInCalls: Boolean
        get() = store.getBoolean("waitInCalls", true)
        set(value) = store.edit { putBoolean("waitInCalls", value) }

    // The warm screen

    /** In percent of what Night Light can do. */
    var warmth: Int
        get() = store.getInt("warmth", 60)
        set(value) = store.edit { putInt("warmth", value.coerceIn(0, 100)) }

    var fadeMinutes: Int
        get() = store.getInt(FADE_MINUTES, 15)
        set(value) = store.edit { putInt(FADE_MINUTES, value) }

    var fadeBackMinutes: Int
        get() = store.getInt(FADE_BACK_MINUTES, 1)
        set(value) = store.edit { putInt(FADE_BACK_MINUTES, value) }

    /** The fade going on now, or the last one. */
    var fade: Fade
        get() = Fade(
            store.getFloat("fadeFrom", 0f), store.getFloat("fadeTo", 0f),
            store.getLong("fadeStart", 0), store.getLong("fadeDuration", 0),
        )
        set(value) = store.edit {
            putFloat("fadeFrom", value.from)
            putFloat("fadeTo", value.to)
            putLong("fadeStart", value.start)
            putLong("fadeDuration", value.durationMs)
        }

    /** The warmth this app has set, or 0 if it hasn't warmed the screen. */
    var shownKelvin: Int
        get() = store.getInt("shownKelvin", 0)
        set(value) = store.edit { putInt("shownKelvin", value) }

    /** The Night Light warmth from before this app changed it. */
    var userKelvin: String?
        get() = store.getString("userKelvin", null)
        set(value) = store.edit { putString("userKelvin", value) }

    /** Whether [userKelvin] still has to be put back. */
    var keptKelvin: Boolean
        get() = store.getBoolean("keptKelvin", false)
        set(value) = store.edit { putBoolean("keptKelvin", value) }

    // Whether it was time for it when that was last looked at; null if it hasn't been yet.
    var themeWasTime: Boolean?
        get() = maybe("themeWasTime")
        set(value) = maybe("themeWasTime", value)
    var warmWasTime: Boolean?
        get() = maybe("warmWasTime")
        set(value) = maybe("warmWasTime", value)

    private fun maybe(key: String) = if (store.contains(key)) store.getBoolean(key, false) else null
    private fun maybe(key: String, value: Boolean?) = store.edit { if (value == null) remove(key) else putBoolean(key, value) }

    companion object {
        const val ENABLED = "enabled"
        const val THEME = "theme"
        const val WARM = "warm"
        const val BY = "By"
        const val NIGHT = "Night"
        const val FROM = "From"
        const val TO = "To"
        const val PLACE = "latitude"
        const val THRESHOLD = "threshold"
        const val MARGIN = "margin"
        const val DELAY = "delay"
        const val DELAY_LIGHT = "delayLight"
        const val AT_WAKE = "atWake"
        const val WAIT_IN_POCKET = "waitInPocket"
        const val ONLY_ON_WAKE = "onlyOnWake"
        const val WAIT_SIDEWAYS = "waitSideways"
        const val FADE_MINUTES = "fadeMinutes"
        const val FADE_BACK_MINUTES = "fadeBackMinutes"
        const val MAX_THRESHOLD = 10_000
        val MARGINS = listOf(10, 25, 50, 100, 200, 400)
        val FADES = listOf(0, 1, 5, 15, 30, 60)
        val DELAYS = listOf(0, 5, 10, 15, 30, 60, 120, 300, 600)
    }
}
