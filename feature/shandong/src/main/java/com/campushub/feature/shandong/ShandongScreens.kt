package com.campushub.feature.shandong

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusTopBar
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LabelValueRow
import com.campushub.core.designsystem.SectionHeader
import com.campushub.service.shandong.protocol.ShandongCaptcha
import com.campushub.service.shandong.protocol.ShandongClient
import com.campushub.service.shandong.protocol.ShandongFence
import com.campushub.service.shandong.protocol.ShandongRunRecord
import com.campushub.service.shandong.protocol.ShandongRows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import kotlin.math.roundToInt

@Composable
fun ShandongFlow(client: ShandongClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val controller = remember { ShandongController(client, scope) }
    when (controller.stage) {
        ShandongStage.BOOT -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        ShandongStage.LOGIN -> ShandongLoginScreen(controller = controller, onBack = onBack)
        ShandongStage.HOME -> {
            BackHandler { onBack() }
            ShandongHomeScreen(controller = controller, onBack = onBack)
        }
    }
}

@Composable
private fun ShandongLoginScreen(controller: ShandongController, onBack: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val smsMode = controller.loginMode == ShandongLoginMode.SMS
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item { CampusTopBar(title = "闪动校园", subtitle = "阳光跑记录查询 · 仅本机使用", onBack = onBack) }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            CampusCard {
                Text(
                    text = "只读：个人信息、跑步统计、阳光跑记录、校园围栏。不提供模拟轨迹、代跑、模拟定位，也不会上传任何跑步打卡数据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (smsMode) {
                    Button(onClick = { controller.switchMode(ShandongLoginMode.SMS) }) { Text("验证码登录") }
                } else {
                    OutlinedButton(onClick = { controller.switchMode(ShandongLoginMode.SMS) }) { Text("验证码登录") }
                }
                if (!smsMode) {
                    Button(onClick = { controller.switchMode(ShandongLoginMode.PASSWORD) }) { Text("密码登录") }
                } else {
                    OutlinedButton(onClick = { controller.switchMode(ShandongLoginMode.PASSWORD) }) { Text("密码登录") }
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
        if (!smsMode) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码（8–16 位）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (smsMode) {
            if (controller.smsSent) {
                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit).take(8) },
                        label = { Text("短信验证码") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { controller.loginWithSms(phone, code) },
                        enabled = !controller.loginBusy && phone.length >= 11 && code.length >= 4,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (controller.loginBusy) "登录中…" else "验证码登录") }
                }
            }
            item {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { controller.requestCaptcha() },
                    enabled = !controller.captchaLoading && !controller.loginBusy && phone.length >= 11,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            controller.captchaLoading -> "正在获取滑块…"
                            controller.smsSent -> "重新获取验证码"
                            controller.captcha != null -> "重新获取滑块"
                            else -> "获取验证码"
                        },
                    )
                }
            }
        } else {
            item {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { controller.requestCaptcha() },
                    enabled = !controller.captchaLoading && !controller.loginBusy && phone.length >= 11 && password.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            controller.captchaLoading -> "正在获取滑块…"
                            controller.captcha != null -> "重新获取滑块"
                            else -> "获取滑块并登录"
                        },
                    )
                }
            }
        }
        controller.captchaError?.let { err ->
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        controller.captcha?.let { challenge ->
            item {
                Spacer(modifier = Modifier.height(10.dp))
                CaptchaPuzzle(
                    challenge = challenge,
                    busy = controller.loginBusy,
                    actionLabel = if (smsMode) "验证并发送验证码" else "验证并登录",
                    onSolved = { x ->
                        if (smsMode) controller.submitSms(phone, x) else controller.loginWithPassword(phone, password, x)
                    },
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
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "登录前需要先滑对拼图（与官方 App 一致的人机验证）；验证码短信会发到绑定手机，若输入法自动复制了验证码，可长按输入框点“粘贴”。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CaptchaPuzzle(
    challenge: ShandongCaptcha,
    busy: Boolean,
    actionLabel: String,
    onSolved: (Double) -> Unit,
) {
    val bg = rememberBitmap(challenge.bgUrl)
    val piece = rememberBitmap(challenge.pieceUrl)
    var fraction by remember(challenge.token) { mutableStateOf(0.3f) }
    CampusCard {
        if (bg == null || piece == null) {
            Text(
                text = "正在加载滑块图片…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@CampusCard
        }
        Text(
            text = "拖动滑块，让拼图块对准背景缺口，然后点“$actionLabel”",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val boxW = with(density) { maxWidth.toPx() }
            val bgHeight = boxW * bg.height / bg.width
            val pieceW = boxW * piece.width / bg.width
            val pieceH = boxW * piece.height / bg.width
            val maxOffset = (boxW - pieceW).coerceAtLeast(0f)
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(density) { bgHeight.toDp() }),
                ) {
                    Image(
                        bitmap = bg,
                        contentDescription = "滑块背景",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(with(density) { bgHeight.toDp() }),
                    )
                    Image(
                        bitmap = piece,
                        contentDescription = "拼图块",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .offset { IntOffset((maxOffset * fraction).roundToInt(), 0) }
                            .size(
                                width = with(density) { pieceW.toDp() },
                                height = with(density) { pieceH.toDp() },
                            ),
                    )
                }
                Slider(
                    value = fraction,
                    onValueChange = { fraction = it },
                    enabled = !busy,
                )
                Button(
                    onClick = { onSolved(fraction * (bg.width - piece.width).toDouble()) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (busy) "处理中…" else actionLabel) }
                Text(
                    text = "当前拼图块左边缘位置：${"%.1f".format(fraction * (bg.width - piece.width))} / ${bg.width - piece.width} px",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ShandongRecordsSection(
    records: List<ShandongRunRecord>?,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
) {
    Column {
        SectionHeader(
            title = "阳光跑记录（最近 ${records?.size ?: 20} 条）",
            actionText = if (loading) "加载中…" else "刷新",
            onAction = onRefresh,
        )
        CampusCard {
            when {
                records == null && !error.isNullOrBlank() -> Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                records == null -> Text(
                    text = if (loading) "正在加载…" else "未加载（点刷新重试）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                records.isEmpty() -> Text(
                    text = "暂无阳光跑记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Column {
                    records.forEachIndexed { index, rec ->
                        Text(
                            text = rec.time + " · " + rec.status,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (rec.valid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${rec.distance} · ${rec.duration} · 配速 ${rec.pace}/公里",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = rec.steps + " · 只读展示，不会修改或补录",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (index != records.lastIndex) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Hairline()
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShandongFencesSection(
    fences: List<ShandongFence>?,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
) {
    Column {
        SectionHeader(
            title = "校园围栏",
            actionText = if (loading) "加载中…" else "刷新",
            onAction = onRefresh,
        )
        CampusCard {
            when {
                fences == null && !error.isNullOrBlank() -> Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                fences == null -> Text(
                    text = if (loading) "正在加载…" else "未加载（点刷新重试）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                fences.isEmpty() -> Text(
                    text = "暂无围栏数据",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Column {
                    fences.forEachIndexed { index, fence ->
                        Text(
                            text = fence.name + " · " + fence.campus,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (fence.open) "当前开放" else "当前关闭",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (fence.open) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = fence.requirement,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "开放时间：" + fence.hours,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "中心坐标：" + fence.center,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (index != fences.lastIndex) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Hairline()
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberBitmap(url: String): ImageBitmap? {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                // 服务端返回的是 http:// CDN 地址，Android 9+ 默认禁明文；同一 CDN 支持 https，直接升级
                val safeUrl = url.replaceFirst("http://", "https://")
                URL(safeUrl).openStream().use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    return bitmap
}

@Composable
private fun ShandongHomeScreen(controller: ShandongController, onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
    ) {
        item {
            CampusTopBar(
                title = "闪动校园",
                subtitle = controller.session?.let { it.userName.ifBlank { "已登录" } + " · " + it.phone } ?: "阳光跑",
                onBack = onBack,
            )
        }
        item {
            Spacer(modifier = Modifier.height(4.dp))
            CampusCard {
                Text(
                    text = "只读查询：不提供模拟轨迹、代跑、模拟定位，不会提交跑步打卡。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            ShandongSection(
                title = "个人信息",
                rows = controller.profile,
                loading = controller.loadingSection == "profile",
                error = controller.sectionErrors["profile"],
                onRefresh = { controller.loadProfile() },
            )
        }
        item {
            ShandongSection(
                title = "跑步统计",
                rows = controller.summary,
                loading = controller.loadingSection == "summary",
                error = controller.sectionErrors["summary"],
                onRefresh = { controller.loadSummary() },
            )
        }
        item {
            ShandongRecordsSection(
                records = controller.sunRecords,
                loading = controller.loadingSection == "records",
                error = controller.sectionErrors["records"],
                onRefresh = { controller.loadSunRecords() },
            )
        }
        item {
            ShandongFencesSection(
                fences = controller.fences,
                loading = controller.loadingSection == "fences",
                error = controller.sectionErrors["fences"],
                onRefresh = { controller.loadFences() },
            )
        }
        item {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(onClick = { controller.refreshAll() }, modifier = Modifier.fillMaxWidth()) { Text("刷新全部") }
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = { controller.logout() }, modifier = Modifier.fillMaxWidth()) { Text("退出登录") }
        }
        item {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("返回服务列表") }
        }
    }
}

@Composable
private fun ShandongSection(
    title: String,
    rows: ShandongRows?,
    loading: Boolean,
    error: String? = null,
    onRefresh: () -> Unit,
) {
    Column {
        SectionHeader(title = title, actionText = if (loading) "加载中…" else "刷新", onAction = onRefresh)
        CampusCard {
            when {
                rows == null && !error.isNullOrBlank() -> Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                rows == null -> Text(
                    text = if (loading) "正在加载…" else "未加载（下拉或点刷新）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                rows.rows.isEmpty() -> Text(
                    text = "暂无数据",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Column {
                    rows.rows.take(16).forEachIndexed { index, (label, value) ->
                        LabelValueRow(label = label, value = value)
                        if (index != rows.rows.take(16).lastIndex) Hairline()
                    }
                }
            }
        }
    }
}
