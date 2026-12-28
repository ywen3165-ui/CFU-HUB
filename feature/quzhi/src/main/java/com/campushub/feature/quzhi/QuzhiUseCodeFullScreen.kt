package com.campushub.feature.quzhi

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.common.CampusResult
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.ErrorState
import com.campushub.core.designsystem.QrSurface
import com.campushub.core.designsystem.StateTag
import com.campushub.core.designsystem.StateTone
import com.campushub.service.quzhi.protocol.QzxyClient
import com.campushub.service.quzhi.protocol.QzxyUseCode

/**
 * 趣智校园洗澡使用码全屏页。
 *
 * - 只读展示当前使用码、开关状态与生效时间，不改码、不缓存图片；
 * - 页面开启 FLAG_SECURE，禁止截屏/录屏；
 * - 默认遮罩盖住使用码，点击后展开；离开页面自动恢复遮罩。
 */
@Composable
fun QuzhiUseCodeFullScreen(client: QzxyClient, onBack: () -> Unit) {
    var useCode by remember { mutableStateOf<QzxyUseCode?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var revealed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableStateOf(0) }

    SecureBrightWindow()

    LaunchedEffect(reloadKey) {
        loading = true
        when (val result = client.useCode()) {
            is CampusResult.Success -> {
                useCode = result.data
                error = null
            }
            is CampusResult.Failure -> {
                useCode = null
                error = result.message
            }
        }
        loading = false
    }

    CampusPageScaffold(
        title = "洗澡码",
        subtitle = "趣智校园 · 使用码",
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val code = useCode?.code
                    if (revealed && !code.isNullOrEmpty()) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = Color(0xFF111111))) {
                                    append(code.dropLast(3))
                                }
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                                    append(code.takeLast(3))
                                }
                            },
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center,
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
                                text = when {
                                    loading && useCode == null -> "正在读取…"
                                    code.isNullOrEmpty() -> "尚未领取使用码"
                                    else -> "点击展开"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFF111111),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val info = useCode
            if (info != null) {
                StateTag(
                    text = if (info.enabled) "使用码已开启" else "使用码已关闭",
                    tone = if (info.enabled) StateTone.POSITIVE else StateTone.WARNING,
                )
                if (info.startTime.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "生效时间 ${info.startTime}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "在热水器物理键盘输入此码",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "仅限本人使用，请勿截图转发",
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            error?.let { message ->
                Spacer(modifier = Modifier.height(12.dp))
                ErrorState(
                    message = message,
                    onRetry = { reloadKey += 1 },
                )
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
