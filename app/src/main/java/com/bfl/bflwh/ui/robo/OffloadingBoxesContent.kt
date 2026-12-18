package com.bfl.bflwh.ui.robo

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalPrintshop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bfl.bflwh.data.BluetoothPrinters
import com.bfl.bflwh.data.OffloadingRepository
import com.bfl.bflwh.data.OffloadingRepository.BoxSource
import com.bfl.bflwh.data.OffloadingRepository.BoxType
import com.bfl.bflwh.data.OffloadingRepository.GeneratedBox
import com.bfl.bflwh.data.OffloadingRepository.ScannedBox
import com.bfl.bflwh.data.PairedPrinter
import com.bfl.bflwh.data.PrinterListResult
import com.bfl.bflwh.data.SettingsStore
import com.bfl.bflwh.ui.common.BflDialog
import com.bfl.bflwh.ui.common.DialogKind
import com.bfl.bflwh.ui.common.MessageToast
import com.bfl.bflwh.ui.common.PrimaryActionButton
import com.bfl.bflwh.ui.common.PrinterDropdown
import com.bfl.bflwh.ui.common.SecondaryActionButton
import com.bfl.bflwh.ui.common.SoftKeyboardGate
import com.bfl.bflwh.ui.common.ToastGreen
import com.bfl.bflwh.ui.theme.BflYellow
import java.time.format.DateTimeFormatter

private val FieldShape = RoundedCornerShape(12.dp)
private val GridHeaderBg = Color(0xFFE0E0E0)
private val SubText = Color(0xFF757575)
private val DangerRed = Color(0xFFC62828)
private val DateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Box type colours: green = Normal, orange = Excess. */
private val NormalGreen = Color(0xFF2E7D32)
private val ExcessOrange = Color(0xFFEF6C00)
private fun BoxType.color() = if (this == BoxType.EXCESS) ExcessOrange else NormalGreen

/** Pallet state colours: reserved = amber, verified = blue, saved = green. */
private val ProvisionalAmber = Color(0xFF8D6E00)
private val GeneratedBlue = Color(0xFF1565C0)

/** Width from which Container No, PO No and Entry Date share one row (tablets, desktop windows). */
private val WideLayout = 600.dp

/** Compact sizes: input fields, bottom buttons. */
private val FieldHeight = 48.dp
private val ButtonHeight = 42.dp
private val FocusBorder = Color(0xFFF9A825)

/**
 * Below this page height (small screen, keyboard open) the fixed layout would leave the grid too little room:
 * the page scrolls instead, with the grid at [ScrollPageGridHeight].
 */
private val MinFixedLayoutHeight = 430.dp
private val ScrollPageGridHeight = 260.dp

/** Delete / print tap target of a scanned box row. */
private val RowHeight = 34.dp

/** Scanned box row height: Box No and the source / time / user / status line. */
private val GridRowHeight = 42.dp

private val TimeFormat = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")

/**
 * Robo > Supplier Boxes: boxes unloaded from an inbound container, put on a pallet.
 * Container No (scan or type) loads its POs and boxes from USA..USAOrgFile; with several POs one must be picked.
 * Remarks, then Generate Pallet reserves the next Pallet No; its sticker is printed and scanned back (Scan Pallet No)
 * before boxes can be scanned. Boxes without a sticker get generated Box Nos (Box Stickers), printed and scanned.
 * Each box scan is checked against the selected PO (Matched, or Excess after the user confirms). Save writes the
 * pallet and its scanned boxes as one transaction (UsaPallets, KNBBoxes and the scan record).
 */
