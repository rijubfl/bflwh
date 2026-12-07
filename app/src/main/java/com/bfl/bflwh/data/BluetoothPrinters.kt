package com.bfl.bflwh.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** A Bluetooth device already paired with the PDA. */
data class PairedPrinter(val name: String, val address: String)

sealed interface PrinterListResult {
    data class Devices(val printers: List<PairedPrinter>) : PrinterListResult
    data object NoPermission : PrinterListResult
    data object BluetoothOff : PrinterListResult
    data object NotSupported : PrinterListResult
}

object BluetoothPrinters {

    /** Runtime permission needed on Android 12+ (null on older versions, where none is needed). */
    val requiredPermission: String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_CONNECT else null

    fun hasPermission(context: Context): Boolean =
        requiredPermission == null ||
            ContextCompat.checkSelfPermission(context, requiredPermission) == PackageManager.PERMISSION_GRANTED

    /**
     * Paired (bonded) devices. Devices reporting the imaging/printer class are listed first;
     * all paired devices are included because many label printers report no class.
     */
    @SuppressLint("MissingPermission") // checked by hasPermission()
    fun paired(context: Context): PrinterListResult {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: return PrinterListResult.NotSupported
        if (!hasPermission(context)) return PrinterListResult.NoPermission
        if (!adapter.isEnabled) return PrinterListResult.BluetoothOff

        val devices = try {
            adapter.bondedDevices.orEmpty()
        } catch (_: SecurityException) {
            return PrinterListResult.NoPermission
        }
        val printers = devices
            .sortedWith(
                compareByDescending<android.bluetooth.BluetoothDevice> {
                    it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.IMAGING
                }.thenBy { it.name.orEmpty().lowercase() }
            )
            .map { PairedPrinter(name = it.name ?: it.address, address = it.address) }
        return PrinterListResult.Devices(printers)
    }
}
