package com.bfl.bflwh.ui.warehouse

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bfl.bflwh.data.BoxFromTransferRepository
import com.bfl.bflwh.data.BoxFromTransferRepository.Shop
import com.bfl.bflwh.data.BoxFromTransferRepository.Transfer
import com.bfl.bflwh.data.PairedPrinter
import com.bfl.bflwh.data.pallet.TransferBoxLabel
import com.bfl.bflwh.data.print.BluetoothPrinter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class TransferBoxStatus(val label: String) { PENDING("Pending"), SAVED("Saved"), PRINTED("Printed") }

/** One scanned transfer = one box. [boxNo] is the next number at the scan, and the saved one once it is not [pending]. */
data class TransferBoxRow(
    val transfer: Transfer,
    val boxNo: String,
    val status: TransferBoxStatus = TransferBoxStatus.PENDING,
    /** The last Save ended without an answer from the server, so the box may exist already. */
    val saveUnknown: Boolean = false
) {
    val transferNo: String get() = transfer.transferNo
    val pending: Boolean get() = status == TransferBoxStatus.PENDING
}

/**
 * Warehouse > Build Box from Transfer session. Kept in a ViewModel (scoped to Home), so the grid survives rotation and
 * a visit to another menu; it is lost only on Clear or Logout.
 */
class BoxFromTransferViewModel : ViewModel() {

    var shops by mutableStateOf<List<Shop>>(emptyList())
        private set
    var shopsLoading by mutableStateOf(false)
        private set
    var shop by mutableStateOf<Shop?>(null)
        private set
    var transferNo by mutableStateOf("")
        private set
    /** Scans being checked on the server. */
    var checking by mutableStateOf(0)
        private set
    /** Scanned transfers, in scan order. */
    var rows by mutableStateOf<List<TransferBoxRow>>(emptyList())
        private set
    var saving by mutableStateOf(false)
        private set
    var printing by mutableStateOf(false)
        private set
    /** Box No of the last scanned transfer. */
    var lastBoxNo by mutableStateOf("")
        private set

    /** Red toast (warning, with the scan alert) and green toast (success); the UI clears them once shown. */
    var error by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    val pendingCount: Int get() = rows.count { it.pending }
    /** Saved boxes without a sticker yet. */
    val toPrint: List<TransferBoxRow> get() = rows.filter { it.status == TransferBoxStatus.SAVED }
    val busy: Boolean get() = saving || printing

    /** Quick scans are checked one after the other, so the same transfer scanned twice is always caught. */
    private val scanLock = Mutex()

    fun loadShops() {
        if (shopsLoading || shops.isNotEmpty()) return
        shopsLoading = true
        viewModelScope.launch {
            try {
                shops = BoxFromTransferRepository.shops()
                if (shops.isEmpty()) error = "No shops are set up, Please Contact IT"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Cannot load shops: ${e.message}"
            } finally {
                shopsLoading = false
            }
        }
    }

    fun onShopPick(name: String) {
        shop = shops.firstOrNull { it.name == name } ?: shop
    }

    fun onTransferChange(value: String) {
        transferNo = value
    }

