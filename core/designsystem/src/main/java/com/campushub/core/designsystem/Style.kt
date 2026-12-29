package com.campushub.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 应用内可切换的两套界面风格 */
enum class CampusVisualStyle {
    /** 经典 Material 3：实色卡片、细描边、紧凑圆角 */
    CLASSIC,

    /** 清透玻璃：渐变光晕背景、半透明卡片、更圆的圆角与更通透的 dock */
    GLASS,
}

@Immutable
data class CampusStyleTokens(
    val style: CampusVisualStyle,
    val dark: Boolean,
    val cardShape: RoundedCornerShape,
    val cardColor: Color,
    val cardBorder: BorderStroke,
    val groupShape: RoundedCornerShape,
    val groupColor: Color,
    val groupBorder: BorderStroke,
    val tileShape: RoundedCornerShape,
    val tileColor: Color,
    val tileBorder: BorderStroke,
)

val LocalCampusStyle = staticCompositionLocalOf {
    CampusStyleTokens(
        style = CampusVisualStyle.CLASSIC,
        dark = false,
        cardShape = RoundedCornerShape(18.dp),
        cardColor = Color.White,
        cardBorder = BorderStroke(1.dp, Color.LightGray),
        groupShape = RoundedCornerShape(20.dp),
        groupColor = Color.White,
        groupBorder = BorderStroke(1.dp, Color.LightGray),
        tileShape = RoundedCornerShape(20.dp),
        tileColor = Color.White,
        tileBorder = BorderStroke(1.dp, Color.LightGray),
    )
}

/** 全局页面背景：经典风格为纯色；SuperXD 风格绘制雾蓝/藕粉/暮紫柔和渐变与光晕 */
@Composable
fun CampusAppBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalCampusStyle.current
    val cs = MaterialTheme.colorScheme
    if (tokens.style == CampusVisualStyle.CLASSIC) {
        Box(modifier = modifier.fillMaxSize().background(cs.background), content = content)
        return
    }
    // 参考 SuperXD 雾蓝配色：浅色 #EFF3F5→#DFE7EE + fogSage/fogChampagne/fogPearl 三团雾光
    val dark = tokens.dark
    val fogSage = if (dark) Color(0xFF28596C) else Color(0xFF9DCBE0)
    val fogChampagne = if (dark) Color(0xFF59465C) else Color(0xFFE2BDD0)
    val fogPearl = if (dark) Color(0xFF424C73) else Color(0xFFBEC1E4)
    val baseBrush = Brush.verticalGradient(
        colors = if (dark) {
            listOf(Color(0xFF141A22), Color(0xFF1A2430))
        } else {
            listOf(Color(0xFFEFF3F5), Color(0xFFDFE7EE))
        },
    )
    Box(modifier = modifier.fillMaxSize().background(baseBrush)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val fogAlpha = if (dark) 0.62f else 0.78f
            // 右上：雾蓝（fogSage）
            val r1 = size.maxDimension * 0.62f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(fogSage.copy(alpha = fogAlpha), Color.Transparent),
                    center = Offset(w * 0.90f, h * 0.08f),
                    radius = r1,
                ),
                radius = r1,
                center = Offset(w * 0.90f, h * 0.08f),
            )
            // 左下：藕粉（fogChampagne）
            val r2 = size.maxDimension * 0.58f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(fogChampagne.copy(alpha = fogAlpha), Color.Transparent),
                    center = Offset(w * 0.02f, h * 0.94f),
                    radius = r2,
                ),
                radius = r2,
                center = Offset(w * 0.02f, h * 0.94f),
            )
            // 右下：暮紫（fogPearl）
            val r3 = size.maxDimension * 0.52f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(fogPearl.copy(alpha = fogAlpha * 0.9f), Color.Transparent),
                    center = Offset(w * 0.98f, h * 0.80f),
                    radius = r3,
                ),
                radius = r3,
                center = Offset(w * 0.98f, h * 0.80f),
            )
            if (!dark) {
                // 中间一点白雾提亮，让卡片像浮在淡色雾面上
                val r4 = size.maxDimension * 0.45f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.45f), Color.Transparent),
                        center = Offset(w * 0.50f, h * 0.36f),
                        radius = r4,
                    ),
                    radius = r4,
                    center = Offset(w * 0.50f, h * 0.36f),
                )
            }
        }
        content()
    }
}