@Composable
fun OffloadingBoxesContent(
    contentPadding: PaddingValues,
    vm: OffloadingBoxesViewModel = viewModel()
) {
    val context = LocalContext.current
    val keyboardEnabled = remember { SettingsStore(context).isKeyboardEnabled }
    val containerFocus = remember { FocusRequester() }
    val poFocus = remember { FocusRequester() }
    val remarksFocus = remember { FocusRequester() }
    val boxFocus = remember { FocusRequester() }
    val palletScanFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    /** Print Pallet Sticker of the reserved (unsaved) pallet. */
    var stickerPrint by remember { mutableStateOf(false) }
    /** Generate Box Stickers panel. */
    var boxStickers by remember { mutableStateOf(false) }

    var confirmSave by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var boxToRemove by remember { mutableStateOf<ScannedBox?>(null) }
    /** Print dialog: null = closed, false = this pallet, true = reprint (any saved pallet). */
    var printDialog by remember { mutableStateOf<Boolean?>(null) }
    /** Box label print dialog (print icon on a saved box, or the Print menu), null = closed. */
    var boxPrint by remember { mutableStateOf<BoxPrintRequest?>(null) }
    /** Print button menu: Pallet Label, All Box Labels, Selected Box Labels. */
    var printMenu by remember { mutableStateOf(false) }

    fun focusBox() = runCatching { boxFocus.requestFocus() }
    fun focusPalletScan() = runCatching { palletScanFocus.requestFocus() }
    fun focusContainer() = runCatching { containerFocus.requestFocus() }

    fun focusNext() {
        runCatching {
            when {
                !vm.containerReady -> containerFocus.requestFocus()
                vm.poSelectionNeeded -> Unit // waiting for the PO pick
                vm.poEditable && vm.poNo.isBlank() && !vm.containerLocked -> poFocus.requestFocus()
                vm.palletState == PalletState.NONE && vm.remarks.isBlank() -> remarksFocus.requestFocus()
                vm.palletState == PalletState.RESERVED -> palletScanFocus.requestFocus()
                vm.palletState == PalletState.VERIFIED -> boxFocus.requestFocus()
                else -> Unit
            }
        }
    }

    // Page load: Entry Date = today (unless a scan session is running), focus where scanning continues.
    LaunchedEffect(Unit) {
        vm.onPageLoad()
        focusNext()
    }
    // Container looked up: on to PO (pick / type), Remarks or Box No.
    LaunchedEffect(vm.containerStatus) {
        if (vm.containerReady) focusNext()
    }
    // Excess Box dialog: take focus off the Box No field behind it. While that scan field (Keyboard Enable off)
    // keeps focus, every keyboard show is dropped, so the dialog's Reason field could not be typed in.
    // Focus goes back to Box No when the dialog closes (Yes / No).
    LaunchedEffect(vm.pendingExcess) {
        if (vm.pendingExcess != null) focusManager.clearFocus(force = true)
    }

    // Fixed screen: header fields, counters and buttons stay put and the grid takes the height left (it alone
    // scrolls). When that height is too small (small screen, or the keyboard open for Remarks / Container No), the
    // whole page scrolls instead and the grid gets a fixed height, so no field or button is out of reach.
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .consumeWindowInsets(contentPadding)
            .imePadding()
    ) {
    val scrollPage = maxHeight < MinFixedLayoutHeight
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxSize()
            .then(if (scrollPage) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Container No can always be typed (on-screen keyboard), as well as scanned.
            val container = @Composable { modifier: Modifier ->
                ScanField(
                    label = "Container No *",
                    value = vm.containerNo,
                    onValueChange = vm::onContainerChange,
                    onScan = vm::lookupContainer,
                    icon = Icons.Filled.QrCode2,
                    loading = vm.containerStatus == ContainerStatus.CHECKING,
                    readOnly = vm.containerLocked,
                    hint = when {
                        vm.containerLocked -> null
                        vm.containerStatus == ContainerStatus.NOT_FOUND -> "Not found: enter PO"
                        else -> null
                    },
                    modifier = modifier.focusRequester(containerFocus)
                )
            }
            val po = @Composable { modifier: Modifier ->
                PoField(
                    value = vm.poNo,
                    options = vm.poOptions,
                    editable = vm.poEditable && !vm.containerLocked,
                    pickable = !vm.containerLocked,
                    highlight = vm.poSelectionNeeded,
                    onValueChange = vm::onPoChange,
                    onPick = {
                        vm.onPoPick(it)
                        focusNext()
                    },
                    onDone = { focusNext() },
                    modifier = modifier.focusRequester(poFocus)
                )
            }
            val date = @Composable { modifier: Modifier ->
                ReadOnlyField(
                    label = "Entry Date",
                    value = vm.entryDate.format(DateFormat),
                    icon = Icons.Filled.CalendarToday,
                    modifier = modifier
                )
            }

            // Remarks: required before Generate Pallet (legacy rule); saved on the pallet and its boxes, printed on the sticker.
            val remarks = @Composable { modifier: Modifier ->
                CompactField(
                    value = vm.remarks,
                    onValueChange = vm::onRemarksChange,
                    label = "Remarks *",
                    icon = Icons.AutoMirrored.Filled.Notes,
                    readOnly = vm.containerLocked,
                    onDone = { focusManager.clearFocus() },
                    modifier = modifier.focusRequester(remarksFocus)
                )
            }

            if (maxWidth >= WideLayout) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        container(Modifier.weight(1.4f))
                        po(Modifier.weight(1.2f))
                        date(Modifier.weight(1f))
                    }
                    remarks(Modifier.fillMaxWidth())
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    container(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        po(Modifier.weight(1.25f))
                        date(Modifier.weight(1f))
                    }
                    remarks(Modifier.fillMaxWidth())
                }
            }
        }

        PalletCard(
            state = vm.palletState,
            palletNo = vm.palletNo,
            groupName = vm.groupName,
            canGenerate = vm.canGenerate,
            generating = vm.generating,
            canReprint = vm.canReprint,
            printCount = vm.palletPrintCount,
            reprintsUsed = vm.palletReprintsUsed,
            maxReprints = vm.palletMaxReprints,
            reprintLimitReached = vm.reprintLimitReached,
            printing = vm.printing,
            onGenerate = {
                val problem = vm.generateProblem()
                if (problem != null) vm.error = problem else vm.generatePallet(onGenerated = { focusNext() })
            },
            onPrintSticker = { stickerPrint = true },
            onBoxStickers = { boxStickers = true },
            onReprint = { printDialog = true }
        )

        // Scan Pallet No: the printed sticker, scanned back from the pallet. Box scanning starts once it matches.
        if (vm.palletState == PalletState.RESERVED) {
            SoftKeyboardGate(keyboardEnabled = keyboardEnabled) {
                ScanField(
                    label = "Scan Pallet No *",
                    value = vm.palletScan,
                    onValueChange = vm::onPalletScanChange,
                    onScan = {
                        vm.verifyPallet(onVerified = { focusBox() })
                        focusPalletScan()
                    },
                    icon = Icons.Filled.Layers,
                    loading = vm.verifying,
                    hint = if (vm.palletPrintCount == 0) "Print the sticker first" else "Scan the sticker on the pallet",
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(palletScanFocus)
                )
            }
        }

        // Box No: scanner / PDA scanner / typing. Enter (sent by scanners) adds it to the grid.
        // Kept enabled while waiting for the pallet, so a scan then shows why it is refused instead of being lost.
        SoftKeyboardGate(keyboardEnabled = keyboardEnabled) {
            ScanField(
                label = "Box No *",
                value = vm.boxNo,
                onValueChange = vm::onBoxChange,
                onScan = {
                    vm.addBox()
                    if (vm.pendingExcess == null) focusBox()
                },
                icon = Icons.Filled.Inventory2,
                enabled = vm.canScanBoxes,
                hint = when {
                    !vm.containerReady -> "Scan Container first"
                    vm.poSelectionNeeded -> "Select a PO first"
                    vm.palletState == PalletState.NONE -> "Generate Pallet first"
                    vm.palletState == PalletState.RESERVED -> "Scan the pallet sticker first"
                    vm.palletState == PalletState.SAVED -> "Saved: New Pallet next"
                    else -> null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(boxFocus)
            )
        }

        // Summary: Total unique boxes = Matched + Excess.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("Total", vm.boxes.size, Color.Black, BflYellow.copy(alpha = 0.35f), Modifier.weight(1f))
            StatTile("Matched", vm.normalCount, NormalGreen, NormalGreen.copy(alpha = 0.10f), Modifier.weight(1f))
            StatTile("Excess", vm.excessCount, ExcessOrange, ExcessOrange.copy(alpha = 0.12f), Modifier.weight(1f))
        }
        // Generated stickers: generated, scanned (counted in Total above) and pending (not scanned, not counted).
        if (vm.generatedCount > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile("Generated", vm.generatedCount, GeneratedBlue, GeneratedBlue.copy(alpha = 0.10f), Modifier.weight(1f))
                StatTile("Gen. Scanned", vm.generatedScannedCount, NormalGreen, NormalGreen.copy(alpha = 0.10f), Modifier.weight(1f))
                val pending = vm.pendingGenerated.size
                StatTile(
                    "Pending", pending,
                    if (pending > 0) DangerRed else SubText,
                    (if (pending > 0) DangerRed else SubText).copy(alpha = 0.10f),
                    Modifier.weight(1f)
                )
            }
        }

        // The grid takes all the height left; only its rows scroll.
        BoxGrid(
            boxes = vm.boxes,
            palletNo = vm.palletNo,
            saved = vm.palletState == PalletState.SAVED,
            onRemove = { boxToRemove = it },
            canPrint = vm.canPrintBox,
            onPrint = { boxPrint = BoxPrintRequest(BoxPrintMode.ONE, listOf(it)) },
            modifier = if (scrollPage) Modifier.height(ScrollPageGridHeight) else Modifier.weight(1f)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            val saved = vm.palletState == PalletState.SAVED
            SecondaryActionButton(
                text = if (saved) "New Pallet" else "Clear",
                icon = if (saved) Icons.Filled.AddBox else Icons.Filled.Clear,
                onClick = {
                    when {
                        saved -> { vm.newPallet(); focusNext() }
                        vm.hasData -> confirmClear = true
                        else -> { vm.clear(); focusContainer() }
                    }
                },
                enabled = !vm.saving && !vm.printing,
                height = ButtonHeight,
                modifier = Modifier.weight(1f)
            )
            // Print: menu with the pallet label, all box labels or selected box labels (saved pallet only).
            Box(Modifier.weight(1f)) {
                SecondaryActionButton(
                    text = vm.printProgress?.let { "Printing $it" } ?: "Print",
                    icon = Icons.Filled.Print,
                    onClick = { printMenu = true },
                    enabled = vm.canPrint,
                    height = ButtonHeight,
                    modifier = Modifier.fillMaxWidth()
                )
                DropdownMenu(expanded = printMenu, onDismissRequest = { printMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Print Pallet Label") },
                        leadingIcon = { Icon(Icons.Filled.Layers, contentDescription = null) },
                        onClick = { printMenu = false; printDialog = false }
                    )
                    DropdownMenuItem(
                        text = { Text("Print All Box Labels (${vm.boxes.size})") },
                        leadingIcon = { Icon(Icons.Filled.Inventory2, contentDescription = null) },
                        onClick = { printMenu = false; boxPrint = BoxPrintRequest(BoxPrintMode.ALL, vm.boxes) }
                    )
                    DropdownMenuItem(
                        text = { Text("Print Selected Box Labels") },
                        leadingIcon = { Icon(Icons.Filled.Checklist, contentDescription = null) },
                        onClick = { printMenu = false; boxPrint = BoxPrintRequest(BoxPrintMode.SELECTED, vm.boxes) }
                    )
                }
            }
            PrimaryActionButton(
                text = "Save",
                icon = Icons.Filled.Save,
                onClick = {
                    val problem = vm.saveProblem()
                    if (problem != null) vm.error = problem else confirmSave = true
                },
                enabled = vm.palletState == PalletState.VERIFIED && !vm.printing,
                loading = vm.saving,
                height = ButtonHeight,
                modifier = Modifier.weight(1f)
            )
        }
    }
    }

    vm.pendingExcess?.let { box ->
        ExcessBoxDialog(
            boxNo = box,
            poNo = vm.poNo,
            onYes = { reason ->
                vm.confirmExcess(reason)
                focusBox()
            },
            onNo = {
                vm.cancelExcess()
                focusBox()
            }
        )
    }

    if (confirmSave) {
        // Generated labels not scanned: shown with their count; Save cancels them only after this explicit OK.
        val pending = vm.pendingGenerated
        BflDialog(
            title = "Save Pallet",
            message = buildString {
                append("Pallet: ${vm.palletNo}\n")
                append("Container: ${vm.containerNo}\n")
                if (vm.poNo.isNotBlank()) append("PO: ${vm.poNo}\n")
                append("Total Boxes: ${vm.boxes.size}\n")
                append("Matched: ${vm.normalCount}   Excess: ${vm.excessCount}\n")
                if (vm.generatedCount > 0) append("Generated labels scanned: ${vm.generatedScannedCount} of ${vm.generatedCount}\n")
                if (pending.isNotEmpty()) {
                    append("\n${pending.size} generated label(s) NOT scanned:\n")
                    append(pending.take(5).joinToString("\n"))
                    if (pending.size > 5) append("\n... and ${pending.size - 5} more")
                    append("\nThey will be cancelled and not saved; remove those stickers. Their numbers are never reused.\n")
                }
                append("\nAre you sure to save?")
            },
            kind = if (vm.excessCount > 0 || pending.isNotEmpty()) DialogKind.Warning else DialogKind.Question,
            confirmText = if (pending.isNotEmpty()) "Cancel ${pending.size} & Save" else "Save",
            dismissText = "Back",
            onConfirm = {
                confirmSave = false
                vm.save(cancelPendingLabels = pending.isNotEmpty(), onSaved = {})
            },
            onDismiss = { confirmSave = false }
        )
    }

    if (confirmClear) {
        BflDialog(
            title = "Clear",
            message = if (!vm.hasUnsavedPallet) "Clear the entered data?"
            else buildString {
                append("You have an unsaved pallet transaction. Do you want to discard it?\n")
                if (vm.palletNo.isNotBlank()) append("\nPallet ${vm.palletNo} will be cancelled")
                if (vm.palletPrintCount > 0) append(" (remove its printed sticker)")
                if (vm.boxes.isNotEmpty()) append("\n${vm.boxes.size} scanned boxes will be removed")
                if (vm.generatedCount > 0) append("\n${vm.generatedCount} generated box label(s) will be cancelled")
                append("\nNothing saved is deleted.")
            },
            kind = DialogKind.Danger,
            confirmText = "Clear",
            dismissText = "Cancel",
            onConfirm = {
                confirmClear = false
                vm.clear()
                focusContainer()
            },
            onDismiss = { confirmClear = false }
        )
    }

    // Delete a wrongly scanned box (only unsaved boxes).
    boxToRemove?.let { box ->
        BflDialog(
            title = "Delete Box",
            message = "Are you sure you want to delete this scanned box?\n\n${box.boxNo} (${box.type.label})",
            kind = DialogKind.Danger,
            confirmText = "Delete",
            dismissText = "Cancel",
            onConfirm = {
                vm.removeBox(box)
                boxToRemove = null
                focusBox()
            },
            onDismiss = {
                boxToRemove = null
                focusBox()
            }
        )
    }

    printDialog?.let { reprint ->
        PrintDialog(
            reprint = reprint,
            palletNo = if (reprint) "" else vm.savedPallet?.palletNo.orEmpty(),
            onPrint = { printer, pallet ->
                printDialog = null
                vm.print(context, printer, pallet)
            },
            onDismiss = { printDialog = null }
        )
    }

    // Pallet sticker of the reserved pallet (before Save): printed, stuck on the pallet, then scanned back.
    if (stickerPrint) {
        PrintDialog(
            reprint = false,
            palletNo = vm.palletNo,
            title = if (vm.palletPrintCount > 0) "Reprint Pallet Sticker" else "Print Pallet Sticker",
            onPrint = { printer, _ ->
                stickerPrint = false
                vm.printPalletSticker(context, printer, onDone = { focusNext() })
            },
            onDismiss = { stickerPrint = false }
        )
    }

    // Generate Box Stickers: new Box Nos for boxes without a sticker; printed here, scanned on the Box No field.
    if (boxStickers) {
        BoxStickersDialog(
            palletNo = vm.palletNo,
            labels = vm.generatedBoxes.filter { it.status == "OPEN" },
            scanned = vm.boxes.filter { it.source == BoxSource.GENERATED }.map { it.boxNo }.toSet(),
            generating = vm.generatingBoxes,
            problemOf = vm::boxStickerProblem,
            onGenerate = { count -> vm.generateBoxStickers(count) },
            onPrint = { printer, labels ->
                boxStickers = false
                vm.printGeneratedLabels(context, printer, labels)
                focusBox()
            },
            onDismiss = {
                boxStickers = false
                focusBox()
            }
        )
    }

    // Box labels (one, all or selected saved boxes): their saved Box No, nothing new is generated or saved.
    boxPrint?.let { request ->
        PrintDialog(
            reprint = false,
            palletNo = vm.savedPallet?.palletNo.orEmpty(),
            boxRequest = request,
            onPrint = { _, _ -> },
            onPrintBoxes = { printer, boxes ->
                boxPrint = null
                vm.printBoxes(context, printer, boxes)
            },
            onDismiss = { boxPrint = null }
        )
    }

    // Same as the other Robo pages: red toast with the alert tone / vibration for warnings, green for success.
    MessageToast(message = vm.error, onDismiss = { vm.error = null })
    if (vm.error == null) MessageToast(message = vm.message, onDismiss = { vm.message = null }, color = ToastGreen, alert = false)
}

