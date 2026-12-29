package com.campushub.feature.tmall

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.Hairline
import com.campushub.service.tmall.protocol.TmallWebCookies

/**
 * 应用内网页登录入口（方案 A，实验）。
 *
 * 调研结论（2026-12-29 用 curl 探测）：
 *  - `https://www.tmallcampus.com` / `https://www.confong.cn`：官方静态官网（「天猫校园官网」，无登录入口）；
 *    `https://m.tmallcampus.com` 502；`https://biz.confong.cn` / `https://share.confong.cn` 无登录页
 *    （`/xh` 只是「请使用天猫校园APP扫描二维码」静态引导页）。
 *  - `https://passport.confong.cn/`：返回空 HTML 的 SSO 后端，未登录访问即下发匿名 `.confong.cn` cookie2；
 *    `/login.html` 无参数返回 `系统错误`，`/login.htm` 302 到支付宝登录，均不适合直接作为 H5 入口。
 *  - `https://login.taobao.com/member/login.jhtml` 302 到 `https://login.m.taobao.com/login.htm`，
 *    最终落地 `https://login.m.taobao.com/havanaone/login/login.htm?bizEntrance=taobao_h5&bizName=taobao`，
 *    支持账号密码、短信验证码、扫码，是当前最接近官方 H5 登录的可用入口。
 *  - 不确定性：淘宝 H5 登录只保证下发 `.taobao.com` 域的 Cookie，是否同步下发 `.confong.cn` 的登录态
 *    cookie2 取决于天猫校园 Web SSO（且可能仍需官方 App 签名），所以方案 A 标为实验；拿不到时保留手动导入。
 */
private const val TMALL_WEB_LOGIN_URL =
    "https://login.m.taobao.com/login.htm?redirectURL=https%3A%2F%2Fwww.confong.cn%2F"

private const val ONLY_TAOBAO_MESSAGE =
    "已登录淘宝，但未获取到天猫校园 .confong.cn 的 cookie2。该网页可能依赖官方 App 签名，请改用「导入登录态（Cookie）」"

private sealed interface WebLoginPhase {
    data object Loading : WebLoginPhase
    data object Waiting : WebLoginPhase
    data object Saving : WebLoginPhase
    data object OnlyTaobao : WebLoginPhase
    data class Failed(val message: String) : WebLoginPhase
}

