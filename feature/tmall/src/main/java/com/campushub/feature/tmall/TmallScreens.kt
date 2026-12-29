package com.campushub.feature.tmall

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusTopBar
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LabelValueRow
import com.campushub.core.designsystem.Pill
import com.campushub.core.designsystem.SectionHeader
import com.campushub.service.tmall.protocol.TmallClipboardCookieExtractor
import com.campushub.service.tmall.protocol.TmallClient
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val OFFICIAL_TMALL_PACKAGE = "com.tmall.campus.and"

/** 进程内记住已「导入 / 忽略」过的剪贴板内容哈希，避免来回切页/切后台反复弹提示；不保存原文 */
private object TmallClipboardMemo {
    var handledHash: Int? = null
}

@Composable
fun TmallFlow(client: TmallClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val controller = remember { TmallController(client, scope) }
    when (controller.stage) {
        TmallStage.BOOT -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        TmallStage.HOME -> {
            BackHandler { onBack() }
            TmallHomeScreen(controller = controller, onBack = onBack)
        }
    }
}

@Composable
private fun TmallHomeScreen(controller: TmallController, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var showImport by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var showReimport by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var deviceInput by remember { mutableStateOf("") }
    var clipboardOffer by remember { mutableStateOf<String?>(null) }

    fun dismissClipboardOffer() {
        clipboardOffer?.let { TmallClipboardMemo.handledHash = it.hashCode() }
        clipboardOffer = null
    }

    fun importClipboardText(text: String) {
        clipboardOffer = null
        if (text.isNotBlank()) TmallClipboardMemo.handledHash = text.hashCode()
        controller.importFromClipboard(text)
    }

    // ON_RESUME 时自动检查剪贴板（每次回到页面只读一次；已登录不打扰；同一内容只提示一次）
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (controller.loggedIn || controller.busy || showScanner) return@LifecycleEventObserver
                scope.launch {
                    // Android 10+ 要窗口获得焦点后才允许读剪贴板，稍等片刻
                    delay(350)
                    if (controller.loggedIn || controller.busy || showScanner || clipboardOffer != null) return@launch
                    val text = readClipboardText(context)
                    if (text.isBlank() || text.hashCode() == TmallClipboardMemo.handledHash) return@launch
                    val hasCookie2 = withContext(Dispatchers.Default) {
                        TmallClipboardCookieExtractor.hasCookie2(text)
                    }
                    if (hasCookie2) clipboardOffer = text
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun decodeAndImport(uri: Uri) {
        controller.setNotice("正在识别二维码…")
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { decodeQrFromUri(context, uri) }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                controller.setNotice("未识别到二维码，请换一张清晰的图片，或在下方手动输入设备号", true)
            } else {
                controller.importDevice(text)
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) decodeAndImport(uri)
    }

    if (showScanner) {
        QrScannerScreen(
            onDecoded = { text ->
                showScanner = false
                controller.importDevice(text)
            },
            onCancel = { showScanner = false },
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item {
            CampusTopBar(
                title = "天猫校园",
                subtitle = "直饮水机 · 扫码解锁后按机器「出水」键接水",
                onBack = onBack,
            )
        }
        clipboardOffer?.let { offer ->
            item {
                Spacer(modifier = Modifier.height(6.dp))
                CampusCard {
                    Text(
                        text = "检测到剪贴板里的天猫校园登录态，是否导入？",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "只在本机加密保存，不会上传。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { dismissClipboardOffer() }) { Text("忽略") }
                        Spacer(modifier = Modifier.width(4.dp))
                        Button(
                            onClick = {
                                clipboardOffer = null
                                importClipboardText(offer)
                            },
                            enabled = !controller.busy,
                        ) { Text("导入") }
                    }
                }
            }
        }
        controller.notice?.let { message ->
            item {
                Spacer(modifier = Modifier.height(6.dp))
                CampusCard {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (controller.noticeIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (controller.loginExpired && controller.loggedIn) {
            item {
                Spacer(modifier = Modifier.height(6.dp))
                CampusCard {
                    Text(
                        text = "登录态可能已过期（约 24 天有效），请重新导入天猫校园 Cookie。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // 登录态
        item { SectionHeader(title = "登录态") }
        item {
            CampusCard {
                if (controller.loggedIn) {
                    Text(
                        text = "已登录 · 已保存 ${controller.cookieCount} 个 Cookie",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "有效期约 24 天，过期后重新导入即可",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { showReimport = true }, enabled = !controller.busy) { Text(if (controller.busy) "处理中…" else "重新导入") }
                        TextButton(onClick = { controller.clearSession() }, enabled = !controller.busy) { Text("清除") }
                    }
                } else {
                    Text(
                        text = "未登录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "登录态来自官方天猫校园 App，复制含 cookie2 的 Cookie 即可导入",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { importClipboardText(readClipboardText(context)) },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (controller.busy) "读取中…" else "从剪贴板导入登录态") }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { openOfficialTmall(context) },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("打开官方天猫校园") }
                    Spacer(modifier = Modifier.height(2.dp))
                    LinkRow(text = "如何获取登录态？", onClick = { showHelp = true })
                    LinkRow(text = "高级：手动粘贴 Cookie", onClick = { showImport = true })
                }
            }
        }

        // 扫码 / 输入设备号
        item { SectionHeader(title = "扫码导入饮水机") }
        item {
            CampusCard {
                Button(
                    onClick = { showScanner = true },
                    enabled = !controller.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("扫描设备二维码") }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { galleryLauncher.launch("image/*") },
                    enabled = !controller.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("从相册选二维码图片") }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = deviceInput,
                    onValueChange = { deviceInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("设备号 / 二维码内容（tmxy… 或 9 位设备号）") },
                    placeholder = { Text("如 tmxy869451084947543 或 630102040") },
                    singleLine = true,
                    enabled = !controller.busy,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { controller.importDevice(deviceInput) },
                    enabled = deviceInput.isNotBlank() && !controller.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (controller.busy) "查询中…" else "查询并导入设备") }
                if (controller.busy) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.width(16.dp).height(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "正在处理，请稍候…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 当前解锁订单
        controller.currentOrder?.let { order ->
            item { SectionHeader(title = "当前接水") }
            item {
                CampusCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = order.deviceName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "已解锁 · 等待你在饮水机上按「开始/出水」键",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Pill(
                            text = "已解锁",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Hairline()
                    Spacer(modifier = Modifier.height(4.dp))
                    LabelValueRow(label = "设备编号", value = order.resNo)
                    if (order.isvOrderId.isNotBlank()) {
                        Hairline()
                        LabelValueRow(label = "订单号", value = order.isvOrderId)
                    }
                    Hairline()
                    LabelValueRow(label = "解锁时间", value = formatTime(order.unlockedAt))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "接完水后在机器上按「暂停/结束」，或点下方按钮发送暂停/结束指令（暂停后需重新解锁才能再用，resume 不可用）；不按键则超时按 0 元自动结单。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { controller.stopWater() },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (controller.busy) "发送中…" else "暂停 / 结束接水") }
                    TextButton(
                        onClick = { controller.dismissOrder() },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("清除本地订单提示（机器已超时/已自行结束）") }
                }
            }
        }

        // 设备列表
        item {
            SectionHeader(
                title = "我的饮水机${if (controller.devices.isNotEmpty()) "（${controller.devices.size}）" else ""}",
            )
        }
        if (controller.devices.isEmpty()) {
            item {
                CampusCard {
                    Text(
                        text = "还没有饮水机。点上方「扫描设备二维码」对准饮水机上的二维码扫一下，或手动输入设备号即可导入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(controller.devices, key = { it.resNo }) { device ->
            val activeHere = controller.currentOrder?.resNo == device.resNo
            val workingHere = controller.busyDeviceResNo == device.resNo
            CampusCard(modifier = Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (device.location.isNotBlank()) {
                            Text(
                                text = device.location,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "编号 ${device.resNo} · " +
                                if (device.lastUsedAt > 0) "上次 ${formatTime(device.lastUsedAt)}" else "还没用过",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (activeHere) {
                        Pill(
                            text = "接水中",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (activeHere) {
                        OutlinedButton(
                            onClick = { controller.stopWater() },
                            enabled = !controller.busy,
                            modifier = Modifier.weight(1f),
                        ) { Text(if (workingHere) "发送中…" else "暂停 / 结束接水") }
                    } else {
                        Button(
                            onClick = { controller.unlock(device) },
                            enabled = !controller.busy && controller.loggedIn && controller.currentOrder == null,
                            modifier = Modifier.weight(1f),
                        ) { Text(if (workingHere) "解锁中…" else "解锁接水") }
                    }
                    TextButton(
                        onClick = { controller.removeDevice(device.resNo) },
                        enabled = !controller.busy,
                    ) { Text("移除") }
                }
            }
        }

        item {
            Text(
                text = "流程：扫码/输入设备号 → 查设备（resNo）→ 解锁接水（mtop device.water.start）→ 在饮水机上按「开始/出水」键 → 接完按「暂停/结束」（device.water.stop）。接水免费（0 元自动结单），只支持直饮水机；解锁与暂停/结束都由你点击确认后才会发送。协议参考 lmc2007/TMallKey。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 14.dp, start = 4.dp, end = 4.dp),
            )
        }
    }

    if (showImport) {
        ImportCookieDialog(
            busy = controller.busy,
            onDismiss = { if (!controller.busy) showImport = false },
            onImport = { text ->
                controller.importCookies(text)
                showImport = false
            },
        )
    }

    if (showHelp) {
        LoginHelpDialog(
            busy = controller.busy,
            onDismiss = { showHelp = false },
            onOpenOfficial = {
                showHelp = false
                openOfficialTmall(context)
            },
            onReadFromDevice = {
                showHelp = false
                controller.importFromDevice(context)
            },
        )
    }

    if (showReimport) {
        ReimportDialog(
            busy = controller.busy,
            cookieCount = controller.cookieCount,
            onDismiss = { if (!controller.busy) showReimport = false },
            onFromClipboard = {
                showReimport = false
                importClipboardText(readClipboardText(context))
            },
            onManualPaste = {
                showReimport = false
                showImport = true
            },
            onFromDevice = {
                showReimport = false
                controller.importFromDevice(context)
            },
        )
    }
}

@Composable
private fun LinkRow(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "›",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LoginHelpDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onOpenOfficial: () -> Unit,
    onReadFromDevice: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("如何获取登录态？") },
        text = {
            Column {
                Text(
                    text = "1. 在「官方天猫校园」App 登录（点下方按钮可直接打开）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "2. 用抓包工具（如 mitmproxy）抓任意一条 share.confong.cn 请求，复制请求头里的 Cookie（必须含 cookie2）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "3. 回到这里点「从剪贴板导入登录态」，会自动识别并提取。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "登录态只在本机 Keystore 加密保存，不会上传到任何服务器；有效期约 24 天。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(onClick = onReadFromDevice, enabled = !busy) {
                    Text("已 root：直接从官方 App 读取")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        },
        dismissButton = {
            TextButton(onClick = onOpenOfficial, enabled = !busy) { Text("打开官方天猫校园") }
        },
    )
}

@Composable
private fun ReimportDialog(
    busy: Boolean,
    cookieCount: Int,
    onDismiss: () -> Unit,
    onFromClipboard: () -> Unit,
    onManualPaste: () -> Unit,
    onFromDevice: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("重新导入登录态") },
        text = {
            Column {
                Text(
                    text = "当前已保存 $cookieCount 个 Cookie，选择导入方式：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onFromClipboard,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("从剪贴板导入登录态") }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onManualPaste,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("高级：手动粘贴 Cookie") }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onFromDevice,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("从官方天猫校园读取（需 root）") }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        },
    )
}

@Composable
private fun ImportCookieDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("高级：手动粘贴 Cookie") },
        text = {
            Column {
                Text(
                    text = "在已登录天猫校园的请求头里复制完整 Cookie（需包含 .confong.cn 域的 cookie2，建议同时带上 _m_h5_tk）。只保存在本机 Keystore 加密存储中。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Cookie（cookie2=...; _m_h5_tk=...）") },
                    placeholder = { Text("cookie2=...; _m_h5_tk=...; _tb_token_=...") },
                    minLines = 4,
                    maxLines = 8,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onImport(text) },
                enabled = text.isNotBlank() && !busy,
            ) { Text("导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        },
    )
}

/** 读取剪贴板纯文本；不记录日志。Android 10+ 仅在窗口有焦点时可读，失败返回空串。 */
private fun readClipboardText(context: Context): String = runCatching {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = manager.primaryClip ?: return ""
    if (clip.itemCount <= 0) return ""
    clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
}.getOrDefault("")

/** 打开官方天猫校园（未安装则提示并尝试跳应用市场，不崩溃） */
private fun openOfficialTmall(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(OFFICIAL_TMALL_PACKAGE)
    if (launch != null) {
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (runCatching { context.startActivity(launch) }.isSuccess) return
    }
    Toast.makeText(context, "未安装官方天猫校园，正在前往应用市场…", Toast.LENGTH_SHORT).show()
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$OFFICIAL_TMALL_PACKAGE"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(market) }.isFailure) {
        Toast.makeText(context, "无法打开应用市场，请在应用商店搜索「天猫校园」", Toast.LENGTH_LONG).show()
    }
}

private fun formatTime(ts: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ts))

/** 从相册图片中识别二维码（ZXing core，缩放至最长边 1600 内避免 OOM） */
private fun decodeQrFromUri(context: Context, uri: Uri): String? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return null
    val pixels = IntArray(w * h)
    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
    val source = RGBLuminanceSource(w, h, pixels)
    val bitmap = BinaryBitmap(HybridBinarizer(source))
    val hints = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    )
    return try {
        val reader = MultiFormatReader()
        reader.setHints(hints)
        reader.decode(bitmap).text
    } catch (_: Exception) {
        null
    }
}
