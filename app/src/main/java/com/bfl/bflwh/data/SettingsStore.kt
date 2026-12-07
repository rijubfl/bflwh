package com.bfl.bflwh.data

import android.content.Context

/** Persists simple app settings (e.g. last warehouse) on the device. */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Whether scan fields may open the on-screen keyboard (off = scanner-only input). */
    var isKeyboardEnabled: Boolean
        get() = prefs.getBoolean(KEY_KEYBOARD_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_KEYBOARD_ENABLED, value).apply()

    /** Scan alerts (wrong scan / scan messages): play the alert sound. */
    var isAlertSoundEnabled: Boolean
        get() = prefs.getBoolean(KEY_ALERT_SOUND, true)
        set(value) = prefs.edit().putBoolean(KEY_ALERT_SOUND, value).apply()

    /** Scan alert sound volume, 0..100 (plays on the alarm stream, so it is heard on silent too). */
    var alertVolume: Int
        get() = prefs.getInt(KEY_ALERT_VOLUME, 75).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_ALERT_VOLUME, value.coerceIn(0, 100)).apply()

    /** Scan alerts: vibrate. */
    var isAlertVibrationEnabled: Boolean
        get() = prefs.getBoolean(KEY_ALERT_VIBRATION, true)
        set(value) = prefs.edit().putBoolean(KEY_ALERT_VIBRATION, value).apply()

    /** Warehouse (country) last used to log in (old SaredRef work location), null = none yet. */
    var warehouse: Warehouse?
        get() = Warehouse.fromLabel(prefs.getString(KEY_WAREHOUSE, null))
        set(value) = prefs.edit().putString(KEY_WAREHOUSE, value?.label.orEmpty()).apply()

    /** Bluetooth address of the last selected printer. */
    var printerAddress: String
        get() = prefs.getString(KEY_PRINTER_ADDRESS, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_PRINTER_ADDRESS, value).apply()

    private companion object {
        private const val PREFS_NAME = "bflwh_settings"
        private const val KEY_WAREHOUSE = "work_location"
        private const val KEY_KEYBOARD_ENABLED = "keyboard_enabled"
        private const val KEY_ALERT_SOUND = "alert_sound"
        private const val KEY_ALERT_VOLUME = "alert_volume"
        private const val KEY_ALERT_VIBRATION = "alert_vibration"
        private const val KEY_PRINTER_ADDRESS = "printer_address"
    }
}
