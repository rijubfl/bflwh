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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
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

/** Width from which Container No, PO No and Entry Date share one row (tablets, desktop windows). */
private val WideLayout = 600.dp

/**
 * Robo > Offloading Boxes: boxes unloaded from an inbound container.
 * Scan the Container No (its PO comes from USA..USAORGFILE), then scan the boxes; duplicates are refused.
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

    var confirmSave by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var boxToRemove by remember { mutableStateOf<ScannedBox?>(null) }

    fun focusNext() {
        runCatching {
            when {
                !vm.containerReady -> containerFocus.requestFocus()
                vm.poEditable && vm.poNo.isBlank() && vm.boxes.isEmpty() -> poFocus.requestFocus()
                vm.poOptions.isNotEmpty() && vm.poNo.isBlank() -> Unit // waiting for the PO pick
                else -> boxFocus.requestFocus()
            }
        }
    }

    // Page load: Entry Date = today (unless a scan session is running), focus where scanning continues.
    LaunchedEffect(Unit) {
        vm.onPageLoad()
        focusNext()
    }
    // Container looked up: on to PO (not linked) or Box No.
    LaunchedEffect(vm.containerStatus) {
        if (vm.containerReady) focusNext()
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(16.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val container = @Composable { modifier: Modifier ->
                SoftKeyboardGate(keyboardEnabled = keyboardEnabled) {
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
            }
            val po = @Composable { modifier: Modifier ->
                PoField(
                    value = vm.poNo,
                    options = vm.poOptions,
                    editable = vm.poEditable && !vm.containerLocked,
                    onValueChange = vm::onPoChange,
                    onPick = {
                        vm.onPoPick(it)
                        runCatching { boxFocus.requestFocus() }
                    },
                    onDone = { runCatching { boxFocus.requestFocus() } },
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    container(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        po(Modifier.weight(1.25f))
                        date(Modifier.weight(1f))
                    }
                }
            }
        }

        // Box No: scanner / PDA scanner / typing. Enter (sent by scanners) adds it to the grid.
        SoftKeyboardGate(keyboardEnabled = keyboardEnabled) {
            ScanField(
                label = "Box No *",
                value = vm.boxNo,
                onValueChange = vm::onBoxChange,
                onScan = {
                    vm.addBox()
                    runCatching { boxFocus.requestFocus() }
                },
                icon = Icons.Filled.Inventory2,
                enabled = vm.containerReady,
                supporting = if (!vm.containerReady) "Scan the Container No first" else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(boxFocus)
            )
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
                        vm.clear(); runCatching { containerFocus.requestFocus() }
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

    if (confirmSave) {
        BflDialog(
            title = "Save Offloading",
            message = buildString {
                append("Container: ${vm.containerNo}\n")
                if (vm.poNo.isNotBlank()) append("PO: ${vm.poNo}\n")
                append("Boxes: ${vm.boxes.size}\n\nAre you sure to save?")
            },
            kind = DialogKind.Question,
            confirmText = "Save",
            dismissText = "Cancel",
            onConfirm = {
                confirmSave = false
                vm.save(onSaved = { runCatching { containerFocus.requestFocus() } })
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
                runCatching { containerFocus.requestFocus() }
            },
            onDismiss = { confirmClear = false }
        )
    }

    boxToRemove?.let { box ->
        BflDialog(
            title = "Remove Box",
            message = "Remove box ${box.boxNo} from the list?",
            kind = DialogKind.Danger,
            confirmText = "Remove",
            dismissText = "Cancel",
            onConfirm = {
                vm.removeBox(box)
                boxToRemove = null
                runCatching { boxFocus.requestFocus() }
            },
            onDismiss = { boxToRemove = null }
        )
    }

    // Same as the other Robo pages: red toast with the alert tone / vibration for warnings, green for success.
    MessageToast(message = vm.error, onDismiss = { vm.error = null })
    if (vm.error == null) MessageToast(message = vm.message, onDismiss = { vm.message = null }, color = ToastGreen, alert = false)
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
 * PO No: filled from the container. A container with several POs shows them in a dropdown;
 * a container not found (or without PO) lets the user type it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PoField(
    value: String,
    options: List<String>,
    editable: Boolean,
    onValueChange: (String) -> Unit,
    onPick: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) {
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
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        TextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text("PO No") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null) },
            placeholder = { Text("Select PO", color = SubText) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            singleLine = true,
            shape = FieldShape,
            colors = fieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Color.White
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, color = Color.Black) },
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
 * Scanned boxes grid (same card look as the other Robo grids): header with the total count,
 * column titles, newest box on top and highlighted, remove button per row.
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GridHeaderBg)
                    .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
            ) {
                Text(
                    "Scanned Boxes",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier.weight(1f)
                )
                // Total scanned box count.
                Surface(shape = RoundedCornerShape(50), color = BflYellow) {
                    Text(
                        "Total: ${boxes.size}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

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
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                HeaderCell("#", Modifier.width(40.dp))
                HeaderCell("Box No", Modifier.weight(1f))
                HeaderCell("Time", Modifier.width(72.dp))
                Spacer(Modifier.width(40.dp))
            }
            HorizontalDivider(color = GridHeaderBg)

            val rows = remember(boxes) { boxes.withIndex().reversed() }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(rows, key = { it.value.boxNo.uppercase() }) { (index, box) ->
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
            .padding(start = 12.dp, end = 4.dp)
    ) {
        Text("$seq", style = MaterialTheme.typography.bodyMedium, color = SubText, modifier = Modifier.width(40.dp))
        Text(
            box.boxNo,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (latest) FontWeight.Bold else FontWeight.Medium,
            color = Color.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            box.scannedAt.format(TimeFormat),
            style = MaterialTheme.typography.bodySmall,
            color = SubText,
            modifier = Modifier.width(72.dp)
        )
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${box.boxNo}", tint = DangerRed)
            }
        }
    }
}
