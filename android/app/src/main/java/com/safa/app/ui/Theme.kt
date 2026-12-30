package com.safa.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ===========================================================================
// Sound ASO | صَفا — الهوية البصرية v2 (BRAND.md): «حبر ونحاس»
// علامة هندسية من خمسة أعمدة صوتية، ألوان هادية غير مشبعة، بلا نجوم
// لامعة وبلا توهّج. نفس الثيمات الستة موجودة في موقع الويب بنفس الـ IDs.
// ===========================================================================

/** ثيم لوني واحد من الثيمات الستة المشتركة مع الموقع. */
data class AppTheme(
    val id: String,
    val nameAr: String,
    val background: Color,
    /** لون الأشرطة والطبقة العميقة */
    val surface: Color,
    /** لون البطاقات */
    val surfaceVariant: Color,
    /** لون العناصر البارزة/المختارة */
    val raised: Color,
    val primary: Color,
    val onPrimary: Color,
    val primarySoft: Color,
    val secondary: Color,
    val secondarySoft: Color,
    /** الطرف التاني من تدرّج التمييز (بنفسجي -> وردي في الثيم الافتراضي) */
    val accent3: Color
)

val AppThemes = listOf(
    AppTheme(
        id = "midnight", nameAr = "ليلية",
        background = Color(0xFF0B0E13), surface = Color(0xFF10151B),
        surfaceVariant = Color(0xFF151B22), raised = Color(0xFF1C242E),
        primary = Color(0xFFC8A35F), onPrimary = Color(0xFF1A1405),
        primarySoft = Color(0xFFE0C591),
        secondary = Color(0xFF8FA3B8), secondarySoft = Color(0xFFB3C2D1),
        accent3 = Color(0xFFE0C591)
    ),
    AppTheme(
        id = "emerald", nameAr = "زمردية",
        background = Color(0xFF0A100E), surface = Color(0xFF0E1613),
        surfaceVariant = Color(0xFF121A17), raised = Color(0xFF1A2620),
        primary = Color(0xFF4FAE8B), onPrimary = Color(0xFF061410),
        primarySoft = Color(0xFF7EC8A8),
        secondary = Color(0xFF9CA89E), secondarySoft = Color(0xFFBCC7BE),
        accent3 = Color(0xFF7EC8A8)
    ),
    AppTheme(
        id = "crimson", nameAr = "قرمزية",
        background = Color(0xFF120D0E), surface = Color(0xFF181213),
        surfaceVariant = Color(0xFF1B1416), raised = Color(0xFF261C1E),
        primary = Color(0xFFC96A5E), onPrimary = Color(0xFF200B08),
        primarySoft = Color(0xFFDE8E82),
        secondary = Color(0xFFAB9D9E), secondarySoft = Color(0xFFC7BBBD),
        accent3 = Color(0xFFDE8E82)
    ),
    AppTheme(
        id = "violet", nameAr = "بنفسجية",
        background = Color(0xFF0E0819), surface = Color(0xFF150C26),
        surfaceVariant = Color(0xFF1D122E), raised = Color(0xFF2A1A47),
        primary = Color(0xFFA855F7), onPrimary = Color(0xFFFFFFFF),
        primarySoft = Color(0xFFD8B4FE),
        secondary = Color(0xFFC084FC), secondarySoft = Color(0xFFE9D5FF),
        accent3 = Color(0xFFEC4899)
    ),
    AppTheme(
        id = "ocean", nameAr = "محيطية",
        background = Color(0xFF0A0F14), surface = Color(0xFF0D141B),
        surfaceVariant = Color(0xFF121A22), raised = Color(0xFF19242F),
        primary = Color(0xFF6FA8C9), onPrimary = Color(0xFF08141E),
        primarySoft = Color(0xFF94BED8),
        secondary = Color(0xFFC8A35F), secondarySoft = Color(0xFFE0C591),
        accent3 = Color(0xFF94BED8)
    ),
    AppTheme(
        id = "mono", nameAr = "أحادية",
        background = Color(0xFF0C0C0D), surface = Color(0xFF111112),
        surfaceVariant = Color(0xFF151516), raised = Color(0xFF1D1D1F),
        primary = Color(0xFFD8D8D8), onPrimary = Color(0xFF111111),
        primarySoft = Color(0xFFEEEEEE),
        secondary = Color(0xFF9A9A9A), secondarySoft = Color(0xFFBEBEBE),
        accent3 = Color(0xFFEEEEEE)
    )
)

