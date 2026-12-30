package com.bfl.bflwh.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AllInbox
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bfl.bflwh.data.BoxFromTransferRepository
import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.ui.profile.ProfileContent
import com.bfl.bflwh.ui.robo.ChuteConfigurationContent
import com.bfl.bflwh.ui.robo.OffloadingBoxesContent
import com.bfl.bflwh.ui.robo.SupplierBoxesMultipleContent
import com.bfl.bflwh.ui.settings.SettingsContent
import com.bfl.bflwh.ui.theme.BflWhTheme
import com.bfl.bflwh.ui.theme.BflYellow
import com.bfl.bflwh.ui.warehouse.BoxFromTransferContent
import kotlinx.coroutines.launch

/** Menu ids that open a page inside Home; all others show "coming soon". */
object MenuIds {
    const val PROFILE = "profile"
    const val SETTINGS = "settings"

    // Robo
    const val ROBO_CHUTE_CONFIG = "robo_chute_config"
    const val ROBO_CHECK_IN_OUT = "robo_check_in_out"
    const val ROBO_AUTO_BUILDING = "robo_auto_building"
    const val ROBO_OFFLOADING_BOXES = "robo_offloading_boxes"
    const val ROBO_SUPPLIER_BOXES_MULTIPLE = "robo_supplier_boxes_multiple"

    // Warehouse
    const val WH_BOX_FROM_TRANSFER = "wh_box_from_transfer"

    val withScreens = setOf(
        PROFILE, SETTINGS, ROBO_CHUTE_CONFIG, ROBO_OFFLOADING_BOXES, ROBO_SUPPLIER_BOXES_MULTIPLE, WH_BOX_FROM_TRANSFER
    )
}

/**
 * [accessId]: PdaMenuAccess / PdaMenuMaster MenuId the user must have (role-based security, as the old app's
 * nav_* ids); the menu is hidden without it. null = shown to every user.
 */
private data class MenuItem(val id: String, val title: String, val icon: ImageVector, val accessId: String? = null)

private data class MenuSection(val title: String, val items: List<MenuItem>)

private val homeItem = MenuItem("home", "Home", Icons.Filled.Home)

/**
 * Test release: only these menus can be opened; the others are shown greyed out (Profile / Settings always work).
 * null = every menu. Set back to null for the full release.
 */
private val RELEASE_MENUS: Set<String>? = null

private fun isMenuEnabled(id: String) = RELEASE_MENUS == null || id in RELEASE_MENUS

/** Home menus, grouped in sections (main menu = section, sub menus = its items). */
private val menuSections = listOf(
    MenuSection(
        "Robo",
        listOf(
            MenuItem(MenuIds.ROBO_CHUTE_CONFIG, "Chute Configuration", Icons.Filled.ViewColumn),
            MenuItem(MenuIds.ROBO_CHECK_IN_OUT, "Check IN / OUT", Icons.Filled.SwapHoriz),
            MenuItem(MenuIds.ROBO_AUTO_BUILDING, "Auto Building", Icons.Filled.AutoMode),
            MenuItem(MenuIds.ROBO_OFFLOADING_BOXES, "Offloading - Supplier Boxes", Icons.Filled.Unarchive, accessId = "nav_offloading_boxes"),
            MenuItem(MenuIds.ROBO_SUPPLIER_BOXES_MULTIPLE, "Supplier Boxes Multiple", Icons.Filled.AllInbox, accessId = "nav_supplier_boxes_multiple")
        )
    ),
    MenuSection(
        "Warehouse",
        listOf(
            MenuItem(MenuIds.WH_BOX_FROM_TRANSFER, "Build Box from Transfer", Icons.Filled.Inventory2, accessId = BoxFromTransferRepository.MENU_ID)
        )
    )
)

/** The user may see [item]: no access id, or the id is in the user's PdaMenuAccess menus (read at login). */
private fun isMenuAllowed(item: MenuItem, activeMenus: Set<String>) =
    item.accessId == null || activeMenus.any { it.equals(item.accessId, ignoreCase = true) }

