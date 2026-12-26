package com.fileflow.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Identidade FileFlow: violeta + turquesa sobre superfícies escuras frias.
private val Violet = Color(0xFF7C5CFF)
private val VioletDim = Color(0xFF5B41C2)
private val Teal = Color(0xFF22D3C5)
private val BgDark = Color(0xFF0F1115)
private val SurfaceDark = Color(0xFF171A21)
private val SurfaceDarkHigh = Color(0xFF1F232E)
private val BgLight = Color(0xFFF7F7FB)
private val SurfaceLight = Color(0xFFFFFFFF)

val DarkScheme: ColorScheme = darkColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = VioletDim,
    onPrimaryContainer = Color.White,
    secondary = Teal,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF17403C),
    onSecondaryContainer = Color(0xFFB8F5EF),
    background = BgDark,
    onBackground = Color(0xFFE9EAF0),
    surface = SurfaceDark,
    onSurface = Color(0xFFE9EAF0),
    surfaceVariant = SurfaceDarkHigh,
    onSurfaceVariant = Color(0xFFA9AEC0),
    error = Color(0xFFFF6B6B),
)

val LightScheme: ColorScheme = lightColorScheme(
    primary = VioletDim,
    onPrimary = Color.White,
    secondary = Color(0xFF0E7C72),
    background = BgLight,
    onBackground = Color(0xFF171A21),
    surface = SurfaceLight,
    onSurface = Color(0xFF171A21),
    surfaceVariant = Color(0xFFECECF4),
    onSurfaceVariant = Color(0xFF4A4E5C),
    error = Color(0xFFC0392B),
)

private val FileFlowTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

/** Tema do app: escuro por padrão, com claro e automático. */
@Composable
fun FileFlowTheme(themeMode: String, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = FileFlowTypography,
        content = content,
    )
}

/**
 * Tema da TV — o tv-material tem tema próprio (independente do Material do
 * celular) e, sem isto, os cartões/chips nascem claros.
 */
val TvDarkScheme: androidx.tv.material3.ColorScheme = androidx.tv.material3.darkColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    secondary = Teal,
    onSecondary = Color.Black,
    background = BgDark,
    onBackground = Color(0xFFE9EAF0),
    surface = SurfaceDark,
    onSurface = Color(0xFFE9EAF0),
    surfaceVariant = SurfaceDarkHigh,
    onSurfaceVariant = Color(0xFFA9AEC0),
    border = Color(0xFF2A2F3C),
    borderVariant = Color(0xFF232834),
    error = Color(0xFFFF6B6B),
)

val TvLightScheme: androidx.tv.material3.ColorScheme = androidx.tv.material3.lightColorScheme(
    primary = VioletDim,
    onPrimary = Color.White,
    secondary = Color(0xFF0E7C72),
    onSecondary = Color.White,
    background = BgLight,
    onBackground = Color(0xFF171A21),
    surface = SurfaceLight,
    onSurface = Color(0xFF171A21),
    surfaceVariant = Color(0xFFECECF4),
    onSurfaceVariant = Color(0xFF4A4E5C),
    border = Color(0xFFDDDDE8),
    borderVariant = Color(0xFFE4E4EE),
    error = Color(0xFFC0392B),
)

@Composable
fun TvFileFlowTheme(themeMode: String, content: @Composable () -> Unit) {
    androidx.tv.material3.MaterialTheme(
        colorScheme = if (themeMode == "light") TvLightScheme else TvDarkScheme,
        content = content,
    )
}