@Suppress("DEPRECATION")
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TmallWebLoginScreen(
    onBack: () -> Unit,
    onSaveCookies: (raw: String, onDone: (Boolean, String?) -> Unit) -> Unit,
    onUseManualImport: () -> Unit,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var phase by remember { mutableStateOf<WebLoginPhase>(WebLoginPhase.Loading) }
    var externalHint by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val latestOnSave by rememberUpdatedState(onSaveCookies)
    // 进入页面时的 confong cookie2 基线：匿名访问也会下发 cookie2，只有登录后值变化且出现淘宝登录 Cookie 才自动保存
    val baselineCookie2 = remember {
        runCatching {
            val cm = CookieManager.getInstance()
            TmallWebCookies.extract(TmallWebCookies.DEFAULT_ORIGINS.map { it to cm.getCookie(it) }).cookies["cookie2"]
        }.getOrNull()
    }

    /** 读取固定域 + 当前页面 origin 的 Cookie，合并判定；不打印 Cookie。manual=true 表示用户主动点「我已登录」 */
    fun detect(currentUrl: String?, manual: Boolean = false) {
        if (saving) return
        val cookieManager = CookieManager.getInstance()
        val origins = LinkedHashSet<String>().apply {
            addAll(TmallWebCookies.DEFAULT_ORIGINS)
            if (currentUrl != null && (currentUrl.startsWith("http://") || currentUrl.startsWith("https://"))) {
                val uri = runCatching { Uri.parse(currentUrl) }.getOrNull()
                val scheme = uri?.scheme
                val host = uri?.host
                if (!scheme.isNullOrBlank() && !host.isNullOrBlank()) add("$scheme://$host")
            }
        }
        val result = TmallWebCookies.extract(origins.map { it to cookieManager.getCookie(it) })
        val autoReady = TmallWebCookies.shouldAutoImport(baselineCookie2, result)
        when {
            result.hasConfongCookie2 && (autoReady || manual) -> {
                saving = true
                phase = WebLoginPhase.Saving
                runCatching { cookieManager.flush() }
                latestOnSave(result.rawCookieHeader()) { ok, message ->
                    saving = false
                    if (!ok) {
                        phase = WebLoginPhase.Failed(
                            message?.takeIf { it.isNotBlank() }
                                ?: "保存登录态失败，请点「我已登录，读取登录态」重试，或改用「导入登录态（Cookie）」手动粘贴。",
                        )
                    }
                }
            }
            result.hasTaobaoCookie2 && result.taobaoLoginHint -> phase = WebLoginPhase.OnlyTaobao
            manual -> phase = WebLoginPhase.Failed(
                "还没有检测到天猫校园登录态（.confong.cn 的 cookie2）。请确认已在上方完成登录；若仍不行，请改用「导入登录态（Cookie）」手动粘贴。",
            )
            else -> phase = WebLoginPhase.Waiting
        }
    }

    val goBackOrClose: () -> Unit = {
        val w = webView
        if (w != null && w.canGoBack()) w.goBack() else onBack()
    }
    BackHandler { goBackOrClose() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webView?.stopLoading()
                webView?.destroy()
            }
        }
    }

    CampusPageScaffold(
        title = "网页登录天猫校园",
        subtitle = "登录成功会自动保存登录态",
        onBack = { goBackOrClose() },
    ) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        // window.open 不弹新窗口，留在当前 WebView 内跳转
                        settings.setSupportMultipleWindows(false)
                        settings.allowFileAccess = false
                        // 使用 WebView 默认 UA：不伪装官方天猫校园 App（官方接口签名仍无法模拟）
                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val uri = request?.url ?: return false
                                val scheme = uri.scheme?.lowercase().orEmpty()
                                if (scheme == "http" || scheme == "https") return false
                                // 支付 / 唤起 App 等非 http(s) scheme 交给系统，失败则留在当前页
                                return runCatching {
                                    view?.context?.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                    externalHint = "已尝试用外部应用打开该链接"
                                    true
                                }.getOrElse {
                                    externalHint = "无法打开该链接（需要对应的 App），可返回继续网页登录"
                                    true
                                }
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                if (!saving) {
                                    phase = WebLoginPhase.Loading
                                    externalHint = null
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                detect(url)
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                detect(url)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true && !saving) {
                                    phase = WebLoginPhase.Failed("页面加载失败，请检查网络后点「刷新页面」重试")
                                }
                            }
                        }
                        webChromeClient = WebChromeClient()
                        loadUrl(TMALL_WEB_LOGIN_URL)
                    }.also { webView = it }
                },
            )
        }
        Hairline()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            val statusText = externalHint ?: when (val p = phase) {
                WebLoginPhase.Loading -> "页面加载中…"
                WebLoginPhase.Waiting -> "未检测到登录态：请在上方网页用淘宝/天猫校园账号登录（密码、短信验证码或扫码均可）"
                WebLoginPhase.Saving -> "已检测到天猫校园登录态，正在保存…"
                WebLoginPhase.OnlyTaobao -> ONLY_TAOBAO_MESSAGE
                is WebLoginPhase.Failed -> p.message
            }
            val statusColor = when (phase) {
                WebLoginPhase.Saving -> MaterialTheme.colorScheme.primary
                WebLoginPhase.OnlyTaobao, is WebLoginPhase.Failed -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { detect(webView?.url, manual = true) },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (saving) "正在保存…" else "我已登录，读取登录态") }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { webView?.reload() },
                    enabled = !saving,
                ) { Text("刷新页面") }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(
                    onClick = onUseManualImport,
                    enabled = !saving,
                ) { Text("改用「导入登录态（Cookie）」") }
            }
        }
    }
}
