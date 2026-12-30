package com.bfl.bflwh.ui.warehouse

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bfl.bflwh.data.BluetoothPrinters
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
import com.bfl.bflwh.ui.robo.ShopPickerDialog
import com.bfl.bflwh.ui.theme.BflYellow

private val FieldShape = RoundedCornerShape(12.dp)
private val GridHeaderBg = Color(0xFFE0E0E0)
private val ColumnHeaderBg = Color(0xFFF5F5F5)
private val SubText = Color(0xFF757575)
private val DangerRed = Color(0xFFC62828)

private fun TransferBoxStatus.color() = when (this) {
    TransferBoxStatus.PENDING -> Color(0xFFEF6C00)
    TransferBoxStatus.SAVED -> Color(0xFF2E7D32)
    TransferBoxStatus.PRINTED -> Color(0xFF1565C0)
}

/** Width from which the fields share a row and the grid shows one column per value (tablets, desktop windows). */
private val WideLayout = 600.dp

/**
 * Warehouse > Build Box from Transfer: pick the shop, scan its transfers (one box each), Save, Print the box stickers.
 * After every scan the focus is back on Transfer Number.
 */
@Composable
fun BoxFromTransferContent(contentPadding: PaddingValues, vm: BoxFromTransferViewModel = viewModel()) {
    val context = LocalContext.current
    val keyboardEnabled = remember { SettingsStore(context).isKeyboardEnabled }
    val transferFocus = remember { FocusRequester() }
    fun focusTransfer() = runCatching { transferFocus.requestFocus() }

    var showShops by rememberSaveable { mutableStateOf(false) }
    var confirmSave by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var toRemove by remember { mutableStateOf<TransferBoxRow?>(null) }
    var printRequest by remember { mutableStateOf<List<TransferBoxRow>?>(null) }

    LaunchedEffect(Unit) {
        vm.loadShops()
        if (vm.shop != null) focusTransfer()
    }
    // Shop picked, or Save / Print finished: ready for the next scan.
    LaunchedEffect(vm.shop, vm.busy) { if (vm.shop != null && !vm.busy) focusTransfer() }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val shop = @Composable { modifier: Modifier ->
                ShopField(vm.shop?.name.orEmpty(), vm.shopsLoading, modifier) {
                    vm.loadShops()
                    showShops = true
                }
            }
            val transfer = @Composable { modifier: Modifier ->
                SoftKeyboardGate(keyboardEnabled = keyboardEnabled) {
                    TransferField(
                        value = vm.transferNo,
                        onValueChange = vm::onTransferChange,
                        onScan = {
                            vm.addTransfer()
                            focusTransfer()
                        },
                        enabled = vm.shop != null,
                        checking = vm.checking > 0,
                        modifier = modifier.focusRequester(transferFocus)
                    )
                }
            }
            val box = @Composable { modifier: Modifier ->
                TextField(
                    value = vm.lastBoxNo,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Generated Box Number") },
                    placeholder = { Text("Assigned on Save", color = SubText) },
                    leadingIcon = { Icon(Icons.Filled.Inventory2, contentDescription = null) },
                    singleLine = true,
                    shape = FieldShape,
                    colors = fieldColors(),
                    modifier = modifier
                )
            }
            if (maxWidth >= WideLayout) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    shop(Modifier.weight(1f))
                    // The gate is not a layout: the weight has to be on a direct child of the row.
                    Box(Modifier.weight(1f)) { transfer(Modifier.fillMaxWidth()) }
                    box(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shop(Modifier.fillMaxWidth())
                    transfer(Modifier.fillMaxWidth())
                    box(Modifier.fillMaxWidth())
                }
            }
        }

        TransferGrid(
            rows = vm.rows,
            busy = vm.busy,
            onRemove = { toRemove = it },
            onPrint = { printRequest = listOf(it) },
            modifier = Modifier.weight(1f)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryActionButton(
                text = "Clear",
                icon = Icons.Filled.Clear,
                onClick = {
                    if (vm.pendingCount > 0) confirmClear = true else {
                        vm.clear()
                        focusTransfer()
                    }
                },
                enabled = !vm.busy,
                modifier = Modifier.weight(1f)
            )
            PrimaryActionButton(
                text = "Save",
                icon = Icons.Filled.Save,
                onClick = { confirmSave = true },
                enabled = vm.pendingCount > 0 && vm.checking == 0 && !vm.printing,
                loading = vm.saving,
                modifier = Modifier.weight(1f)
            )
            PrimaryActionButton(
                text = "Print",
                icon = Icons.Filled.Print,
                onClick = { printRequest = vm.toPrint },
                enabled = vm.toPrint.isNotEmpty() && !vm.saving,
                loading = vm.printing,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showShops) {
        ShopPickerDialog(
            shops = vm.shops.map { it.name },
            selected = vm.shop?.name.orEmpty(),
            loading = vm.shopsLoading,
            title = "Select Shop",
            onPick = {
                vm.onShopPick(it)
                showShops = false
                focusTransfer()
            },
            onDismiss = { showShops = false }
        )
    }

    if (confirmSave) {
        val count = vm.pendingCount
        BflDialog(
            title = "Save Boxes",
            message = "$count transfer${if (count == 1) "" else "s"} = $count box${if (count == 1) "" else "es"}, one box per transfer.\n\nAre you sure to save?",
            kind = DialogKind.Question,
            confirmText = "Save",
            dismissText = "Cancel",
            onConfirm = {
                confirmSave = false
                vm.save()
            },
            onDismiss = {
                confirmSave = false
                focusTransfer()
            }
        )
    }

    if (confirmClear) {
        BflDialog(
            title = "Clear",
            message = "${vm.pendingCount} transfers are not saved and will be removed.\nClear anyway?",
            kind = DialogKind.Danger,
            confirmText = "Clear",
            dismissText = "Cancel",
            onConfirm = {
                confirmClear = false
                vm.clear()
                focusTransfer()
            },
            onDismiss = {
                confirmClear = false
                focusTransfer()
            }
        )
    }

    toRemove?.let { row ->
        BflDialog(
            title = "Remove Transfer",
            message = "Remove transfer ${row.transferNo}? It is not saved yet.",
            kind = DialogKind.Danger,
            confirmText = "Remove",
            dismissText = "Cancel",
            onConfirm = {
                vm.remove(row)
                toRemove = null
                focusTransfer()
            },
            onDismiss = {
                toRemove = null
                focusTransfer()
            }
        )
    }

    printRequest?.let { boxes ->
        PrintDialog(
            boxes = boxes,
            onPrint = { printer ->
                printRequest = null
                vm.print(context, printer, boxes)
            },
            onDismiss = {
                printRequest = null
                focusTransfer()
            }
        )
    }

    MessageToast(message = vm.error, onDismiss = { vm.error = null })
    if (vm.error == null) MessageToast(message = vm.message, onDismiss = { vm.message = null }, color = ToastGreen, alert = false)
}

