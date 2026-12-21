package dev.vibribbonee.roomlight

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.provider.Settings

/** Android has no public way to change the system theme, so this writes the setting behind it. */
object SystemTheme {
    private const val NIGHT_MODE = "ui_night_mode"

    fun canChange(context: Context) =
        context.checkSelfPermission(WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Returns false if the theme can't be changed right now. This also ends a system dark mode schedule. */
    fun set(context: Context, dark: Boolean): Boolean {
        if (!canChange(context)) return false
        val mode = if (dark) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO
        val resolver = context.contentResolver
        if (Settings.Secure.getInt(resolver, NIGHT_MODE, -1) == mode) return true

        // The system only reads the setting again when car mode ends, so car mode goes on and straight off.
        // If it's really on, leave it alone: this would end it.
        // Not during a call either: phone apps react to car mode.
        if (Prefs(context).waitInCalls && context.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return false
        val uiMode = context.getSystemService(UiModeManager::class.java)
        if (uiMode.currentModeType == Configuration.UI_MODE_TYPE_CAR) return false
        Settings.Secure.putInt(resolver, NIGHT_MODE, mode)
        try {
            uiMode.enableCarMode(0)
        } finally {
            uiMode.disableCarMode(0)
        }
        return true
    }
}
