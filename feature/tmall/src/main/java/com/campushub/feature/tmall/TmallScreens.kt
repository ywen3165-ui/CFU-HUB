package com.campushub.feature.tmall

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusTopBar
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LabelValueRow
import com.campushub.core.designsystem.Pill
import com.campushub.core.designsystem.SectionHeader
import com.campushub.service.tmall.protocol.TmallClient
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    var showImport by remember { mutableStateOf(false) }
    var showWebLogin by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var deviceInput by remember { mutableStateOf("") }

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

    if (showWebLogin) {
        TmallWebLoginScreen(
            onBack = { showWebLogin = false },
            onSaveCookies = { raw, onDone ->
                controller.importWebCookies(raw) { ok, message ->
                    if (ok) showWebLogin = false
                    onDone(ok, message)
                }
            },
            onUseManualImport = {
                showWebLogin = false
                showImport = true
            },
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
                        text = "登录态可能已过期（约 24 天有效），请重新网页登录或重新导入天猫校园 Cookie。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // 登录态
        item { SectionHeader(title = "登录态（Cookie）") }
        item {
            CampusCard {
                if (controller.loggedIn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "已导入登录态",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "已保存 ${controller.cookieCount} 个 Cookie · 有效期约 24 天",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { showImport = true }, enabled = !controller.busy) { Text("重新导入") }
                        TextButton(onClick = { controller.clearSession() }, enabled = !controller.busy) { Text("清除") }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { showWebLogin = true },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("重新网页登录") }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { controller.importFromDevice(context) },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (controller.busy) "读取中…" else "从官方天猫校园刷新登录态（需 root）") }
                } else {
                    Text(
                        text = "未导入天猫校园登录态",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "可先在 App 内网页登录（实验）：用淘宝/天猫校园账号密码、短信验证码或扫码登录，登录成功后会自动读取并保存登录态。该方式依赖网页自身行为，不保证一定能拿到天猫校园（.confong.cn）的 cookie2；失败时请用下方「导入登录态（Cookie）」手动粘贴（需含 .confong.cn 域的 cookie2）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { showWebLogin = true },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("网页登录（实验）") }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { showImport = true },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("导入登录态（Cookie）") }
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { controller.importFromDevice(context) },
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (controller.busy) "读取中…" else "从官方天猫校园读取（需 root，推荐）") }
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
        title = { Text("导入天猫校园登录态") },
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
