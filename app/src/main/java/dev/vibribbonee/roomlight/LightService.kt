package dev.vibribbonee.roomlight

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat

/** Watches the light sensor while the screen is on. A service, because Android stops sensors for idle apps. */
class LightService : Service(), SensorEventListener {
    private val handler = Handler(Looper.getMainLooper())
    private val meter by lazy { LightMeter(this) { lux = it; evaluate() } }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private lateinit var prefs: Prefs
    private lateinit var switcher: ThemeSwitcher
    private lateinit var warm: WarmScreen
    private lateinit var timedTheme: TimedTheme

    private var watching = false
    private var lux: Float? = null
    private var covered = false
    /** The first reading after the screen turns on can be an old one, so nothing is decided until this is true. */
    private var settled = false
    /** The screen just turned on: change right away instead of after the delay. */
    private var justWoke = false
    private var wokeAt = 0L

    private val settle = Runnable {
        settled = true
        evaluate()
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) watch() else unwatch()
        }
    }

    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            Prefs.THEME, Prefs.THEME + Prefs.BY, Prefs.THEME + Prefs.NIGHT -> {
                prefs.themeWasTime = null
                followAgain()
            }
            Prefs.THEME + Prefs.FROM, Prefs.THEME + Prefs.TO -> {
                prefs.themeWasTime = null
                timedTheme.update()
            }
            Prefs.WARM, Prefs.WARM + Prefs.BY, Prefs.WARM + Prefs.NIGHT -> {
                if (prefs.warm) warm.restart() else warm.stop()
                followAgain()
            }
            Prefs.WARM + Prefs.FROM, Prefs.WARM + Prefs.TO -> warm.restart()
            Prefs.PLACE -> {
                prefs.themeWasTime = null
                timedTheme.update()
                if (prefs.warm) warm.restart()
            }
            Prefs.FADE_MINUTES, Prefs.FADE_BACK_MINUTES -> warm.fadeTimeChanged()
            Prefs.WAIT_IN_POCKET -> watchAgain()
            Prefs.THRESHOLD, Prefs.MARGIN, Prefs.DELAY, Prefs.DELAY_LIGHT, Prefs.ONLY_ON_WAKE, Prefs.WAIT_SIDEWAYS -> {
                switcher.cancel()
                tune()
                evaluate()
            }
        }
    }

    /** Something else decides now: match it right away. */
    private fun followAgain() {
        prefs.roomDark = null
        switcher.forget()
        watchAgain()
    }

    private fun watchAgain() {
        if (!watching) return
        unwatch()
        watch()
    }

    private fun tune() = switcher.run {
        threshold = prefs.threshold
        margin = prefs.margin
        delayDarkMs = prefs.delaySeconds * 1000L
        delayLightMs = prefs.delayLightSeconds * 1000L
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        prefs = Prefs(this)
        warm = WarmScreen.get(this)
        switcher = ThemeSwitcher(
            threshold = 0, margin = 0, delayDarkMs = 0, delayLightMs = 0, // see tune()
            dark = prefs.roomDark,
            after = { ms, block ->
                val task = Runnable(block)
                handler.postDelayed(task, ms);
                { handler.removeCallbacks(task) }
            },
            apply = ::roomChanged,
        )
        tune()
        timedTheme = TimedTheme(this, prefs, handler) { !playing() && (!prefs.onlyOnWake || justOn()) }
        ServiceCompat.startForeground(this, 1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        prefs.store.registerOnSharedPreferenceChangeListener(settingsChanged)
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        if (getSystemService(PowerManager::class.java).isInteractive) watch()
    }

    /** Returns false if the theme can't be changed right now; then nothing is, and it's tried again later. */
    private fun roomChanged(dark: Boolean): Boolean {
        val night = prefs.themeTiming.nightNow() // stays dark
        if (prefs.theme && prefs.themeTiming.by == Follow.ROOM && (dark || !night) && !SystemTheme.set(this, dark)) return false
        prefs.roomDark = dark
        if (prefs.warm) warm.roomChanged(dark)
        return true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (canRun(this)) return START_STICKY
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        unwatch()
        warm.stop()
        unregisterReceiver(screen)
        prefs.store.unregisterOnSharedPreferenceChangeListener(settingsChanged)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null

    private fun watch() {
        if (watching) return
        watching = true
        lux = null
        covered = false
        justWoke = true
        wokeAt = SystemClock.elapsedRealtime()
        if (prefs.needsLight) {
            meter.start()
            if (prefs.waitInPocket) sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let {
                sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
            settleIn(1500)
        }
        timedTheme.update()
        if (prefs.warm) warm.update()
    }

    private fun unwatch() {
        watching = false
        meter.stop()
        sensors.unregisterListener(this)
        handler.removeCallbacks(settle)
        switcher.cancel()
        warm.pause()
        timedTheme.pause()
    }

    private fun settleIn(ms: Long) {
        settled = false
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, ms)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!watching) return
        val near = event.values[0] < minOf(event.sensor.maximumRange, 5f)
        if (near == covered) return
        covered = near
        // In a pocket or against an ear it's always dark: wait until it's out again.
        if (covered) switcher.cancel() else settleIn(1000)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (!watching) return
        if (playing()) switcher.cancel() else {
            evaluate()
            timedTheme.update()
        }
    }

    /**
     * A phone held sideways is mostly for games and video: hands cover the sensor, and a new theme can make the
     * app reload. Tablets are often sideways anyway, so not there.
     */
    private fun playing() = prefs.waitSideways && resources.configuration.run {
        orientation == Configuration.ORIENTATION_LANDSCAPE && smallestScreenWidthDp < 600
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    private fun justOn() = SystemClock.elapsedRealtime() - wokeAt < 10_000

    private fun evaluate() {
        val lux = lux ?: return
        if (!settled || covered) return
        val onlyOnWake = prefs.onlyOnWake
        if (playing()) {
            if (onlyOnWake) justWoke = false // too late once it's upright again
            return
        }
        // A pocket the proximity sensor missed looks like a dark room. So shortly after waking, going back to
        // light doesn't wait either: it's fixed as soon as the phone is out.
        val comingOut = switcher.dark == true && justOn()
        val now = switcher.dark == null || (justWoke || comingOut) && (prefs.atWake || onlyOnWake)
        if (now || !onlyOnWake) switcher.onLight(lux, now)
        if (onlyOnWake) switcher.cancel() // nothing may happen later
        justWoke = false
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("light", getString(R.string.notification), NotificationManager.IMPORTANCE_MIN),
        )
        return Notification.Builder(this, "light")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification))
            .setContentIntent(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            .build()
    }

    companion object {
        /** Not just turned on: Android or the user can have stopped it. */
        var running = false
            private set

        private fun canRun(context: Context) =
            Prefs(context).enabled && SystemTheme.canChange(context)

        /** Returns false if Android refused to start it. */
        fun turn(context: Context, on: Boolean): Boolean {
            val prefs = Prefs(context)
            prefs.enabled = on
            // Match everything right away when turned on again.
            prefs.roomDark = null
            prefs.themeWasTime = null
            return sync(context)
        }

        /**
         * Starts or stops the service to match the settings. Returns false if Android refused to start it, which can
         * happen while the app isn't open.
         */
        fun sync(context: Context): Boolean {
            val intent = Intent(context, LightService::class.java)
            if (!canRun(context)) {
                context.stopService(intent)
                return true
            }
            return try {
                context.startForegroundService(intent)
                true
            } catch (_: IllegalStateException) {
                false
            }
        }
    }
}

/** Starts watching again after a restart or an app update. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LightService.sync(context)
    }
}
