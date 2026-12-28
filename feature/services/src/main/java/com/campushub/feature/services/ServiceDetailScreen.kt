package com.campushub.feature.services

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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.campushub.core.designsystem.BulletLine
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusTopBar
import com.campushub.core.designsystem.GlyphBadge
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.Pill
import com.campushub.core.designsystem.ReadinessPill
import com.campushub.core.designsystem.SectionHeader
import com.campushub.service.contract.Capability
import com.campushub.service.contract.ServiceDescriptor

@Composable
fun ServiceDetailScreen(
    descriptor: ServiceDescriptor,
    onBack: () -> Unit,
    onOpen: (() -> Unit)? = null,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            CampusTopBar(
                title = descriptor.name,
                subtitle = "${descriptor.category} · ${descriptor.readiness.label}",
                onBack = onBack,
            )
        }

        item {
            CampusCard(modifier = Modifier.padding(top = 6.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    GlyphBadge(
                        glyph = descriptor.glyph,
                        accentArgb = descriptor.accentArgb,
                        size = 56.dp,
                        fontSize = 22,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = descriptor.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = descriptor.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill(
                                text = descriptor.category,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            ReadinessPill(readiness = descriptor.readiness)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Hairline()
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "服务已注册、能力清单已声明；未验证的能力明确标注为“需抓包”。已就绪的服务可直接进入使用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (onOpen != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onOpen,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("打开${descriptor.name}")
                    }
                }
            }
        }

        item { SectionHeader(title = "功能与协议就绪度") }
        item {
            CampusCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                descriptor.capabilities.forEachIndexed { index, capability ->
                    CapabilityRow(capability = capability)
                    if (index != descriptor.capabilities.lastIndex) {
                        Hairline()
                    }
                }
            }
        }

        if (descriptor.captureItems.isNotEmpty()) {
            item { SectionHeader(title = "待抓包 / 暂未验证") }
            item {
                CampusCard {
                    descriptor.captureItems.forEach { capability ->
                        BulletLine(
                            text = "${capability.title}：${capability.detail}",
                            dotColor = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "抓包流程：官方 App 操作 → 电脑端 mitmproxy 录制 → 固化到本模块协议层 → 把就绪度改为“参考就绪”。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (!descriptor.notes.isNullOrBlank()) {
            item { SectionHeader(title = "边界说明") }
            item {
                CampusCard {
                    Text(
                        text = descriptor.notes.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { SectionHeader(title = "协议参考来源") }
        item {
            CampusCard {
                descriptor.sourceRefs.forEach { source ->
                    BulletLine(text = source)
                }
            }
        }

        item {
            Text(
                text = "纯本地模块 · 不经过任何自建服务器",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 18.dp),
            )
        }
    }
}

@Composable
private fun CapabilityRow(capability: Capability) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = capability.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            ReadinessPill(readiness = capability.readiness)
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = capability.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
