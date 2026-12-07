package com.bfl.bflwh.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

val ToastRed = Color(0xFFD32F2F)
val ToastGreen = Color(0xFF2E7D32)

/**
 * Toast banner that slides up at the bottom of the screen: a coloured card (red by default) with an icon badge,
 * the message, and a thin bar that runs down until it hides. It calls [onDismiss] after [durationMillis];
 * that should clear [message].
 */
@Composable
fun MessageToast(
    message: String?,
    onDismiss: () -> Unit,
    color: Color = ToastRed,
    durationMillis: Long = 2500,
    /** Error tone + vibration when the message appears (off for success messages). */
    alert: Boolean = true
) {
    if (message.isNullOrBlank()) return
    val alertContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(message) { if (alert) ScanAlert.error(alertContext) }
    val visible = remember(message) { MutableTransitionState(false).apply { targetState = true } }
    val countdown = remember(message) { Animatable(1f) }
    LaunchedEffect(message) {
        countdown.animateTo(0f, tween(durationMillis.toInt(), easing = LinearEasing))
        visible.targetState = false
        delay(250)
        onDismiss()
    }
    val isError = color == ToastRed

    // Placed against the window, not the composable that hosts it: centred at the bottom of the screen.
    val bottomMargin = with(LocalDensity.current) { 48.dp.roundToPx() }
    val position = remember(bottomMargin) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ) = IntOffset(
                (windowSize.width - popupContentSize.width) / 2,
                windowSize.height - popupContentSize.height - bottomMargin
            )
        }
    }
    Popup(
        popupPositionProvider = position,
        properties = PopupProperties(focusable = false)
    ) {
        AnimatedVisibility(
            visibleState = visible,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            Surface(
                color = color,
                contentColor = Color.White,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
                    ) {
                        // White badge with the icon in the toast colour.
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        ) {
                            Icon(
                                if (isError) Icons.Filled.PriorityHigh else Icons.Filled.Check,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (isError) "Alert" else "Done",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                            Text(message, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    // Time left before it hides.
                    Box(
                        Modifier
                            .fillMaxWidth(countdown.value)
                            .height(3.dp)
                            .background(Color.White.copy(alpha = 0.7f))
                    )
                }
            }
        }
    }
}
