package com.bfl.bflwh.ui.robo

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
private val ColumnHeaderBg = Color(0xFFF5F5F5)
private val SubText = Color(0xFF757575)
private val DangerRed = Color(0xFFC62828)
private val DateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val ScanTimeFormat = DateTimeFormatter.ofPattern("dd/MM/yy HH:mm:ss")

/** Box type colours: green = Normal, orange = Excess. */
private val NormalGreen = Color(0xFF2E7D32)
private val ExcessOrange = Color(0xFFEF6C00)
private fun BoxType.color() = if (this == BoxType.EXCESS) ExcessOrange else NormalGreen

/** Pallet state colours: provisional = amber, saved = green. */
private val ProvisionalAmber = Color(0xFF8D6E00)

/** Width from which Container No, PO No and Entry Date share one row (tablets, desktop windows). */
private val WideLayout = 600.dp

/** Grid columns: Sr No, Pallet No, Box No, Box Type, Scan Date/Time, User ID, Delete. Scrolls sideways on PDAs. */
private val ColSr = 40.dp
private val ColPallet = 172.dp
private val ColBox = 150.dp
private val ColType = 92.dp
private val ColTime = 140.dp
private val ColUser = 84.dp
private val ColDelete = 52.dp
private val GridMinWidth = ColSr + ColPallet + ColBox + ColType + ColTime + ColUser + ColDelete + 16.dp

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

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 10.dp)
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
                    supporting = when {
                        vm.containerLocked -> null
                        vm.containerStatus == ContainerStatus.NOT_FOUND -> "Not found: enter PO No manually"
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

            if (maxWidth >= WideLayout) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    container(Modifier.weight(1.4f))
                    po(Modifier.weight(1.2f))
                    date(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    container(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        po(Modifier.weight(1.25f))
                        date(Modifier.weight(1f))
                    }
                }
            }
        }

        // Remarks: required before Generate Pallet (legacy rule); saved on the pallet and its boxes, printed on the sticker.
        TextField(
            value = vm.remarks,
            onValueChange = vm::onRemarksChange,
            readOnly = vm.containerLocked,
            label = { Text("Remarks *") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Characters),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            shape = FieldShape,
            colors = fieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(remarksFocus)
        )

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
                supporting = when {
                    !vm.containerReady -> "Scan the Container No first"
                    vm.poSelectionNeeded -> "Select a PO Number first"
                    vm.palletState == PalletState.NONE -> "Generate the pallet first"
                    vm.palletState == PalletState.SAVED -> "Pallet saved: New Pallet for the next one"
                    else -> null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(boxFocus)
            )
        }

        // Summary: Total unique boxes = Matched + Excess.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("Total", vm.boxes.size, Color.Black, BflYellow.copy(alpha = 0.35f), Modifier.weight(1f))
            StatTile("Matched", vm.normalCount, NormalGreen, NormalGreen.copy(alpha = 0.10f), Modifier.weight(1f))
            StatTile("Excess", vm.excessCount, ExcessOrange, ExcessOrange.copy(alpha = 0.12f), Modifier.weight(1f))
        }

        BoxGrid(
            boxes = vm.boxes,
            palletNo = vm.palletNo,
            saved = vm.palletState == PalletState.SAVED,
            onRemove = { boxToRemove = it },
            modifier = Modifier.weight(1f)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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
                modifier = Modifier.weight(1f)
            )
            SecondaryActionButton(
                text = "Print",
                icon = Icons.Filled.Print,
                onClick = { printDialog = false },
                enabled = vm.canPrint,
                modifier = Modifier.weight(1f)
            )
            PrimaryActionButton(
                text = "Save",
                icon = Icons.Filled.Save,
                onClick = {
                    val problem = vm.saveProblem()
                    if (problem != null) vm.error = problem else confirmSave = true
                },
                enabled = vm.palletState == PalletState.PROVISIONAL,
                loading = vm.saving,
                modifier = Modifier.weight(1f)
            )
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
                .heightIn(min = 56.dp)
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Icon(Icons.Filled.Layers, contentDescription = null, tint = SubText)
            Spacer(Modifier.width(10.dp))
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
                        .height(44.dp)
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Pallet No", style = MaterialTheme.typography.labelMedium, color = SubText)
                        Spacer(Modifier.width(8.dp))
                        StateChip(state)
                    }
                    Text(
                        palletNo,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (groupName.isNotBlank()) {
                        Text(
                            "Group: $groupName",
                            style = MaterialTheme.typography.labelSmall,
                            color = SubText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (canReprint) {
                IconButton(onClick = onReprint, modifier = Modifier.size(48.dp)) {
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
        else -> "Provisional - confirmed at Save" to ProvisionalAmber
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.12f)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)) {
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
 * The sticker data is always read from the saved pallet.
 */
@Composable
private fun PrintDialog(
    reprint: Boolean,
    palletNo: String,
    onPrint: (PairedPrinter, String) -> Unit,
    onDismiss: () -> Unit
) {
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
        title = if (reprint) "Reprint Pallet Sticker" else "Print Pallet Sticker",
        message = if (reprint) "Scan or enter the saved Pallet No." else "Pallet $palletNo",
        kind = DialogKind.Question,
        icon = Icons.Filled.Print,
        confirmText = "Print",
        dismissText = "Cancel",
        onConfirm = {
            val printer = selected
            problem = when {
                printer == null -> "Please select a printer"
                pallet.isBlank() -> "Please enter Pallet No"
                else -> null
            }
            if (printer != null && problem == null) {
                settings.printerAddress = printer.address
                onPrint(printer, pallet.trim().uppercase())
            }
        },
        onDismiss = onDismiss
    ) {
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

/** Scan text box with the yellow scan button (as Chute ID); Enter or the button calls [onScan]. */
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
    supporting: String? = null
) {
    val active = enabled && !readOnly && !loading
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = {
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
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(36.dp)
            ) {
                if (loading) {
                    CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan", modifier = Modifier.size(20.dp))
                }
            }
        },
        supportingText = supporting?.let { { Text(it, color = SubText) } },
        enabled = enabled,
        readOnly = readOnly,
        singleLine = true,
        // Scanners send Enter after the code.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Characters),
        keyboardActions = KeyboardActions(onDone = { if (active) onScan() }),
        shape = FieldShape,
        colors = fieldColors(),
        modifier = modifier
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
        TextField(
            value = value,
            onValueChange = onValueChange,
            readOnly = !editable,
            label = { Text("PO No") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null) },
            placeholder = { if (!editable) Text("From container", color = SubText) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Characters),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            shape = FieldShape,
            colors = fieldColors(),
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
        TextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(if (highlight) "Select PO No *" else "PO No") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null) },
            placeholder = { Text("${options.size} POs", color = SubText) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            singleLine = true,
            shape = FieldShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = if (highlight) BflYellow.copy(alpha = 0.25f) else Color.White,
                unfocusedContainerColor = if (highlight) BflYellow.copy(alpha = 0.25f) else Color.White,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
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
    TextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        singleLine = true,
        shape = FieldShape,
        colors = fieldColors(),
        modifier = modifier
    )
}

