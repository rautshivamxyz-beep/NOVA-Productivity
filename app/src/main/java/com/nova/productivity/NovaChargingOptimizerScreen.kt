package com.nova.productivity

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

private data class NovaBatteryReading(
    val level: Int,
    val status: Int,
    val plugType: Int,
    val temperatureC: Float?,
    val voltageMv: Int?,
    val currentUa: Int?,
    val batterySideWatts: Double?,
    val minutesToFull: Long?
) {
    val isCharging: Boolean
        get() = status == BatteryManager.BATTERY_STATUS_CHARGING

    val isPlugged: Boolean
        get() = plugType != 0
}

@Composable
fun NovaChargingOptimizerScreen() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("nova_charging_settings", Context.MODE_PRIVATE)
    }
    var reading by remember { mutableStateOf(readNovaBatteryReading(context)) }
    var alertLevel by remember {
        mutableIntStateOf(prefs.getInt("alert_level", 80).coerceIn(50, 100))
    }
    var batterySaverEnabled by remember { mutableStateOf(readBatterySaverState(context)) }
    var showCheckResult by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            reading = readNovaBatteryReading(context)
            batterySaverEnabled = readBatterySaverState(context)
            delay(2000)
        }
    }

    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val chargingNow = reading.isCharging || reading.status == BatteryManager.BATTERY_STATUS_FULL
    val temperature = reading.temperatureC
    val temperatureLabel = when {
        temperature == null -> "Not reported by this device"
        temperature >= 45f -> "Hot — reduce use and allow the phone to cool"
        temperature >= 40f -> "Warm — avoid heavy use while charging"
        else -> "Normal reading"
    }
    val temperatureColor = when {
        temperature == null -> muted
        temperature >= 45f -> Color(0xFFFF887C)
        temperature >= 40f -> Color(0xFFFFC36B)
        else -> Color(0xFF75E0C9)
    }
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }
    val screenOn = powerManager.isInteractive
    val chargingAdvice = when {
        !reading.isPlugged -> "Connect a compatible realme 9V/2A adapter and a good USB-C cable. The phone controls its supported fast-charge mode."
        reading.status == BatteryManager.BATTERY_STATUS_NOT_CHARGING ->
            "The cable is connected but the battery is not charging. Check temperature, cable seating and the phone's battery settings."
        temperature != null && temperature >= 45f ->
            "The battery is hot. Stop demanding tasks and let the phone cool in a ventilated place. Charging may be limited by the phone for safety."
        temperature != null && temperature >= 40f ->
            "The battery is warm. Avoid gaming, video recording and other heavy tasks while charging; thermal management may reduce charging speed."
        reading.level >= 90 ->
            "Charging commonly slows as the battery approaches full. This is normal battery protection, not a fault."
        batterySaverEnabled ->
            "Battery Saver is on. It can reduce background power use, but it does not raise the adapter's charging wattage."
        screenOn ->
            "The screen is on. Turn it off and avoid heavy apps to reduce the phone's own power use while charging."
        else ->
            "No obvious software bottleneck is visible. Keep the phone cool and use a compatible realme adapter and cable."
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Text(
            "NOVA FAST CHARGING ASSISTANT",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            "NOVA checks charging conditions and helps reduce avoidable phone power use. Realme's charging controller still manages the supported fast-charge protocol.",
            color = muted,
            style = MaterialTheme.typography.bodyMedium
        )

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1B2D4D)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BatteryChargingFull, null, tint = Color(0xFF75E0C9))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when (reading.status) {
                            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                            BatteryManager.BATTERY_STATUS_FULL -> "Fully charged"
                            BatteryManager.BATTERY_STATUS_DISCHARGING -> "On battery"
                            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Connected, not charging"
                            else -> "Battery status unavailable"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (reading.level >= 0) "${reading.level}%" else "—",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black
                    )
                }
                Text(
                    "Power source: ${plugDescription(reading.plugType)}",
                    color = Color(0xFFD5DFF4),
                    style = MaterialTheme.typography.bodySmall
                )
                if (chargingNow && reading.level in alertLevel..100) {
                    Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF245E50)) {
                        Text(
                            "Charge alert: battery has reached ${alertLevel}%.",
                            modifier = Modifier.padding(11.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bolt, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("QUICK CHARGING CHECK", fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "Phone: ${Build.MANUFACTURER} ${Build.MODEL}",
                    color = muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    chargingAdvice,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            reading = readNovaBatteryReading(context)
                            batterySaverEnabled = readBatterySaverState(context)
                            showCheckResult = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Check again")
                    }
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Battery controls")
                    }
                }
                if (showCheckResult) {
                    Text(
                        "Updated using the latest Android battery readings. Settings changes must be confirmed in Android.",
                        color = muted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Text(
                    "Screen: ${if (screenOn) "On" else "Off"}    •    Battery Saver: ${if (batterySaverEnabled) "On" else "Off"}",
                    color = muted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Text("CHARGING TELEMETRY", style = MaterialTheme.typography.labelLarge, color = muted)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
            ReadingCard(
                title = "Battery voltage",
                value = reading.voltageMv?.let { String.format(Locale.US, "%.2f V", it / 1000.0) } ?: "Unavailable",
                modifier = Modifier.weight(1f)
            )
            ReadingCard(
                title = "Battery current",
                value = reading.currentUa?.let { String.format(Locale.US, "%.0f mA", it / 1000.0) } ?: "Unavailable",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
            ReadingCard(
                title = "Battery-side power",
                value = reading.batterySideWatts?.let { String.format(Locale.US, "%.2f W", it) } ?: "Unavailable",
                modifier = Modifier.weight(1f)
            )
            ReadingCard(
                title = "Time to full",
                value = reading.minutesToFull?.let { formatMinutes(it) } ?: "Unavailable",
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            "Current and wattage are battery-side estimates from Android's battery gauge, not direct charger-output measurements. The reading cannot prove that a proprietary fast-charge protocol is active.",
            color = muted,
            style = MaterialTheme.typography.labelSmall
        )

        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Thermostat, null, tint = temperatureColor)
                    Spacer(Modifier.width(8.dp))
                    Text("Temperature guard", fontWeight = FontWeight.SemiBold)
                }
                Text(
                    temperature?.let { String.format(Locale.US, "%.1f °C", it) } ?: "Temperature unavailable",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(temperatureLabel, color = temperatureColor, style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("CHARGE ALERT", fontWeight = FontWeight.SemiBold)
                Text("Show an in-app alert when the battery reaches:", color = muted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf(80, 85, 90, 95, 100).forEach { level ->
                        FilterChip(
                            selected = alertLevel == level,
                            onClick = {
                                alertLevel = level
                                prefs.edit().putInt("alert_level", level).apply()
                            },
                            label = { Text("${level}%") }
                        )
                    }
                }
                Text(
                    "The alert is shown while this screen is open. NOVA does not run a permanent background monitor or stop charging at the selected level.",
                    color = muted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("What NOVA can and cannot optimize", fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "NOVA can diagnose heat, charging status, battery-side current and power, and whether Battery Saver is enabled. It can guide you to Android's settings. Android and realme do not expose a public app API for NOVA to force Dart/VOOC charging, change the charging current, or silently enable system Battery Saver. For the Narzo 50A, use its supported 18W Type-C Quick Charge adapter and cable.",
                    color = muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun ReadingCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier,
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

private fun readBatterySaverState(context: Context): Boolean {
    return runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
    }.getOrDefault(false)
}

private fun readNovaBatteryReading(context: Context): NovaBatteryReading {
    val batteryIntent = context.registerReceiver(
        null,
        IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    )
    val levelRaw = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val level = if (levelRaw >= 0 && scale > 0) ((levelRaw * 100f) / scale).toInt().coerceIn(0, 100) else -1
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val plugType = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val tempRaw = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
    val voltageRaw = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
    val temperature = if (tempRaw == Int.MIN_VALUE || tempRaw <= 0) null else tempRaw / 10f
    val voltage = voltageRaw.takeIf { it > 0 }

    val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val currentRaw = runCatching {
        manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
    }.getOrDefault(Int.MIN_VALUE)
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
    // Android documents positive current as current entering the battery.
    val current = currentRaw.takeIf { it != Int.MIN_VALUE && it > 0 && isCharging }
    val watts = if (current != null && voltage != null) {
        (current.toDouble() * voltage.toDouble()) / 1_000_000_000.0
    } else {
        null
    }
    val timeToFull = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        runCatching { manager.computeChargeTimeRemaining() }
            .getOrNull()
            ?.takeIf { it > 0 && isCharging }
            ?.div(60_000L)
    } else {
        null
    }

    return NovaBatteryReading(
        level = level,
        status = status,
        plugType = plugType,
        temperatureC = temperature,
        voltageMv = voltage,
        currentUa = current,
        batterySideWatts = watts,
        minutesToFull = timeToFull
    )
}

private fun plugDescription(type: Int): String = when (type) {
    BatteryManager.BATTERY_PLUGGED_AC -> "AC charger"
    BatteryManager.BATTERY_PLUGGED_USB -> "USB"
    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
    0 -> "Not connected"
    else -> "Other / manufacturer-specific"
}

private fun formatMinutes(minutes: Long): String {
    val hours = minutes / 60
    val remainder = minutes % 60
    return if (hours > 0) "${hours}h ${remainder}m" else "${remainder} min"
}
