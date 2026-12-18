package com.bfl.bflwh.ui.robo

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bfl.bflwh.data.OffloadingRepository
import com.bfl.bflwh.data.OffloadingRepository.BoxSource
import com.bfl.bflwh.data.OffloadingRepository.BoxType
import com.bfl.bflwh.data.OffloadingRepository.GeneratedBox
import com.bfl.bflwh.data.OffloadingRepository.ReservedBox
import com.bfl.bflwh.data.OffloadingRepository.ScannedBox
import com.bfl.bflwh.data.PairedPrinter
import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.data.pallet.BoxLabel
import com.bfl.bflwh.data.pallet.PalletLabel
import com.bfl.bflwh.data.pallet.PalletNumbers
import com.bfl.bflwh.data.print.BluetoothPrinter
import com.bfl.bflwh.data.print.PrinterHostStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/** Where the container lookup stands. */
enum class ContainerStatus {
    /** Not looked up yet (or edited since). */
    NONE,
    CHECKING,
    /** In USA..USAOrgFile: POs and their boxes are known. */
    FOUND,
    /** Not in USA..USAOrgFile: PO may be typed in, boxes cannot be checked. */
    NOT_FOUND
}

/** Pallet of the current scan session. */
enum class PalletState {
    /** No pallet yet: Generate Pallet. */
    NONE,
    /** Reserved: print its sticker, stick it on the pallet and scan it. Boxes cannot be scanned yet. */
    RESERVED,
    /** The printed sticker was scanned back: boxes can be scanned and box stickers generated. */
    VERIFIED,
    /** Saved: boxes are read-only, labels can be printed again; New Pallet starts the next one. */
    SAVED
}

/**
 * Robo > Supplier Boxes scan session: Container > PO > Remarks > Generate Pallet > Print Pallet Sticker >
 * Scan Pallet No > scan boxes (and Generate / print / scan stickers for boxes without one) > Save.
 * Generate, print and scan write nothing operational: UsaPallets, KNBBoxes and the scan record are written at Save.
 * Kept in a ViewModel (scoped to Home), so unsaved scans survive rotation, a visit to another menu and a failed
 * Save; they are lost only on Clear, New Pallet or Logout.
 */
class OffloadingBoxesViewModel : ViewModel() {

    var containerNo by mutableStateOf("")
        private set
    var containerStatus by mutableStateOf(ContainerStatus.NONE)
        private set
    var poNo by mutableStateOf("")
        private set
    /** The container's POs (from USA..USAOrgFile); more than one = the user must pick. */
    var poOptions by mutableStateOf<List<String>>(emptyList())
        private set
    /** PO -> expected box keys ([OffloadingRepository.boxKey]) of the found container. */
    private var expectedBoxes: Map<String, Set<String>> = emptyMap()
    /** Box key -> pallet, for boxes of this container already saved (KNBBoxes): refused at scan. */
    private var savedBoxes: Map<String, String> = emptyMap()
    /** Box key -> pallet of the Box Nos generated for this container (other pallets' labels are refused at scan). */
    private var reservedBoxes: Map<String, ReservedBox> = emptyMap()
    /** Group the pallet gets (shown only; the reservation holds it). */
    var groupName by mutableStateOf("")
        private set
    var remarks by mutableStateOf("")
        private set
    var entryDate: LocalDate by mutableStateOf(LocalDate.now())
        private set

    var palletNo by mutableStateOf("")
        private set
    var palletState by mutableStateOf(PalletState.NONE)
        private set
    var generating by mutableStateOf(false)
        private set
    /** Pallet sticker labels sent to a printer (before Save): 0 = not printed yet, the scan is refused. */
    var palletPrintCount by mutableStateOf(0)
        private set
    /** Scan Pallet No field. */
    var palletScan by mutableStateOf("")
        private set
    var verifying by mutableStateOf(false)
        private set
    /** Saved pallet (state SAVED), as read back from the database. */
    var savedPallet by mutableStateOf<OffloadingRepository.SavedPallet?>(null)
        private set
    /** Session id of the pallet: made at Generate, the reservation's key, reused by every Save retry. */
    private var saveKey: String? = null

    /** Box Nos generated for this pallet (Generate Box Stickers), in sequence order, with their print count. */
    var generatedBoxes by mutableStateOf<List<GeneratedBox>>(emptyList())
        private set
    var generatingBoxes by mutableStateOf(false)
        private set
    /** Request id of the box sticker batch being generated: a retry after a lost reply makes no new numbers. */
    private var boxBatchKey: Pair<Int, String>? = null

    var boxNo by mutableStateOf("")
        private set
    /** Scanned boxes, in scan order. */
    var boxes by mutableStateOf<List<ScannedBox>>(emptyList())
        private set
    /** Box not under the selected PO, waiting for "add it as Excess Box?" Yes / No. */
    var pendingExcess by mutableStateOf<String?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    var printing by mutableStateOf(false)
        private set

