package dev.vibribbonee.roomlight

import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.GregorianCalendar
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.reflect.KMutableProperty0

class MainActivity : ComponentActivity() {
    private val meter by lazy { LightMeter(this) { lux = it } }
    private var unrestricted by mutableStateOf(true)
    private var lux by mutableStateOf<Float?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) { Screen(lux, unrestricted) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        meter.start()
        unrestricted = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        LightService.sync(this)
        Updater.get(this).opened()
        if (Prefs(this).run { listOf(themeTiming, warmTiming).any { it.by == Follow.SUN || it.by == Follow.ROOM && it.night == Follow.SUN } }) Place.find(this) // it may have moved
    }

    override fun onPause() {
        meter.stop()
        super.onPause()
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(LocalContext.current)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(LocalContext.current)
        dark -> darkColorScheme(primary = Color(0xFF2ED3A0), onPrimary = Color(0xFF003828))
        else -> lightColorScheme(primary = Color(0xFF006C4F))
    }
    MaterialTheme(colors, content = content)
}

@Composable
private fun Screen(lux: Float?, unrestricted: Boolean) {
    val context = LocalContext.current
    Column(
        Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)

        var allowed by remember { mutableStateOf(SystemTheme.canChange(context)) }
        if (!allowed) {
            // The permission arrives from a computer while this is open, with nothing to tell the app about it.
            LaunchedEffect(Unit) {
                while (!SystemTheme.canChange(context)) delay(1000)
                allowed = true
                LightService.sync(context)
            }
            Setup(context)
        } else {
            Controls(lux, unrestricted)
        }
        Updates(context)
    }
}

@Composable
private fun Updates(context: Context) {
    val updater = remember { Updater.get(context) }
    val update by updater.status.collectAsState()
    val newer = update.newer
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.version, updater.installed), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (newer == null) {
                TextButton(updater::check, enabled = !update.checking, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.check_updates)) }
            } else {
                Button(updater::install, enabled = update.progress == null) {
                    Text(stringResource(R.string.update_to, newer.version))
                }
            }
        }
        update.progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
        update.message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Setup(context: Context) {
    val command = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"
    Card {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.setup_text))
            Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("adb", command))
            }) { Text(stringResource(R.string.copy)) }
        }
    }
}

@SuppressLint("BatteryLife") // not a Play Store app
@Composable
private fun Controls(lux: Float?, unrestricted: Boolean) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    var enabled by remember { mutableStateOf(prefs.enabled) }
    var theme by remember { mutableStateOf(prefs.theme) }
    var themeBy by remember { mutableStateOf(prefs.themeTiming.by) }
    var warm by remember { mutableStateOf(prefs.warm) }
    var warmBy by remember { mutableStateOf(prefs.warmTiming.by) }
    val canWarm = WarmScreen.available(context)

    // The Quick Settings tile can change this while the app is open.
    DisposableEffect(prefs) {
        val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == Prefs.ENABLED) enabled = prefs.enabled
        }
        prefs.store.registerOnSharedPreferenceChangeListener(changed)
        onDispose { prefs.store.unregisterOnSharedPreferenceChangeListener(changed) }
    }

    SwitchRow(stringResource(R.string.follow), enabled, title = true) { LightService.turn(context, it) }
    // Some phones stop background apps to save battery, which stops the switching: ask right here.
    if (enabled && !unrestricted) {
        OutlinedButton(onClick = {
            val app = Uri.parse("package:${context.packageName}")
            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app))
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.background)) }
    }

    Group {
        SwitchRow(stringResource(R.string.dark_theme), theme, enabled, title = true, icon = R.drawable.ic_dark) {
            theme = it
            prefs.theme = it
        }
        if (theme) FollowChoice(prefs, prefs.themeTiming, themeBy, enabled) { themeBy = it }
    }

    if (canWarm) Group {
        SwitchRow(stringResource(R.string.warm_screen), warm, enabled, title = true, icon = R.drawable.ic_warm) {
            warm = it
            prefs.warm = it
        }
        if (warm) {
            FollowChoice(prefs, prefs.warmTiming, warmBy, enabled) { warmBy = it }
            Warmth(prefs, enabled)
            StepSetting(R.string.fade, Prefs.FADES, prefs::fadeMinutes, enabled) { minutes(it) }
            StepSetting(R.string.fade_back, Prefs.FADES, prefs::fadeBackMinutes, enabled) { minutes(it) }
        }
    }

    var onlyOnWake by remember { mutableStateOf(prefs.onlyOnWake) }
    if (theme && themeBy == Follow.ROOM || canWarm && warm && warmBy == Follow.ROOM) Group {
        Title(R.string.by_room, R.drawable.ic_room)
        if (LightMeter.available(context)) RoomLight(prefs, lux, enabled, onlyOnWake) else Text(stringResource(R.string.no_sensor))
    }

    Group {
        Title(R.string.dont_change, R.drawable.ic_hold)
        SwitchRow(stringResource(R.string.while_used), onlyOnWake, enabled) {
            onlyOnWake = it
            prefs.onlyOnWake = it
        }
        SwitchSetting(R.string.in_calls, prefs::waitInCalls, enabled)
        SwitchSetting(R.string.sideways, prefs::waitSideways, enabled)
    }

}

