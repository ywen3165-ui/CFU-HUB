package com.campushub.feature.wanxiao

import android.graphics.Bitmap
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusTopBar
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LabelValueRow
import com.campushub.core.designsystem.Pill
import com.campushub.core.designsystem.SectionHeader
import com.campushub.service.wanxiao.protocol.WanxiaoClient
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun WanxiaoFlow(client: WanxiaoClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val controller = remember { WanxiaoController(client, scope) }
    when (controller.stage) {
        WanxiaoStage.BOOT -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        WanxiaoStage.LOGIN -> WanxiaoLoginScreen(controller = controller, onBack = onBack)
        WanxiaoStage.HOME -> {
            BackHandler { onBack() }
            WanxiaoHomeScreen(controller = controller, onBack = onBack)
        }
    }
}

@Composable
private fun WanxiaoLoginScreen(controller: WanxiaoController, onBack: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item { CampusTopBar(title = "完美校园", subtitle = "校园卡余额与流水 · 仅本机使用", onBack = onBack) }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            CampusCard {
                Text(
                    text = "只读查询：余额、消费流水。不提供充值、挂失、付款码；NFC 碰一碰刷卡留作后续。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (controller.loginMode == WanxiaoLoginMode.SMS) {
                    Button(onClick = { controller.switchLoginMode(WanxiaoLoginMode.SMS) }) { Text("验证码登录") }
                } else {
                    OutlinedButton(onClick = { controller.switchLoginMode(WanxiaoLoginMode.SMS) }) { Text("验证码登录") }
                }
                if (controller.loginMode == WanxiaoLoginMode.PASSWORD) {
                    Button(onClick = { controller.switchLoginMode(WanxiaoLoginMode.PASSWORD) }) { Text("密码登录") }
                } else {
                    OutlinedButton(onClick = { controller.switchLoginMode(WanxiaoLoginMode.PASSWORD) }) { Text("密码登录") }
                }
            }
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter(Char::isDigit).take(11) },
                label = { Text("手机号") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (controller.loginMode == WanxiaoLoginMode.PASSWORD) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { controller.loginWithPassword(phone, password) },
                    enabled = !controller.loginBusy && phone.length >= 7 && password.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (controller.loginBusy) "登录中…" else "登录") }
            }
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "如果本机从未用过完美校园官方 App，密码登录可能提示“新设备需要验证”，改用验证码登录一次即可把本机注册为受信设备。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = smsCode,
                        onValueChange = { smsCode = it.filter(Char::isDigit).take(6) },
                        label = { Text("短信验证码") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { controller.sendSmsCode(phone) },
                        enabled = !controller.loginBusy && phone.length >= 7,
                    ) { Text("获取验证码") }
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { controller.loginWithSms(phone, smsCode) },
                    enabled = !controller.loginBusy && phone.length >= 7 && smsCode.length >= 4,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (controller.loginBusy) "登录中…" else "验证码登录") }
            }
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "验证码登录会同时把本机的设备标识注册为受信设备；发送和提交需用同一次会话，请不要中途重启 App。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        controller.loginError?.let { err ->
            item {
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        controller.loginNotice?.let { notice ->
            item {
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun WanxiaoHomeScreen(controller: WanxiaoController, onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item {
            CampusTopBar(
                title = "完美校园",
                subtitle = controller.session?.let { "${it.name.ifBlank { "已登录" }} · ${it.phone}" } ?: "校园卡",
                onBack = onBack,
            )
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            CampusCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "校园卡余额",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val balance = controller.card?.balance
                        Text(
                            text = when {
                                controller.cardLoading && controller.card == null -> "加载中…"
                                balance != null -> "¥" + String.format(Locale.CHINA, "%.2f", balance)
                                controller.cardError != null -> "—"
                                else -> "—"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    OutlinedButton(onClick = { controller.refreshAll() }) { Text("刷新") }
                }
                controller.cardError?.let { err ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                val info = controller.card
                if (info != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Hairline()
                    if (info.name.isNotBlank()) LabelValueRow(label = "姓名", value = info.name)
                    if (info.studentNo.isNotBlank()) LabelValueRow(label = "学号", value = info.studentNo)
                    if (info.cardNo.isNotBlank()) LabelValueRow(label = "卡号", value = info.cardNo)
                }
            }
        }
        item {
            SectionHeader(
                title = "校园码",
                actionText = if (controller.campusCodeLoading) "生成中…" else "刷新",
                onAction = { controller.loadCampusCode(forceRefreshKey = true) },
            )
        }
        item {
            CampusCard {
                val code = controller.campusCode
                if (code == null) {
                    Text(
                        text = when {
                            controller.campusCodeLoading -> "正在生成校园码…"
                            controller.campusCodeError != null -> controller.campusCodeError.orEmpty()
                            else -> "暂无校园码"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (controller.campusCodeError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        var qr by remember(code.code) { mutableStateOf<Bitmap?>(null) }
                        LaunchedEffect(code.code) {
                            qr = runCatching { campusQrBitmap(code.code) }.getOrNull()
                        }
                        qr?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "完美校园码",
                                modifier = Modifier.size(220.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Text(
                            text = code.code,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "17 开头 26 位动态码 · 每分钟自动刷新\n仅限本人到店/扫码使用，请勿截图转发",
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (controller.campusCodeError != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = controller.campusCodeError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                if (code == null && controller.campusCodeLoading) {
                    Spacer(modifier = Modifier.height(8.dp))
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                }
            }
        }
        item {
            Text(
                text = "仅查询余额与流水和校园码展示；充值、挂失、改密等写操作均未实现。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
        item {
            SectionHeader(
                title = "消费流水 · 近 60 天",
                actionText = if (controller.tradesLoading) "加载中…" else "刷新",
                onAction = { controller.loadTrades() },
            )
        }
        when {
            controller.tradesError != null -> item {
                CampusCard {
                    Text(
                        text = controller.tradesError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            controller.trades.isNullOrEmpty() -> item {
                CampusCard {
                    Text(
                        text = if (controller.tradesLoading) "正在加载流水…" else "近 60 天没有消费流水。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> items(controller.trades.orEmpty(), key = { "${it.time}|${it.description}|${it.amount}|${it.termName}" }) { trade ->
                CampusCard(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = trade.description.ifBlank { "交易" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (trade.termName.isNotBlank() || trade.time.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = listOf(trade.termName, trade.time).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        val incoming = trade.description.contains("充值") || trade.description.contains("补助") || trade.description.contains("收入")
                        val amountText = (if (incoming) "+" else "-") + String.format(Locale.CHINA, "%.2f", kotlin.math.abs(trade.amount))
                        Pill(
                            text = amountText,
                            containerColor = if (incoming) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (incoming) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        )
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


private fun campusQrBitmap(code: String, size: Int = 560): Bitmap? {
    val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8")
    val matrix = QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, size, size, hints)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val row = y * size
        for (x in 0 until size) {
            pixels[row + x] = if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
    }
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, size, 0, 0, size, size)
    }
}
