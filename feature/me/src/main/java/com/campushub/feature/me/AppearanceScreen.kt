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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.data.AppSettings
import com.campushub.core.data.DarkMode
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
) {
    var hexInput by rememberSaveable { mutableStateOf("") }
    var hexError by rememberSaveable { mutableStateOf<String?>(null) }
    val currentArgb = settings.themeColorArgb and 0xFFFFFFFFL
    val currentHex = String.format(Locale.ROOT, "#%06X", currentArgb and 0xFFFFFFL)

    CampusPageScaffold(title = "外观", subtitle = "主题色与深浅模式 · 立即生效", onBack = onBack) {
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
            item(key = "footer") {
                FooterNote("主题色与深浅模式只影响本机界面，修改后立即生效并自动保存。")
            }
        }
    }
}