    /** Last accepted scan (box key, time): the same code again within [DOUBLE_SCAN_MS] is a scanner double trigger. */
    private var lastAccepted: Pair<String, Long>? = null

    /** Red toast (warning, with the scan alert) and green toast (success); the UI clears them once shown. */
    var error by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    val normalCount: Int get() = boxes.count { it.type == BoxType.NORMAL }
    val excessCount: Int get() = boxes.count { it.type == BoxType.EXCESS }

    /** Generated labels of this pallet that are still open (not cancelled). */
    private val openGenerated: List<GeneratedBox> get() = generatedBoxes.filter { it.status == "OPEN" || palletState == PalletState.SAVED }
    val generatedCount: Int get() = openGenerated.size
    val generatedScannedCount: Int get() = boxes.count { it.source == BoxSource.GENERATED }
    /** Generated labels not scanned (printed or not): not on the pallet, not counted, not saved. */
    val pendingGenerated: List<String>
        get() {
            val scanned = boxes.filter { it.source == BoxSource.GENERATED }.map { it.boxNo }.toSet()
            return openGenerated.map { it.boxNo }.filter { it !in scanned }
        }

    /** Container is set and looked up. */
    val containerReady: Boolean
        get() = containerStatus == ContainerStatus.FOUND || containerStatus == ContainerStatus.NOT_FOUND

    /** The container has several POs and none is picked yet: pallet and box scanning are blocked. */
    val poSelectionNeeded: Boolean
        get() = containerStatus == ContainerStatus.FOUND && poOptions.size > 1 && poNo.isBlank()

    /** PO can be typed only when the container is not found / has no PO (no PO list to pick from). */
    val poEditable: Boolean
        get() = containerStatus == ContainerStatus.NOT_FOUND ||
            (containerStatus == ContainerStatus.FOUND && poOptions.isEmpty())

    /** Container, PO and Remarks are fixed once a pallet is generated (they are part of it): Clear to change them. */
    val containerLocked: Boolean get() = palletState != PalletState.NONE || boxes.isNotEmpty()

    val canGenerate: Boolean
        get() = containerReady && !poSelectionNeeded && palletState == PalletState.NONE && !generating

    /** A reserved, unsaved pallet (its sticker can be printed). */
    val palletOpen: Boolean get() = palletState == PalletState.RESERVED || palletState == PalletState.VERIFIED

    /** Boxes can be scanned: the pallet sticker was printed and scanned back. */
    val canScanBoxes: Boolean
        get() = palletState == PalletState.VERIFIED && containerReady && !poSelectionNeeded

    /** Print menu of a saved pallet (pallet label, box labels). */
    val canPrint: Boolean get() = palletState == PalletState.SAVED && savedPallet != null && !printing

    /** Users with the reprint permission (checked again on the server when printing). */
    val canReprint: Boolean
        get() = DbSession.control.activeMenus.any { it.equals(OffloadingRepository.REPRINT_PERMISSION, ignoreCase = true) }

    val hasData: Boolean
        get() = containerNo.isNotBlank() || poNo.isNotBlank() || remarks.isNotBlank() || boxes.isNotEmpty() ||
            palletState != PalletState.NONE

    /** A reserved pallet or scans that Clear would discard. */
    val hasUnsavedPallet: Boolean get() = palletOpen || (palletState != PalletState.SAVED && boxes.isNotEmpty())

    /** Page opened: Entry Date is today's date unless a scan session is already running. */
    fun onPageLoad() {
        if (boxes.isEmpty() && palletState == PalletState.NONE) entryDate = LocalDate.now()
    }

    fun onContainerChange(value: String) {
        if (containerLocked) return
        containerNo = value
        resetPo()
    }

    private fun resetPo() {
        containerStatus = ContainerStatus.NONE
        poNo = ""
        poOptions = emptyList()
        expectedBoxes = emptyMap()
        savedBoxes = emptyMap()
        reservedBoxes = emptyMap()
        groupName = ""
    }

    /** Container scanned / typed + Enter / scan button: its POs, boxes, group and saved boxes. */
    fun lookupContainer() {
        if (containerStatus == ContainerStatus.CHECKING || containerLocked) return
        val scanned = PalletNumbers.normalize(containerNo)
        containerNo = scanned
        if (scanned.isEmpty()) {
            error = "Please enter Container No"
            return
        }
        containerStatus = ContainerStatus.CHECKING
        viewModelScope.launch {
            try {
                val info = OffloadingRepository.containerInfo(scanned)
                if (containerNo != scanned) return@launch // edited while checking
                savedBoxes = info.savedBoxes
                reservedBoxes = info.reservedBoxes
                groupName = info.groupName
                if (!info.found) {
                    expectedBoxes = emptyMap()
                    poOptions = emptyList()
                    poNo = ""
                    containerStatus = ContainerStatus.NOT_FOUND
                    error = "Container Number not found."
                    return@launch
                }
                expectedBoxes = info.boxesByPo
                val pos = info.boxesByPo.keys.filter { it.isNotBlank() }
                containerStatus = ContainerStatus.FOUND
                when (pos.size) {
                    0 -> { poOptions = emptyList(); poNo = ""; message = "No PO Number found for the selected Container" }
                    // Single PO: auto-populated and selected.
                    1 -> { poOptions = pos; poNo = pos.first() }
                    // Several POs: the user must pick one before generating the pallet.
                    else -> { poOptions = pos; poNo = ""; message = "Container has ${pos.size} POs, please select a PO Number" }
                }
            } catch (e: Exception) {
                if (containerNo == scanned) containerStatus = ContainerStatus.NONE
                error = "Cannot check Container No: ${e.message}"
            }
        }
    }