/** Menu sections with only the menus the user may see; sections left empty are dropped. */
private fun visibleMenuSections(activeMenus: Set<String>) = menuSections
    .map { section -> section.copy(items = section.items.filter { isMenuAllowed(it, activeMenus) }) }
    .filter { it.items.isNotEmpty() }

private val settingsItem = MenuItem(MenuIds.SETTINGS, "Settings", Icons.Filled.Settings)

private val profileItem = MenuItem(MenuIds.PROFILE, "Profile", Icons.Filled.Person)

private val allMenuItems = listOf(homeItem) + menuSections.flatMap { it.items } + settingsItem + profileItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    displayName: String,
    onLogout: () -> Unit
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedId by rememberSaveable { mutableStateOf(homeItem.id) }
    var showLogoutDialog by rememberSaveable { mutableStateOf(false) }
    val selectedTitle = allMenuItems.firstOrNull { it.id == selectedId }?.title ?: homeItem.title
    // Role-based menus: the user's PdaMenuAccess ids from login.
    val activeMenus = DbSession.control.activeMenus
    val sections = remember(activeMenus) { visibleMenuSections(activeMenus) }

    // Back from a menu page returns to Home instead of leaving the app.
    BackHandler(enabled = selectedId != homeItem.id) { selectedId = homeItem.id }

    val onMenuClick: (MenuItem) -> Unit = click@{ item ->
        if (item.id != homeItem.id && item.id != settingsItem.id && item.id != profileItem.id && !isMenuEnabled(item.id)) return@click
        if (!isMenuAllowed(item, activeMenus)) return@click
        if (item.id == homeItem.id || item.id in MenuIds.withScreens) selectedId = item.id
        scope.launch {
            drawerState.close()
            if (item.id != homeItem.id && item.id !in MenuIds.withScreens) {
                snackbarHostState.showSnackbar("${item.title} coming soon")
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AppDrawer(
                displayName = displayName,
                sections = sections,
                selectedId = selectedId,
                onItemClick = onMenuClick,
                onLogoutClick = {
                    scope.launch { drawerState.close() }
                    showLogoutDialog = true
                }
            )
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(selectedTitle, fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = BflYellow,
                        titleContentColor = Color.Black,
                        navigationIconContentColor = Color.Black
                    )
                )
            },
            bottomBar = {
                BottomBar(
                    selectedId = selectedId,
                    onItemClick = onMenuClick,
                    onLogoutClick = { showLogoutDialog = true }
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) { padding ->
            when (selectedId) {
                MenuIds.PROFILE -> ProfileContent(displayName = displayName, contentPadding = padding)
                MenuIds.SETTINGS -> SettingsContent(contentPadding = padding)
                MenuIds.ROBO_CHUTE_CONFIG -> ChuteConfigurationContent(contentPadding = padding)
                MenuIds.ROBO_OFFLOADING_BOXES -> OffloadingBoxesContent(contentPadding = padding)
                MenuIds.ROBO_SUPPLIER_BOXES_MULTIPLE -> SupplierBoxesMultipleContent(contentPadding = padding)
                MenuIds.WH_BOX_FROM_TRANSFER -> BoxFromTransferContent(contentPadding = padding)
                else -> HomeContent(
                    sections = sections,
                    onItemClick = onMenuClick,
                    contentPadding = padding
                )
            }
        }
    }

    if (showLogoutDialog) {
        com.bfl.bflwh.ui.common.BflDialog(
            title = "Logout",
            message = "Are you sure you want to logout?",
            kind = com.bfl.bflwh.ui.common.DialogKind.Danger,
            icon = androidx.compose.material.icons.Icons.AutoMirrored.Filled.Logout,
            confirmText = "Logout",
            dismissText = "Cancel",
            onConfirm = {
                showLogoutDialog = false
                onLogout()
            },
            onDismiss = { showLogoutDialog = false }
        )
    }
}

