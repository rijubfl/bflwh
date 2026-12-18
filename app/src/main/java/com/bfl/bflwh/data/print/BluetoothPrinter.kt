package com.bfl.bflwh.data.print

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.bfl.bflwh.data.BluetoothPrinters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.UUID

class PrinterException(message: String) : Exception(message)

/**
 * Sends raw printer data (ZPL) to a paired Bluetooth printer.
 * - Classic devices (e.g. Honeywell RP2/RP4): serial port profile (SPP).
 * - LE-only devices (e.g. Zebra ZD621R paired over BLE): Zebra "parser" GATT service.
 */
object BluetoothPrinter {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    // Zebra BLE parser service: data written to TO_PRINTER is handled like data on the serial port.
    private val ZEBRA_PARSER_SERVICE: UUID = UUID.fromString("38EB4A80-C570-11E3-9507-0002A5D5C51B")
    private val ZEBRA_TO_PRINTER: UUID = UUID.fromString("38EB4A82-C570-11E3-9507-0002A5D5C51B")

    private const val TIMEOUT_MS = 30_000L

    suspend fun print(context: Context, address: String, data: String) =
        print(context, address, data.toByteArray(Charsets.UTF_8))

    /** Sends [bytes] as they are (e.g. DPL with UTF-16 Arabic fields). */
    @SuppressLint("MissingPermission") // checked via BluetoothPrinters.hasPermission
    suspend fun print(context: Context, address: String, bytes: ByteArray) {
        if (!BluetoothPrinters.hasPermission(context)) throw PrinterException("Bluetooth permission not granted")
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw PrinterException("Bluetooth not supported")
        if (!adapter.isEnabled) throw PrinterException("Bluetooth is off")

        val device = adapter.getRemoteDevice(address)
        if (device.type != BluetoothDevice.DEVICE_TYPE_LE) {
            withTimeout(TIMEOUT_MS) { printSpp(adapter, device, bytes) }
            return
        }

        // LE-paired printer: LE connects often fail transiently (status 133), so retry,
        // then fall back to classic Bluetooth (Zebra ZD621 is dual-mode, same address).
        var lastError: Exception? = null
        repeat(BLE_ATTEMPTS) { attempt ->
            try {
                withTimeout(BLE_ATTEMPT_TIMEOUT_MS) { printBle(context, device, bytes) }
                return
            } catch (e: Exception) {
                lastError = e
                delay(1_000L * (attempt + 1))
            }
        }
        try {
            withTimeout(TIMEOUT_MS) { printSpp(adapter, device, bytes) }
        } catch (e: Exception) {
            throw PrinterException(
                "${lastError?.message}\nClassic Bluetooth also failed: ${e.message}\n" +
                    "Check the printer is on, in range and not connected to another device."
            )
        }
    }

    private const val BLE_ATTEMPTS = 3
    private const val BLE_ATTEMPT_TIMEOUT_MS = 15_000L

    /**
     * Open SPP links by printer address, kept after a print so the next sticker to the same printer
     * (e.g. Yellow, Yellow, Yellow while slashing) skips the slow connect. Closed after [IDLE_CLOSE_MS].
     */
    private val sockets = mutableMapOf<String, BluetoothSocket>()
    private val idleClose = mutableMapOf<String, Job>()
    private val sppLock = Mutex()
    private val idleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val IDLE_CLOSE_MS = 5 * 60_000L

    @SuppressLint("MissingPermission")
    private suspend fun printSpp(adapter: android.bluetooth.BluetoothAdapter, device: BluetoothDevice, bytes: ByteArray) =
        sppLock.withLock {
            withContext(Dispatchers.IO) {
                val address = device.address
                idleClose.remove(address)?.cancel()
                fun open(): BluetoothSocket {
                    runCatching { adapter.cancelDiscovery() } // discovery slows down connecting
                    return device.createRfcommSocketToServiceRecord(SPP_UUID).also {
                        it.connect()
                        sockets[address] = it
                    }
                }
                fun send(socket: BluetoothSocket) = socket.outputStream.apply {
                    write(bytes)
                    flush()
                }
                try {
                    val kept = sockets[address]?.takeIf { it.isConnected }
                    if (kept != null) {
                        // The printer may have dropped the link (sleep / turned off): reconnect once.
                        try {
                            send(kept)
                        } catch (e: IOException) {
                            closeSpp(address)
                            send(open())
                        }
                    } else {
                        closeSpp(address)
                        send(open())
                    }
                } catch (e: IOException) {
                    closeSpp(address)
                    throw PrinterException("Cannot print to ${device.name ?: device.address}: ${e.message}")
                }
                idleClose[address] = idleScope.launch {
                    delay(IDLE_CLOSE_MS)
                    sppLock.withLock { closeSpp(address) }
                }
            }
        }

    private fun closeSpp(address: String) {
        sockets.remove(address)?.let { runCatching { it.close() } }
    }

    private const val STATUS_TIMEOUT_MS = 2_500L

