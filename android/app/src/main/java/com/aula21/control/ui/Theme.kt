package com.aula21.control.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Claro = lightColorScheme(
    primary = Color(0xFF8C4A2F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCA),
    onPrimaryContainer = Color(0xFF351000),
    secondary = Color(0xFF4F6353),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2E8D4),
    onSecondaryContainer = Color(0xFF0D1F14),
    tertiary = Color(0xFF7A5900),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDF9A),
    onTertiaryContainer = Color(0xFF261A00),
    background = Color(0xFFFDF8F3),
    onBackground = Color(0xFF201A17),
    surface = Color(0xFFFFFBF7),
    onSurface = Color(0xFF201A17),
    surfaceVariant = Color(0xFFF2DFD5),
    onSurfaceVariant = Color(0xFF51443D),
    outline = Color(0xFF83746B),
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFFFFB693),
    onPrimary = Color(0xFF54210A),
    primaryContainer = Color(0xFF713419),
    onPrimaryContainer = Color(0xFFFFDBCA),
    secondary = Color(0xFFB7CCBA),
    onSecondary = Color(0xFF223528),
    secondaryContainer = Color(0xFF384B3D),
    onSecondaryContainer = Color(0xFFD2E8D4),
    tertiary = Color(0xFFEBC248),
    onTertiary = Color(0xFF402D00),
    tertiaryContainer = Color(0xFF5C4300),
    onTertiaryContainer = Color(0xFFFFDF9A),
    background = Color(0xFF18120F),
    onBackground = Color(0xFFECE0DA),
    surface = Color(0xFF201A17),
    onSurface = Color(0xFFECE0DA),
    surfaceVariant = Color(0xFF51443D),
    onSurfaceVariant = Color(0xFFD5C2B8),
    outline = Color(0xFF9D8D84),
)

@Composable
fun Aula21Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) Oscuro else Claro,
        content = content,
    )
}
