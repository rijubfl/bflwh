package com.bfl.bflwh.ui.settings

import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.clickable
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.PriceChange
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bfl.bflwh.data.SettingsStore
import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.data.db.RoboConnection
import com.bfl.bflwh.ui.common.InfoCard
import com.bfl.bflwh.ui.common.InfoRow
import com.bfl.bflwh.ui.common.ScanAlert
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import com.bfl.bflwh.ui.theme.BflButtonYellow
import com.bfl.bflwh.ui.theme.BflWhTheme
import com.bfl.bflwh.ui.theme.BflYellow

/** Settings page body, shown inside the Home screen. */
@Composable
fun SettingsContent(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val settings = remember { SettingsStore(context) }
    var keyboardEnabled by remember { mutableStateOf(settings.isKeyboardEnabled) }
    var alertSound by remember { mutableStateOf(settings.isAlertSoundEnabled) }
    var alertVolume by remember { mutableStateOf(settings.alertVolume) }
    var alertVibration by remember { mutableStateOf(settings.isAlertVibrationEnabled) }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull()
            .orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Server comes from the warehouse picked at login.
        InfoCard(title = "Connection") {
            InfoRow(Icons.Filled.Warehouse, "Warehouse", DbSession.warehouse?.label ?: "-")
            InfoRow(Icons.Filled.Dns, "Server", DbSession.serverIp.ifBlank { "-" })
            InfoRow(Icons.Filled.Storage, "Database", DbSession.dbName)
            InfoRow(Icons.Filled.Storage, "Country database", DbSession.warehouse?.countryDb ?: "-")
        }

        // Loaded at login (old getControlMain / getControl); read-only here.
        val control = DbSession.control
        fun String.orDash() = ifBlank { "-" }
        fun yesNo(b: Boolean) = if (b) "Yes" else "No"
        fun tokenText(t: String) = if (t.isBlank()) "Not set" else "Set"
        InfoCard(title = "Warehouse Control") {
            InfoRow(Icons.Filled.Warehouse, "Warehouse code", control.warehouseCode.orDash())
            InfoRow(Icons.Filled.Public, "Country code", control.countryCode.orDash())
            InfoRow(Icons.Filled.Tune, "Skip batch in", yesNo(control.skipBatchIn))
            InfoRow(Icons.Filled.Tune, "Max totes in bin", control.maxTotInBin.toString())
            InfoRow(Icons.Filled.Tune, "Box prefix", control.boxPrefix.orDash())
            InfoRow(Icons.Filled.Tune, "GIN customs clearance", control.validateGinCustomsClearance.orDash())
            InfoRow(Icons.Filled.Tune, "LPM / ORAPO pallet build", control.lpmOrapoChecking.orDash())
            InfoRow(Icons.Filled.Tune, "Enter qty", yesNo(control.enterQty))
            InfoRow(Icons.Filled.Tune, "Hide keypad", yesNo(control.hideKeyPad))
            InfoRow(Icons.Filled.SwapHoriz, "Transfer prefix PDA", control.transferPrefixPda.orDash())
            InfoRow(Icons.Filled.SwapHoriz, "Transfer prefix robo", control.transferPrefixRobo.orDash())
        }

        if (control.countryCode.isNotBlank() && control.countryCode != "UAE") {
            InfoCard(title = "Export Warehouse") {
                InfoRow(Icons.Filled.Store, "Store", control.exportCountryStoreName.orDash())
                InfoRow(Icons.Filled.Public, "Export country code", control.exportCountryCode.orDash())
                InfoRow(Icons.Filled.Tune, "Cost code to", control.exportCountryCostCode.orDash())
                InfoRow(Icons.Filled.Tune, "Loc code to", control.exportCountryLocCode.orDash())
                InfoRow(Icons.Filled.Storage, "Country data", control.countryDbName.orDash())
            }
        }

        val robo = control.robo
        InfoCard(title = "Robot / Sorter") {
            InfoRow(Icons.Filled.Dns, "Robo server", robo.serverIp.orDash())
            val roboDb = RoboConnection.forSite(control)
            InfoRow(Icons.Filled.Storage, "Robo connection", roboDb?.label ?: "-")
            if (roboDb != null) {
                InfoRow(Icons.Filled.Dns, "Robo DB server", roboDb.host)
                InfoRow(Icons.Filled.Storage, "Robo database", roboDb.dbName)
                InfoRow(Icons.Filled.Key, "Robo DB login", roboDb.user.ifBlank { "Not set" })
            }
            InfoRow(Icons.Filled.Link, "Chute status API", robo.chuteStatusApi.orDash())
            InfoRow(Icons.Filled.Key, "Chute status token", tokenText(robo.chuteStatusApiToken))
            InfoRow(Icons.Filled.Link, "Chute mapping API", robo.chuteMappingApi.orDash())
            InfoRow(Icons.Filled.Key, "Chute mapping token", tokenText(robo.chuteMappingApiToken))
            InfoRow(Icons.Filled.Link, "Sort task API", robo.sortTaskApi.orDash())
            InfoRow(Icons.Filled.Link, "Label info API", robo.labelInfoApi.orDash())
        }

        InfoCard(title = "Scanner") {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Keyboard, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Keyboard Enable", style = MaterialTheme.typography.bodyMedium, color = Color.Black)
                    Text(
                        "Show on-screen keyboard in scan fields",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.Black.copy(alpha = 0.6f)
                    )
                }
                Switch(
                    checked = keyboardEnabled,
                    onCheckedChange = {
                        keyboardEnabled = it
                        settings.isKeyboardEnabled = it
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = BflYellow
                    )
                )
            }
        }

        InfoCard(title = "Scan Alert") {
            Spacer(Modifier.height(8.dp))
            AlertSwitchRow(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                title = "Alert Sound",
                subtitle = "Beep on a wrong scan or scan message (plays even when muted)",
                checked = alertSound,
                onChange = { alertSound = it; settings.isAlertSoundEnabled = it }
            )
            if (alertSound) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 32.dp)) {
                    Text("Volume", style = MaterialTheme.typography.bodySmall, color = Color.Black, modifier = Modifier.width(56.dp))
                    Slider(
                        value = alertVolume.toFloat(),
                        onValueChange = { alertVolume = it.toInt() },
                        // Saved and played once when the finger is lifted, so the new volume can be heard.
                        onValueChangeFinished = {
                            settings.alertVolume = alertVolume
                            ScanAlert.error(context)
                        },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(thumbColor = Color.Black, activeTrackColor = BflButtonYellow),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$alertVolume%",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        modifier = Modifier.width(44.dp).padding(start = 8.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            AlertSwitchRow(
                icon = Icons.Filled.Vibration,
                title = "Vibration",
                subtitle = "Vibrate on a wrong scan or scan message",
                checked = alertVibration,
                onChange = { alertVibration = it; settings.isAlertVibrationEnabled = it }
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { ScanAlert.error(context) },
                enabled = alertSound || alertVibration,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Test Alert", color = Color.Black)
            }
        }

        InfoCard(title = "About") {
            InfoRow(Icons.Filled.Info, "App version", version)
            InfoRow(Icons.Filled.Android, "Android version", android.os.Build.VERSION.RELEASE)
        }
    }
}