@Composable
private fun AppDrawer(
    displayName: String,
    sections: List<MenuSection>,
    selectedId: String,
    onItemClick: (MenuItem) -> Unit,
    onLogoutClick: () -> Unit
) {
    ModalDrawerSheet(drawerShape = RoundedCornerShape(topEnd = 0.dp, bottomEnd = 0.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            DrawerHeader(displayName)

            DrawerItem(homeItem, selected = selectedId == homeItem.id, onClick = { onItemClick(homeItem) })

            sections.forEach { section ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionLabel(section.title)
                section.items.forEach { item ->
                    DrawerItem(item, selected = selectedId == item.id, onClick = { onItemClick(item) })
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionLabel("Account")
            DrawerItem(settingsItem, selected = selectedId == settingsItem.id, onClick = { onItemClick(settingsItem) })
            NavigationDrawerItem(
                label = { Text("Logout") },
                icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                selected = false,
                onClick = onLogoutClick,
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DrawerHeader(displayName: String) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull()
            .orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BflYellow)
            .statusBarsPadding()
            .padding(20.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Warehouse,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "BFL Warehouse",
            style = MaterialTheme.typography.titleMedium,
            color = Color.Black
        )
        Text(
            "$displayName  •  v$version",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Black.copy(alpha = 0.7f)
        )
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SectionLabel(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp)
    )
}

@Composable
private fun DrawerItem(item: MenuItem, selected: Boolean, onClick: () -> Unit) {
    // Menus not in this release are greyed out and do nothing.
    val enabled = isMenuEnabled(item.id)
    val alpha = if (enabled) 1f else 0.35f
    NavigationDrawerItem(
        label = { Text(item.title, modifier = Modifier.alpha(alpha)) },
        icon = { Icon(item.icon, contentDescription = null, modifier = Modifier.alpha(alpha)) },
        selected = selected,
        onClick = { if (enabled) onClick() },
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
    )
}

@Composable
private fun BottomBar(
    selectedId: String,
    onItemClick: (MenuItem) -> Unit,
    onLogoutClick: () -> Unit
) {
    // Floating yellow "pill" bar; the selected tab sits in its own white pill.
    Surface(
        shape = RoundedCornerShape(percent = 50),
        color = BflYellow,
        border = BorderStroke(1.dp, Color.Black.copy(alpha = 0.08f)),
        shadowElevation = 8.dp,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
    ) {
        Row(Modifier.padding(2.dp)) {
            listOf(homeItem, profileItem, settingsItem).forEach { item ->
                BottomBarItem(
                    icon = item.icon,
                    label = item.title,
                    selected = selectedId == item.id,
                    onClick = { onItemClick(item) }
                )
            }
            BottomBarItem(
                icon = Icons.AutoMirrored.Filled.Logout,
                label = "Logout",
                selected = false,
                onClick = onLogoutClick
            )
        }
    }
}

@Composable
private fun RowScope.BottomBarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val contentColor = Color.Black
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(percent = 50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp)
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = contentColor, maxLines = 1)
    }
}

@Composable
private fun HomeContent(
    sections: List<MenuSection>,
    onItemClick: (MenuItem) -> Unit,
    contentPadding: PaddingValues
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        sections.forEach { section ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    section.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(section.items, key = { it.id }) { item ->
                ShortcutCard(item) { onItemClick(item) }
            }
        }
    }
}

@Composable
private fun ShortcutCard(item: MenuItem, onClick: () -> Unit) {
    val enabled = isMenuEnabled(item.id)
    val contentColor = if (enabled) Color.Black else Color.Black.copy(alpha = 0.3f)
    Card(
        onClick = onClick,
        enabled = enabled,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                item.icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                item.title,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    BflWhTheme {
        HomeScreen(displayName = "Administrator", onLogout = {})
    }
}