    fun onPoChange(value: String) {
        if (poEditable && !containerLocked) poNo = value.uppercase()
    }

    fun onPoPick(value: String) {
        if (value in poOptions && !containerLocked) poNo = value
    }

    fun onRemarksChange(value: String) {
        if (!containerLocked && value.length <= PalletNumbers.MAX_REMARKS_LENGTH) remarks = value
    }

    fun onBoxChange(value: String) {
        boxNo = value
    }

    fun onPalletScanChange(value: String) {
        palletScan = value
    }

    /** Why Generate Pallet cannot run yet, or null. */
    fun generateProblem(): String? = when {
        !containerReady -> "Please scan Container No first"
        poSelectionNeeded -> "Please select a PO Number."
        remarks.isBlank() -> "Please enter Remarks"
        palletState != PalletState.NONE -> "Pallet $palletNo is already generated"
        else -> PalletNumbers.containerProblem(containerNo) ?: PalletNumbers.poProblem(poNo)
    }

    /**
     * Generate Pallet: reserves the container's next Pallet No for this session (nothing operational is written).
     * An open pallet of this user / device / container / PO is taken up again (app closed before Save).
     */
    fun generatePallet(onGenerated: () -> Unit) {
        if (generating) return
        generateProblem()?.let { error = it; return }
        generating = true
        val container = containerNo
        val po = PalletNumbers.normalize(poNo)
        val key = saveKey ?: UUID.randomUUID().toString().also { saveKey = it }
        viewModelScope.launch {
            try {
                val r = OffloadingRepository.reservePallet(container, po, remarks, key)
                saveKey = r.sessionKey
                poNo = r.poNo
                remarks = r.remarks
                if (r.groupName.isNotBlank()) groupName = r.groupName
                palletNo = r.palletNo
                palletPrintCount = r.printCount
                palletMaxReprints = r.maxReprints
                generatedBoxes = r.boxes
                palletScan = ""
                palletState = if (r.verified) PalletState.VERIFIED else PalletState.RESERVED
                message = when {
                    r.resumed && r.verified -> "Open pallet ${r.palletNo} taken up again (verified), scan the boxes"
                    r.resumed -> "Open pallet ${r.palletNo} taken up again. Print its sticker if needed, then scan it"
                    else -> "Pallet ${r.palletNo} reserved. Print the pallet sticker"
                }
                onGenerated()
            } catch (e: Exception) {
                error = "Cannot generate pallet: ${e.message}"
            } finally {
                generating = false
            }
        }
    }

    /** Reprints allowed after the first pallet sticker (server setting, sent with the reservation). */
    var palletMaxReprints by mutableStateOf(OffloadingRepository.DEFAULT_MAX_REPRINTS)

    /** Reprints of the reserved pallet's sticker used so far (prints sent after the first one). */
    val palletReprintsUsed: Int get() = (palletPrintCount - 1).coerceAtLeast(0)

    /** The first print and every allowed reprint are used: Reprint Sticker is off. */
    val reprintLimitReached: Boolean get() = palletPrintCount > palletMaxReprints

    /** A pallet sticker print whose audit row could not be written yet (sent again before the next print). */
    private data class StickerLog(
        val palletNo: String, val requestId: String, val attemptNo: Int, val reprint: Boolean, val sent: Boolean,
        val printerStatus: String, val error: String?, val printer: String
    )
    private var pendingStickerLog: StickerLog? = null

    /** Writes [log]; a few quick retries (the request id makes a repeat harmless). False when it is still not written. */
    private suspend fun writeStickerLog(log: StickerLog): Boolean {
        repeat(3) { attempt ->
            try {
                OffloadingRepository.logPalletStickerPrint(
                    log.palletNo, log.requestId, log.attemptNo, log.reprint, log.sent, log.printerStatus, log.error, log.printer
                )
                return true
            } catch (e: Exception) {
                if (attempt < 2) delay(700L * (attempt + 1))
            }
        }
        return false
    }