/** Shop dropdown field; the list has a search because a warehouse can have about 200 shops. */
@Composable
private fun ShopField(value: String, loading: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    Box(modifier) {
        TextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text("Shop Name *") },
            placeholder = { Text("Select", color = SubText) },
            leadingIcon = { Icon(Icons.Filled.Storefront, contentDescription = null) },
            trailingIcon = {
                if (loading) CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            },
            singleLine = true,
            shape = FieldShape,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        // Tapping anywhere on the field opens the list (a text field keeps taps for itself).
        Box(
            Modifier
                .matchParentSize()
                .clickable(onClickLabel = "Select shop", onClick = onOpen)
        )
    }
}

/** Transfer Number: scanner (sends Enter), or typing + Enter / scan button. Stays usable while a scan is checked. */
@Composable
private fun TransferField(
    value: String,
    onValueChange: (String) -> Unit,
    onScan: () -> Unit,
    enabled: Boolean,
    checking: Boolean,
    modifier: Modifier
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("Transfer Number *") },
        placeholder = { if (!enabled) Text("Select a shop first", color = SubText) },
        leadingIcon = { Icon(Icons.Filled.QrCode2, contentDescription = null) },
        trailingIcon = {
            FilledIconButton(
                onClick = onScan,
                enabled = enabled,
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
                if (checking) CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Filled.QrCodeScanner, contentDescription = "Add transfer", modifier = Modifier.size(20.dp))
            }
        },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Characters),
        keyboardActions = KeyboardActions(onDone = { onScan() }),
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