/**
 * Pallet No: the Generate Pallet button until a pallet is generated, then the number (large) with its state
 * (Reserved, Verified, Saved) and the pallet group; while the pallet is not saved, Print Pallet Sticker and
 * Generate Box Stickers (after the sticker is verified).
 */
@Composable
private fun PalletCard(
    state: PalletState,
    palletNo: String,
    groupName: String,
    canGenerate: Boolean,
    generating: Boolean,
    canReprint: Boolean,
    printCount: Int,
    reprintsUsed: Int,
    maxReprints: Int,
    reprintLimitReached: Boolean,
    printing: Boolean,
    onGenerate: () -> Unit,
    onPrintSticker: () -> Unit,
    onBoxStickers: () -> Unit,
    onReprint: () -> Unit
) {
    Surface(shape = FieldShape, color = Color.White, modifier = Modifier.fillMaxWidth()) {
      Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 52.dp)
                .padding(start = 10.dp, end = 2.dp, top = 3.dp, bottom = 3.dp)
        ) {
            Icon(Icons.Filled.Layers, contentDescription = null, tint = SubText, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            if (state == PalletState.NONE) {
                Button(
                    onClick = onGenerate,
                    enabled = !generating,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (canGenerate) BflYellow else Color(0xFFEEEEEE),
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    if (generating) {
                        CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Filled.AddBox, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Generate Pallet", fontWeight = FontWeight.Bold)
                }
            } else {
                Column(Modifier.weight(1f)) {
                    // Caption line: state and group, so the card stays two lines high.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Pallet No", style = MaterialTheme.typography.labelSmall, color = SubText)
                        Spacer(Modifier.width(6.dp))
                        StateChip(state)
                        if (groupName.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                groupName,
                                style = MaterialTheme.typography.labelSmall,
                                color = SubText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    // Whole pallet number, never cut: the text gets smaller on narrow screens instead.
                    BasicText(
                        palletNo,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, color = Color.Black),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 20.sp)
                    )
                }
            }
            if (canReprint) {
                IconButton(onClick = onReprint, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.LocalPrintshop, contentDescription = "Reprint a pallet sticker", tint = Color.Black)
                }
            }
        }
        if (state == PalletState.RESERVED || state == PalletState.VERIFIED) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
            ) {
                SecondaryActionButton(
                    text = when {
                        printing -> "Printing..."
                        printCount > 0 -> "Reprint Sticker"
                        else -> "Print Pallet Sticker"
                    },
                    icon = Icons.Filled.Print,
                    onClick = onPrintSticker,
                    enabled = !printing && !reprintLimitReached,
                    height = 40.dp,
                    modifier = Modifier.weight(1f)
                )
                SecondaryActionButton(
                    text = "Box Stickers",
                    icon = Icons.Filled.AddBox,
                    onClick = onBoxStickers,
                    enabled = state == PalletState.VERIFIED && !printing,
                    height = 40.dp,
                    modifier = Modifier.weight(1f)
                )
            }
            // Reprint counter of the reserved pallet's sticker (the first print is not a reprint).
            if (printCount > 0) {
                Text(
                    if (reprintLimitReached) OffloadingRepository.REPRINT_LIMIT_MESSAGE
                    else "Reprints: $reprintsUsed/$maxReprints · ${maxReprints - reprintsUsed} left",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (reprintLimitReached) FontWeight.Bold else FontWeight.Normal,
                    color = if (reprintLimitReached) DangerRed else SubText,
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, bottom = 6.dp)
                )
            }
        }
      }
    }
}

