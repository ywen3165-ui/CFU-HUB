package com.campushub.feature.me

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.campushub.core.common.AppInfo
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.GlyphBadge
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LocalDockInsets
import com.campushub.core.designsystem.SectionHeader
import com.campushub.core.designsystem.StateTag
import com.campushub.core.designsystem.StateTone
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.SessionState

internal fun stateLabel(state: SessionState): String = when (state) {
    SessionState.ACTIVE -> "已登录"
    SessionState.LOGIN_REQUIRED -> "待登录"
    SessionState.EXPIRED -> "登录态过期"
    SessionState.NOT_CONFIGURED -> "未接入"
}

internal fun stateTone(state: SessionState): StateTone = when (state) {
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

/**
 * 「我的」一级页（参考不高山上 profile_page 的结构）：
 * 1. 顶部默认主账号卡「学习通」（登录状态 / 打开 / 退出）；
 * 2. 其他服务的登录态仍保留在一级页；
 * 3. 外观、桌面小组件、备份与恢复、关于收进二级页面。
 */
@Composable
fun MeScreen(
    services: List<CampusService>,
    sessionStates: Map<String, SessionState>,
    chaoxingName: String?,
    onOpenService: (String) -> Unit,
    onLogout: (String) -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val chaoxingState = sessionStates["chaoxing"] ?: SessionState.NOT_CONFIGURED
    // 常用优先，未接入的占位服务放最后
    val otherServiceOrder = listOf("wanxiao", "quzhi", "tmall", "daomeng", "shandong", "pangguai")
    val otherServices = services
        .filter { it.descriptor.id != "chaoxing" }
        .sortedBy { service ->
            otherServiceOrder.indexOf(service.descriptor.id)
                .let { if (it < 0) Int.MAX_VALUE else it }
        }

    CampusPageScaffold(title = "我的", subtitle = "${AppInfo.NAME} · ${AppInfo.VERSION_NAME}") {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp + LocalDockInsets.current.bottom),
        ) {
            item(key = "primary-account") {
                PrimaryAccountCard(
                    state = chaoxingState,
                    accountName = chaoxingName,
                    onOpen = { onOpenService("chaoxing") },
                    onLogout = { onLogout("chaoxing") },
                    modifier = Modifier.padding(horizontal = CampusSpacing.page, vertical = 8.dp),
                )
            }

            if (otherServices.isNotEmpty()) {
                item(key = "accounts-header") {
                    SectionHeader(
                        title = "其他服务登录态",
                        modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                    )
                }
                item(key = "accounts") {
                    CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                        otherServices.forEachIndexed { index, service ->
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
                                    onClick = {
                                        if (state == SessionState.ACTIVE) onLogout(id) else onOpenService(id)
                                    },
                                )
                                TextButton(
                                    onClick = {
                                        if (state == SessionState.ACTIVE) onLogout(id) else onOpenService(id)
                                    },
                                ) {
                                    Text(actionLabel(state))
                                }
                            }
                            if (index != otherServices.lastIndex) Hairline()
                        }
                    }
                }
            }

            item(key = "menu-header") {
                SectionHeader(
                    title = "设置与更多",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "menu") {
                CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    CampusListItem(
                        title = "外观",
                        subtitle = "主题色 · 深浅 · 界面风格",
                        glyph = "外",
                        accentArgb = 0xFF3A86FF,
                        trailingText = "›",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = onOpenAppearance,
                    )
                    Hairline()
                    CampusListItem(
                        title = "桌面小组件",
                        subtitle = "下一节课 · 今明课表（后续版本）",
                        glyph = "件",
                        accentArgb = 0xFF4FA3C4,
                        trailingText = "›",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = onOpenWidgets,
                    )
                    Hairline()
                    CampusListItem(
                        title = "备份与恢复",
                        subtitle = "课表与设置的本机备份（后续版本）",
                        glyph = "备",
                        accentArgb = 0xFF8B7CF6,
                        trailingText = "›",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = onOpenBackup,
                    )
                    Hairline()
                    CampusListItem(
                        title = "关于",
                        subtitle = "版本 ${AppInfo.VERSION_NAME} · 开发者 · 检查更新",
                        glyph = "关",
                        accentArgb = 0xFF6488C4,
                        trailingText = "›",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = onOpenAbout,
                    )
                }
            }
            item(key = "footer") {
                Spacer(modifier = Modifier.height(6.dp))
                FooterNote("${AppInfo.NAME} · ${AppInfo.VERSION_NAME} · 账号与数据仅保存在本机")
            }
        }
    }
}

/** 顶部默认主账号卡：学习通（参考不高山上 LoginStatusCard：大头像 + 状态 + 操作） */
@Composable
private fun PrimaryAccountCard(
    state: SessionState,
    accountName: String?,
    onOpen: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CampusCard(modifier = modifier, contentPadding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphBadge(glyph = "学", accentArgb = 0xFFE8633F, size = 56.dp, fontSize = 22)
            Spacer(modifier = Modifier.width(14.dp))
            androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "学习通",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    StateTag(text = stateLabel(state), tone = stateTone(state))
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        state == SessionState.ACTIVE && !accountName.isNullOrBlank() -> accountName
                        state == SessionState.ACTIVE -> "已登录 · 课表、作业与签到已同步"
                        state == SessionState.EXPIRED -> "登录态已过期，重新登录后同步课表"
                        else -> "默认账号：登录后同步课表、作业、签到与晚点名"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (state == SessionState.ACTIVE) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onOpen) { Text("打开学习通") }
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(onClick = onLogout) { Text("退出登录") }
            }
        } else {
            Button(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
                Text(if (state == SessionState.EXPIRED) "重新登录学习通" else "登录学习通")
            }
        }
    }
}
