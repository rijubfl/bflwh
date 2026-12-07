package com.bfl.bflwh.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bfl.bflwh.data.PairedPrinter
import com.bfl.bflwh.data.PrinterListResult

/** Paired Bluetooth device picker: white, rounded, no outline, caption inside (same look as the login fields). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrinterDropdown(
    label: String,
    result: PrinterListResult,
    selected: PairedPrinter?,
    onOpen: () -> Unit,
    onSelect: (PairedPrinter) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Field background, e.g. the sticker colour on the Slashing page; [contentColor] is used for the text. */
    containerColor: Color = Color.White,
    contentColor: Color = Color.Black,
    /** Caption colour; faded [contentColor] by default. */
    captionColor: Color = contentColor.copy(alpha = 0.75f),
    /** Bold caption and printer name. */
    bold: Boolean = false,
    /** Optional small button shown inside the field, right of the arrow (e.g. a test print button). */
    action: (@Composable () -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    // Close the list if the dropdown gets disabled while it is open.
    if (!enabled && expanded) expanded = false
    val printers = (result as? PrinterListResult.Devices)?.printers.orEmpty()
    val emptyText = when (result) {
        PrinterListResult.NoPermission -> "Bluetooth permission needed"
        PrinterListResult.BluetoothOff -> "Bluetooth is off"
        PrinterListResult.NotSupported -> "Bluetooth not supported"
        is PrinterListResult.Devices -> "No paired printers"
    }

    // The action sits on top of the field (not inside it), so tapping it doesn't open the list.
    Box(modifier) {
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = {
            if (!enabled) return@ExposedDropdownMenuBox
            // Re-read paired devices each time the list opens, so new pairings show up.
            if (it) onOpen()
            expanded = it
        }
    ) {
        TextField(
            value = selected?.name ?: "Select",
            onValueChange = {},
            readOnly = true,
            enabled = enabled, // disabled: greyed out and does not open
            colors = TextFieldDefaults.colors(
                focusedContainerColor = containerColor,
                unfocusedContainerColor = containerColor,
                disabledContainerColor = containerColor,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedTextColor = contentColor,
                unfocusedTextColor = contentColor,
                focusedLabelColor = contentColor,
                unfocusedLabelColor = captionColor,
                focusedTrailingIconColor = contentColor,
                unfocusedTrailingIconColor = contentColor
            ),
            label = {
                // One line, so side-by-side pickers stay the same height.
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (bold) FontWeight.Bold else null)
            },
            trailingIcon = {
                if (action == null) {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                } else {
                    // Leaves room on the right for the action drawn over the field.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                        Spacer(Modifier.width(ACTION_SPACE))
                    }
                }
            },
            singleLine = true,
            textStyle = if (bold) LocalTextStyle.current.copy(fontWeight = FontWeight.Bold) else LocalTextStyle.current,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Color.White
        ) {
            if (printers.isEmpty()) {
                DropdownMenuItem(
                    text = { Text(emptyText) },
                    onClick = { expanded = false },
                    enabled = false
                )
            }
            printers.forEach { device ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(device.name, color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                device.address,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.Black.copy(alpha = 0.5f)
                            )
                        }
                    },
                    leadingIcon = { Icon(Icons.Filled.Print, contentDescription = null, tint = Color.Black) },
                    trailingIcon = if (device.address == selected?.address) {
                        { Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.Black) }
                    } else null,
                    onClick = {
                        onSelect(device)
                        expanded = false
                    }
                )
            }
        }
    }
    if (action != null) {
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp)
        ) { action() }
    }
    }
}

/** Width kept free at the right of the field for the action button (40 dp button + margin). */
private val ACTION_SPACE = 44.dp
