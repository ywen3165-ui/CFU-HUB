package com.campushub.feature.me

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import com.campushub.core.data.AppSettings
import com.campushub.core.data.DarkMode
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusChip
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSeedPresets
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.SectionHeader
import com.campushub.core.designsystem.StateTone
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.SessionState

private fun stateLabel(state: SessionState): String = when (state) {
    SessionState.ACTIVE -> "已登录"
    SessionState.LOGIN_REQUIRED -> "待登录"
    SessionState.EXPIRED -> "登录态过期"
    SessionState.NOT_CONFIGURED -> "未接入"
}

private fun stateTone(state: SessionState): StateTone = when (state) {
    SessionState.ACTIVE -> StateTone.POSITIVE
    SessionState.LOGIN_REQUIRED -> StateTone.WARNING
    SessionState.EXPIRED -> StateTone.ERROR
    SessionState.NOT_CONFIGURED -> StateTone.NEUTRAL
}

private fun actionLabel(state: SessionState): String = when (state) {
    SessionState.ACTIVE -> "退出"
    SessionState.LOGIN_REQUIRED -> "去登录"
    SessionState.EXPIRED -> "重新登录"
    SessionState.NOT_CONFIGURED -> "查看"
}

/** 解析 `#RRGGBB`，非法返回 null */
private fun parseHexColor(text: String): Long? {
    val hex = text.trim().removePrefix("#")
    if (hex.length != 6) return null
    if (!hex.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) return null
    return hex.toLongOrNull(16)
}

@Composable
fun MeScreen(
    services: List<CampusService>,
    sessionStates: Map<String, SessionState>,
    settings: AppSettings,
    onOpenService: (String) -> Unit,
    onLogout: (String) -> Unit,
    onThemeColor: (Long) -> Unit,
    onDarkMode: (DarkMode) -> Unit,
) {
    var hexInput by rememberSaveable { mutableStateOf("") }
    var hexError by rememberSaveable { mutableStateOf<String?>(null) }
    val currentArgb = settings.themeColorArgb and 0xFFFFFFFFL

    CampusPageScaffold(title = "我的", subtitle = "账号登录态、外观与关于") {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item(key = "accounts-header") {
                SectionHeader(
                    title = "账号与登录态",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "accounts") {
                CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    services.forEachIndexed { index, service ->
                        val id = service.descriptor.id
                        val state = sessionStates[id] ?: SessionState.NOT_CONFIGURED
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CampusListItem(
                                title = service.descriptor.name,
                                glyph = service.descriptor.glyph,
                                accentArgb = service.descriptor.accentArgb,
                                trailingText = stateLabel(state),
                                trailingTone = stateTone(state),
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    if (state == SessionState.ACTIVE) onLogout(id) else onOpenService(id)
                                },
                            ) {
                                Text(actionLabel(state))
                            }
                        }
                        if (index != services.lastIndex) Hairline()
                    }
                }
            }

            item(key = "appearance-header") {
                SectionHeader(
                    title = "外观",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "appearance") {
                CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    Text(
                        text = "主题色",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CampusSeedPresets.forEach { preset ->
                            val selected = (preset.toArgb().toLong() and 0xFFFFFFFFL) == currentArgb
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(preset)
                                    .then(
                                        if (selected) {
                                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { onThemeColor(preset.toArgb().toLong() and 0xFFFFFFFFL) },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = {
                            hexInput = it
                            hexError = null
                        },
                        singleLine = true,
                        label = { Text("自定义主题色") },
                        placeholder = { Text("#RRGGBB") },
                        isError = hexError != null,
                        supportingText = {
                            val message = hexError
                            if (message != null) Text(message)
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
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "深浅模式",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                }
            }

            item(key = "widget-header") {
                SectionHeader(
                    title = "桌面小组件",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "widget") {
                CampusCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    Text(
                        text = "桌面小组件（下一节课 / 今明课表）将在后续版本提供",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "backup-header") {
                SectionHeader(
                    title = "备份与恢复",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "backup") {
                CampusCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    Text(
                        text = "课表与设置的本机备份/恢复将在后续版本提供",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "about-header") {
                SectionHeader(
                    title = "关于与免责声明",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "about") {
                CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    AboutParagraph("本应用仅在本机运行，不连接任何自建服务器，账号、课表与账单数据都只保存在这台设备上。")
                    Hairline()
                    AboutParagraph("凭证（Cookie、Token 等）使用 Android Keystore 的 AES-256-GCM 加密后落盘，应用不保存你的密码。")
                    Hairline()
                    AboutParagraph("签到、作业提交、开阀、下单等写操作只在本人点击确认后发起；不做代做、不批量提交、不模拟定位。")
                    Hairline()
                    AboutParagraph("校园码与使用码仅限本人使用，请勿截图或转发给他人。")
                    Hairline()
                    AboutParagraph("数据来自各学校官方系统，课表、成绩、余额与账单等信息以官方系统为准。")
                }
            }
        }
    }
}

@Composable
private fun AboutParagraph(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 10.dp),
    )
}