fun appThemeById(id: String): AppTheme =
    AppThemes.firstOrNull { it.id == id } ?: AppThemes.first { it.id == "violet" }

/** تدرّج التمييز الأفقي (بنفسجي -> وردي في الثيم الافتراضي) للأزرار والشرائح والعناصر البارزة. */
@Composable
fun accentBrush(): Brush = Brush.horizontalGradient(
    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
)

/** تدرّج التمييز العمودي (للأعمدة والفيجوالايزر). */
@Composable
fun accentVerticalBrush(): Brush = Brush.verticalGradient(
    listOf(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.primary)
)

/**
 * شفافية أسطح الواجهة (بطاقات + أشرطة) من اختيار المستخدم: 0.45f..1f.
 * كل الأسطح في الشاشات بتقراها من هنا عشان تنزلق فوق صورة الخلفية.
 */
val LocalSurfaceAlpha = staticCompositionLocalOf { 0.94f }

/** لون سطح البطاقات الحالي بشفافية المستخدم (اختصار للاستخدامات المتكررة). */
@Composable
fun appSurfaceColor(): Color =
    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current)

// أسماء الألوان القديمة باقية كمرجع للثيم الافتراضي (ليلية) فقط —
// الشاشات تستخدم MaterialTheme.colorScheme عشان الثيم يتغير فعلياً.
val Abyss950 = Color(0xFF0E0819)
val Abyss900 = Color(0xFF150C26)
val Abyss850 = Color(0xFF1D122E)
val Abyss800 = Color(0xFF2A1A47)
val Abyss700 = Color(0xFF2A1A47)
val Sea300 = Color(0xFFE9D5FF)
val Sea400 = Color(0xFFC084FC)
val Sea500 = Color(0xFFA855F7)
val Gold300 = Color(0xFFD8B4FE)
val Gold400 = Color(0xFFD8B4FE)
val Gold500 = Color(0xFFA855F7)
val Gold600 = Color(0xFF9333EA)

private fun AppTheme.toColorScheme() = darkColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = raised,
    onPrimaryContainer = primarySoft,
    secondary = secondary,
    onSecondary = background,
    secondaryContainer = raised,
    onSecondaryContainer = secondarySoft,
    tertiary = accent3,
    onTertiary = onPrimary,
    background = background,
    onBackground = Color(0xFFEDEFF1),
    surface = surface,
    onSurface = Color(0xFFEDEFF1),
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = Color(0xFF98A2AD),
    outline = raised,
    error = Color(0xFFE08A80),
    onError = Color(0xFF3D0A06)
)

/** ثيم صَفا — داكن دايماً، بيتغير بالثيم المختار وشفافية الأسطح. */
@Composable
fun SafaTheme(
    themeId: String = "violet",
    surfaceAlpha: Float = 0.94f,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalSurfaceAlpha provides surfaceAlpha.coerceIn(0.45f, 1f)) {
        MaterialTheme(
            colorScheme = appThemeById(themeId).toColorScheme(),
            typography = Typography(),
            content = content
        )
    }
}

// ===========================================================================
// العلامة: خمسة أعمدة صوتية في بلاطة مستديرة (نفس الشكل في الموقع والـ APK)
// الارتفاعات متماثلة حول المنتصف، والعمود الأوسط بلون التمييز الحالي.
// ===========================================================================

@Composable
fun BrandMark(size: Dp = 36.dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tileBrush = Brush.verticalGradient(
        listOf(scheme.surfaceVariant, scheme.surface)
    )
    val barBrush = Brush.horizontalGradient(listOf(scheme.primary, scheme.tertiary))
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        // البلاطة
        drawRoundRect(
            brush = tileBrush,
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f)
        )
        drawRoundRect(
            color = scheme.primary.copy(alpha = 0.4f),
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f),
            style = Stroke(width = w * 0.035f)
        )
        // الأعمدة: مراكز عند 25% / 37.5% / 50% / 62.5% / 75% من العرض
        val barW = w * 0.085f
        val centers = listOf(0.25f, 0.375f, 0.5f, 0.625f, 0.75f)
        val heights = listOf(0.28f, 0.53f, 0.81f, 0.53f, 0.28f)
        centers.forEachIndexed { i, c ->
            val bh = h * heights[i]
            val isAccent = i == 2
            drawRoundRect(
                brush = barBrush,
                alpha = if (isAccent) 1f else if (i == 1 || i == 3) 0.92f else 0.82f,
                topLeft = Offset(w * c - barW / 2, (h - bh) / 2f),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2, barW / 2)
            )
        }
    }
}