@Composable
private fun seconds(it: Int) = when {
    it == 0 -> stringResource(R.string.off)
    it < 60 -> stringResource(R.string.seconds, it)
    else -> minutes(it / 60)
}

@Composable
private fun minutes(it: Int) = if (it == 0) stringResource(R.string.off) else stringResource(R.string.minutes, it)

/** Settings that belong together. */
@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) = Card(
    Modifier.fillMaxWidth(),
    colors = MaterialTheme.colorScheme.run { CardDefaults.cardColors(surfaceContainerLow, onSurface) },
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

/** When the room counts as dark and as light. */
@Composable
private fun RoomLight(prefs: Prefs, lux: Float?, enabled: Boolean, onlyOnWake: Boolean) {
    var threshold by remember { mutableIntStateOf(prefs.threshold) }
    val haptics = LocalHapticFeedback.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        val now = lux?.let { stringResource(R.string.lux, it.roundToInt()) } ?: "–"
        Text(stringResource(R.string.light_now, now), Modifier.weight(1f))
        TextButton(
            enabled = enabled && lux != null,
            contentPadding = PaddingValues(0.dp),
            onClick = {
                // One above the reading, so this light counts as dark.
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                prefs.threshold = lux!!.roundToInt() + 1
                threshold = prefs.threshold
            },
        ) { Text(stringResource(R.string.use_current)) }
    }
    Column {
        val text = stringResource(R.string.lux, threshold)
        Labelled(stringResource(R.string.threshold), text)
        NamedSlider(
            name = stringResource(R.string.threshold), state = text, enabled = enabled,
            // To the fourth power, so most of the slider covers dim rooms.
            value = sqrt(sqrt(threshold / Prefs.MAX_THRESHOLD.toFloat())),
            onChange = { threshold = (it * it * it * it * Prefs.MAX_THRESHOLD).roundToInt().coerceAtLeast(1) },
            onDone = { prefs.threshold = threshold },
        )
    }
    StepSetting(R.string.delay, Prefs.DELAYS, prefs::delaySeconds, enabled && !onlyOnWake) { seconds(it) }
    StepSetting(R.string.margin, Prefs.MARGINS, prefs::margin, enabled) {
        stringResource(R.string.lux, ThemeSwitcher.lightAbove(threshold, it).roundToInt())
    }
    StepSetting(R.string.delay_light, Prefs.DELAYS, prefs::delayLightSeconds, enabled && !onlyOnWake) { seconds(it) }
    SwitchSetting(R.string.at_wake, prefs::atWake, enabled && !onlyOnWake)
    SwitchSetting(R.string.in_pocket, prefs::waitInPocket, enabled)
}

/** The screen shows the warmth while the slider is held. */
@Composable
private fun Warmth(prefs: Prefs, enabled: Boolean) = Column {
    val context = LocalContext.current
    val screen = remember { WarmScreen.get(context) }
    DisposableEffect(screen) { onDispose(screen::release) }
    var warmth by remember { mutableIntStateOf(prefs.warmth) }
    val text = stringResource(R.string.percent, warmth)
    Labelled(stringResource(R.string.warmth), text)
    NamedSlider(
        name = stringResource(R.string.warmth), state = text, value = warmth / 100f, enabled = enabled,
        onChange = {
            warmth = (it * 100).roundToInt()
            screen.hold(warmth)
        },
        onDone = {
            prefs.warmth = warmth
            screen.release()
        },
    )
}

@Composable
private fun SwitchSetting(@StringRes label: Int, setting: KMutableProperty0<Boolean>, enabled: Boolean) {
    var on by remember { mutableStateOf(setting.get()) }
    SwitchRow(stringResource(label), on, enabled) {
        on = it
        setting.set(it)
    }
}

/** A slider over a list of values. */
@Composable
private fun StepSetting(
    @StringRes label: Int, values: List<Int>, setting: KMutableProperty0<Int>, enabled: Boolean, text: @Composable (Int) -> String,
) = Column {
    var value by remember { mutableIntStateOf(setting.get()) }
    val haptics = LocalHapticFeedback.current
    val name = stringResource(label)
    Labelled(name, text(value))
    NamedSlider(
        name = name, state = text(value), enabled = enabled, steps = values.size - 2,
        value = values.indexOf(value).coerceAtLeast(0) / values.lastIndex.toFloat(),
        onChange = {
            val next = values[(it * values.lastIndex).roundToInt()]
            if (next != value) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            value = next
        },
        onDone = { setting.set(value) },
    )
}

