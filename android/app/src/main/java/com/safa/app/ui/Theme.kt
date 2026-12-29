package com.safa.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// صَفا — ألوان Aso: أزرق عميق (Abyss) + ذهبي
val Abyss950 = Color(0xFF040914)
val Abyss900 = Color(0xFF071021)
val Abyss850 = Color(0xFF0A1730)
val Abyss800 = Color(0xFF0D1F42)
val Abyss700 = Color(0xFF14305F)
val Sea300 = Color(0xFF7FD4FF)
val Sea400 = Color(0xFF3FB6F2)
val Sea500 = Color(0xFF1899D6)
val Gold300 = Color(0xFFFFE9A8)
val Gold400 = Color(0xFFFFD66B)
val Gold500 = Color(0xFFF5C33C)
val Gold600 = Color(0xFFD9A521)

private val SafaDarkColors = darkColorScheme(
    primary = Gold500,
    onPrimary = Color(0xFF2A1C00),
    primaryContainer = Abyss700,
    onPrimaryContainer = Gold300,
    secondary = Sea400,
    onSecondary = Color(0xFF03263B),
    secondaryContainer = Abyss800,
    onSecondaryContainer = Sea300,
    tertiary = Gold400,
    background = Abyss950,
    onBackground = Color(0xFFEEF4FF),
    surface = Abyss900,
    onSurface = Color(0xFFEEF4FF),
    surfaceVariant = Abyss850,
    onSurfaceVariant = Color(0xFFB9C8E4),
    outline = Color(0xFF2B4A7A),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3D0A06)
)

/** ثيم صَفا — داكن دايماً (التصميم الليلي الأزرق والذهبي). */
@Composable
fun SafaTheme(content: @Composable () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = SafaDarkColors,
        content = content
    )
}
