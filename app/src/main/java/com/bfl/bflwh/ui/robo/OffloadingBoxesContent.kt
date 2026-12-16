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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bfl.bflwh.data.BluetoothPrinters
import com.bfl.bflwh.data.OffloadingRepository.BoxType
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

/** Pallet state colours: provisional = amber, saved = green. */
private val ProvisionalAmber = Color(0xFF8D6E00)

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

/** Scanned box row height (also the Delete tap target). */
private val RowHeight = 34.dp

/**
 * Robo > Supplier Boxes: boxes unloaded from an inbound container, put on a pallet.
 * Container No (scan or type) loads its POs and boxes from USA..USAOrgFile; with several POs one must be picked.
 * Remarks, then Generate Pallet shows the next Pallet No; each box scan is checked against the selected PO
 * (Matched, or Excess after the user confirms). Save writes the pallet and its boxes as one transaction
 * (UsaPallets, KNBBoxes and the scan record); then the pallet sticker can be printed.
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
    val focusManager = LocalFocusManager.current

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
    fun focusContainer() = runCatching { containerFocus.requestFocus() }

    fun focusNext() {
        runCatching {
            when {
                !vm.containerReady -> containerFocus.requestFocus()
                vm.poSelectionNeeded -> Unit // waiting for the PO pick
                vm.poEditable && vm.poNo.isBlank() && !vm.containerLocked -> poFocus.requestFocus()
                vm.palletState == PalletState.NONE && vm.remarks.isBlank() -> remarksFocus.requestFocus()
                vm.palletState == PalletState.PROVISIONAL -> boxFocus.requestFocus()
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
            onGenerate = {
                val problem = vm.generateProblem()
                if (problem != null) vm.error = problem else vm.generatePallet(onGenerated = { focusBox() })
            },
            onReprint = { printDialog = true }
        )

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
                enabled = vm.containerReady && vm.palletState != PalletState.SAVED,
                hint = when {
                    !vm.containerReady -> "Scan Container first"
                    vm.poSelectionNeeded -> "Select a PO first"
                    vm.palletState == PalletState.NONE -> "Generate Pallet first"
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

        // The grid takes all the height left; only its rows scroll.
        BoxGrid(
            boxes = vm.boxes,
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
                enabled = vm.palletState == PalletState.PROVISIONAL,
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
        BflDialog(
            title = "Save Pallet",
            message = buildString {
                append("Pallet: ${vm.palletNo}\n")
                append("Container: ${vm.containerNo}\n")
                if (vm.poNo.isNotBlank()) append("PO: ${vm.poNo}\n")
                append("Total Boxes: ${vm.boxes.size}\n")
                append("Matched: ${vm.normalCount}   Excess: ${vm.excessCount}\n\nAre you sure to save?")
            },
            kind = if (vm.excessCount > 0) DialogKind.Warning else DialogKind.Question,
            confirmText = "Save",
            dismissText = "Cancel",
            onConfirm = {
                confirmSave = false
                // Saved: straight on to printing the sticker.
                vm.save(onSaved = { printDialog = false })
            },
            onDismiss = { confirmSave = false }
        )
    }

    if (confirmClear) {
        BflDialog(
            title = "Clear",
            message = if (!vm.hasUnsavedBoxes) "Clear the entered data?"
            else "${vm.boxes.size} scanned boxes are not saved and will be removed.\nClear anyway?",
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
 * Pallet No: the Generate Pallet button until a pallet is generated, then the number (large) with its state:
 * Provisional (allocated for good at Save) or Saved, and the pallet group.
 */
@Composable
private fun PalletCard(
    state: PalletState,
    palletNo: String,
    groupName: String,
    canGenerate: Boolean,
    generating: Boolean,
    canReprint: Boolean,
    onGenerate: () -> Unit,
    onReprint: () -> Unit
) {
    Surface(shape = FieldShape, color = Color.White, modifier = Modifier.fillMaxWidth()) {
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
    }
}

@Composable
private fun StateChip(state: PalletState) {
    val (text, color) = when (state) {
        PalletState.SAVED -> "Saved" to NormalGreen
        else -> "Provisional" to ProvisionalAmber
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.12f)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 0.dp)) {
            if (state == PalletState.SAVED) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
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
            Text(
                if (saved) "Saved Boxes" else "Scanned Boxes",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GridHeaderBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )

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
 * One box: Sr, Box No (rest of the width), Box Type chip, Delete (34 dp tap target); when saved, Print box label
 * (34 dp tap target) and the lock.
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
            .height(RowHeight)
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
        Text(
            box.boxNo,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (latest) FontWeight.Bold else FontWeight.Medium,
            color = Color.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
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
