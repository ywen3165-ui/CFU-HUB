package com.campushub.feature.me

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.data.AppSettings
import com.campushub.core.data.DarkMode
import com.campushub.core.data.UiStyle
import com.campushub.core.designsystem.CampusChip
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSeedPresets
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.SectionHeader
import java.util.Locale

/** 解析 `#RRGGBB`，非法返回 null */
private fun parseHexColor(text: String): Long? {
    val hex = text.trim().removePrefix("#")
    if (hex.length != 6) return null
    if (!hex.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) return null
    return hex.toLongOrNull(16)
}

/**
 * 「外观」二级页：主题色预设 + 自定义颜色 + 深浅模式。
 * 从「我的」一级页拆出，给每个区块留足间距与呼吸感。
 */
@Composable
fun AppearanceScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onThemeColor: (Long) -> Unit,
    onDarkMode: (DarkMode) -> Unit,
    onUiStyle: (UiStyle) -> Unit,
) {
    var hexInput by rememberSaveable { mutableStateOf("") }
    var hexError by rememberSaveable { mutableStateOf<String?>(null) }
    val currentArgb = settings.themeColorArgb and 0xFFFFFFFFL
    val currentHex = String.format(Locale.ROOT, "#%06X", currentArgb and 0xFFFFFFL)

    CampusPageScaffold(title = "外观", subtitle = "主题色、深浅模式与界面风格 · 立即生效", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
        ) {
            item(key = "color-header") {
                SectionHeader(
                    title = "主题色",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "color") {
                CampusGroupCard(
                    modifier = Modifier.padding(horizontal = CampusSpacing.page),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = "预设颜色",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CampusSeedPresets.forEach { preset ->
                            val selected = (preset.toArgb().toLong() and 0xFFFFFFFFL) == currentArgb
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(preset)
                                    .then(
                                        if (selected) {
                                            Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { onThemeColor(preset.toArgb().toLong() and 0xFFFFFFFFL) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Text(
                                        text = "✓",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "当前主题色 $currentHex",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "自定义颜色",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = {
                            hexInput = it
                            hexError = null
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        placeholder = { Text("#RRGGBB") },
                        isError = hexError != null,
                        supportingText = {
                            val message = hexError
                            if (message != null) {
                                Text(message)
                            } else {
                                Text("输入 6 位十六进制颜色，例如 #66CCFF")
                            }
                        },
                        trailingIcon = {
                            TextButton(
                                onClick = {
                                    val parsed = parseHexColor(hexInput)
                                    if (parsed == null) {
                                        hexError = "请输入 #RRGGBB 格式的颜色，例如 #66CCFF"
                                    } else {
                                        hexError = null
                                        onThemeColor(0xFF000000L or parsed)
                                    }
                                },
                            ) {
                                Text("应用")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item(key = "mode-header") {
                SectionHeader(
                    title = "深浅模式",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "mode") {
                CampusGroupCard(
                    modifier = Modifier.padding(horizontal = CampusSpacing.page),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CampusChip(
                            text = "跟随系统",
                            selected = settings.darkMode == DarkMode.SYSTEM,
                            onClick = { onDarkMode(DarkMode.SYSTEM) },
                        )
                        CampusChip(
                            text = "浅色",
                            selected = settings.darkMode == DarkMode.LIGHT,
                            onClick = { onDarkMode(DarkMode.LIGHT) },
                        )
                        CampusChip(
                            text = "深色",
                            selected = settings.darkMode == DarkMode.DARK,
                            onClick = { onDarkMode(DarkMode.DARK) },
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
            item(key = "style-header") {
                SectionHeader(
                    title = "界面风格",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "style") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = CampusSpacing.page),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StyleOptionCard(
                        title = "经典卡片",
                        subtitle = "Material 3 · 实色卡片",
                        selected = settings.uiStyle == UiStyle.CLASSIC,
                        superXd = false,
                        onClick = { onUiStyle(UiStyle.CLASSIC) },
                        modifier = Modifier.weight(1f),
                    )
                    StyleOptionCard(
                        title = "SuperXD 风格",
                        subtitle = "柔和渐变 · 乳白玻璃",
                        selected = settings.uiStyle == UiStyle.GLASS,
                        superXd = true,
                        onClick = { onUiStyle(UiStyle.GLASS) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item(key = "footer") {
                FooterNote("主题色、深浅模式与界面风格只影响本机界面，修改后立即生效并自动保存。")
            }
        }
    }
}


/** 界面风格选项卡：带缩小版页面预览，点击即切换 */
@Composable
private fun StyleOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    superXd: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) cs.primaryContainer.copy(alpha = 0.55f) else cs.surface.copy(alpha = 0.7f))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.7f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (superXd) {
                        Brush.linearGradient(
                            listOf(Color(0xFFD9E9F5), Color(0xFFEADCE9), Color(0xFFD8DCF0)),
                        )
                    } else {
                        Brush.linearGradient(listOf(cs.background, cs.background))
                    },
                )
                .padding(8.dp),
        ) {
            val miniShape = RoundedCornerShape(if (superXd) 9.dp else 6.dp)
            val miniBg = if (superXd) Color.White.copy(alpha = 0.92f) else cs.surface
            val miniBorder = if (superXd) Color.White.copy(alpha = 0.9f) else cs.outlineVariant
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .clip(miniShape)
                        .background(miniBg)
                        .border(1.dp, miniBorder, miniShape),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(20.dp)
                            .clip(miniShape)
                            .background(miniBg)
                            .border(1.dp, miniBorder, miniShape),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(20.dp)
                            .clip(miniShape)
                            .background(miniBg)
                            .border(1.dp, miniBorder, miniShape),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp),
                color = cs.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Text(
                    text = "✓",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            maxLines = 2,
        )
    }
}
