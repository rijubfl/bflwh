package com.bfl.bflwh.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val BflBlue = Color(0xFF0D47A1)
private val BflBlueLight = Color(0xFF90CAF9)
private val BflOrange = Color(0xFFFF8F00)

/** Brand yellow (colorPrimary #ffb200 from the original app), used as the login background. */
val BflYellow = Color(0xFFFFB200)

/** Button yellow (btnColor #fff300 from the original app). */
val BflButtonYellow = Color(0xFFFFF300)

private val LightColors = lightColorScheme(
    primary = BflBlue,
    onPrimary = Color.White,
    secondary = BflOrange,
    onSecondary = Color.Black,
    background = Color.White, // matches the white backdrop of the logo image
    surface = Color.White,
    surfaceContainer = Color(0xFFFFEBB3) // light yellow, used as the Home background
)

private val DarkColors = darkColorScheme(
    primary = BflBlueLight,
    onPrimary = Color(0xFF002F6C),
    secondary = BflOrange,
    onSecondary = Color.Black
)

@Composable
fun BflWhTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
