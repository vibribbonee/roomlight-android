package dev.vibribbonee.roomlight

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

class Prefs(context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = store.getBoolean(ENABLED, true)
        set(value) = store.edit { putBoolean(ENABLED, value) }

    /** Switch to the dark theme when it's dark. */
    var theme: Boolean
        get() = store.getBoolean(THEME, true)
        set(value) = store.edit { putBoolean(THEME, value) }

    /** Warm the screen when it's dark. */
    var warm: Boolean
        get() = store.getBoolean(WARM, false)
        set(value) = store.edit { putBoolean(WARM, value) }

    /** Warm the screen from sunset to sunrise, whatever the light in the room. */
    var warmBySun: Boolean
        get() = store.getBoolean(WARM_BY_SUN, false)
        set(value) = store.edit { putBoolean(WARM_BY_SUN, value) }

    /** Rough latitude and longitude. */
    var place: Pair<Float, Float>?
        get() = if (store.contains(PLACE)) Pair(store.getFloat(PLACE, 0f), store.getFloat("longitude", 0f)) else null
        set(value) = store.edit {
            if (value == null) return@edit
            putFloat(PLACE, value.first)
            putFloat("longitude", value.second)
        }

    /** Whether the sun was down when the warm screen last followed it; null if it hasn't yet. */
    var sunDown: Boolean?
        get() = if (store.contains("sunDown")) store.getBoolean("sunDown", false) else null
        set(value) = store.edit { if (value == null) remove("sunDown") else putBoolean("sunDown", value) }

    /** In percent of what Night Light can do. */
    var warmth: Int
        get() = store.getInt(WARMTH, 60)
        set(value) = store.edit { putInt(WARMTH, value.coerceIn(0, 100)) }

    var fadeMinutes: Int
        get() = store.getInt(FADE_MINUTES, 15)
        set(value) = store.edit { putInt(FADE_MINUTES, value) }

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

    /** Never change the theme while the phone is in use, only just after the screen turns on. */
    var onlyOnWake: Boolean
        get() = store.getBoolean(ONLY_ON_WAKE, false)
        set(value) = store.edit { putBoolean(ONLY_ON_WAKE, value) }

    /** In lux: the room counts as dark below this. */
    var threshold: Int
        get() = store.getInt(THRESHOLD, 20)
        set(value) = store.edit { putInt(THRESHOLD, value.coerceIn(1, MAX_THRESHOLD)) }

    var delaySeconds: Int
        get() = store.getInt(DELAY, 30)
        set(value) = store.edit { putInt(DELAY, value) }

    /** Which side of the threshold the room was last on; null before the first reading. */
    var roomDark: Boolean?
        get() = if (store.contains(ROOM)) store.getBoolean(ROOM, false) else null
        set(value) = store.edit { if (value == null) remove(ROOM) else putBoolean(ROOM, value) }

    companion object {
        const val ENABLED = "enabled"
        const val ONLY_ON_WAKE = "onlyOnWake"
        const val THEME = "theme"
        const val WARM = "warm"
        const val PLACE = "latitude"
        const val WARM_BY_SUN = "warmBySun"
        const val WARMTH = "warmth"
        const val FADE_MINUTES = "fadeMinutes"
        const val THRESHOLD = "threshold"
        const val DELAY = "delay"
        private const val ROOM = "roomDark"
        const val MAX_THRESHOLD = 1000
        val FADES = listOf(0, 1, 5, 15, 30, 60)
        val DELAYS = listOf(5, 10, 15, 30, 60, 120, 300, 600)
    }
}
