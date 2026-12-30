package com.bfl.bflwh.ui.robo

import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.bfl.bflwh.data.SettingsStore
import com.bfl.bflwh.data.RoboRepository
import com.bfl.bflwh.ui.common.MessageToast
import com.bfl.bflwh.ui.common.PrimaryActionButton
import com.bfl.bflwh.ui.common.SecondaryActionButton
import com.bfl.bflwh.ui.common.SoftKeyboardGate
import com.bfl.bflwh.ui.common.ToastGreen
import com.bfl.bflwh.ui.theme.BflYellow

private val FieldShape = RoundedCornerShape(12.dp)


/** Chute statuses for the Status dropdown. */
private val STATUSES = listOf("Normal", "Disable")

/**
 * Robo > Chute Configuration: Chute ID (scan), Shop, Status and Tote ID.
 * Chute ID is the first scan. Saving is not connected yet.
 */
@Composable
fun ChuteConfigurationContent(
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    val keyboardEnabled = remember { SettingsStore(context).isKeyboardEnabled }
    val chuteFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    var chuteId by rememberSaveable { mutableStateOf("") }
    /** Chute ID entered (scan / Enter / scan button): unlocks Shop > Change. */
    var chuteScanned by rememberSaveable { mutableStateOf(false) }
    var shop by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }
    var toteId by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var shops by remember { mutableStateOf<List<String>>(emptyList()) }
    var shopsLoading by remember { mutableStateOf(false) }
    var showShopPicker by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    var chuteChecking by remember { mutableStateOf(false) }

    /** Validates the Chute ID in ROBOTICS.dbo.ChuteIdMaster; Status 0 -> Normal, else Disable. */
    fun onChuteScanned() {
        if (chuteChecking) return
        chuteId = chuteId.trim()
        chuteScanned = false
        if (chuteId.isEmpty()) {
            error = "Please enter Chute ID"
            return
        }
        val scanned = chuteId
        chuteChecking = true
        scope.launch {
            try {
                val details = RoboRepository.chuteDetails(scanned)
                if (chuteId != scanned) return@launch // edited while checking
                if (details == null) {
                    error = "Invalid Chute ID: $scanned"
                    chuteId = ""; status = ""; shop = ""; toteId = ""
                    chuteFocus.requestFocus()
                } else {
                    status = if (details.status == "0") "Normal" else "Disable"
                    // Current configuration from ChuteConfiguration: Shop as "shopid - shopname", Tote ID.
                    shop = details.shopDisplay
                    toteId = details.toteId
                    chuteScanned = true
                    focusManager.clearFocus()
                }
            } catch (e: Exception) {
                error = "Cannot validate Chute ID: ${e.message}"
            } finally {
                chuteChecking = false
            }
        }
    }

    fun clearAll() {
        chuteId = ""; chuteScanned = false; shop = ""; status = ""; toteId = ""
        chuteFocus.requestFocus()
    }

    fun save() {
        val missing = when {
            chuteId.isBlank() -> "Please enter Chute ID"
            shop.isBlank() -> "Please select Shop (Change)"
            status.isBlank() -> "Please select Status"
            toteId.isBlank() -> "Please enter Tote ID"
            else -> null
        }
        error = missing ?: "Save is not connected yet"
    }

    LaunchedEffect(Unit) { chuteFocus.requestFocus() }

    // Shop names from DataSettings on the site's robot connection (TECHNO -> TechnoRobo).
    LaunchedEffect(Unit) {
        shopsLoading = true
        try {
            shops = RoboRepository.shops()
        } catch (e: Exception) {
            error = "Cannot load shops: ${e.message}"
        } finally {
            shopsLoading = false
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(16.dp)
    ) {
        // Chute ID is the first scan. Settings > Keyboard Enable off: scanner input without the keyboard.
        SoftKeyboardGate(keyboardEnabled = keyboardEnabled) {
            TextField(
                value = chuteId,
                onValueChange = {
                    chuteId = it
                    chuteScanned = false
                    status = ""; shop = ""; toteId = ""
                },
                label = { Text("Chute ID") },
                leadingIcon = { Icon(Icons.Filled.QrCode2, contentDescription = null) },
                trailingIcon = {
                    FilledIconButton(
                        onClick = ::onChuteScanned,
                        shape = RoundedCornerShape(8.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = BflYellow,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(36.dp)
                    ) {
                        if (chuteChecking) {
                            CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan", modifier = Modifier.size(20.dp))
                        }
                    }
                },
                singleLine = true,
                // Scanners send Enter after the code.
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onChuteScanned() }),
                shape = FieldShape,
                colors = fieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(chuteFocus)
            )
        }

        // Shop can be changed only after the Chute ID is scanned.
        ShopField(shop = shop, loading = shopsLoading, enabled = chuteScanned, onChange = { showShopPicker = true })
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OptionDropdown(
                label = "Status",
                options = STATUSES,
                selected = status,
                onSelect = { status = it },
                modifier = Modifier.weight(1f)
            )
            // Tote ID is scanned: keyboard follows Settings > Keyboard Enable, as Chute ID.
            Box(Modifier.weight(1f)) {
                SoftKeyboardGate(keyboardEnabled = keyboardEnabled) {
                    InputField(label = "Tote ID", value = toteId, onValueChange = { toteId = it })
                }
            }
        }

        // Two grids sharing the space between the fields and the buttons (columns and data to be defined).
        GridSection(title = "Grid 1", modifier = Modifier.weight(1f))
        GridSection(title = "Grid 2", modifier = Modifier.weight(1f))

        // Clear / Save at the bottom of the page.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryActionButton(
                text = "Clear",
                icon = Icons.Filled.Clear,
                onClick = ::clearAll,
                modifier = Modifier.weight(1f)
            )
            PrimaryActionButton(
                text = "Save",
                icon = Icons.Filled.Save,
                onClick = ::save,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showShopPicker) {
        ShopPickerDialog(
            shops = shops,
            selected = shop,
            loading = shopsLoading,
            onPick = { shop = it; showShopPicker = false },
            onDismiss = { showShopPicker = false }
        )
    }

    // Same as BFLStore: red toast with the alert tone / vibration for warnings, green toast for success.
    MessageToast(message = error, onDismiss = { error = null })
    if (error == null) MessageToast(message = message, onDismiss = { message = null }, color = ToastGreen, alert = false)
}

