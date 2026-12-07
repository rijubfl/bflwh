package com.bfl.bflwh.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Edit button used at the end of list rows (Shop Returns, GRN Transfer, Serialization):
 * a soft circle with a pale yellow fill, thin amber ring and an outlined pencil. Grey when disabled.
 */
@Composable
fun RowEditButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 34.dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (enabled) Color(0xFFFFF6D5) else Color(0xFFF2F2F2))
            .border(1.dp, if (enabled) Color(0xFFF2C230) else Color(0xFFDDDDDD), CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            Icons.Outlined.Edit,
            contentDescription = contentDescription,
            tint = if (enabled) Color(0xFF5D4300) else Color.Black.copy(alpha = 0.3f),
            modifier = Modifier.size(size * 0.5f)
        )
    }
}
