package com.bfl.bflwh.ui.robo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bfl.bflwh.data.SupplierBoxesMultipleRepository
import com.bfl.bflwh.data.SupplierBoxesMultipleRepository.BoxType
import com.bfl.bflwh.data.SupplierBoxesMultipleRepository.ScannedBox
import com.bfl.bflwh.data.db.DbSession
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/** Where the container lookup stands. */
enum class MultiContainerStatus {
    /** Not looked up yet (or edited since). */
    NONE,
    CHECKING,
    /** In USA..USAOrgFile: POs and their boxes are known. */
    FOUND,
    /** Not in USA..USAOrgFile: PO may be typed in, boxes cannot be checked. */
    NOT_FOUND
}

/**
 * Robo > Supplier Boxes Multiple scan session. Kept in a ViewModel (scoped to Home), so the scanned boxes survive
 * rotation and a visit to another menu; they are lost only on Clear, Save or Logout.
 */
class SupplierBoxesMultipleViewModel : ViewModel() {

    var containerNo by mutableStateOf("")
        private set
    var containerStatus by mutableStateOf(MultiContainerStatus.NONE)
        private set
    var poNo by mutableStateOf("")
        private set
    /** The container's POs (from USA..USAOrgFile); more than one = the user must pick. */
    var poOptions by mutableStateOf<List<String>>(emptyList())
        private set
    /** PO -> expected box keys ([SupplierBoxesMultipleRepository.boxKey]) of the found container. */
    private var expectedBoxes: Map<String, Set<String>> = emptyMap()
    var entryDate: LocalDate by mutableStateOf(LocalDate.now())
        private set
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

    /** Red toast (warning, with the scan alert) and green toast (success); the UI clears them once shown. */
    var error by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    val normalCount: Int get() = boxes.count { it.type == BoxType.NORMAL }
    val excessCount: Int get() = boxes.count { it.type == BoxType.EXCESS }

    /** Container is set and looked up. */
    val containerReady: Boolean
        get() = containerStatus == MultiContainerStatus.FOUND || containerStatus == MultiContainerStatus.NOT_FOUND

    /** The container has several POs and none is picked yet: box scanning is blocked. */
    val poSelectionNeeded: Boolean
        get() = containerStatus == MultiContainerStatus.FOUND && poOptions.size > 1 && poNo.isBlank()

    /** Boxes can be scanned: container looked up and, with several POs, one picked. */
    val canScanBoxes: Boolean get() = containerReady && !poSelectionNeeded

    /** PO can be typed only when the container is not found (no PO list to pick from). */
    val poEditable: Boolean
        get() = containerStatus == MultiContainerStatus.NOT_FOUND ||
            (containerStatus == MultiContainerStatus.FOUND && poOptions.isEmpty())

    /** Container No and PO can no longer change once boxes are scanned against them (Clear first). */
    val containerLocked: Boolean get() = boxes.isNotEmpty()

    val hasData: Boolean get() = containerNo.isNotBlank() || poNo.isNotBlank() || boxes.isNotEmpty()

    /** Page opened: Entry Date is today's date unless a scan session is already running. */
    fun onPageLoad() {
        if (boxes.isEmpty()) entryDate = LocalDate.now()
    }

    fun onContainerChange(value: String) {
        if (containerLocked) return
        containerNo = value
        resetPo()
    }

    private fun resetPo() {
        containerStatus = MultiContainerStatus.NONE
        poNo = ""
        poOptions = emptyList()
        expectedBoxes = emptyMap()
    }