    /**
     * Asks a classic Bluetooth (SPP) printer for its state with the ZPL `~HS` query. Used before printing a pallet
     * sticker, so a printer that is out of labels, paused or open is reported instead of silently taking the job.
     *
     * - Throws [PrinterException] when the printer cannot be reached (off, out of range, Bluetooth off).
     * - Returns null when the state is unknown: the printer did not answer in time, or it is paired over Bluetooth LE
     *   (the app only writes to LE printers). Unknown is never reported as ready.
     *
     * Uses the same kept SPP link as [print]; it does not print anything.
     */
    @SuppressLint("MissingPermission") // checked via BluetoothPrinters.hasPermission
    suspend fun queryStatus(context: Context, address: String): PrinterHostStatus? {
        if (!BluetoothPrinters.hasPermission(context)) throw PrinterException("Bluetooth permission not granted")
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw PrinterException("Bluetooth not supported")
        if (!adapter.isEnabled) throw PrinterException("Bluetooth is off")
        val device = adapter.getRemoteDevice(address)
        if (device.type == BluetoothDevice.DEVICE_TYPE_LE) return null
        return withTimeout(TIMEOUT_MS) { querySpp(adapter, device) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun querySpp(adapter: android.bluetooth.BluetoothAdapter, device: BluetoothDevice): PrinterHostStatus? =
        sppLock.withLock {
            withContext(Dispatchers.IO) {
                val address = device.address
                idleClose.remove(address)?.cancel()
                fun open(): BluetoothSocket {
                    runCatching { adapter.cancelDiscovery() }
                    return device.createRfcommSocketToServiceRecord(SPP_UUID).also {
                        it.connect()
                        sockets[address] = it
                    }
                }
                fun ask(socket: BluetoothSocket): PrinterHostStatus? {
                    val input = socket.inputStream
                    val buffer = ByteArray(256)
                    while (input.available() > 0) input.read(buffer) // drop anything left from an earlier answer
                    socket.outputStream.apply {
                        write(PrinterHostStatus.QUERY.toByteArray(Charsets.US_ASCII))
                        flush()
                    }
                    val answer = StringBuilder()
                    val deadline = System.currentTimeMillis() + STATUS_TIMEOUT_MS
                    while (System.currentTimeMillis() < deadline && !PrinterHostStatus.isComplete(answer.toString())) {
                        if (input.available() > 0) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            answer.append(String(buffer, 0, n, Charsets.US_ASCII))
                        } else {
                            Thread.sleep(50)
                        }
                    }
                    return PrinterHostStatus.parse(answer.toString())
                }
                val status = try {
                    val kept = sockets[address]?.takeIf { it.isConnected }
                    if (kept != null) {
                        try {
                            ask(kept)
                        } catch (e: IOException) {
                            closeSpp(address)
                            ask(open())
                        }
                    } else {
                        closeSpp(address)
                        ask(open())
                    }
                } catch (e: IOException) {
                    closeSpp(address)
                    throw PrinterException("Printer ${device.name ?: device.address} is offline or out of range: ${e.message}")
                }
                idleClose[address] = idleScope.launch {
                    delay(IDLE_CLOSE_MS)
                    sppLock.withLock { closeSpp(address) }
                }
                status
            }
        }

    /** GATT events forwarded from the callback to the coroutine. */
    private sealed interface GattEvent {
        data class Connected(val ok: Boolean, val status: Int = 0) : GattEvent
        data class ServicesDiscovered(val ok: Boolean) : GattEvent
        data class MtuChanged(val mtu: Int) : GattEvent
        data class Written(val ok: Boolean) : GattEvent
    }

    @SuppressLint("MissingPermission")
    private suspend fun printBle(context: Context, device: BluetoothDevice, bytes: ByteArray) {
        val events = Channel<GattEvent>(Channel.UNLIMITED)
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                events.trySend(GattEvent.Connected(status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED, status))
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                events.trySend(GattEvent.ServicesDiscovered(status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                events.trySend(GattEvent.MtuChanged(if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23))
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                events.trySend(GattEvent.Written(status == BluetoothGatt.GATT_SUCCESS))
            }
        }

        val name = device.name ?: device.address
        val gatt = withContext(Dispatchers.Main) {
            device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        } ?: throw PrinterException("Cannot connect to $name")
        try {
            val connected = events.receive() as? GattEvent.Connected
            if (connected?.ok != true) {
                throw PrinterException("Cannot connect to $name over Bluetooth LE (status ${connected?.status})")
            }

            gatt.requestMtu(512)
            val mtu = (events.receive() as? GattEvent.MtuChanged)?.mtu ?: 23

            gatt.discoverServices()
            if ((events.receive() as? GattEvent.ServicesDiscovered)?.ok != true) {
                throw PrinterException("$name: service discovery failed")
            }
            val characteristic = gatt.getService(ZEBRA_PARSER_SERVICE)?.getCharacteristic(ZEBRA_TO_PRINTER)
                ?: throw PrinterException("$name is not a Zebra BLE printer (parser service not found)")

            // Write in MTU-sized chunks, waiting for each acknowledgement.
            val chunkSize = (mtu - 3).coerceAtLeast(20)
            var offset = 0
            while (offset < bytes.size) {
                val chunk = bytes.copyOfRange(offset, minOf(offset + chunkSize, bytes.size))
                @Suppress("DEPRECATION")
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                characteristic.value = chunk
                @Suppress("DEPRECATION")
                if (!gatt.writeCharacteristic(characteristic)) throw PrinterException("$name: write failed")
                if ((events.receive() as? GattEvent.Written)?.ok != true) throw PrinterException("$name: write not acknowledged")
                offset += chunk.size
            }
            delay(500)
        } finally {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
            events.close()
        }
    }
}