    /**
     * Print / Reprint Pallet Sticker (before Save): the SAME reserved Pallet No, from the reservation's label data.
     *
     * 1. The server checks access, the open reservation, and the reprint limit (any user, [palletMaxReprints] reprints
     *    after the first print).
     * 2. The printer is asked for its state (ZPL `~HS`). Offline, out of labels, head open, paused: nothing is sent
     *    and the attempt does not count. A printer that does not answer is "status unknown" and the job is sent.
     * 3. The sticker is sent. Only a sent job counts (reservation PrintCount + 1); sent is not proof of a readable
     *    sticker, so the user is asked to check it, and scanning it in Scan Pallet No is the real check.
     * Every attempt is logged with a request id, so a retried log never counts twice. Nothing operational is written.
     */
    fun printPalletSticker(context: Context, printer: PairedPrinter, onDone: () -> Unit = {}) {
        if (printing) return
        val key = saveKey
        if (!palletOpen || key == null) {
            error = "Please Generate Pallet first"
            return
        }
        if (reprintLimitReached) {
            error = OffloadingRepository.REPRINT_LIMIT_MESSAGE
            return
        }
        printing = true
        val appContext = context.applicationContext
        val pallet = palletNo
        val requestId = UUID.randomUUID().toString()
        val printerName = printerLabel(printer)
        viewModelScope.launch {
            // A sent sticker whose log was lost must count before the limit is checked again.
            pendingStickerLog?.let { if (writeStickerLog(it)) pendingStickerLog = null }
            var log: StickerLog? = null
            try {
                val r = try {
                    OffloadingRepository.reservedPalletPrint(pallet, key)
                } catch (e: OffloadingRepository.ReprintLimitException) {
                    palletPrintCount = maxOf(palletPrintCount, palletMaxReprints + 1)
                    throw e
                }
                palletMaxReprints = r.maxReprints
                palletPrintCount = r.printCount
                val reprint = r.printCount > 0
                val attemptNo = r.printCount + 1
                fun attempt(sent: Boolean, status: String, problem: String?) =
                    StickerLog(pallet, requestId, attemptNo, reprint, sent, status, problem, printerName)

                // Printer state first: a printer that reports a problem gets no job, and the attempt does not count.
                val status = try {
                    BluetoothPrinter.queryStatus(appContext, printer.address)
                } catch (e: Exception) {
                    log = attempt(false, "OFFLINE", e.message ?: "Printer unreachable")
                    error = "Printer is offline. Check the connection.\n${e.message.orEmpty()}".trim()
                    return@launch
                }
                status?.problem?.let { problem ->
                    log = attempt(false, status.code, problem)
                    error = problem
                    return@launch
                }

                try {
                    BluetoothPrinter.print(appContext, printer.address, PalletLabel.zpl(r.labelData()))
                } catch (e: Exception) {
                    log = attempt(false, "ERROR", e.message ?: "Error")
                    error = "Sticker printing failed. Please retry.\n${e.message.orEmpty()}".trim()
                    return@launch
                }
                palletPrintCount = r.printCount + 1

                // After the job: a printer that knew its state is asked again (e.g. ran out of labels on this one).
                val after = if (status != null) {
                    delay(1_500)
                    runCatching { BluetoothPrinter.queryStatus(appContext, printer.address) }.getOrNull()
                } else null
                val counter = if (reprint) " Reprints: $palletReprintsUsed/$palletMaxReprints." else ""
                val next = if (palletState == PalletState.RESERVED) " Stick it on the pallet and scan it." else ""
                when {
                    after?.problem != null -> {
                        log = attempt(true, after.code, "After printing: ${after.problem}")
                        error = "Printer reports a problem after printing: ${after.problem} " +
                            "The sticker may not have printed; check it before reprinting.$counter"
                    }
                    status == null -> {
                        log = attempt(true, "UNKNOWN", null)
                        message = "Print job submitted. Please confirm the sticker was printed.$counter$next"
                    }
                    else -> {
                        log = attempt(true, PrinterHostStatus.READY, null)
                        message = "Print job sent to ${printer.name}. Please confirm the sticker was printed.$counter$next"
                    }
                }
                onDone()
            } catch (e: OffloadingRepository.ReprintLimitException) {
                error = e.message
            } catch (e: Exception) {
                error = "Cannot print: ${e.message}"
            } finally {
                // Audit of every attempt that passed the server checks; a sent sticker counts toward the limit.
                // The button stays off until this is written, so the next request sees the new count.
                log?.let { entry ->
                    if (!writeStickerLog(entry) && entry.sent) {
                        pendingStickerLog = entry
                        error = listOfNotNull(error, "Sticker sent, but the print could not be recorded yet. It is recorded with the next print.")
                            .joinToString("\n")
                    }
                }
                printing = false
            }
        }
    }

