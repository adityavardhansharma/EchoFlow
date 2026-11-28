@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.echoflow.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Material 3 Expressive theme entry point.
 *
 * Uses [MaterialExpressiveTheme] with the expressive [MotionScheme] so every transition in the app
 * is driven by the physics-based spring system Google introduced with Material 3 Expressive.
 * The public signature is unchanged so the rest of the app keeps wiring through [EchoFlowTheme].
 */
@Composable
fun EchoFlowTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeName: String = "monochrome",
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = if (themeName == "dynamic" && supportsDynamic) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else paletteSchemes(themeName).let { (light, dark) -> if (darkTheme) dark else light }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes,
        typography = Typography,
        content = content,
    )
}

/**
 * The light and dark schemes of a named palette. "dynamic" gives Ocean, its fallback before
 * Android 12 (no Material You sampling); unknown names give Monochrome. Home-screen widgets use it
 * too, so they follow the app's palette (05 §16.5).
 */
fun paletteSchemes(themeName: String): Pair<ColorScheme, ColorScheme> = when (themeName) {
    "dynamic", "ocean" -> OceanLight to OceanDark
    "forest" -> ForestLight to ForestDark
    "sunset" -> SunsetLight to SunsetDark
    "lavender" -> LavenderLight to LavenderDark
    "rose" -> RoseLight to RoseDark
    else -> MonochromeLight to MonochromeDark
}
