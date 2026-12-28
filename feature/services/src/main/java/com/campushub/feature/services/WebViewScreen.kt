package com.campushub.feature.services

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.campushub.core.designsystem.CampusPageScaffold

/**
 * 应用内官方网页（教务系统 / 学校官网）。
 * 只加载 https/http 页面，其它 scheme 交给系统处理；右上角可随时改用外部浏览器打开。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewScreen(
    url: String,
    title: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    val goBackOrFinish = {
        val w = webView
        if (w != null && w.canGoBack()) {
            w.goBack()
        } else {
            onBack()
        }
    }
    BackHandler { goBackOrFinish() }
    DisposableEffect(Unit) {
        onDispose { webView?.destroy() }
    }
    val host = remember(url) {
        runCatching { Uri.parse(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: url
    }
    CampusPageScaffold(
        title = title,
        subtitle = host,
        onBack = { goBackOrFinish() },
        actions = {
            TextButton(
                onClick = {
                    val target = webView?.url ?: url
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                    }
                },
            ) { Text("浏览器") }
        },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString().orEmpty()
                            if (target.startsWith("http://") || target.startsWith("https://")) return false
                            return runCatching {
                                view?.context?.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                                true
                            }.getOrDefault(true)
                        }

                    }
                    loadUrl(url)
                }.also { webView = it }
            },
        )
    }
}
