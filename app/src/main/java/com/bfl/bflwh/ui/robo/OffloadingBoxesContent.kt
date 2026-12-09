package com.bfl.bflwh.ui.robo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.DeleteOutline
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
import com.bfl.bflwh.data.OffloadingRepository.BoxType
import com.bfl.bflwh.data.OffloadingRepository.ScannedBox
import com.bfl.bflwh.data.SettingsStore
import com.bfl.bflwh.ui.common.BflDialog
import com.bfl.bflwh.ui.common.DialogKind
import com.bfl.bflwh.ui.common.MessageToast
import com.bfl.bflwh.ui.common.PrimaryActionButton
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
private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm:ss")

/** Box type colours: green = Normal, orange = Excess. */
private val NormalGreen = Color(0xFF2E7D32)
private val ExcessOrange = Color(0xFFEF6C00)
private fun BoxType.color() = if (this == BoxType.EXCESS) ExcessOrange else NormalGreen

/** Width from which Container No, PO No and Entry Date share one row (tablets, desktop windows). */
private val WideLayout = 600.dp

/**
 * Robo > Offloading Boxes: boxes unloaded from an inbound container.
 * Container No (scan or type) loads its POs and boxes from USA..USAOrgFile; with several POs one must be picked.
 * Each box scan is checked against the selected PO: Normal, or Excess after the user confirms (optional reason).
 * Save writes the container, PO, entry date and boxes as one transaction.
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
    val boxFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    var confirmSave by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var boxToRemove by remember { mutableStateOf<ScannedBox?>(null) }

    fun focusBox() = runCatching { boxFocus.requestFocus() }
    fun focusContainer() = runCatching { containerFocus.requestFocus() }

    fun focusNext() {
        runCatching {
            when {
                !vm.containerReady -> containerFocus.requestFocus()
                vm.poSelectionNeeded -> Unit // waiting for the PO pick
                vm.poEditable && vm.poNo.isBlank() && vm.boxes.isEmpty() -> poFocus.requestFocus()
                else -> boxFocus.requestFocus()
            }
        }
    }

    // Page load: Entry Date = today (unless a scan session is running), focus where scanning continues.
    LaunchedEffect(Unit) {
        vm.onPageLoad()
        focusNext()
    }
    // Container looked up: on to PO (pick / type) or Box No.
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp)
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
                        vm.containerLocked -> "Clear to change the container"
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
                        focusBox()
                    },
                    onDone = { focusBox() },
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    container(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        po(Modifier.weight(1.25f))
                        date(Modifier.weight(1f))
                    }
                }
            }
        }

        // Box No: scanner / PDA scanner / typing. Enter (sent by scanners) adds it to the grid.
        // Kept enabled while a PO must be picked, so a scan then shows "Please select a PO Number." instead of being lost.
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
                enabled = vm.containerReady,
                supporting = when {
                    !vm.containerReady -> "Scan the Container No first"
                    vm.poSelectionNeeded -> "Select a PO Number first"
                    else -> null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(boxFocus)
            )
        }

        // Summary: total / normal / excess.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("Total", vm.boxes.size, Color.Black, BflYellow.copy(alpha = 0.35f), Modifier.weight(1f))
            StatTile("Matched", vm.normalCount, NormalGreen, NormalGreen.copy(alpha = 0.10f), Modifier.weight(1f))
            StatTile("Excess", vm.excessCount, ExcessOrange, ExcessOrange.copy(alpha = 0.12f), Modifier.weight(1f))
        }

        BoxGrid(
            boxes = vm.boxes,
            onRemove = { boxToRemove = it },
            modifier = Modifier.weight(1f)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryActionButton(
                text = "Clear",
                icon = Icons.Filled.Clear,
                onClick = {
                    if (vm.hasData) confirmClear = true else {
                        vm.clear(); focusContainer()
                    }
                },
                enabled = !vm.saving,
                modifier = Modifier.weight(1f)
            )
            PrimaryActionButton(
                text = "Save",
                icon = Icons.Filled.Save,
                onClick = {
                    val problem = vm.saveProblem()
                    if (problem != null) vm.error = problem else confirmSave = true
                },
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
            title = "Save Supplier Boxes",
            message = buildString {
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
                vm.save(onSaved = { focusContainer() })
            },
            onDismiss = { confirmSave = false }
        )
    }

    if (confirmClear) {
        BflDialog(
            title = "Clear",
            message = if (vm.boxes.isEmpty()) "Clear the entered data?"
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

    // Delete a wrongly scanned box (only from this unsaved session).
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

    // Same as the other Robo pages: red toast with the alert tone / vibration for warnings, green for success.
    MessageToast(message = vm.error, onDismiss = { vm.error = null })
    if (vm.error == null) MessageToast(message = vm.message, onDismiss = { vm.message = null }, color = ToastGreen, alert = false)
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
 * Scanned boxes grid (same card look as the other Robo grids): #, Box No (+ scan time), Box Type, Action.
 * Newest box on top and highlighted.
 */
@Composable
private fun BoxGrid(
    boxes: List<ScannedBox>,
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
                "Scanned Boxes",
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ColumnHeaderBg)
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            ) {
                HeaderCell("#", Modifier.width(36.dp))
                HeaderCell("Box No", Modifier.weight(1f))
                HeaderCell("Box Type", Modifier.width(76.dp))
                HeaderCell("Action", Modifier.width(48.dp))
            }
            HorizontalDivider(color = GridHeaderBg)

            val rows = remember(boxes) { boxes.withIndex().reversed() }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(rows, key = { "${it.value.boxNo}|${it.value.scannedAt}" }) { (index, box) ->
                    BoxRow(
                        seq = index + 1,
                        box = box,
                        latest = index == boxes.lastIndex,
                        shaded = index % 2 == 1,
                        onRemove = { onRemove(box) }
                    )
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
        modifier = modifier
    )
}

@Composable
private fun BoxRow(seq: Int, box: ScannedBox, latest: Boolean, shaded: Boolean, onRemove: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                when {
                    latest -> BflYellow.copy(alpha = 0.22f)
                    shaded -> Color(0xFFFAFAFA)
                    else -> Color.White
                }
            )
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
    ) {
        Text("$seq", style = MaterialTheme.typography.bodyMedium, color = SubText, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Text(
                box.boxNo,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (latest) FontWeight.Bold else FontWeight.Medium,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                box.scannedAt.format(TimeFormat) + if (box.excessReason.isNotBlank()) "  •  ${box.excessReason}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = SubText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(Modifier.width(76.dp)) { TypeChip(box.type) }
        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${box.boxNo}", tint = DangerRed)
            }
        }
    }
}

/** Box Type indicator: green dot + Normal, orange dot + Excess. */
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