@Composable
private fun StateChip(state: PalletState) {
    val (text, color) = when (state) {
        PalletState.SAVED -> "Saved" to NormalGreen
        PalletState.VERIFIED -> "Verified" to GeneratedBlue
        else -> "Reserved" to ProvisionalAmber
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.12f)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 0.dp)) {
            if (state == PalletState.SAVED || state == PalletState.VERIFIED) {
                Icon(if (state == PalletState.SAVED) Icons.Filled.Lock else Icons.Filled.Check, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
            }
            Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        }
    }
}

/**
 * Print Pallet Sticker: Bluetooth printer (remembered) and, for a reprint, the Pallet No to print (scan or type).
 * With [boxRequest]: box labels of saved boxes of pallet [palletNo] (one, all, or the ones ticked in the list),
 * sent to [onPrintBoxes]. The data is always read from the saved pallet.
 */
@Composable
private fun PrintDialog(
    reprint: Boolean,
    palletNo: String,
    title: String? = null,
    boxRequest: BoxPrintRequest? = null,
    onPrint: (PairedPrinter, String) -> Unit,
    onPrintBoxes: (PairedPrinter, List<ScannedBox>) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    /** Ticked boxes (Selected mode starts with none; the other modes print every box of the request). */
    var ticked by remember {
        mutableStateOf(if (boxRequest?.mode == BoxPrintMode.SELECTED) emptySet() else boxRequest?.boxes?.map { it.boxNo }?.toSet().orEmpty())
    }
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    var printers by remember { mutableStateOf(BluetoothPrinters.paired(context)) }
    var selected by remember {
        mutableStateOf(
            (printers as? PrinterListResult.Devices)?.printers?.firstOrNull { it.address == settings.printerAddress }
        )
    }
    var pallet by remember { mutableStateOf(palletNo) }
    var problem by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        printers = BluetoothPrinters.paired(context)
    }
    // Android 12+: Bluetooth printers need the "Nearby devices" permission.
    LaunchedEffect(Unit) {
        if (printers == PrinterListResult.NoPermission) BluetoothPrinters.requiredPermission?.let(permission::launch)
    }

    BflDialog(
        title = when {
            title != null -> title
            boxRequest != null -> boxRequest.mode.title
            reprint -> "Reprint Pallet Sticker"
            else -> "Print Pallet Sticker"
        },
        message = when {
            boxRequest?.mode == BoxPrintMode.ONE -> "Box ${boxRequest.boxes.firstOrNull()?.boxNo.orEmpty()}\nPallet $palletNo"
            boxRequest?.mode == BoxPrintMode.ALL -> "${boxRequest.boxes.size} box labels, one per box\nPallet $palletNo"
            boxRequest != null -> "Pallet $palletNo\nTick the boxes to print."
            reprint -> "Scan or enter the saved Pallet No."
            else -> "Pallet $palletNo"
        },
        kind = DialogKind.Question,
        icon = Icons.Filled.Print,
        confirmText = if (boxRequest != null && ticked.size > 1) "Print ${ticked.size}" else "Print",
        dismissText = "Cancel",
        onConfirm = {
            val printer = selected
            problem = when {
                printer == null -> "Please select a printer"
                boxRequest != null && ticked.isEmpty() -> "Please select at least one box"
                boxRequest == null && pallet.isBlank() -> "Please enter Pallet No"
                else -> null
            }
            if (printer != null && problem == null) {
                settings.printerAddress = printer.address
                if (boxRequest != null) onPrintBoxes(printer, boxRequest.boxes.filter { it.boxNo in ticked })
                else onPrint(printer, pallet.trim().uppercase())
            }
        },
        onDismiss = onDismiss
    ) {
        if (boxRequest?.mode == BoxPrintMode.SELECTED) {
            BoxChecklist(
                boxes = boxRequest.boxes,
                ticked = ticked,
                onTicked = { ticked = it; problem = null }
            )
            Spacer(Modifier.height(8.dp))
        }
        if (reprint) {
            TextField(
                value = pallet,
                onValueChange = { pallet = it; problem = null },
                label = { Text("Pallet No *") },
                leadingIcon = { Icon(Icons.Filled.Layers, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Characters),
                shape = FieldShape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFFF5F5F5),
                    unfocusedContainerColor = Color(0xFFF5F5F5),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
        }
        PrinterDropdown(
            label = "Printer",
            result = printers,
            selected = selected,
            onOpen = {
                printers = BluetoothPrinters.paired(context)
                if (printers == PrinterListResult.NoPermission) BluetoothPrinters.requiredPermission?.let(permission::launch)
            },
            onSelect = { selected = it; problem = null },
            containerColor = Color(0xFFF5F5F5),
            modifier = Modifier.fillMaxWidth()
        )
        problem?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = DangerRed, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Which box labels the print dialog prints. */
private enum class BoxPrintMode(val title: String) {
    /** Print icon on one saved box. */
    ONE("Print Box Label"),
    ALL("Print All Box Labels"),
    /** The user ticks the boxes in the dialog. */
    SELECTED("Print Selected Box Labels")
}

/** Box label print dialog request: [boxes] = the box (ONE) or the pallet's saved boxes (ALL / SELECTED). */
private data class BoxPrintRequest(val mode: BoxPrintMode, val boxes: List<ScannedBox>)

/** Saved boxes to tick for Print Selected Box Labels: Select all, then one line per box (Sr, Box No, type). */
@Composable
private fun BoxChecklist(boxes: List<ScannedBox>, ticked: Set<String>, onTicked: (Set<String>) -> Unit) {
    val all = boxes.map { it.boxNo }.toSet()
    Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFF5F5F5), modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = ticked == all, onValueChange = { onTicked(if (it) all else emptySet()) })
                    .padding(end = 10.dp)
            ) {
                Checkbox(checked = ticked == all, onCheckedChange = null, modifier = Modifier.size(40.dp))
                Text("Select all", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${ticked.size} of ${boxes.size}", style = MaterialTheme.typography.bodySmall, color = SubText)
            }
            HorizontalDivider()
            LazyColumn(Modifier.heightIn(max = 220.dp)) {
                items(boxes.withIndex().toList(), key = { it.value.boxNo }) { (index, box) ->
                    val checked = box.boxNo in ticked
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = checked,
                                onValueChange = { onTicked(if (it) ticked + box.boxNo else ticked - box.boxNo) }
                            )
                            .padding(end = 10.dp)
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.size(40.dp))
                        Text("${index + 1}", style = MaterialTheme.typography.bodySmall, color = SubText, modifier = Modifier.width(28.dp))
                        Text(
                            box.boxNo,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TypeChip(box.type)
                    }
                }
            }
        }
    }
}

