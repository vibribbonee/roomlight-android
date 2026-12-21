package dev.vibribbonee.roomlight

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal

/** Finds roughly where the phone is, for sunset times. It's only kept on the phone. */
object Place {
    fun allowed(context: Context) =
        context.checkSelfPermission(ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** @param done false if the phone doesn't know where it is */
    @SuppressLint("MissingPermission") // checked first
    fun find(context: Context, done: (Boolean) -> Unit = {}) {
        if (!allowed(context)) return done(false)
        val manager = context.getSystemService(LocationManager::class.java)
        val providers = manager.getProviders(true)
        fun keep(location: Location) {
            // To about 10 km, plenty for sunset.
            Prefs(context).place = Pair(Math.round(location.latitude * 10) / 10f, Math.round(location.longitude * 10) / 10f)
            done(true)
        }
        providers.mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }?.let { return keep(it) }
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in providers }
            ?: return done(false)
        LocationManagerCompat.getCurrentLocation(
            manager, provider, null as CancellationSignal?, ContextCompat.getMainExecutor(context),
        ) { if (it == null) done(false) else keep(it) }
    }
}