    /**
     * Scan Pallet No: the scanned sticker must be the generated Pallet No exactly; then the server confirms the
     * reservation (open, printed, number not taken) and box scanning starts. A mismatch keeps box scanning disabled.
     */
    fun verifyPallet(onVerified: () -> Unit) {
        if (verifying) return
        val scanned = palletScan
        val key = saveKey
        when {
            palletState == PalletState.VERIFIED -> { error = "Pallet $palletNo is already verified"; return }
            palletState != PalletState.RESERVED || key == null -> { error = "Please Generate Pallet first"; return }
            scanned.isBlank() -> { error = "Please scan the pallet sticker"; return }
            !PalletNumbers.matchesScan(scanned, palletNo) -> {
                palletScan = ""
                error = "Invalid Pallet No. Please scan the generated pallet sticker."
                return
            }
            palletPrintCount <= 0 -> { palletScan = ""; error = "Please print the pallet sticker first"; return }
        }
        verifying = true
        val pallet = palletNo
        viewModelScope.launch {
            try {
                OffloadingRepository.verifyPallet(pallet, key!!)
                palletState = PalletState.VERIFIED
                palletScan = ""
                message = "Pallet verified successfully. You can now scan boxes."
                onVerified()
            } catch (e: Exception) {
                palletScan = ""
                error = "Cannot verify pallet: ${e.message}"
            } finally {
                verifying = false
            }
        }
    }

    /** Why Generate Box Stickers cannot run, or null. */
    fun boxStickerProblem(count: Int?): String? = when {
        palletState != PalletState.VERIFIED -> "Please scan the pallet sticker first"
        count == null || count < 1 -> "Please enter the number of boxes (1 or more)"
        count > OffloadingRepository.MAX_BOX_STICKERS_PER_BATCH ->
            "At most ${OffloadingRepository.MAX_BOX_STICKERS_PER_BATCH} box stickers at a time"
        else -> null
    }

    /**
     * Generate Box Stickers: [count] new Box Nos for the verified pallet (reserved, not scanned: they are added to
     * the grid only when their printed label is scanned). A retry of the same count after an error reuses the request
     * id, so a lost reply never doubles the numbers.
     */
    fun generateBoxStickers(count: Int, onGenerated: (List<String>) -> Unit = {}) {
        if (generatingBoxes) return
        boxStickerProblem(count)?.let { error = it; return }
        val key = saveKey ?: return
        val batch = boxBatchKey?.takeIf { it.first == count }?.second ?: UUID.randomUUID().toString()
        boxBatchKey = count to batch
        generatingBoxes = true
        val before = generatedBoxes.map { it.boxNo }.toSet()
        viewModelScope.launch {
            try {
                val all = OffloadingRepository.generateBoxes(containerNo, palletNo, key, count, batch)
                generatedBoxes = all
                boxBatchKey = null
                val added = all.map { it.boxNo }.filter { it !in before }
                message = if (added.isEmpty()) "Box stickers already generated" else
                    "${added.size} box sticker(s) generated: ${added.first()}" + (if (added.size > 1) " to ${added.last()}" else "")
                onGenerated(added)
            } catch (e: Exception) {
                error = "Cannot generate box stickers: ${e.message}"
            } finally {
                generatingBoxes = false
            }
        }
    }

    /**
     * Prints generated labels [boxNos] of the open pallet (same Box Nos on every reprint), one by one; on a printer
     * error the rest is not sent and the message says how many were sent. Nothing is added to the grid.
     */
    fun printGeneratedLabels(context: Context, printer: PairedPrinter, boxNos: List<String>) {
        if (printing) return
        val key = saveKey
        if (!palletOpen || key == null) {
            error = "Please Generate Pallet first"
            return
        }
        if (boxNos.isEmpty()) {
            error = "Please select at least one generated label"
            return
        }
        printing = true
        val appContext = context.applicationContext
        val pallet = palletNo
        viewModelScope.launch {
            val attempts = mutableListOf<Triple<String?, Boolean, String?>>()
            try {
                val (r, labels) = OffloadingRepository.generatedBoxPrints(pallet, key, boxNos)
                for ((i, label) in labels.withIndex()) {
                    if (labels.size > 1) printProgress = "${i + 1}/${labels.size}"
                    try {
                        BluetoothPrinter.print(appContext, printer.address, BoxLabel.zpl(r.boxLabelData(label.boxNo)))
                        attempts += Triple(label.boxNo, label.printCount > 0, null)
                    } catch (e: Exception) {
                        attempts += Triple(label.boxNo, label.printCount > 0, e.message ?: "Error")
                        val sent = attempts.count { it.third == null }
                        error = if (labels.size == 1) "Cannot print box label: ${e.message}"
                        else "Printed $sent of ${labels.size} box labels. Stopped at ${label.boxNo}: ${e.message}\n" +
                            "Print the remaining labels again."
                        break
                    }
                }
                val sentBoxes = attempts.filter { it.third == null }.mapNotNull { it.first }.toSet()
                generatedBoxes = generatedBoxes.map { if (it.boxNo in sentBoxes) it.copy(printCount = it.printCount + 1) else it }
                if (sentBoxes.size == labels.size) {
                    message = if (labels.size == 1) "Box ${labels.first().boxNo} label sent to ${printer.name}. Stick it on and scan it"
                    else "${labels.size} box labels sent to ${printer.name}. Stick them on and scan each box"
                }
            } catch (e: Exception) {
                error = "Cannot print box labels: ${e.message}"
            } finally {
                printProgress = null
                printing = false
            }
            if (attempts.isNotEmpty()) {
                try {
                    OffloadingRepository.logReservedPrints(pallet, attempts, printerLabel(printer))
                } catch (e: Exception) {
                    if (error == null) error = "Labels sent, but the prints could not be recorded: ${e.message}"
                }
            }
        }
    }