@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    disabledContainerColor = Color.White,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent
)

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
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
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
 * Scanned boxes grid (same card look as the other Robo grids): Sr No, Pallet No, Box No, Box Type,
 * Scan Date/Time, User ID, Delete. Newest box on top and highlighted; wider than a PDA screen, so it scrolls
 * sideways. Saved boxes cannot be deleted.
 */
@Composable
private fun BoxGrid(
    boxes: List<ScannedBox>,
    palletNo: String,
    saved: Boolean,
    onRemove: (ScannedBox) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    // New scan: bring the newest (top) row into view.
    LaunchedEffect(boxes.size) { if (boxes.isNotEmpty()) listState.scrollToItem(0) }

    Surface(
        shape = RoundedCornerShape(12.dp),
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
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )

            if (boxes.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(Icons.Filled.Unarchive, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("No boxes scanned", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
                }
                return@Column
            }

            BoxWithConstraints(Modifier.fillMaxSize()) {
                val gridWidth = if (maxWidth > GridMinWidth) maxWidth else GridMinWidth
                Column(
                    Modifier
                        .fillMaxHeight()
                        .horizontalScroll(rememberScrollState())
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .width(gridWidth)
                            .background(ColumnHeaderBg)
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        HeaderCell("Sr", Modifier.width(ColSr))
                        HeaderCell("Pallet No", Modifier.width(ColPallet))
                        HeaderCell("Box No", Modifier.weight(1f))
                        HeaderCell("Box Type", Modifier.width(ColType))
                        HeaderCell("Scan Date/Time", Modifier.width(ColTime))
                        HeaderCell("User ID", Modifier.width(ColUser))
                        HeaderCell(if (saved) "" else "Delete", Modifier.width(ColDelete))
                    }
                    HorizontalDivider(color = GridHeaderBg, modifier = Modifier.width(gridWidth))

                    val rows = remember(boxes) { boxes.withIndex().reversed() }
                    LazyColumn(state = listState, modifier = Modifier
                        .width(gridWidth)
                        .fillMaxHeight()) {
                        items(rows, key = { "${it.value.boxNo}|${it.value.scannedAt}" }) { (index, box) ->
                            BoxRow(
                                seq = index + 1,
                                box = box,
                                palletNo = palletNo,
                                saved = saved,
                                latest = index == boxes.lastIndex,
                                shaded = index % 2 == 1,
                                onRemove = { onRemove(box) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = SubText,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
private fun BoxRow(
    seq: Int,
    box: ScannedBox,
    palletNo: String,
    saved: Boolean,
    latest: Boolean,
    shaded: Boolean,
    onRemove: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(
                when {
                    latest -> BflYellow.copy(alpha = 0.22f)
                    shaded -> Color(0xFFFAFAFA)
                    else -> Color.White
                }
            )
            .padding(start = 12.dp, end = 4.dp)
    ) {
        Text("$seq", style = MaterialTheme.typography.bodyMedium, color = SubText, modifier = Modifier.width(ColSr))
        Text(
            palletNo,
            style = MaterialTheme.typography.bodySmall,
            color = Color.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(ColPallet)
        )
        Text(
            box.boxNo,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (latest) FontWeight.Bold else FontWeight.Medium,
            color = Color.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(Modifier.width(ColType)) { TypeChip(box.type) }
        Text(
            box.scannedAt.format(ScanTimeFormat),
            style = MaterialTheme.typography.bodySmall,
            color = SubText,
            maxLines = 1,
            modifier = Modifier.width(ColTime)
        )
        Text(
            box.scannedBy,
            style = MaterialTheme.typography.bodySmall,
            color = SubText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(ColUser)
        )
        Box(Modifier.width(ColDelete), contentAlignment = Alignment.Center) {
            if (saved) {
                Icon(Icons.Filled.Lock, contentDescription = "Saved", tint = Color(0xFFBDBDBD), modifier = Modifier.size(18.dp))
            } else {
                IconButton(onClick = onRemove, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${box.boxNo}", tint = DangerRed)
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
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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