internal val OnGreen = Color(0xFF2E7D32)
private val OnGreenBg = Color(0xFFE8F5E9)
private val OffGrey = Color(0xFF757575)
private val OffGreyBg = Color(0xFFEEEEEE)
private val ValueBg = Color(0xFFFFF8E1)
private val GroupBg = Color(0xFFF7F7F7)
private val PillShape = RoundedCornerShape(50)

/** 12.0 -> "12", 12.5 -> "12.5". */
private fun Float.plain(): String = if (this % 1f == 0f) toInt().toString() else toString()

/** Section of the Store settings card: yellow icon badge + title ([action] on the right), rows on a light grey panel. */
@Composable
internal fun SettingGroup(
    icon: ImageVector,
    title: String,
    /** Open regardless of the header toggle (e.g. while the section is edited). */
    forceExpanded: Boolean = false,
    action: @Composable () -> Unit = {},
    rows: @Composable ColumnScope.() -> Unit
) {
    // Tap the header to expand / collapse; starts collapsed.
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    val open = expanded || forceExpanded
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !open }
        ) {
            Icon(
                if (open) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (open) "Collapse" else "Expand",
                tint = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(2.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(BflYellow)
            ) {
                Icon(icon, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                modifier = Modifier.weight(1f)
            )
            action()
        }
        AnimatedVisibility(visible = open, enter = expandVertically(), exit = shrinkVertically()) {
            Column {
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(GroupBg)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    content = rows
                )
            }
        }
    }
}

/** On / Off setting with a green or grey pill. */
@Composable
internal fun SettingRow(label: String, value: Boolean) {
    SettingLine(label) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(if (value) OnGreenBg else OffGreyBg, PillShape)
                .padding(horizontal = 10.dp, vertical = 3.dp)
        ) {
            Icon(
                if (value) Icons.Filled.Check else Icons.Filled.Close,
                contentDescription = null,
                tint = if (value) OnGreen else OffGrey,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                if (value) "ON" else "OFF",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (value) OnGreen else OffGrey
            )
        }
    }
}

/** Text / number setting in a soft yellow pill. */
@Composable
internal fun SettingRow(label: String, value: String) {
    SettingLine(label) {
        Text(
            value.ifBlank { "-" },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = Color.Black,
            maxLines = 1,
            modifier = Modifier
                .background(ValueBg, PillShape)
                .padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun SettingLine(label: String, value: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Black.copy(alpha = 0.85f),
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        value()
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsContentPreview() {
    BflWhTheme {
        SettingsContent(contentPadding = PaddingValues())
    }
}

/** One on/off line of the Scan Alert card (same look as Keyboard Enable). */
@Composable
private fun AlertSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = Color.Black)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color.Black.copy(alpha = 0.6f))
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = BflYellow)
        )
    }
}
