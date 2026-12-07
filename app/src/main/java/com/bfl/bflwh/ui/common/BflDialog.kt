package com.bfl.bflwh.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bfl.bflwh.ui.theme.BflButtonYellow

/** Look of a [BflDialog]: its icon, accent colour and the colour of the main button. */
enum class DialogKind(val icon: ImageVector, val accent: Color) {
    /** Yes / No question, e.g. "Are you sure to save?". */
    Question(Icons.AutoMirrored.Filled.HelpOutline, Color(0xFF1565C0)),
    Info(Icons.Filled.Info, Color(0xFF1565C0)),
    Success(Icons.Filled.CheckCircle, Color(0xFF2E7D32)),
    /** Question with something to check first (e.g. differences before Save). */
    Warning(Icons.Filled.WarningAmber, Color(0xFFEF6C00)),
    Error(Icons.Filled.ErrorOutline, Color(0xFFC62828)),
    /** Destructive question (Clear all, Logout): main button in red. */
    Danger(Icons.Filled.DeleteSweep, Color(0xFFC62828))
}

/**
 * The app's confirmation / message box: round tinted icon, bold centred title, message, optional extra
 * [content], then the buttons (Cancel outlined on the left, the main action filled on the right).
 * With [dismissText] null it is a message box with one full-width button.
 */
@Composable
fun BflDialog(
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    kind: DialogKind = DialogKind.Question,
    message: String? = null,
    confirmText: String = "Yes",
    dismissText: String? = "No",
    icon: ImageVector = kind.icon,
    /** false = Back / tapping outside does not close it. */
    dismissible: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    Dialog(
        onDismissRequest = { if (dismissible) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = dismissible
        )
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 12.dp,
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Accent strip on top.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(kind.accent)
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 8.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
                            .background(kind.accent.copy(alpha = 0.12f), CircleShape)
                    ) {
                        Icon(icon, contentDescription = null, tint = kind.accent, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF212121),
                        textAlign = TextAlign.Center
                    )
                    if (!message.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF616161),
                            textAlign = TextAlign.Center
                        )
                    }
                    if (content != null) {
                        Spacer(Modifier.height(14.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth(),
                            content = content
                        )
                    }
                }
                HorizontalDivider(color = Color(0xFFEEEEEE), modifier = Modifier.padding(top = 12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    if (dismissText != null) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFFBDBDBD)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF424242)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(dismissText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    val danger = kind == DialogKind.Danger || kind == DialogKind.Error && dismissText != null
                    Button(
                        onClick = onConfirm,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (danger) kind.accent else BflButtonYellow,
                            contentColor = if (danger) Color.White else Color.Black
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(confirmText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Message box (one OK button). */
@Composable
fun BflMessageDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    kind: DialogKind = DialogKind.Info,
    buttonText: String = "OK"
) = BflDialog(
    title = title,
    message = message,
    kind = kind,
    confirmText = buttonText,
    dismissText = null,
    onConfirm = onDismiss,
    onDismiss = onDismiss
)

/** Small coloured count box for dialog content, e.g. Excess 2 / Missing 8. */
@Composable
fun DialogStat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .background(color.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp)
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color)
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color.copy(alpha = 0.85f))
    }
}