/** Scanned transfers, newest on top. Wide: one column per value. PDA: two lines per row, same values. */
@Composable
private fun TransferGrid(
    rows: List<TransferBoxRow>,
    busy: Boolean,
    onRemove: (TransferBoxRow) -> Unit,
    onPrint: (TransferBoxRow) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(rows.size) { if (rows.isNotEmpty()) listState.scrollToItem(0) }

    Surface(shape = RoundedCornerShape(12.dp), color = Color.White, shadowElevation = 1.dp, modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints {
            val wide = maxWidth >= WideLayout
            Column {
                Text(
                    if (rows.isEmpty()) "Scanned Transfers" else "Scanned Transfers (${rows.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GridHeaderBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
                if (rows.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(Icons.Filled.Inventory2, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(6.dp))
                        Text("No transfers scanned", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
                    }
                    return@Column
                }
                GridRow(background = ColumnHeaderBg) {
                    if (wide) {
                        HeaderCell("Shop Name", Modifier.weight(1.3f))
                        HeaderCell("Transfer Number", Modifier.weight(1.1f))
                        HeaderCell("Box Number", Modifier.weight(1f))
                        HeaderCell("Total Items", Modifier.weight(0.7f))
                        HeaderCell("Total Quantity", Modifier.weight(0.8f))
                        HeaderCell("Status", Modifier.width(80.dp))
                    } else {
                        HeaderCell("Transfer / Shop", Modifier.weight(1.2f))
                        HeaderCell("Box / Qty", Modifier.weight(1f))
                        HeaderCell("Status", Modifier.width(72.dp))
                    }
                    HeaderCell("Action", Modifier.width(48.dp))
                }
                HorizontalDivider(color = GridHeaderBg)

                val newestFirst = remember(rows) { rows.asReversed() }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(newestFirst, key = { it.transferNo }) { row ->
                        GridRow(background = if (row === newestFirst.first()) BflYellow.copy(alpha = 0.22f) else Color.White) {
                            val t = row.transfer
                            val boxNo = row.boxNo ?: "-"
                            if (wide) {
                                Cell(t.shop.name, Modifier.weight(1.3f))
                                Cell(t.transferNo, Modifier.weight(1.1f), bold = true)
                                Cell(boxNo, Modifier.weight(1f), bold = true)
                                Cell("${t.items}", Modifier.weight(0.7f))
                                Cell("${t.quantity}", Modifier.weight(0.8f))
                                Box(Modifier.width(80.dp)) { StatusChip(row.status) }
                            } else {
                                Column(Modifier.weight(1.2f)) {
                                    Cell(t.transferNo, bold = true)
                                    SubCell(t.shop.name)
                                }
                                Column(Modifier.weight(1f)) {
                                    Cell(boxNo, bold = true)
                                    SubCell("${t.items} items, ${t.quantity} qty")
                                }
                                Box(Modifier.width(72.dp)) { StatusChip(row.status) }
                            }
                            // Pending: remove. Saved: print, or print again (same Box No).
                            IconButton(
                                onClick = { if (row.pending) onRemove(row) else onPrint(row) },
                                enabled = !busy,
                                modifier = Modifier.size(48.dp)
                            ) {
                                if (row.pending) Icon(Icons.Outlined.DeleteOutline, "Remove ${t.transferNo}", tint = DangerRed)
                                else Icon(Icons.Filled.Print, "Print box $boxNo", tint = Color.Black)
                            }
                        }
                        HorizontalDivider(color = ColumnHeaderBg)
                    }
                }
            }
        }
    }
}

@Composable
private fun GridRow(background: Color, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    modifier = Modifier
        .fillMaxWidth()
        .background(background)
        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    content = content
)

@Composable
private fun HeaderCell(text: String, modifier: Modifier) = Text(
    text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = SubText, maxLines = 1,
    overflow = TextOverflow.Ellipsis, modifier = modifier
)

@Composable
private fun Cell(text: String, modifier: Modifier = Modifier, bold: Boolean = false) = Text(
    text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier
)

@Composable
private fun SubCell(text: String) = Text(
    text, style = MaterialTheme.typography.labelSmall, color = SubText, maxLines = 1, overflow = TextOverflow.Ellipsis
)

@Composable
private fun StatusChip(status: TransferBoxStatus) {
    val color = status.color()
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.12f)) {
        Text(
            status.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color,
            maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/** Bluetooth printer pick (remembered, shared with Supplier Boxes) for the stickers of [boxes]. */
@Composable
private fun PrintDialog(boxes: List<TransferBoxRow>, onPrint: (PairedPrinter) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    var printers by remember { mutableStateOf(BluetoothPrinters.paired(context)) }
    fun remembered() =
        (printers as? PrinterListResult.Devices)?.printers?.firstOrNull { it.address == settings.printerAddress }
    var selected by remember { mutableStateOf(remembered()) }
    var problem by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        printers = BluetoothPrinters.paired(context)
        if (selected == null) selected = remembered()
    }
    // Android 12+: Bluetooth printers need the "Nearby devices" permission.
    fun askPermission() {
        if (printers == PrinterListResult.NoPermission) BluetoothPrinters.requiredPermission?.let(permission::launch)
    }
    LaunchedEffect(Unit) { askPermission() }

    val reprint = boxes.all { it.status == TransferBoxStatus.PRINTED }
    BflDialog(
        title = if (reprint) "Reprint Box Sticker" else "Print Box Sticker",
        message = boxes.singleOrNull()?.let { "Box ${it.boxNo}\nTransfer ${it.transferNo}" }
            ?: "${boxes.size} box stickers, one per box",
        kind = DialogKind.Question,
        icon = Icons.Filled.Print,
        confirmText = "Print",
        dismissText = "Cancel",
        onConfirm = {
            val printer = selected
            if (printer == null) problem = "Please select a printer" else {
                settings.printerAddress = printer.address
                onPrint(printer)
            }
        },
        onDismiss = onDismiss
    ) {
        PrinterDropdown(
            label = "Printer",
            result = printers,
            selected = selected,
            onOpen = {
                printers = BluetoothPrinters.paired(context)
                askPermission()
            },
            onSelect = {
                selected = it
                problem = null
            },
            containerColor = Color(0xFFF5F5F5),
            modifier = Modifier.fillMaxWidth()
        )
        problem?.let { Text(it, color = DangerRed, style = MaterialTheme.typography.bodySmall) }
    }
}
