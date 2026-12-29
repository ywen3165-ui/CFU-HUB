package com.campushub.core.designsystem

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 默认系统色（可在「我的 → 外观」自定义） */
val CampusDefaultSeed: Color = Color(0xFF66CCFF)

/** 外观页内置的几套预设色，默认第一项为 [CampusDefaultSeed] */
val CampusSeedPresets: List<Color> = listOf(
    Color(0xFF66CCFF),
    Color(0xFF2F6F5E),
    Color(0xFF4C7DF0),
    Color(0xFF8A63D2),
    Color(0xFFE0793B),
    Color(0xFFD9534F),
)

private val CampusTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

private val CampusShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** 统一间距 token：页面边距 20dp，卡片内边距 16dp，区块间距 12dp，列表行 12×14dp */
object CampusSpacing {
    val page = 20.dp
    val card = 16.dp
    val section = 12.dp
    val rowHorizontal = 14.dp
    val rowVertical = 12.dp
    val gap = 8.dp
}

private fun hsl(hue: Float, saturation: Float, lightness: Float): Color = Color.hsl(
    hue = ((hue % 360f) + 360f) % 360f,
    saturation = saturation.coerceIn(0f, 1f),
    lightness = lightness.coerceIn(0f, 1f),
)

/**
 * 由种子色推导整套 M3 语义色（浅色 / 深色各一套）。
 * 饱和度会先压到 0.35–0.72，避免用户选到的高饱和色直接刺眼；
 * 中性色只带很弱的主题色相，深色模式下 surface 保持不纯黑。
 */
fun campusColorScheme(seed: Color, dark: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(seed.toArgb(), hsv)
    val h = hsv[0]
    val s = (hsv[1] * 0.75f).coerceIn(0.35f, 0.72f)
    val tint = (hsv[1] * 0.10f).coerceIn(0.03f, 0.12f)
    return if (!dark) {
        lightColorScheme(
            primary = hsl(h, s, 0.42f),
            onPrimary = Color.White,
            primaryContainer = hsl(h, s * 0.55f, 0.88f),
            onPrimaryContainer = hsl(h, s * 0.75f, 0.20f),
            secondary = hsl(h, s * 0.30f, 0.42f),
            onSecondary = Color.White,
            secondaryContainer = hsl(h, s * 0.25f, 0.91f),
            onSecondaryContainer = hsl(h, s * 0.35f, 0.22f),
            tertiary = hsl(h + 40f, s * 0.55f, 0.40f),
            onTertiary = Color.White,
            tertiaryContainer = hsl(h + 40f, s * 0.45f, 0.89f),
            onTertiaryContainer = hsl(h + 40f, s * 0.60f, 0.22f),
            background = hsl(h, tint, 0.972f),
            onBackground = hsl(h, tint, 0.11f),
            surface = Color.White,
            onSurface = hsl(h, tint, 0.11f),
            surfaceVariant = hsl(h, tint * 1.2f, 0.93f),
            onSurfaceVariant = hsl(h, tint * 1.2f, 0.38f),
            outline = hsl(h, tint * 1.5f, 0.58f),
            outlineVariant = hsl(h, tint * 1.5f, 0.86f),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFCE8E6),
            onErrorContainer = Color(0xFF8C2D25),
        )
    } else {
        darkColorScheme(
            primary = hsl(h, s * 0.9f, 0.72f),
            onPrimary = hsl(h, s * 0.8f, 0.16f),
            primaryContainer = hsl(h, s * 0.55f, 0.26f),
            onPrimaryContainer = hsl(h, s * 0.6f, 0.86f),
            secondary = hsl(h, s * 0.28f, 0.74f),
            onSecondary = hsl(h, s * 0.3f, 0.18f),
            secondaryContainer = hsl(h, s * 0.25f, 0.25f),
            onSecondaryContainer = hsl(h, s * 0.3f, 0.86f),
            tertiary = hsl(h + 40f, s * 0.5f, 0.74f),
            onTertiary = hsl(h + 40f, s * 0.5f, 0.18f),
            tertiaryContainer = hsl(h + 40f, s * 0.4f, 0.27f),
            onTertiaryContainer = hsl(h + 40f, s * 0.45f, 0.86f),
            background = hsl(h, tint, 0.065f),
            onBackground = hsl(h, tint, 0.90f),
            surface = hsl(h, tint, 0.095f),
            onSurface = hsl(h, tint, 0.90f),
            surfaceVariant = hsl(h, tint * 1.2f, 0.16f),
            onSurfaceVariant = hsl(h, tint * 1.2f, 0.72f),
            outline = hsl(h, tint * 1.5f, 0.48f),
            outlineVariant = hsl(h, tint * 1.5f, 0.25f),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF601410),
            errorContainer = Color(0xFF5A1F1B),
            onErrorContainer = Color(0xFFF9DEDC),
        )
    }
}

