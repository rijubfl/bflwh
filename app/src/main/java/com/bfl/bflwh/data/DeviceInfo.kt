package com.bfl.bflwh.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.util.Log

/** Identity of this PDA, read once at login and kept in the session. */
data class DeviceIdentity(
    /** Wi-Fi MAC, e.g. "0C:23:69:70:C0:21" ("" if not available). */
    val macAddress: String,
    /** Bluetooth MAC, e.g. "0C:23:69:70:C0:20" ("" if not available). */
    val bluetoothMac: String = "",
    /** Hardware serial number on the device label, e.g. "21316B1495". */
    val serialNumber: String = "",
    /** Device name from Settings, e.g. "TEST001". */
    val deviceName: String,
    /** Android ID: unique per device + app signing key (changes after factory reset). */
    val androidId: String,
    /** e.g. "Honeywell". */
    val manufacturer: String = "",
    /** e.g. "EDA52". */
    val model: String = "",
    /** Honeywell part / configuration number, e.g. "EDA52-11AE84N21R". */
    val partNumber: String = "",
    /** Android version, e.g. "11". */
    val androidVersion: String = "",
    /** Firmware build, e.g. "218.01.14.0139". */
    val firmware: String = "",
    /** Current IPv4 address, e.g. "10.20.228.48". */
    val ipAddress: String = "",
    /** Honeywell assembly date (yyyyMMdd), e.g. "20211112". */
    val assemblyDate: String = "",
    /** Honeywell scan engine, e.g. "s0703". */
    val scanEngine: String = "",
    /** Internal storage size, e.g. "128GB". */
    val storageSize: String = "",
    /** Battery level 0-100 at login time (-1 if unknown). */
    val batteryLevel: Int = -1,
    /** Charging at login time. */
    val isCharging: Boolean = false
) {
    /** Best unique id for this PDA: serial number, else Android ID. */
    val uniqueId: String get() = serialNumber.ifBlank { androidId }
}

object DeviceInfo {

    private const val TAG = "DeviceInfo"

    fun read(context: Context): DeviceIdentity {
        val identity = DeviceIdentity(
            // Honeywell exposes the real addresses in vendor properties; Android's own APIs hide them.
            macAddress = formatMac(prop("ro.vendor.hon.wlan.addr")),
            bluetoothMac = formatMac(prop("ro.vendor.hon.bt.addr")),
            serialNumber = firstProp("ro.vendor.hon.extserial.num", "ro.serialno", "ro.boot.serialno"),
            deviceName = deviceName(context),
            androidId = androidId(context),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            partNumber = firstProp("ro.vendor.hon.extpart.num", "ro.vendor.hon.extconf.num"),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            firmware = Build.DISPLAY.orEmpty(),
            ipAddress = DeviceNetwork.localIpv4(context).orEmpty(),
            assemblyDate = prop("ro.vendor.hon.assembly.date").orEmpty(),
            scanEngine = prop("ro.vendor.hon.sys.scan_engine").orEmpty(),
            storageSize = prop("ro.vendor.hon.sys.emmc_size").orEmpty(),
            batteryLevel = batteryManager(context)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1,
            isCharging = batteryManager(context)?.isCharging ?: false
        )
        Log.i(TAG, identity.toString())
        return identity
    }

    private fun batteryManager(context: Context) = context.getSystemService(BatteryManager::class.java)

    fun deviceName(context: Context): String =
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL

    @SuppressLint("HardwareIds")
    private fun androidId(context: Context): String =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()

    /** "0c236970c021" -> "0C:23:69:70:C0:21"; empty / all-zero -> "". */
    internal fun formatMac(raw: String?): String {
        val hex = raw.orEmpty().replace(":", "").replace("-", "").trim()
        if (hex.length != 12 || hex.all { it == '0' } || !hex.all { it.isLetterOrDigit() }) return ""
        return hex.uppercase().chunked(2).joinToString(":")
    }

    private fun firstProp(vararg keys: String): String =
        keys.firstNotNullOfOrNull { key ->
            prop(key)?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
        }.orEmpty()

    @SuppressLint("PrivateApi")
    private fun prop(key: String): String? = runCatching {
        Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java)
            .invoke(null, key) as? String
    }.getOrNull()
}