    /**
     * Box scanned / Enter / add button. Refused until the pallet sticker is verified, when blank, already scanned,
     * already saved, or a generated label of another pallet. A generated label of this pallet is added as Generated
     * (it was made for a box of this PO). Under the selected PO -> Matched; not under it -> asks to add it as Excess
     * ([pendingExcess]). Container not found -> Matched (cannot be checked).
     */
    fun addBox() {
        // Only surrounding whitespace / scanner suffix is dropped; '-', '/', zeros are kept.
        val box = boxNo.trim().uppercase()
        boxNo = ""
        when {
            !containerReady -> { error = "Please scan Container No first"; return }
            poSelectionNeeded -> { error = "Please select a PO Number."; return }
            palletState == PalletState.NONE -> { error = "Please Generate Pallet first"; return }
            palletState == PalletState.RESERVED -> { error = "Please print and scan the pallet sticker first"; return }
            palletState == PalletState.SAVED -> { error = "Pallet $palletNo is saved. Press New Pallet for the next one"; return }
            box.isEmpty() -> { error = "Please scan Box No"; return }
        }
        val key = boxKey(box)
        val last = lastAccepted
        // The scanner sent the same code twice: ignore the repeat quietly.
        if (last != null && last.first == key && SystemClock.elapsedRealtime() - last.second < DOUBLE_SCAN_MS) return
        when {
            PalletNumbers.matchesScan(box, palletNo) -> { error = "This is the pallet sticker. Please scan a Box No"; return }
            isScanned(box) -> { error = "Box $box is already scanned"; return }
            box.length > PalletNumbers.MAX_BOX_LENGTH -> { error = "Box No $box is too long"; return }
        }
        savedBoxes[key]?.let { pallet ->
            error = if (pallet.isBlank()) "Box $box is already saved" else "Box $box is already saved on pallet $pallet"
            return
        }
        val generated = generatedBoxes.firstOrNull { it.boxNo == box }
        if (generated != null) {
            when {
                generated.status != "OPEN" -> { error = "Box label $box is ${generated.status.lowercase()}, do not use it"; return }
                generated.printCount <= 0 -> { error = "Box label $box is not printed yet. Print it first"; return }
            }
            accept(ScannedBox(box, LocalDateTime.now(), BoxType.NORMAL, scannedBy = currentUser(), source = BoxSource.GENERATED))
            return
        }
        reservedBoxes[key]?.takeIf { it.palletNo != palletNo }?.let {
            error = "Box $box is a label generated for pallet ${it.palletNo}"
            return
        }
        if (PalletNumbers.boxSequenceOf(palletNo, box) != null) {
            error = "Box $box is not a generated label of this pallet. Use Generate Box Stickers"
            return
        }
        val expected = expectedBoxes[poNo]
        if (containerStatus == ContainerStatus.FOUND && (expected == null || key !in expected)) {
            pendingExcess = box
        } else {
            accept(ScannedBox(box, LocalDateTime.now(), BoxType.NORMAL, scannedBy = currentUser()))
        }
    }

    /** "Add it as Excess Box?" Yes: added as Excess with who added it and the optional reason. */
    fun confirmExcess(reason: String) {
        val box = pendingExcess ?: return
        pendingExcess = null
        if (isScanned(box) || palletState != PalletState.VERIFIED) return
        accept(
            ScannedBox(
                boxNo = box,
                scannedAt = LocalDateTime.now(),
                type = BoxType.EXCESS,
                excessReason = reason.trim(),
                excessBy = currentUser(),
                scannedBy = currentUser()
            )
        )
    }

    private fun accept(box: ScannedBox) {
        boxes = boxes + box
        lastAccepted = boxKey(box.boxNo) to SystemClock.elapsedRealtime()
    }

    /** "Add it as Excess Box?" No: the box is not added. */
    fun cancelExcess() {
        pendingExcess = null
    }