/**
 * SuperXD 风格（雾蓝）语义色：中性底与卡片取 SuperXD 的雾蓝配色，
 * 主色仍由用户选择的种子色推导，保证自定义主题色依然生效。
 */
private fun superXdColorScheme(seed: Color, dark: Boolean): ColorScheme {
    val base = campusColorScheme(seed, dark)
    return if (!dark) {
        base.copy(
            background = Color(0xFFEFF3F5),
            onBackground = Color(0xFF252D36),
            surface = Color(0xFFF6F9FC),
            onSurface = Color(0xFF252D36),
            surfaceVariant = Color(0xFFE5ECF3),
            onSurfaceVariant = Color(0xFF4F5D6A),
            outline = Color(0xFF778794),
            outlineVariant = Color(0xFFCDD8E2),
            primaryContainer = Color(0xFFD7E4F0),
            onPrimaryContainer = Color(0xFF2F475C),
            secondaryContainer = Color(0xFFE5ECF3),
            onSecondaryContainer = Color(0xFF3F566C),
            tertiaryContainer = Color(0xFFEAD9E4),
            onTertiaryContainer = Color(0xFF5B3F4E),
        )
    } else {
        base.copy(
            background = Color(0xFF141A22),
            onBackground = Color(0xFFE4ECF4),
            surface = Color(0xFF263340),
            onSurface = Color(0xFFE4ECF4),
            surfaceVariant = Color(0xFF2B3948),
            onSurfaceVariant = Color(0xFFB8C8D8),
            outline = Color(0xFF839FB7),
            outlineVariant = Color(0xFF425A70),
            primaryContainer = Color(0xFF34485A),
            onPrimaryContainer = Color(0xFFDCEBFA),
            secondaryContainer = Color(0xFF2B3948),
            onSecondaryContainer = Color(0xFFD8E4F0),
            tertiaryContainer = Color(0xFF4A3946),
            onTertiaryContainer = Color(0xFFF0DCE8),
        )
    }
}

private fun campusStyleTokens(
    style: CampusVisualStyle,
    cs: ColorScheme,
    dark: Boolean,
): CampusStyleTokens {
    if (style == CampusVisualStyle.CLASSIC) {
        return CampusStyleTokens(
            style = style,
            dark = dark,
            cardShape = RoundedCornerShape(18.dp),
            cardColor = cs.surface,
            cardBorder = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
            groupShape = RoundedCornerShape(20.dp),
            groupColor = cs.surface,
            groupBorder = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.8f)),
            tileShape = RoundedCornerShape(20.dp),
            tileColor = cs.surface,
            tileBorder = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.8f)),
        )
    }
    // SuperXD 风格：24dp 大圆角、乳白半透明卡片（alpha .91）、白描边（浅色 72% 白 / 深色 22% 雾蓝）
    val glassCard = cs.surface.copy(alpha = if (dark) 0.88f else 0.91f)
    val glassGroup = cs.surface.copy(alpha = if (dark) 0.86f else 0.90f)
    val glassTile = cs.surface.copy(alpha = if (dark) 0.88f else 0.91f)
    val glassBorder = if (dark) Color(0xFF5C7082).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.72f)
    return CampusStyleTokens(
        style = style,
        dark = dark,
        cardShape = RoundedCornerShape(24.dp),
        cardColor = glassCard,
        cardBorder = BorderStroke(1.dp, glassBorder),
        groupShape = RoundedCornerShape(24.dp),
        groupColor = glassGroup,
        groupBorder = BorderStroke(1.dp, glassBorder),
        tileShape = RoundedCornerShape(24.dp),
        tileColor = glassTile,
        tileBorder = BorderStroke(1.dp, glassBorder),
    )
}

@Composable
fun CampusHubTheme(
    seedColor: Color = CampusDefaultSeed,
    darkTheme: Boolean = isSystemInDarkTheme(),
    style: CampusVisualStyle = CampusVisualStyle.CLASSIC,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (style == CampusVisualStyle.GLASS) {
        superXdColorScheme(seedColor, darkTheme)
    } else {
        campusColorScheme(seedColor, darkTheme)
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = CampusTypography,
        shapes = CampusShapes,
    ) {
        val tokens = campusStyleTokens(style, colorScheme, darkTheme)
        CompositionLocalProvider(LocalCampusStyle provides tokens, content = content)
    }
}
