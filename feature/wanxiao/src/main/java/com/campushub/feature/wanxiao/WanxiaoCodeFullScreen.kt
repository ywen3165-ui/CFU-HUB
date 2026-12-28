package com.campushub.feature.wanxiao

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.campushub.core.common.CampusResult
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.ErrorState
import com.campushub.core.designsystem.QrSurface
import com.campushub.service.wanxiao.protocol.WanxiaoCampusCode
import com.campushub.service.wanxiao.protocol.WanxiaoClient
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay

/**
 * 完美校园校园码全屏页。
 *
 * - 进入时生成一次校园码，之后每 60 秒或在码窗口到期时自动重新生成；
 * - 二维码只在内存里生成，不保存图片；页面开启 FLAG_SECURE，禁止截屏/录屏；
 * - 默认遮罩盖住二维码，点击后展开；离开页面自动恢复遮罩。
 */
@Composable
fun WanxiaoCodeFullScreen(client: WanxiaoClient, onBack: () -> Unit) {
    var code by remember { mutableStateOf<WanxiaoCampusCode?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var revealed by remember { mutableStateOf(false) }
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    SecureBrightWindow()

    LaunchedEffect(Unit) {
        while (true) {
            loading = true
            client.restore()
            val result = client.campusCode()
            val end = when (result) {
                is CampusResult.Success -> {
                    code = result.data
                    error = null
                    result.data.windowEndMillis
                }
                is CampusResult.Failure -> {
                    error = result.message
                    null
                }
            }
            loading = false
            val deadline = if (end != null) {
                minOf(end, System.currentTimeMillis() + 60_000L)
            } else {
                System.currentTimeMillis() + 60_000L
            }
            delay((deadline - System.currentTimeMillis()).coerceAtLeast(1_000L))
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val bitmap = remember(code?.code, revealed) {
        val value = code?.code
        if (!revealed || value == null) null else runCatching { codeQrBitmap(value) }.getOrNull()
    }

    CampusPageScaffold(
        title = "校园码",
        subtitle = "完美校园 · 动态码自动刷新",
        onBack = onBack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            QrSurface(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.size(240.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = bitmap
                    if (revealed && bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "完美校园码",
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFF2F2F2))
                                .clickable { revealed = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (loading && code == null) "正在生成…" else "点击展开",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFF111111),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val current = code
            if (current != null && revealed) {
                Text(
                    text = current.code,
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                val remain = ((current.windowEndMillis - nowMillis) / 1000L).coerceAtLeast(0L)
                Text(
                    text = "剩余 $remain 秒",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "点击二维码展开后显示码与倒计时",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "仅限本人到店/扫码使用，请勿截图转发",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (loading) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "正在刷新校园码…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            error?.let { message ->
                Spacer(modifier = Modifier.height(12.dp))
                ErrorState(message = message)
            }
        }
    }
}

/** 页面级：禁止截屏/录屏 + 屏幕亮度拉满；离开页面时恢复 */
@Composable
private fun SecureBrightWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        if (window == null) {
            onDispose { }
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            window.attributes = window.attributes.apply { screenBrightness = 1f }
            onDispose {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                window.attributes = window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context != null) {
        if (context is Activity) return context
        context = (context as? ContextWrapper)?.baseContext
    }
    return null
}

private fun codeQrBitmap(code: String, size: Int = 560): Bitmap? {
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
