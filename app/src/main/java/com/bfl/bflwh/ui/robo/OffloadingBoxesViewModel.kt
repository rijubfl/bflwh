package com.bfl.bflwh.ui.robo

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bfl.bflwh.data.OffloadingRepository
import com.bfl.bflwh.data.OffloadingRepository.BoxType
import com.bfl.bflwh.data.OffloadingRepository.ScannedBox
import com.bfl.bflwh.data.PairedPrinter
import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.data.pallet.BoxLabel
import com.bfl.bflwh.data.pallet.PalletLabel
import com.bfl.bflwh.data.pallet.PalletNumbers
import com.bfl.bflwh.data.print.BluetoothPrinter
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
    /** Generated: the number shown is the next free one, allocated for good at Save. Boxes can be scanned. */
    PROVISIONAL,
    /** Saved: boxes are read-only, the sticker can be printed; New Pallet starts the next one. */
    SAVED
}

/**
 * Robo > Supplier Boxes scan session: Container > PO > Remarks > Generate Pallet > scan boxes > Save > Print.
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
    /** Group the pallet gets (shown only; Save reads it again). */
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
    /** Saved pallet (state SAVED), as read back from the database. */
    var savedPallet by mutableStateOf<OffloadingRepository.SavedPallet?>(null)
        private set
    /** Request id of the pallet being saved: made at Generate, reused by every Save retry, dropped once saved. */
    private var saveKey: String? = null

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

    /** Boxes can be scanned: a generated, unsaved pallet. */
    val canScanBoxes: Boolean
        get() = palletState == PalletState.PROVISIONAL && containerReady && !poSelectionNeeded

    val canPrint: Boolean get() = palletState == PalletState.SAVED && savedPallet != null && !printing

    /** Users with the reprint permission (checked again on the server when printing). */
    val canReprint: Boolean
        get() = DbSession.control.activeMenus.any { it.equals(OffloadingRepository.REPRINT_PERMISSION, ignoreCase = true) }

    val hasData: Boolean
        get() = containerNo.isNotBlank() || poNo.isNotBlank() || remarks.isNotBlank() || boxes.isNotEmpty() ||
            palletState != PalletState.NONE

    /** Unsaved scans that Clear would drop. */
    val hasUnsavedBoxes: Boolean get() = palletState != PalletState.SAVED && boxes.isNotEmpty()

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

    /** Why Generate Pallet cannot run yet, or null. */
    fun generateProblem(): String? = when {
        !containerReady -> "Please scan Container No first"
        poSelectionNeeded -> "Please select a PO Number."
        remarks.isBlank() -> "Please enter Remarks"
        palletState != PalletState.NONE -> "Pallet $palletNo is already generated"
        else -> PalletNumbers.containerProblem(containerNo) ?: PalletNumbers.poProblem(poNo)
    }

    /** Generate Pallet: shows the container's next Pallet No (not reserved; allocated for good at Save). */
    fun generatePallet(onGenerated: () -> Unit) {
        if (generating) return
        generateProblem()?.let { error = it; return }
        generating = true
        val container = containerNo
        val po = PalletNumbers.normalize(poNo)
        viewModelScope.launch {
            try {
                val next = OffloadingRepository.previewPalletNo(container, po)
                poNo = po
                palletNo = next
                palletState = PalletState.PROVISIONAL
                saveKey = UUID.randomUUID().toString()
                message = "Pallet $next generated (provisional, confirmed at Save), scan the boxes"
                onGenerated()
            } catch (e: Exception) {
                error = "Cannot generate pallet: ${e.message}"
            } finally {
                generating = false
            }
        }
    }

    /**
     * Box scanned / Enter / add button. Refused without a generated pallet, when blank, already scanned or already
     * saved for this container. Under the selected PO -> Matched; not under it -> asks to add it as Excess
     * ([pendingExcess]). Container not found -> Matched (cannot be checked).
     */
    fun addBox() {
        val box = boxNo.trim().uppercase()
        boxNo = ""
        when {
            !containerReady -> { error = "Please scan Container No first"; return }
            poSelectionNeeded -> { error = "Please select a PO Number."; return }
            palletState == PalletState.NONE -> { error = "Please Generate Pallet first"; return }
            palletState == PalletState.SAVED -> { error = "Pallet $palletNo is saved. Press New Pallet for the next one"; return }
            box.isEmpty() -> { error = "Please scan Box No"; return }
        }
        val key = boxKey(box)
        val last = lastAccepted
        // The scanner sent the same code twice: ignore the repeat quietly.
        if (last != null && last.first == key && SystemClock.elapsedRealtime() - last.second < DOUBLE_SCAN_MS) return
        when {
            isScanned(box) -> { error = "Box $box is already scanned"; return }
            box.length > PalletNumbers.MAX_BOX_LENGTH -> { error = "Box No $box is too long"; return }
        }
        savedBoxes[key]?.let { pallet ->
            error = if (pallet.isBlank()) "Box $box is already saved" else "Box $box is already saved on pallet $pallet"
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
        if (isScanned(box) || palletState != PalletState.PROVISIONAL) return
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

    /** Deletes an unsaved box (saved boxes cannot be deleted here). */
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
        palletState == PalletState.SAVED -> "Pallet $palletNo is already saved"
        remarks.isBlank() -> "Please enter Remarks"
        boxes.isEmpty() -> "Please scan at least one Box No"
        else -> null
    }

    /**
     * Save: the pallet and its boxes in one transaction. On success the saved Pallet No (which can differ from the
     * generated one when another PDA saved that number first) is shown and Print is enabled. On failure nothing is
     * saved and the scans stay, so Save can be pressed again (same request id: never saved twice).
     */
    fun save(onSaved: () -> Unit) {
        if (saving) return
        saveProblem()?.let { error = it; return }
        val key = saveKey ?: UUID.randomUUID().toString().also { saveKey = it }
        saving = true
        val generated = palletNo
        viewModelScope.launch {
            try {
                val result = OffloadingRepository.savePallet(
                    OffloadingRepository.PalletSaveRequest(
                        saveKey = key,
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
                message = buildString {
                    append(if (result.replayed) "Pallet ${pallet.palletNo} was already saved" else "Pallet ${pallet.palletNo} saved")
                    append(" with ${pallet.boxCount} boxes")
                    if (pallet.excessCount > 0) append(" (${pallet.excessCount} excess)")
                    if (pallet.palletNo != generated) append(".\n$generated was taken meanwhile, the pallet got the next number")
                }
                result.verifyProblem?.let { error = it }
                onSaved()
            } catch (e: OffloadingRepository.BoxConflictException) {
                // Saved meanwhile (e.g. by another PDA): refuse them at scan too from now on.
                savedBoxes = savedBoxes + e.conflicts.mapKeys { boxKey(it.key) }
                error = "Cannot save: ${e.message}"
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

    /** Box labels being printed: "3/10" while a batch prints, null otherwise. */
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
        savedPallet = null
        saveKey = null
        lastAccepted = null
        entryDate = LocalDate.now()
    }

    fun clear() {
        newPallet()
        containerNo = ""
        resetPo()
        remarks = ""
    }

    private companion object {
        const val DOUBLE_SCAN_MS = 1_500L
    }
}