    /**
     * Transfer scanned / Enter / scan button. One transfer at a time: the next one is accepted, and gets its Box No,
     * only once the scanned one is saved or removed.
     */
    fun addTransfer() {
        val scanned = transferNo.trim().uppercase()
        transferNo = ""
        val from = shop
        when {
            from == null -> { error = "Please select a Shop first"; return }
            scanned.isEmpty() -> { error = "Please scan Transfer No"; return }
        }
        checking++
        viewModelScope.launch {
            try {
                scanLock.withLock {
                    if (isScanned(scanned)) {
                        error = "Transfer $scanned is already scanned"
                        return@withLock
                    }
                    rows.firstOrNull { it.pending }?.let {
                        error = "Only one transfer can be scanned at a time.\nPlease Save or remove Transfer ${it.transferNo} first"
                        return@withLock
                    }
                    val found = BoxFromTransferRepository.scan(from!!, scanned)
                    rows = rows + TransferBoxRow(found.transfer, found.boxNo)
                    lastBoxNo = found.boxNo
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Cannot check transfer $scanned"
            } finally {
                checking--
            }
        }
    }

    /** By number only, as the server check: UPCBoxHead does not keep the shop of a transfer. */
    private fun isScanned(number: String) = rows.any { it.transferNo.equals(number, ignoreCase = true) }

    /** Only pending rows can be removed: a saved box stays. */
    fun remove(row: TransferBoxRow) {
        if (saving) return
        rows = rows.filterNot { it.pending && it.transferNo == row.transferNo }
        if (rows.none { it.boxNo == lastBoxNo }) lastBoxNo = rows.lastOrNull()?.boxNo.orEmpty()
    }

    private fun update(transferNo: String, change: (TransferBoxRow) -> TransferBoxRow) {
        rows = rows.map { if (it.transferNo == transferNo) change(it) else it }
    }

    /**
     * Saves every pending transfer, each in its own transaction, so one refused transfer does not stop the others.
     * The Box No is read again by the save, so it can differ from the one shown at the scan.
     * A refused one stays Pending. Stops at a connection or server error.
     */
    fun save() {
        if (busy) return
        val pending = rows.filter { it.pending }
        if (pending.isEmpty()) {
            error = "Please scan at least one Transfer"
            return
        }
        saving = true
        viewModelScope.launch {
            var saved = 0
            var savedBox = ""
            val problems = mutableListOf<String>()
            val renumbered = mutableListOf<String>()
            try {
                for (row in pending) {
                    try {
                        val boxNo = BoxFromTransferRepository.save(row.transfer, retry = row.saveUnknown)
                        update(row.transferNo) { it.copy(boxNo = boxNo, status = TransferBoxStatus.SAVED, saveUnknown = false) }
                        if (boxNo != row.boxNo) renumbered += "${row.boxNo} is now $boxNo"
                        if (lastBoxNo == row.boxNo) lastBoxNo = boxNo
                        savedBox = boxNo
                        saved++
                    } catch (e: IllegalStateException) {
                        if (e is CancellationException) throw e
                        problems += e.message.orEmpty() // refused by a check: nothing was saved for this transfer
                    } catch (e: Exception) {
                        update(row.transferNo) { it.copy(saveUnknown = true) }
                        problems += "Transfer ${row.transferNo} was not confirmed, please Save again: ${e.message}"
                        break
                    }
                }
            } finally {
                saving = false
            }
            if (problems.isEmpty()) {
                message = (if (saved == 1) "Saved Box $savedBox" else "Saved $saved boxes") + renumberedText(renumbered)
            } else {
                val more = if (problems.size > 2) "\n+ ${problems.size - 2} more" else ""
                error = "Saved $saved of ${pending.size}.\n" + problems.take(2).joinToString("\n") + more + renumberedText(renumbered)
            }
        }
    }

    /** Box numbers that changed because other boxes were saved after the scan; the grid shows the new ones. */
    private fun renumberedText(changes: List<String>) = when {
        changes.isEmpty() -> ""
        changes.size <= 2 -> "\nBox number changed: " + changes.joinToString(", ")
        else -> "\n${changes.size} box numbers changed, see the list"
    }

    /** Prints the stickers of [boxes] one by one from their saved boxes; stops at the first error. Never saves a box. */
    fun print(context: Context, printer: PairedPrinter, boxes: List<TransferBoxRow>) {
        if (busy) return
        val saved = boxes.filter { !it.pending }
        if (saved.isEmpty()) {
            error = "Please Save before printing"
            return
        }
        printing = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            var sent = 0
            try {
                for (row in saved) {
                    val label = BoxFromTransferRepository.boxLabel(row.boxNo, row.transferNo)
                    BluetoothPrinter.print(appContext, printer.address, TransferBoxLabel.zpl(label))
                    update(row.transferNo) { it.copy(status = TransferBoxStatus.PRINTED) }
                    sent++
                }
                message = if (sent == 1) "Sticker of Box ${saved.first().boxNo} sent to ${printer.name}"
                else "$sent box stickers sent to ${printer.name}"
            } catch (e: CancellationException) {
                // A printer timeout is a CancellationException too; report it unless this screen is really closing.
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                error = printProblem(sent, saved, "Printer did not answer")
            } catch (e: Exception) {
                error = printProblem(sent, saved, e.message)
            } finally {
                printing = false
            }
        }
    }

    private fun printProblem(sent: Int, boxes: List<TransferBoxRow>, reason: String?) =
        "Printed $sent of ${boxes.size}. Stopped at Box ${boxes[sent].boxNo}: $reason"

    /** Empties the grid; saved boxes stay saved. The shop is kept for the next transfers. */
    fun clear() {
        if (busy) return
        transferNo = ""
        rows = emptyList()
        lastBoxNo = ""
    }
}
