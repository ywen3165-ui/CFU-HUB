package com.campushub.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.campushub.core.designsystem.BulletLine
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.GlyphBadge
import com.campushub.core.designsystem.MetricBlock
import com.campushub.core.designsystem.ReadinessPill
import com.campushub.core.designsystem.SectionHeader
import com.campushub.core.designsystem.ThickSpacer
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.Capability
import com.campushub.service.contract.Readiness
import java.time.LocalDate

@Composable
fun HomeScreen(
    services: List<CampusService>,
    onServiceClick: (String) -> Unit,
    onAllServices: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val dateText = remember(today) {
        "${today.monthValue} 月 ${today.dayOfMonth} 日 · ${weekdayCn(today)}"
    }
    val readyCount = remember(services) {
        services.count { it.descriptor.readiness == Readiness.REFERENCE_READY }
    }
    val captureItems = remember(services) {
        services.flatMap { service ->
            service.descriptor.capabilities
                .filter { it.readiness == Readiness.CAPTURE_REQUIRED }
                .map { service.descriptor.name to it }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            Column(modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)) {
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "校园通",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "${services.size} 个校园服务，一个本地客户端",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            CampusCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricBlock(
                        value = services.size.toString(),
                        label = "已注册服务",
                        modifier = Modifier.weight(1f),
                    )
                    MetricBlock(
                        value = readyCount.toString(),
                        label = "协议参考就绪",
                        modifier = Modifier.weight(1f),
                    )
                    MetricBlock(
                        value = captureItems.size.toString(),
                        label = "待抓包接口",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "当前阶段 M0：工程骨架、服务契约与占位能力已就绪，协议接入从学习通开始。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionHeader(
                title = "常用服务",
                actionText = "全部",
                onAction = onAllServices,
            )
        }

        item {
            CampusCard(contentPadding = PaddingValues(12.dp)) {
                ServiceGrid(services = services, onServiceClick = onServiceClick)
            }
        }

        item { ThickSpacer(8.dp) }

        if (captureItems.isNotEmpty()) {
            item { SectionHeader(title = "待抓包清单") }
            item {
                CampusCard {
                    captureItems.forEachIndexed { index, (serviceName, capability) ->
                        CaptureRow(serviceName = serviceName, capability = capability)
                        if (index != captureItems.lastIndex) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "这些能力接口与 UI 已预留；拿到手机后逐个抓包补齐，不需要改架构。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { ThickSpacer(8.dp) }
        }

        item { SectionHeader(title = "接入原则") }
        item {
            CampusCard {
                BulletLine(text = "纯本地：账号、Cookie 与课表数据只存本机，凭证用 Android Keystore 加密。")
                BulletLine(text = "仅本人辅助：签到、报名、开阀都由你手动确认后发起，不做代签、代跑、模拟定位。")
                BulletLine(text = "缺口留占位：公开协议不足的能力标为“需抓包”，不让未知接口阻塞其他模块。")
            }
        }
    }
}

@Composable
private fun CaptureRow(
    serviceName: String,
    capability: Capability,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = capability.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "$serviceName · ${capability.detail}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        ReadinessPill(readiness = capability.readiness)
    }
}

@Composable
private fun ServiceGrid(
    services: List<CampusService>,
    onServiceClick: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        services.chunked(4).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                row.forEach { service ->
                    val descriptor = service.descriptor
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onServiceClick(descriptor.id) }
                            .padding(vertical = 10.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GlyphBadge(glyph = descriptor.glyph, accentArgb = descriptor.accentArgb)
                        Text(
                            text = descriptor.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }
                repeat(4 - row.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun weekdayCn(date: LocalDate): String = when (date.dayOfWeek.value) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    else -> "周日"
}