@Composable
private fun SwitchRow(
    label: String, on: Boolean, enabled: Boolean = true, title: Boolean = false, @DrawableRes icon: Int? = null,
    onChange: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch) {
            haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            onChange(it)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) { SwitchRowContent(label, on, enabled, title, icon) }
}

@Composable
private fun RowScope.SwitchRowContent(label: String, on: Boolean, enabled: Boolean, title: Boolean, @DrawableRes icon: Int?) {
    icon?.let { GroupIcon(it) }
    Text(label, Modifier.weight(1f).padding(end = 16.dp), style = MaterialTheme.typography.run { if (title) titleMedium else bodyLarge })
    Switch(on, onCheckedChange = null, enabled = enabled)
}

@Composable
private fun RowScope.GroupIcon(@DrawableRes icon: Int) =
    Icon(painterResource(icon), null, Modifier.padding(end = 12.dp).size(22.dp), tint = MaterialTheme.colorScheme.primary)

/** A group's heading, with its icon. */
@Composable
private fun Title(@StringRes text: Int, @DrawableRes icon: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
    GroupIcon(icon)
    Text(stringResource(text), style = MaterialTheme.typography.titleMedium)
}

/** What a part of the app goes by. Sunset needs to know roughly where the phone is. */
@Composable
private fun FollowChoice(prefs: Prefs, timing: Prefs.Timing, by: Follow, enabled: Boolean, onChange: (Follow) -> Unit) {
    var night by remember { mutableStateOf(timing.night) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Choices(prefs, by, listOf(R.string.by_room, R.string.by_sun, R.string.by_hours), enabled) {
            timing.by = it
            onChange(it)
        }
        if (by == Follow.ROOM) {
            Text(stringResource(R.string.at_night))
            Choices(prefs, night, listOf(R.string.off, R.string.by_sun, R.string.by_hours), enabled) {
                timing.night = it
                night = it
            }
        }
        if (by == Follow.HOURS || by == Follow.ROOM && night == Follow.HOURS) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            TimeButton(R.string.from, timing.from, enabled) { timing.from = it }
            TimeButton(R.string.to, timing.to, enabled) { timing.to = it }
        }
    }
}

/** Room light (or off), Sunset, Hours. */
@Composable
private fun Choices(prefs: Prefs, picked: Follow, @StringRes names: List<Int>, enabled: Boolean, onPick: (Follow) -> Unit) {
    val context = LocalContext.current
    var noPlace by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    fun choose(it: Follow) {
        if (it != picked) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        noPlace = false
        onPick(it)
    }
    fun findPlace() = Place.find(context) { found ->
        if (found || prefs.place != null) choose(Follow.SUN) else noPlace = true
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { findPlace() }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Follow.entries.forEachIndexed { i, choice ->
            SegmentedButton(
                picked == choice,
                {
                    if (choice != Follow.SUN) choose(choice)
                    else if (Place.allowed(context)) findPlace()
                    else ask.launch(ACCESS_COARSE_LOCATION)
                },
                SegmentedButtonDefaults.itemShape(i, names.size), enabled = enabled, icon = {},
            ) { Text(stringResource(names[i])) }
        }
    }
    if (noPlace) Text(stringResource(R.string.no_place), style = MaterialTheme.typography.bodyMedium)
}

/** @param minutes after midnight */
@Composable
private fun TimeButton(@StringRes label: Int, minutes: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    var time by remember { mutableIntStateOf(minutes) }
    val text = DateFormat.getTimeFormat(context).format(GregorianCalendar(2000, 0, 1, time / 60, time % 60).time)
    TextButton(enabled = enabled, contentPadding = PaddingValues(0.dp), onClick = {
        val picked = TimePickerDialog.OnTimeSetListener { _, hour, minute ->
            time = hour * 60 + minute
            onChange(time)
        }
        TimePickerDialog(context, picked, time / 60, time % 60, DateFormat.is24HourFormat(context)).show()
    }) { Text(stringResource(label, text)) }
}

@Composable
private fun NamedSlider(
    name: String, state: String, value: Float, enabled: Boolean, steps: Int = 0,
    onChange: (Float) -> Unit, onDone: () -> Unit,
) = Slider(
    value, onChange, enabled = enabled, steps = steps, onValueChangeFinished = onDone,
    modifier = Modifier.semantics { contentDescription = name; stateDescription = state },
)

@Composable
private fun Labelled(label: String, value: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label)
    Text(value)
}