/**
 * Generate Box Stickers: active Pallet No, Number of Boxes Required + Generate, then every generated label of the
 * pallet with its status (Not printed / Printed / Scanned); the ticked ones are printed (a printed one again =
 * reprint of the same Box No). Labels are added to the grid only when scanned on the Box No field.
 */
@Composable
private fun BoxStickersDialog(
    palletNo: String,
    labels: List<GeneratedBox>,
    scanned: Set<String>,
    generating: Boolean,
    problemOf: (Int?) -> String?,
    onGenerate: (Int) -> Unit,
    onPrint: (PairedPrinter, List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    var printers by remember { mutableStateOf(BluetoothPrinters.paired(context)) }
    var selected by remember {
        mutableStateOf((printers as? PrinterListResult.Devices)?.printers?.firstOrNull { it.address == settings.printerAddress })
    }
    var quantity by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    /** Ticked to print: labels not printed yet are ticked when they appear. */
    var ticked by remember { mutableStateOf(labels.filter { it.printCount == 0 && it.boxNo !in scanned }.map { it.boxNo }.toSet()) }
    var known by remember { mutableStateOf(labels.map { it.boxNo }.toSet()) }
    LaunchedEffect(labels) {
        val fresh = labels.filter { it.boxNo !in known }
        if (fresh.isNotEmpty()) ticked = ticked + fresh.filter { it.printCount == 0 }.map { it.boxNo }
        known = labels.map { it.boxNo }.toSet()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        printers = BluetoothPrinters.paired(context)
    }
    LaunchedEffect(Unit) {
        if (printers == PrinterListResult.NoPermission) BluetoothPrinters.requiredPermission?.let(permission::launch)
    }
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = Color(0xFFF5F5F5),
        unfocusedContainerColor = Color(0xFFF5F5F5),
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent
    )

    BflDialog(
        title = "Generate Box Stickers",
        message = "Pallet $palletNo\nFor boxes without a sticker. Print, stick on, then scan each box.",
        kind = DialogKind.Question,
        icon = Icons.Filled.AddBox,
        confirmText = if (ticked.size > 1) "Print ${ticked.size}" else "Print",
        dismissText = "Close",
        onConfirm = {
            val printer = selected
            problem = when {
                ticked.isEmpty() -> "Please tick the labels to print"
                printer == null -> "Please select a printer"
                else -> null
            }
            if (printer != null && problem == null) {
                settings.printerAddress = printer.address
                onPrint(printer, labels.map { it.boxNo }.filter { it in ticked })
            }
        },
        onDismiss = onDismiss
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                value = quantity,
                onValueChange = { v -> if (v.length <= 3 && v.all { it in '0'..'9' }) { quantity = v; problem = null } },
                label = { Text("Number of Boxes *") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = KeyboardType.Number),
                shape = FieldShape,
                colors = fieldColors,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    val count = quantity.toIntOrNull()
                    problem = problemOf(count)
                    if (problem == null && count != null) {
                        onGenerate(count)
                        quantity = ""
                    }
                },
                enabled = !generating,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BflYellow, contentColor = Color.Black),
                modifier = Modifier.height(48.dp)
            ) {
                if (generating) CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Text("Generate", fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (labels.isEmpty()) {
            Text("No box stickers generated yet.", style = MaterialTheme.typography.bodySmall, color = SubText)
        } else {
            Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFF5F5F5), modifier = Modifier.fillMaxWidth()) {
                LazyColumn(Modifier.heightIn(max = 200.dp)) {
                    items(labels, key = { it.boxNo }) { label ->
                        val checked = label.boxNo in ticked
                        val isScanned = label.boxNo in scanned
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = checked,
                                    onValueChange = { ticked = if (it) ticked + label.boxNo else ticked - label.boxNo; problem = null }
                                )
                                .padding(end = 10.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.size(40.dp))
                            Text(
                                label.boxNo,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            val (status, color) = when {
                                isScanned -> "Scanned" to NormalGreen
                                label.printCount > 1 -> "Printed ×${label.printCount}" to GeneratedBlue
                                label.printCount == 1 -> "Printed" to GeneratedBlue
                                else -> "Not printed" to DangerRed
                            }
                            Text(status, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color)
                        }
                    }
                }
            }
            Text(
                "${labels.size} generated · ${labels.count { it.boxNo in scanned }} scanned · " +
                    "${labels.count { it.boxNo !in scanned }} pending",
                style = MaterialTheme.typography.labelSmall,
                color = SubText,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        PrinterDropdown(
            label = "Printer",
            result = printers,
            selected = selected,
            onOpen = {
                printers = BluetoothPrinters.paired(context)
                if (printers == PrinterListResult.NoPermission) BluetoothPrinters.requiredPermission?.let(permission::launch)
            },
            onSelect = { selected = it; problem = null },
            containerColor = Color(0xFFF5F5F5),
            modifier = Modifier.fillMaxWidth()
        )
        problem?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = DangerRed, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** "Box does not exist under selected PO. Add it as Excess Box?" with an optional reason. */
@Composable
private fun ExcessBoxDialog(boxNo: String, poNo: String, onYes: (String) -> Unit, onNo: () -> Unit) {
    var reason by remember(boxNo) { mutableStateOf("") }
    BflDialog(
        title = "Excess Box",
        message = "Box $boxNo does not exist under selected PO${if (poNo.isNotBlank()) " $poNo" else ""}.\n" +
            "Do you want to add it as Excess Box?",
        kind = DialogKind.Warning,
        confirmText = "Yes",
        dismissText = "No",
        dismissible = false,
        onConfirm = { onYes(reason) },
        onDismiss = onNo
    ) {
        TextField(
            value = reason,
            onValueChange = { if (it.length <= 500) reason = it },
            label = { Text("Reason (optional)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences),
            keyboardActions = KeyboardActions(onDone = { onYes(reason) }),
            shape = FieldShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xFFF5F5F5),
                unfocusedContainerColor = Color(0xFFF5F5F5),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Compact input (48 dp instead of the 56 dp Material field): icon, small caption with an optional [hint] on the
 * same line (no extra supporting line), the value, and an optional [trailing] button. A yellow border shows focus.
 * Built on BasicTextField, so scanner input (keyboard wedge) and [SoftKeyboardGate] work as with TextField.
 */
@Composable
private fun CompactField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    hint: String? = null,
    placeholder: String? = null,
    highlight: Boolean = false,
    focusable: Boolean = true,
    onDone: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val background = if (highlight) BflYellow.copy(alpha = 0.25f) else Color.White
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        readOnly = readOnly,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = if (enabled) Color.Black else SubText,
            fontWeight = FontWeight.Medium
        ),
        cursorBrush = SolidColor(Color.Black),
        // Scanners send Enter after the code.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Characters),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        interactionSource = interaction,
        modifier = modifier.then(if (focusable) Modifier else Modifier.focusProperties { canFocus = false }),
        decorationBox = { inner ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FieldHeight)
                    .background(background, FieldShape)
                    .border(
                        width = if (focused && !readOnly) 1.5.dp else 0.dp,
                        color = if (focused && !readOnly) FocusBorder else Color.Transparent,
                        shape = FieldShape
                    )
                    .padding(start = 10.dp, end = if (trailing != null) 4.dp else 10.dp)
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled) SubText else SubText.copy(alpha = 0.5f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = SubText, maxLines = 1)
                        hint?.let {
                            Text(
                                "  ·  $it",
                                style = MaterialTheme.typography.labelSmall,
                                color = ProvisionalAmber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = SubText, maxLines = 1)
                        }
                        inner()
                    }
                }
                trailing?.invoke()
            }
        }
    )
}

