package com.campushub.feature.daomeng

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusTopBar
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LabelValueRow
import com.campushub.core.designsystem.Pill
import com.campushub.core.designsystem.SectionHeader
import com.campushub.service.daomeng.protocol.DaomengActivity
import com.campushub.service.daomeng.protocol.DaomengActivityDetail
import com.campushub.service.daomeng.protocol.DaomengWebClient
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

@Composable
fun DaomengFlow(client: DaomengWebClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val controller = remember { DaomengController(client, scope) }
    if (controller.detailTarget != null) {
        BackHandler { controller.closeDetail() }
        DaomengDetailScreen(controller = controller)
        return
    }
    when (controller.stage) {
        DaomengStage.BOOT -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        DaomengStage.LOGIN -> DaomengLoginScreen(controller = controller, onBack = onBack)
        DaomengStage.HOME -> {
            BackHandler { onBack() }
            DaomengHomeScreen(controller = controller, onBack = onBack)
        }
    }
}

@Composable
private fun DaomengLoginScreen(controller: DaomengController, onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { CampusTopBar(title = "到梦空间", subtitle = "扫码登录 · 第二课堂", onBack = onBack) }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            CampusCard {
                Text(
                    text = "用手机上的「到梦空间」App 扫一扫下面的二维码，并在手机上点确认登录。登录后可查看我报名/我签到的活动与学分成绩单。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Spacer(modifier = Modifier.height(16.dp))
            val qr = controller.qr
            if (qr == null) {
                Button(
                    onClick = { controller.requestQr() },
                    enabled = !controller.qrLoading,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (controller.qrLoading) "正在生成二维码…" else "获取登录二维码") }
            } else {
                val bitmap = remember(qr.qrText) { runCatching { renderQr(qr.qrText) }.getOrNull() }
                CampusCard {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "到梦空间登录二维码",
                                modifier = Modifier.size(220.dp),
                            )
                        } else {
                            Text("二维码生成失败，请刷新重试", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = controller.pollMessage ?: "等待扫码…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { controller.requestQr() }, enabled = !controller.qrLoading) { Text("刷新二维码") }
                            TextButton(onClick = { controller.cancelQr() }) { Text("收起") }
                        }
                    }
                }
            }
        }
        controller.qrError?.let { err ->
            item {
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        item {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "扫码只是登录授权，不会代替你做任何报名或签到操作。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun DaomengDetailScreen(controller: DaomengController) {
    val target = controller.detailTarget
    val detail = controller.detail
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item {
            CampusTopBar(
                title = "活动详情",
                subtitle = listOfNotNull(
                    detail?.statusText?.takeIf { it.isNotBlank() },
                    detail?.category?.takeIf { it.isNotBlank() },
                ).joinToString(" · ").ifBlank { "到梦空间 · 第二课堂" },
                onBack = { controller.closeDetail() },
            )
        }
        if (controller.detailError != null) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                CampusCard {
                    Text(
                        text = controller.detailError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = { controller.loadDetail() }) { Text("重试") }
                }
            }
        }
        if (detail == null) {
            if (target != null) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    CampusCard {
                        Text(
                            text = target.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            if (controller.detailLoading || controller.detailError == null) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                }
            }
        } else {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                CampusCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = detail.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (detail.statusText.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Pill(
                                text = detail.statusText,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    val signedUp = detail.signedUp
                    if (signedUp != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (signedUp) "报名状态：已报名" else "报名状态：未报名",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (signedUp) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                SectionHeader(title = "基本信息")
            }
            item {
                CampusCard {
                    val rows = buildList {
                        if (detail.startTime.isNotBlank() && detail.startTime != "暂无") add("活动时间" to "${detail.startTime} ~ ${detail.endTime}")
                        if (detail.joinStartTime.isNotBlank() && detail.joinStartTime != "暂无") {
                            add("报名时间" to listOf(detail.joinStartTime, detail.joinEndTime).filter { it.isNotBlank() && it != "暂无" }.joinToString(" ~ "))
                        }
                        add("活动地点" to detail.address)
                        if (detail.organizer.isNotBlank()) add("主办部落" to detail.organizer)
                        val org = listOf(detail.school, detail.college).filter { it.isNotBlank() }.joinToString(" / ")
                        if (org.isNotBlank()) add("所属单位" to org)
                        if (detail.category.isNotBlank()) add("活动分类" to detail.category)
                        if (detail.labels.isNotBlank()) add("活动标签" to detail.labels)
                        if (detail.quotaText.isNotBlank()) add("名额" to detail.quotaText)
                        if (detail.creditText.isNotBlank()) add("积分 / 学分" to detail.creditText)
                        if (detail.joinTip.isNotBlank()) add("报名要求" to detail.joinTip)
                    }
                    rows.forEachIndexed { idx, (k, v) ->
                        DaomengDetailRow(label = k, value = v)
                        if (idx != rows.lastIndex) Hairline()
                    }
                }
            }
            if (detail.content.isNotBlank()) {
                item {
                    SectionHeader(title = "活动内容")
                }
                item {
                    CampusCard {
                        Text(
                            text = detail.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            item {
                Text(
                    text = "活动详情来自到梦空间官方 Web 接口（activityrepublish），仅本机展示；报名、取消报名与签到请到官方 App 完成。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp, start = 4.dp, end = 4.dp),
                )
            }
        }
    }
}

private fun renderQr(text: String, size: Int = 560): ImageBitmap {
    val hints = mapOf(
        EncodeHintType.MARGIN to 1,
        EncodeHintType.CHARACTER_SET to "UTF-8",
    )
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val offset = y * size
        for (x in 0 until size) {
            pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}

@Composable
private fun DaomengHomeScreen(controller: DaomengController, onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item {
            CampusTopBar(
                title = "到梦空间",
                subtitle = controller.session?.let { "${it.name.ifBlank { "已登录" }} · 第二课堂" } ?: "第二课堂",
                onBack = onBack,
            )
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            CampusCard {
                Column {
                    Text(
                        text = "只读查询：我的报名、已签到、我关注的、活动详情与学分/成绩单。点击任意活动可查看详情；报名与签到请在官方 App 内完成。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "已报名 ${controller.joined.size} 项 · 已签到 ${controller.checkedIn.size} 项 · 关注 ${controller.focused.size} 项",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DaomengTabChip("报名", controller.tab == DaomengTab.JOINED) { controller.tab = DaomengTab.JOINED }
                DaomengTabChip("已签到", controller.tab == DaomengTab.CHECKED_IN) { controller.tab = DaomengTab.CHECKED_IN }
                DaomengTabChip("关注", controller.tab == DaomengTab.FOCUSED) { controller.tab = DaomengTab.FOCUSED }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { controller.refresh() }) { Text(if (controller.listLoading) "…" else "刷新") }
            }
        }
        controller.listError?.let { err ->
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        val list = when (controller.tab) {
            DaomengTab.JOINED -> controller.joined
            DaomengTab.CHECKED_IN -> controller.checkedIn
            DaomengTab.FOCUSED -> controller.focused
        }
        if (list.isEmpty()) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                CampusCard {
                    Text(
                        text = if (controller.listLoading) "正在加载…" else "暂无记录",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(count = list.size, key = { idx -> "${controller.tab}-${list[idx].aid}" }) { idx ->
                DaomengActivityCard(list[idx], onClick = { controller.openDetail(list[idx]) })
            }
        }
        item {
            Spacer(modifier = Modifier.height(10.dp))
            SectionHeader(
                title = "学分 / 成绩单",
                actionText = if (controller.creditLoading) "加载中…" else "刷新",
                onAction = { controller.loadCredits() },
            )
        }
        controller.creditError?.let { err ->
            item {
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        item {
            CampusCard {
                when {
                    controller.creditRows.isEmpty() -> Text(
                        text = if (controller.creditLoading) "正在加载…" else "暂无学分/成绩单记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> Column {
                        controller.creditRows.take(20).forEachIndexed { idx, (label, value) ->
                            LabelValueRow(label = label, value = value)
                            if (idx != controller.creditRows.take(20).lastIndex) Hairline()
                        }
                    }
                }
            }
        }
        item {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(onClick = { controller.logout() }, modifier = Modifier.fillMaxWidth()) { Text("退出登录") }
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("返回服务列表") }
        }
    }
}

@Composable
private fun DaomengDetailRow(label: String, value: String) {
    if (value.length <= 18) {
        LabelValueRow(label = label, value = value)
    } else {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun DaomengTabChip(label: String, active: Boolean, onClick: () -> Unit) {
    if (active) {
        Button(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text(label) }
    }
}

@Composable
private fun DaomengActivityCard(activity: DaomengActivity, onClick: () -> Unit) {
    CampusCard(modifier = Modifier.padding(vertical = 4.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activity.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOf(activity.organizer, activity.startTime, activity.endTime)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (activity.statusText.isNotBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Pill(
                    text = activity.statusText,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}