    /**
     * Deletes an unsaved scan (saved boxes cannot be deleted here). A generated label stays generated (pending):
     * it can be scanned again.
     */
    fun removeBox(box: ScannedBox) {
        if (palletState == PalletState.SAVED) return
        boxes = boxes - box
        if (lastAccepted?.first == boxKey(box.boxNo)) lastAccepted = null
    }

    private fun currentUser() = DbSession.user?.username.orEmpty()

    private fun boxKey(box: String) = OffloadingRepository.boxKey(box, containerNo)

    private fun isScanned(box: String): Boolean {
        val key = boxKey(box)
        return boxes.any { boxKey(it.boxNo) == key }
    }

    /** Missing / wrong input before Save, or null when it can be saved. */
    fun saveProblem(): String? = when {
        containerNo.isBlank() -> "Please enter Container No"
        !containerReady -> "Please scan Container No first"
        poSelectionNeeded -> "Please select a PO Number."
        palletState == PalletState.NONE -> "Please Generate Pallet first"
        palletState == PalletState.RESERVED -> "Please print and scan the pallet sticker first"
        palletState == PalletState.SAVED -> "Pallet $palletNo is already saved"
        remarks.isBlank() -> "Please enter Remarks"
        boxes.isEmpty() -> "Please scan at least one Box No"
        else -> null
    }

    /**
     * Save: the verified pallet (its reserved number) and its scanned boxes in one transaction. Generated labels not
     * scanned are cancelled only with [cancelPendingLabels] (the user confirmed); else the server refuses. On failure
     * nothing is saved and the scans stay, so Save can be pressed again (same request id: never saved twice).
     */
    fun save(cancelPendingLabels: Boolean, onSaved: () -> Unit) {
        if (saving) return
        saveProblem()?.let { error = it; return }
        val key = saveKey ?: run { error = "Please Generate Pallet first"; return }
        saving = true
        viewModelScope.launch {
            try {
                val result = OffloadingRepository.savePallet(
                    OffloadingRepository.PalletSaveRequest(
                        saveKey = key,
                        palletNo = palletNo,
                        cancelPendingLabels = cancelPendingLabels,
                        containerNo = containerNo,
                        poNo = poNo,
                        remarks = remarks,
                        entryDate = entryDate,
                        containerFound = containerStatus == ContainerStatus.FOUND,
                        boxes = boxes
                    )
                )
                val pallet = result.pallet
                savedPallet = pallet
                palletNo = pallet.palletNo
                palletState = PalletState.SAVED
                saveKey = null
                savedBoxes = savedBoxes + boxes.associate { boxKey(it.boxNo) to pallet.palletNo }
                val scannedLabels = boxes.filter { it.source == BoxSource.GENERATED }.map { it.boxNo }.toSet()
                val cancelled = generatedBoxes.count { it.status == "OPEN" && it.boxNo !in scannedLabels }
                generatedBoxes = generatedBoxes.filter { it.boxNo in scannedLabels }
                message = buildString {
                    append(if (result.replayed) "Pallet ${pallet.palletNo} was already saved" else "Pallet ${pallet.palletNo} saved")
                    append(" with ${pallet.boxCount} boxes")
                    if (pallet.excessCount > 0) append(" (${pallet.excessCount} excess)")
                    if (cancelled > 0 && !result.replayed) append(".\n$cancelled unscanned generated label(s) cancelled")
                }
                result.verifyProblem?.let { error = it }
                onSaved()
            } catch (e: OffloadingRepository.BoxConflictException) {
                // Saved meanwhile (e.g. by another PDA): refuse them at scan too from now on.
                savedBoxes = savedBoxes + e.conflicts.mapKeys { boxKey(it.key) }
                error = "Cannot save: ${e.message}"
            } catch (e: OffloadingRepository.PendingLabelsException) {
                error = "Cannot save: ${e.message}. Scan them or confirm to cancel them"
            } catch (e: Exception) {
                error = "Cannot save: ${e.message}"
            } finally {
                saving = false
            }
        }
    }

