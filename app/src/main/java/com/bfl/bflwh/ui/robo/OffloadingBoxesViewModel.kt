package com.bfl.bflwh.ui.robo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bfl.bflwh.data.OffloadingRepository
import com.bfl.bflwh.data.OffloadingRepository.ScannedBox
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/** Where the container lookup stands. */
enum class ContainerStatus {
    /** Not looked up yet (or edited since). */
    NONE,
    CHECKING,
    /** In USA..USAORGFILE: PO comes from the container. */
    FOUND,
    /** Not in USA..USAORGFILE: PO may be typed in. */
    NOT_FOUND
}

/**
 * Robo > Offloading Boxes scan session. Kept in a ViewModel (scoped to Home), so the scanned boxes survive
 * rotation and a visit to another menu; they are lost only on Clear, Save or Logout.
 */
class OffloadingBoxesViewModel : ViewModel() {

    var containerNo by mutableStateOf("")
        private set
    var containerStatus by mutableStateOf(ContainerStatus.NONE)
        private set
    var poNo by mutableStateOf("")
        private set
    /** POs of the container when it has more than one: the user picks one. */
    var poOptions by mutableStateOf<List<String>>(emptyList())
        private set
    var entryDate: LocalDate by mutableStateOf(LocalDate.now())
        private set
    var boxNo by mutableStateOf("")
        private set
    /** Scanned boxes, in scan order. */
    var boxes by mutableStateOf<List<ScannedBox>>(emptyList())
        private set
    var saving by mutableStateOf(false)
        private set

    /** Red toast (warning, with the scan alert) and green toast (success); the UI clears them once shown. */
    var error by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    /** Container is set and looked up: boxes may be scanned. */
    val containerReady: Boolean
        get() = containerStatus == ContainerStatus.FOUND || containerStatus == ContainerStatus.NOT_FOUND

    /** PO can be typed only when the container is not linked to a PO. */
    val poEditable: Boolean
        get() = containerStatus == ContainerStatus.NOT_FOUND ||
            (containerStatus == ContainerStatus.FOUND && poOptions.isEmpty() && poNo.isEmpty())

    /** Container No can no longer change once boxes are scanned against it (Clear first). */
    val containerLocked: Boolean get() = boxes.isNotEmpty()

    val hasData: Boolean get() = containerNo.isNotBlank() || poNo.isNotBlank() || boxes.isNotEmpty()

    /** Page opened: Entry Date is today's date unless a scan session is already running. */
    fun onPageLoad() {
        if (boxes.isEmpty()) entryDate = LocalDate.now()
    }

    fun onContainerChange(value: String) {
        if (containerLocked) return
        containerNo = value
        containerStatus = ContainerStatus.NONE
        poNo = ""
        poOptions = emptyList()
    }

    /** Container scanned / Enter / scan button: looks up its PO in USA..USAORGFILE. */
    fun lookupContainer() {
        if (containerStatus == ContainerStatus.CHECKING || containerLocked) return
        val scanned = containerNo.trim()
        containerNo = scanned
        if (scanned.isEmpty()) {
            error = "Please enter Container No"
            return
        }
        containerStatus = ContainerStatus.CHECKING
        viewModelScope.launch {
            try {
                val pos = OffloadingRepository.containerPOs(scanned)
                if (containerNo != scanned) return@launch // edited while checking
                when {
                    pos == null -> {
                        containerStatus = ContainerStatus.NOT_FOUND
                        poNo = ""
                        poOptions = emptyList()
                        error = "Container Number not found."
                    }
                    pos.size > 1 -> {
                        containerStatus = ContainerStatus.FOUND
                        poNo = ""
                        poOptions = pos
                        message = "Container has ${pos.size} POs, please select the PO"
                    }
                    else -> {
                        containerStatus = ContainerStatus.FOUND
                        poNo = pos.firstOrNull().orEmpty()
                        poOptions = emptyList()
                    }
                }
            } catch (e: Exception) {
                if (containerNo == scanned) containerStatus = ContainerStatus.NONE
                error = "Cannot check Container No: ${e.message}"
            }
        }
    }

    fun onPoChange(value: String) {
        if (poEditable) poNo = value
    }

    fun onPoPick(value: String) {
        if (value in poOptions) poNo = value
    }

    fun onBoxChange(value: String) {
        boxNo = value
    }

    /** Box scanned / Enter / add button: adds it to the grid unless blank or already scanned. */
    fun addBox() {
        val box = boxNo.trim()
        when {
            !containerReady -> error = "Please scan Container No first"
            box.isEmpty() -> error = "Please scan Box No"
            boxes.any { it.boxNo.equals(box, ignoreCase = true) } -> error = "Box $box is already scanned"
            else -> boxes = boxes + ScannedBox(box, LocalDateTime.now())
        }
        boxNo = ""
    }

    fun removeBox(box: ScannedBox) {
        boxes = boxes - box
    }

    /** Missing / wrong input before Save, or null when it can be saved. */
    fun saveProblem(): String? = when {
        containerNo.isBlank() -> "Please enter Container No"
        !containerReady -> "Please scan Container No first"
        containerStatus == ContainerStatus.FOUND && poOptions.isNotEmpty() && poNo.isBlank() -> "Please select PO No"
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
                val id = OffloadingRepository.save(
                    containerNo = containerNo.trim(),
                    poNo = poNo.trim(),
                    entryDate = entryDate,
                    containerFound = containerStatus == ContainerStatus.FOUND,
                    boxes = boxes
                )
                clear()
                message = "Saved $count boxes (Ref $id)"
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
        containerStatus = ContainerStatus.NONE
        poNo = ""
        poOptions = emptyList()
        boxNo = ""
        boxes = emptyList()
        entryDate = LocalDate.now()
    }
}