@Composable
private fun InputField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        shape = FieldShape,
        colors = fieldColors(),
        modifier = modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionDropdown(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        TextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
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
            if (options.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("No ${label.lowercase()} list yet", color = Color.Gray, style = MaterialTheme.typography.bodyMedium) },
                    onClick = { expanded = false },
                    enabled = false
                )
            }
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, color = Color.Black) },
                    trailingIcon = if (option == selected) {
                        { Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.Black) }
                    } else null,
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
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

/** Shop: read-only text box with the current shop and a Change button that opens the shop picker. */
@Composable
private fun ShopField(
    shop: String,
    loading: Boolean,
    enabled: Boolean,
    onChange: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextField(
        value = shop,
        onValueChange = {},
        readOnly = true,
        label = { Text("Shop") },
        placeholder = { if (loading) Text("Loading…") },
        trailingIcon = {
            FilledTonalButton(
                onClick = onChange,
                enabled = enabled,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = BflYellow,
                    contentColor = Color.Black,
                    disabledContainerColor = Color(0xFFE0E0E0),
                    disabledContentColor = Color(0xFF9E9E9E)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .padding(end = 6.dp)
                    .height(36.dp)
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Change")
            }
        },
        singleLine = true,
        shape = FieldShape,
        colors = fieldColors(),
        modifier = modifier.fillMaxWidth()
    )
}

private val PickerText = Color(0xFF212121)
private val PickerSubText = Color(0xFF757575)
private val PickerLine = Color(0xFFEEEEEE)
private val PickerSearchBg = Color(0xFFF5F5F5)

/** Shop picker (same look as BflDialog): search (contains, case ignored), tap a shop to pick it. */
@Composable
internal fun ShopPickerDialog(
    shops: List<String>,
    selected: String,
    loading: Boolean,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Change Shop"
) {
    var query by remember { mutableStateOf("") }
    val matches = remember(query, shops) {
        if (query.isBlank()) shops else shops.filter { it.contains(query.trim(), ignoreCase = true) }
    }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { searchFocus.requestFocus() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 12.dp,
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
        ) {
            Column {
                // Accent strip on top.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(BflYellow)
                )

                // Header: icon, title, count, close.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 10.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .background(BflYellow.copy(alpha = 0.18f), CircleShape)
                    ) {
                        Icon(Icons.Filled.Storefront, contentDescription = null, tint = Color.Black, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PickerText)
                        Text(
                            when {
                                loading -> "Loading shops…"
                                query.isBlank() -> "${shops.size} shops"
                                else -> "${matches.size} of ${shops.size} shops"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = PickerSubText
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = PickerSubText)
                    }
                }

                // Search box.
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search shop", color = PickerSubText) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = PickerSubText) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Cancel, contentDescription = "Clear search", tint = PickerSubText)
                            }
                        }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { matches.singleOrNull()?.let(onPick) }),
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = PickerSearchBg,
                        unfocusedContainerColor = PickerSearchBg,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = Color.Black
                    ),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .focusRequester(searchFocus)
                )

                Spacer(Modifier.height(8.dp))

                // Shop list.
                val note = when {
                    loading -> "Loading…"
                    shops.isEmpty() -> "No shop list"
                    matches.isEmpty() -> "No shop matches \"${query.trim()}\""
                    else -> null
                }
                if (note != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp)
                    ) {
                        if (loading) {
                            CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        } else {
                            Icon(Icons.Filled.SearchOff, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(40.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(note, color = PickerSubText, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(max = 360.dp)
                    ) {
                        items(matches, key = { it }) { option ->
                            ShopRow(name = option, current = option == selected, onClick = { onPick(option) })
                        }
                    }
                }

                HorizontalDivider(color = PickerLine, modifier = Modifier.padding(top = 6.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFBDBDBD)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF424242)),
                    modifier = Modifier
                        .padding(14.dp)
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Cancel", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** One shop in the picker; the current shop is highlighted yellow with a check. */
@Composable
private fun ShopRow(name: String, current: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (current) BflYellow.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .background(if (current) BflYellow else PickerSearchBg, CircleShape)
        ) {
            Icon(Icons.Filled.Store, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
            color = PickerText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (current) {
            Icon(Icons.Filled.CheckCircle, contentDescription = "Current shop", tint = Color.Black, modifier = Modifier.size(22.dp))
        }
    }
}

private val GridHeaderBg = Color(0xFFE0E0E0)

/**
 * Grid card (same look as BFLStore's grids): white rounded card, grey header bar with the title.
 * Placeholder: columns and rows are added when the grid's data is defined.
 */
@Composable
private fun GridSection(title: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GridHeaderBg)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text("No rows", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
