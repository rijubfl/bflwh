package com.bfl.bflwh.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Discount
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bfl.bflwh.data.SettingsStore
import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.ui.common.InfoCard
import com.bfl.bflwh.ui.common.InfoRow
import com.bfl.bflwh.ui.theme.BflWhTheme
import com.bfl.bflwh.ui.theme.BflYellow

/** Profile page body, shown inside the Home screen. */
@Composable
fun ProfileContent(displayName: String, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull()
            .orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(BflYellow),
            contentAlignment = Alignment.Center
        ) {
            Text(
                displayName.take(1).uppercase(),
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black
            )
        }
        Text(
            displayName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Color.Black
        )

        val user = DbSession.user
        InfoCard(title = "Account") {
            InfoRow(Icons.Filled.Badge, "Name", displayName)
            InfoRow(Icons.Filled.Badge, "Employee code", user?.empCode.orDash())
            InfoRow(Icons.Filled.Info, "App version", version)
        }

        // Loaded at login from pdausers.
        InfoCard(title = "Warehouse") {
            InfoRow(Icons.Filled.Warehouse, "Warehouse", DbSession.warehouse?.label.orDash())
            InfoRow(Icons.Filled.Dns, "Server", DbSession.serverIp.orDash())
            InfoRow(Icons.Filled.Storage, "Database", DbSession.dbName)
            InfoRow(Icons.Filled.Numbers, "User id", user?.userId?.toString().orDash())
            InfoRow(Icons.Filled.AccountBalance, "FC code", user?.fcCode.orDash())
            InfoRow(Icons.Filled.Print, "Printer", user?.userPrinterName.orDash())
            InfoRow(Icons.Filled.Print, "Seal printer", user?.sealPrinterName.orDash())
            InfoRow(Icons.Filled.Category, "Mix category build", if (user?.allowMixCategoryBuild == true) "Allowed" else "Not allowed")
            InfoRow(Icons.Filled.Event, "Del date", DbSession.delDate.orDash())
        }
    }
}

private fun String?.orDash(): String = this?.takeIf { it.isNotBlank() } ?: "-"

@Preview(showBackground = true)
@Composable
private fun ProfileContentPreview() {
    BflWhTheme {
        ProfileContent(displayName = "Administrator", contentPadding = PaddingValues())
    }
}