    /**
     * Prints the sticker of the saved pallet [pallet] (this one or, for a reprint, any saved Supplier Boxes pallet)
     * from the data saved in the database. Reports that the label was sent: the printer does not confirm printing.
     */
    fun print(context: Context, printer: PairedPrinter, pallet: String, onDone: () -> Unit = {}) {
        if (printing) return
        printing = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            var job: OffloadingRepository.PrintJob? = null
            try {
                val j = OffloadingRepository.printJob(pallet).also { job = it }
                val data = j.pallet.labelData()
                BluetoothPrinter.print(appContext, printer.address, PalletLabel.zpl(data))
                message = "Pallet ${j.pallet.palletNo} sticker sent to ${printer.name}" +
                    (if (j.reprint) " - reprint" else "")
                try {
                    OffloadingRepository.logPrint(j, printerLabel(printer), error = null)
                    if (savedPallet?.offloadId == j.pallet.offloadId) {
                        savedPallet = savedPallet?.copy(printCount = j.pallet.printCount + 1)
                    }
                } catch (e: Exception) {
                    error = "Sticker sent, but the print could not be recorded: ${e.message}"
                }
                onDone()
            } catch (e: Exception) {
                error = "Cannot print: ${e.message}"
                job?.let { j -> runCatching { OffloadingRepository.logPrint(j, printerLabel(printer), e.message ?: "Error") } }
            } finally {
                printing = false
            }
        }
    }

    /** A saved box's label can be printed: the pallet is saved and nothing else is printing. */
    val canPrintBox: Boolean get() = palletState == PalletState.SAVED && savedPallet != null && !printing

    /** Labels being printed: "3/10" while a batch prints, null otherwise. */
    var printProgress by mutableStateOf<String?>(null)
        private set

    /**
     * Prints the labels of [selected] saved boxes of this pallet (one box, all of them or a selection), one label per
     * box in scan order, with their saved Box No (nothing is generated or saved). The server checks first that every
     * box is saved on this pallet. Labels are sent one by one: on a printer error the rest is not sent, and the
     * message says which boxes were printed, so the others can be printed again.
     */
    fun printBoxes(context: Context, printer: PairedPrinter, selected: List<ScannedBox>) {
        if (printing) return
        val pallet = savedPallet
        if (palletState != PalletState.SAVED || pallet == null) {
            error = "Save the pallet before printing box labels"
            return
        }
        val wanted = selected.map { it.boxNo }.toSet()
        val toPrint = boxes.filter { it.boxNo in wanted }
        when {
            toPrint.isEmpty() -> { error = "Please select at least one box"; return }
            toPrint.size < wanted.size -> { error = "Some selected boxes are not on pallet ${pallet.palletNo}"; return }
        }
        printing = true
        val appContext = context.applicationContext
        viewModelScope.launch {
            val attempts = mutableListOf<Pair<OffloadingRepository.BoxPrintJob, String?>>()
            try {
                val jobs = OffloadingRepository.boxPrintJobs(pallet.offloadId, pallet.palletNo, toPrint.map { it.boxNo })
                for ((i, job) in jobs.withIndex()) {
                    if (jobs.size > 1) printProgress = "${i + 1}/${jobs.size}"
                    try {
                        BluetoothPrinter.print(appContext, printer.address, BoxLabel.zpl(job.labelData()))
                        attempts += job to null
                    } catch (e: Exception) {
                        attempts += job to (e.message ?: "Error")
                        val sent = attempts.count { it.second == null }
                        error = if (jobs.size == 1) "Cannot print box label: ${e.message}"
                        else "Printed $sent of ${jobs.size} box labels. Stopped at box ${job.boxNo}: ${e.message}\n" +
                            "Print the remaining boxes again."
                        break
                    }
                }
                val sent = attempts.count { it.second == null }
                if (sent == jobs.size) {
                    message = if (sent == 1) "Box ${jobs.first().boxNo} label sent to ${printer.name}"
                    else "$sent box labels sent to ${printer.name}"
                }
            } catch (e: Exception) {
                error = "Cannot print box labels: ${e.message}"
            } finally {
                printProgress = null
                printing = false
            }
            if (attempts.isNotEmpty()) {
                try {
                    OffloadingRepository.logBoxPrints(attempts, printerLabel(printer))
                } catch (e: Exception) {
                    if (error == null) error = "Labels sent, but the prints could not be recorded: ${e.message}"
                }
            }
        }
    }

    private fun printerLabel(printer: PairedPrinter) = "${printer.name} (${printer.address})"

    /** New Pallet (after Save): same container, PO and remarks; next pallet and empty grid. */
    fun newPallet() {
        boxNo = ""
        boxes = emptyList()
        pendingExcess = null
        palletNo = ""
        palletState = PalletState.NONE
        palletPrintCount = 0
        palletScan = ""
        generatedBoxes = emptyList()
        boxBatchKey = null
        savedPallet = null
        saveKey = null
        lastAccepted = null
        entryDate = LocalDate.now()
    }

    /**
     * Clear: discards the unsaved pallet. Its reservation (and generated labels) is cancelled on the server; the
     * numbers are never given out again. Saved data is never touched. If the server cannot be reached the screen is
     * still cleared: the reservation stays open and is taken up again by the next Generate of the same container / PO.
     */
    fun clear() {
        val open = palletOpen
        val pallet = palletNo
        val key = saveKey
        newPallet()
        containerNo = ""
        resetPo()
        remarks = ""
        if (open && key != null) {
            viewModelScope.launch {
                try {
                    OffloadingRepository.cancelReservation(pallet, key)
                    message = "Pallet $pallet discarded. Remove its sticker if printed"
                } catch (e: Exception) {
                    error = "Cleared, but pallet $pallet could not be cancelled on the server: ${e.message}"
                }
            }
        }
    }

    private companion object {
        const val DOUBLE_SCAN_MS = 1_500L
    }
}