/** Scan field with the yellow scan button (as Chute ID); Enter or the button calls [onScan]. */
@Composable
private fun ScanField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onScan: () -> Unit,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    hint: String? = null
) {
    val active = enabled && !readOnly && !loading
    CompactField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        icon = icon,
        enabled = enabled,
        readOnly = readOnly,
        hint = hint,
        onDone = { if (active) onScan() },
        modifier = modifier,
        trailing = {
            FilledIconButton(
                onClick = onScan,
                enabled = active,
                shape = RoundedCornerShape(8.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = BflYellow,
                    contentColor = Color.Black,
                    disabledContainerColor = Color(0xFFE0E0E0),
                    disabledContentColor = Color(0xFF9E9E9E)
                ),
                modifier = Modifier.size(40.dp)
            ) {
                if (loading) {
                    CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan", modifier = Modifier.size(20.dp))
                }
            }
        }
    )
}

/**
 * PO No: one PO is filled in and selected; several POs are picked from a dropdown ([highlight] while none is
 * picked); a container not found (or without PO) lets the user type it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PoField(
    value: String,
    options: List<String>,
    editable: Boolean,
    pickable: Boolean,
    highlight: Boolean,
    onValueChange: (String) -> Unit,
    onPick: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.size <= 1) {
        CompactField(
            value = value,
            onValueChange = onValueChange,
            label = "PO No",
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            readOnly = !editable,
            placeholder = if (!editable) "From container" else null,
            onDone = onDone,
            modifier = modifier
        )
        return
    }

    var expanded by remember { mutableStateOf(false) }
    // Several POs and none picked yet: open the list right away.
    LaunchedEffect(options, highlight) { if (highlight && pickable) expanded = true }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (pickable) expanded = it },
        modifier = modifier
    ) {
        CompactField(
            value = value,
            onValueChange = {},
            label = if (highlight) "Select PO No *" else "PO No",
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            readOnly = true,
            highlight = highlight,
            placeholder = "${options.size} POs",
            trailing = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = pickable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Color.White
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, color = Color.Black, fontWeight = if (option == value) FontWeight.Bold else FontWeight.Normal) },
                    trailingIcon = if (option == value) {
                        { Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.Black) }
                    } else null,
                    onClick = {
                        onPick(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ReadOnlyField(label: String, value: String, icon: ImageVector, modifier: Modifier = Modifier) {
    CompactField(
        value = value,
        onValueChange = {},
        label = label,
        icon = icon,
        readOnly = true,
        focusable = false,
        modifier = modifier
    )
}

/**
 * One summary figure (Total / Matched / Excess): a compact one-line pill, number then label.
 * The tiles share the row's width, so they grow on tablets and shrink on small PDAs (label ellipsized last).
 */
