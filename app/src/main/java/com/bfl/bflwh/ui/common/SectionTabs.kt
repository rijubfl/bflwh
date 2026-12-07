package com.bfl.bflwh.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bfl.bflwh.ui.theme.BflYellow

private val TabsShape = RoundedCornerShape(12.dp)
private val TabsBorder = Color(0xFFBDBDBD)

/** The usual three tabs: "Summary", "Division Summary" and "Scan Status". */
val SummaryTabs: List<Pair<String, ImageVector>> = listOf(
    "Summary" to Icons.Filled.Info,
    "Division Summary" to Icons.Filled.Category,
    "Scan Status" to Icons.Filled.History
)

/** White tab switch with icon + title per tab; the picked tab is yellow. */
@Composable
fun SectionTabs(
    selected: Int,
    onSelect: (Int) -> Unit,
    tabs: List<Pair<String, ImageVector>> = SummaryTabs
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TabsShape)
            .background(Color.White)
            .border(1.dp, TabsBorder, TabsShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { index, (title, icon) ->
            val picked = index == selected
            val tint = Color.Black.copy(alpha = if (picked) 1f else 0.5f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (picked) BflYellow else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp)
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
            }
        }
    }
}
