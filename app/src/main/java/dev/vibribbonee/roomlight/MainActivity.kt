package dev.vibribbonee.roomlight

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
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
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
import kotlin.math.cbrt
import kotlin.math.roundToInt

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
        if (Prefs(this).warmBySun) Place.find(this) // it may have moved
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
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)

        if (!LightMeter.available(context)) {
            Text(stringResource(R.string.no_sensor))
            return@Column
        }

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
                TextButton(updater::check, enabled = !update.checking) { Text(stringResource(R.string.check_updates)) }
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
    var warm by remember { mutableStateOf(prefs.warm) }
    var warmth by remember { mutableIntStateOf(prefs.warmth) }
    var fadeMinutes by remember { mutableIntStateOf(prefs.fadeMinutes) }
    var onlyOnWake by remember { mutableStateOf(prefs.onlyOnWake) }
    var threshold by remember { mutableIntStateOf(prefs.threshold) }
    var delaySeconds by remember { mutableIntStateOf(prefs.delaySeconds) }

    // The Quick Settings tile can change this while the app is open.
    DisposableEffect(prefs) {
        val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == Prefs.ENABLED) enabled = prefs.enabled
        }
        prefs.store.registerOnSharedPreferenceChangeListener(changed)
        onDispose { prefs.store.unregisterOnSharedPreferenceChangeListener(changed) }
    }

    SwitchRow(stringResource(R.string.follow), enabled) { LightService.turn(context, it) }

    Column {
        Labelled(stringResource(R.string.threshold), stringResource(R.string.lux, threshold))
        NamedSlider(
            name = stringResource(R.string.threshold),
            state = stringResource(R.string.lux, threshold),
            // Cubed, so most of the slider covers dim rooms.
            value = cbrt(threshold / Prefs.MAX_THRESHOLD.toFloat()),
            enabled = enabled,
            onChange = { threshold = (it * it * it * Prefs.MAX_THRESHOLD).roundToInt().coerceAtLeast(1) },
            onDone = { prefs.threshold = threshold },
        )
        Labelled(
            stringResource(R.string.light_now),
            lux?.let { stringResource(R.string.lux, it.roundToInt()) } ?: "–",
            quiet = true,
        )
        TextButton(
            enabled = enabled && lux != null,
            contentPadding = PaddingValues(0.dp),
            onClick = {
                // One above the reading, so this light counts as dark.
                prefs.threshold = lux!!.roundToInt() + 1
                threshold = prefs.threshold
            },
        ) { Text(stringResource(R.string.use_current)) }
    }

    SwitchRow(stringResource(R.string.dark_theme), theme, enabled) {
        theme = it
        prefs.theme = it
    }

    if (WarmScreen.available(context)) Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SwitchRow(stringResource(R.string.warm_screen), warm, enabled) {
            warm = it
            prefs.warm = it
        }
        if (warm) {
            WarmWhen(prefs, enabled)
            val screen = remember { WarmScreen.get(context) }
            DisposableEffect(screen) { onDispose(screen::release) }
            Column {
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
            StepSlider(
                stringResource(R.string.fade), Prefs.FADES, fadeMinutes, enabled,
                text = { if (it == 0) stringResource(R.string.off) else stringResource(R.string.minutes, it) },
                onChange = { fadeMinutes = it }, onDone = { prefs.fadeMinutes = fadeMinutes },
            )
        }
    }

    SwitchRow(stringResource(R.string.only_on_wake), onlyOnWake, enabled) {
        onlyOnWake = it
        prefs.onlyOnWake = it
    }

    StepSlider(
        stringResource(R.string.delay), Prefs.DELAYS, delaySeconds, enabled && !onlyOnWake,
        text = { if (it < 60) stringResource(R.string.seconds, it) else stringResource(R.string.minutes, it / 60) },
        onChange = { delaySeconds = it }, onDone = { prefs.delaySeconds = delaySeconds },
    )

    // Some phones stop background apps to save battery.
    if (!unrestricted) {
        OutlinedButton(onClick = {
            val app = Uri.parse("package:${context.packageName}")
            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app))
        }) { Text(stringResource(R.string.background)) }
    }
}

@Composable
private fun SwitchRow(label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Switch(on, onCheckedChange = null, enabled = enabled)
}

/** What the warm screen follows. Sunset needs to know roughly where the phone is. */
@Composable
private fun WarmWhen(prefs: Prefs, enabled: Boolean) {
    val context = LocalContext.current
    var bySun by remember { mutableStateOf(prefs.warmBySun) }
    var noPlace by remember { mutableStateOf(false) }
    fun choose(sun: Boolean) {
        bySun = sun
        prefs.warmBySun = sun
    }
    fun findPlace() = Place.find(context) { found ->
        val known = found || prefs.place != null
        noPlace = !known
        if (known) choose(true)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { findPlace() }
    Column {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                !bySun, { noPlace = false; choose(false) }, SegmentedButtonDefaults.itemShape(0, 2), enabled = enabled,
            ) { Text(stringResource(R.string.by_room)) }
            SegmentedButton(
                bySun, { if (Place.allowed(context)) findPlace() else ask.launch(ACCESS_COARSE_LOCATION) },
                SegmentedButtonDefaults.itemShape(1, 2), enabled = enabled,
            ) { Text(stringResource(R.string.by_sun)) }
        }
        if (noPlace) Text(stringResource(R.string.no_place), style = MaterialTheme.typography.bodyMedium)
    }
}

/** A slider over a list of values. */
@Composable
private fun StepSlider(
    name: String, values: List<Int>, value: Int, enabled: Boolean,
    text: @Composable (Int) -> String, onChange: (Int) -> Unit, onDone: () -> Unit,
) = Column {
    Labelled(name, text(value))
    NamedSlider(
        name = name, state = text(value), enabled = enabled, steps = values.size - 2,
        value = values.indexOf(value).coerceAtLeast(0) / values.lastIndex.toFloat(),
        onChange = { onChange(values[(it * values.lastIndex).roundToInt()]) },
        onDone = onDone,
    )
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
private fun Labelled(label: String, value: String, quiet: Boolean = false) {
    val style = if (quiet) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium
    val color = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = style, color = color)
        Text(value, style = style, color = color)
    }
}