@Composable
private fun StatTile(label: String, value: Int, color: Color, background: Color, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(8.dp), color = background, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        ) {
            Text("$value", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Scanned boxes grid: one compact line per box (Sr, Box No, Box Type, Delete), no column headers. It takes the
 * height it is given and only its rows scroll; the newest box is on top, highlighted and scrolled into view.
 * Lazy list, so 100+ boxes stay smooth. Saved boxes show a lock instead of Delete.
 */
@Composable
private fun BoxGrid(
    boxes: List<ScannedBox>,
    palletNo: String,
    saved: Boolean,
    onRemove: (ScannedBox) -> Unit,
    canPrint: Boolean,
    onPrint: (ScannedBox) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    // New scan: bring the newest (top) row into view.
    LaunchedEffect(boxes.size) { if (boxes.isNotEmpty()) listState.scrollToItem(0) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            // Every box of the grid is on the same pallet: its Pallet No is shown once, in the header.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GridHeaderBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    if (saved) "Saved Boxes" else "Scanned Boxes",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )
                if (palletNo.isNotBlank()) {
                    Text(
                        "  Pallet $palletNo",
                        style = MaterialTheme.typography.labelSmall,
                        color = SubText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (boxes.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(Icons.Filled.Unarchive, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(4.dp))
                    Text("No boxes scanned", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
                }
                return@Column
            }

            val rows = remember(boxes) { boxes.withIndex().reversed() }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(rows, key = { "${it.value.boxNo}|${it.value.scannedAt}" }) { (index, box) ->
                    BoxRow(
                        seq = index + 1,
                        box = box,
                        saved = saved,
                        latest = index == boxes.lastIndex,
                        shaded = index % 2 == 1,
                        onRemove = { onRemove(box) },
                        canPrint = canPrint,
                        onPrint = { onPrint(box) }
                    )
                }
            }
        }
    }
}

/**
 * One box, two lines: Sr, Box No (rest of the width), Box Type chip, Delete (tap target); when saved, Print box
 * label and the lock. Second line: Source (Existing / Generated), scan time, user and status.
 */
@Composable
private fun BoxRow(
    seq: Int,
    box: ScannedBox,
    saved: Boolean,
    latest: Boolean,
    shaded: Boolean,
    onRemove: () -> Unit,
    canPrint: Boolean,
    onPrint: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(GridRowHeight)
            .background(
                when {
                    latest -> BflYellow.copy(alpha = 0.22f)
                    shaded -> Color(0xFFFAFAFA)
                    else -> Color.White
                }
            )
            .padding(start = 10.dp, end = 2.dp)
    ) {
        Text("$seq", style = MaterialTheme.typography.bodySmall, color = SubText, maxLines = 1, modifier = Modifier.width(34.dp))
        Column(Modifier.weight(1f)) {
            Text(
                box.boxNo,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (latest) FontWeight.Bold else FontWeight.Medium,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOf(
                    box.source.label,
                    box.scannedAt.format(TimeFormat),
                    box.scannedBy,
                    if (saved) "Saved" else "Scanned"
                ).filter { it.isNotBlank() }.joinToString("  ·  "),
                style = MaterialTheme.typography.labelSmall,
                color = if (box.source == BoxSource.GENERATED) GeneratedBlue else SubText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TypeChip(box.type)
        if (saved) {
            IconButton(onClick = onPrint, enabled = canPrint, modifier = Modifier.size(RowHeight)) {
                Icon(
                    Icons.Filled.Print,
                    contentDescription = "Print label ${box.boxNo}",
                    tint = if (canPrint) Color.Black else Color(0xFFBDBDBD),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Box(Modifier.size(if (saved) 20.dp else RowHeight), contentAlignment = Alignment.Center) {
            if (saved) {
                Icon(Icons.Filled.Lock, contentDescription = "Saved", tint = Color(0xFFBDBDBD), modifier = Modifier.size(16.dp))
            } else {
                IconButton(onClick = onRemove, modifier = Modifier.size(RowHeight)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${box.boxNo}", tint = DangerRed, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** Box Type indicator: green dot + Matched, orange dot + Excess. */
@Composable
private fun TypeChip(type: BoxType) {
    val color = type.color()
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.12f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(color, CircleShape)
            )
            Spacer(Modifier.width(4.dp))
            Text(type.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
        }
    }
}