    /** Container scanned / typed + Enter / scan button: loads its POs and boxes from USA..USAOrgFile. */
    fun lookupContainer() {
        if (containerStatus == MultiContainerStatus.CHECKING || containerLocked) return
        val scanned = containerNo.trim()
        containerNo = scanned
        if (scanned.isEmpty()) {
            error = "Please enter Container No"
            return
        }
        containerStatus = MultiContainerStatus.CHECKING
        viewModelScope.launch {
            try {
                val byPo = SupplierBoxesMultipleRepository.containerBoxes(scanned)
                if (containerNo != scanned) return@launch // edited while checking
                if (byPo == null) {
                    resetPo()
                    containerStatus = MultiContainerStatus.NOT_FOUND
                    error = "Container Number not found."
                    return@launch
                }
                expectedBoxes = byPo
                val pos = byPo.keys.filter { it.isNotBlank() }
                containerStatus = MultiContainerStatus.FOUND
                when (pos.size) {
                    0 -> { poOptions = emptyList(); poNo = "" }
                    // Single PO: auto-populated and selected.
                    1 -> { poOptions = pos; poNo = pos.first() }
                    // Several POs: the user must pick one before scanning boxes.
                    else -> { poOptions = pos; poNo = ""; message = "Container has ${pos.size} POs, please select a PO Number" }
                }
            } catch (e: Exception) {
                if (containerNo == scanned) containerStatus = MultiContainerStatus.NONE
                error = "Cannot check Container No: ${e.message}"
            }
        }
    }

    fun onPoChange(value: String) {
        if (poEditable && !containerLocked) poNo = value
    }

    fun onPoPick(value: String) {
        if (value in poOptions && !containerLocked) poNo = value
    }

    fun onBoxChange(value: String) {
        boxNo = value
    }

    /**
     * Box scanned / Enter / add button. Refused when blank or already scanned. Under the selected PO -> Normal;
     * not under it -> asks to add it as Excess ([pendingExcess]). Container not found -> Normal (cannot be checked).
     */
    fun addBox() {
        val box = boxNo.trim()
        boxNo = ""
        when {
            !containerReady -> { error = "Please scan Container No first"; return }
            poSelectionNeeded -> { error = "Please select a PO Number."; return }
            box.isEmpty() -> { error = "Please scan Box No"; return }
            isScanned(box) -> { error = "Box $box is already scanned"; return }
        }
        val expected = expectedBoxes[poNo]
        if (containerStatus == MultiContainerStatus.FOUND && (expected == null || boxKey(box) !in expected)) {
            pendingExcess = box
        } else {
            boxes = boxes + ScannedBox(box, LocalDateTime.now(), BoxType.NORMAL)
        }
    }

    /** "Add it as Excess Box?" Yes: added as Excess with who added it and the optional reason. */
    fun confirmExcess(reason: String) {
        val box = pendingExcess ?: return
        pendingExcess = null
        if (isScanned(box)) return
        boxes = boxes + ScannedBox(
            boxNo = box,
            scannedAt = LocalDateTime.now(),
            type = BoxType.EXCESS,
            excessReason = reason.trim(),
            excessBy = DbSession.user?.username.orEmpty()
        )
    }

    /** "Add it as Excess Box?" No: the box is not added. */
    fun cancelExcess() {
        pendingExcess = null
    }

    fun removeBox(box: ScannedBox) {
        boxes = boxes - box
    }

    private fun boxKey(box: String) = SupplierBoxesMultipleRepository.boxKey(box, containerNo)

    private fun isScanned(box: String): Boolean {
        val key = boxKey(box)
        return boxes.any { boxKey(it.boxNo) == key }
    }

    /** Missing / wrong input before Save, or null when it can be saved. */
    fun saveProblem(): String? = when {
        containerNo.isBlank() -> "Please enter Container No"
        !containerReady -> "Please scan Container No first"
        poSelectionNeeded -> "Please select a PO Number."
        boxes.isEmpty() -> "Please scan at least one Box No"
        else -> null
    }

    fun save(onSaved: () -> Unit) {
        if (saving) return
        saveProblem()?.let { error = it; return }
        saving = true
        viewModelScope.launch {
            try {
                val count = boxes.size
                val excess = excessCount
                val id = SupplierBoxesMultipleRepository.save(
                    containerNo = containerNo.trim(),
                    poNo = poNo.trim(),
                    entryDate = entryDate,
                    containerFound = containerStatus == MultiContainerStatus.FOUND,
                    boxes = boxes
                )
                clear()
                message = "Saved $count boxes" + (if (excess > 0) " ($excess excess)" else "") + " - Ref $id"
                onSaved()
            } catch (e: Exception) {
                error = "Cannot save: ${e.message}"
            } finally {
                saving = false
            }
        }
    }

    fun clear() {
        containerNo = ""
        resetPo()
        boxNo = ""
        boxes = emptyList()
        pendingExcess = null
        entryDate = LocalDate.now()
    }
}
