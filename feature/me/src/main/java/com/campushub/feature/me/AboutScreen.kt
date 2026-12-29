package com.campushub.feature.me

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.common.AppInfo
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LabelValueRow
import com.campushub.core.designsystem.SectionHeader
import com.campushub.core.designsystem.StateTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/** 读取 GitHub Releases 的结果 */
private sealed interface ReleaseCheck {
    /** 仓库未公开 / 尚无 Release（GitHub API 返回 404） */
    data object NotPublic : ReleaseCheck
    data class Success(val tag: String, val apkUrl: String?, val htmlUrl: String?) : ReleaseCheck
}

private data class UpdateDialogState(
    val title: String,
    val message: String,
    val downloadUrl: String? = null,
)

/**
 * 预留的检查更新：请求 GitHub「最新 Release」接口。
 * 当前仓库为私有，接口会返回 404，此时提示项目尚未公开；仓库公开并发布 Release 后即可检测新版本并下载 APK。
 */
private suspend fun fetchLatestRelease(): ReleaseCheck = withContext(Dispatchers.IO) {
    val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
    val request = Request.Builder()
        .url(AppInfo.LATEST_RELEASE_API)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "CampusHub-Android")
        .build()
    client.newCall(request).execute().use { response ->
        if (response.code == 404) return@withContext ReleaseCheck.NotPublic
        if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
        val json = JSONObject(response.body?.string().orEmpty())
        val tag = json.optString("tag_name").ifBlank { json.optString("name") }
        val assets = json.optJSONArray("assets")
        var apkUrl: String? = null
        if (assets != null) {
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                val name = asset.optString("name")
                val url = asset.optString("browser_download_url")
                if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("http")) {
                    apkUrl = url
                    break
                }
            }
        }
        val htmlUrl = json.optString("html_url").takeIf { it.startsWith("http") }
        ReleaseCheck.Success(tag = tag, apkUrl = apkUrl, htmlUrl = htmlUrl)
    }
}

private fun normalizeVersion(version: String): String =
    version.trim().removePrefix("v").removePrefix("V").lowercase(Locale.ROOT)

private fun openExternal(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        Toast.makeText(context, "没有可用的浏览器打开该链接", Toast.LENGTH_SHORT).show()
    }
}

/**
 * 「关于」二级页（参考不高山上 about_page：居中图标+名称（无卡片）→ 信息卡每行一条 → 链接卡每行一条 → 居中页脚）。
 * 免责声明与隐私移到三级页面，不在本页平铺。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenUrl: (url: String, title: String) -> Unit,
    onOpenLegal: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: AppInfo.VERSION_NAME
    }
    var checking by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<UpdateDialogState?>(null) }

    fun runUpdateCheck() {
        if (checking) return
        checking = true
        scope.launch {
            val state = try {
                when (val check = fetchLatestRelease()) {
                    ReleaseCheck.NotPublic -> UpdateDialogState(
                        title = "检查更新",
                        message = "项目尚未公开（或仓库暂无 Release），当前版本 $versionName 已是最新；仓库公开后即可在此检查更新并下载最新安装包。",
                    )
                    is ReleaseCheck.Success -> {
                        val tag = check.tag.trim()
                        when {
                            tag.isBlank() -> UpdateDialogState("检查更新", "暂无 Release 版本信息")
                            normalizeVersion(tag) == normalizeVersion(versionName) ->
                                UpdateDialogState("检查更新", "当前已是最新版本（$versionName）")
                            else -> {
                                val url = check.apkUrl ?: check.htmlUrl
                                UpdateDialogState(
                                    title = "发现新版本 $tag",
                                    message = if (url != null) "检测到新版本 $tag，是否前往下载最新安装包？"
                                    else "发现新版本 $tag（该 Release 未附 APK 下载地址）",
                                    downloadUrl = url,
                                )
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                UpdateDialogState("检查更新", "检查更新失败：${e.message ?: "网络错误"}")
            }
            checking = false
            dialog = state
        }
    }

    CampusPageScaffold(title = "关于", subtitle = AppInfo.NAME, onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
        ) {
            // 头部：居中图标 + 名称 + 一句话（不放卡片里）
            item(key = "header") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "赤",
                            fontSize = 34.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = AppInfo.NAME,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "赤峰大学校园服务聚合客户端",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // 信息卡：一行一个信息
            item(key = "info-header") {
                SectionHeader(
                    title = "版本与项目",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "info") {
                CampusGroupCard(
                    modifier = Modifier.padding(horizontal = CampusSpacing.page),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    LabelValueRow(label = "应用名称", value = AppInfo.NAME)
                    Hairline()
                    LabelValueRow(label = "当前版本", value = versionName)
                    Hairline()
                    LabelValueRow(label = "开发者", value = AppInfo.DEVELOPER)
                }
            }

            // 链接与操作卡：一行一个入口
            item(key = "links") {
                CampusGroupCard(
                    modifier = Modifier.padding(horizontal = CampusSpacing.page).padding(top = 12.dp),
                ) {
                    CampusListItem(
                        title = "GitHub 项目地址",
                        subtitle = AppInfo.GITHUB_URL,
                        glyph = "仓",
                        accentArgb = 0xFF4A7BA6,
                        trailingText = "›",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = { onOpenUrl(AppInfo.GITHUB_URL, "GitHub 项目") },
                    )
                    Hairline()
                    CampusListItem(
                        title = "检查更新",
                        subtitle = if (checking) "正在检查…" else "从 GitHub Releases 获取最新安装包",
                        glyph = "更",
                        accentArgb = 0xFF3A86FF,
                        trailingText = "›",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = { runUpdateCheck() },
                    )
                    Hairline()
                    CampusListItem(
                        title = "免责声明与隐私",
                        subtitle = "使用前请阅读",
                        glyph = "隐",
                        accentArgb = 0xFF6488C4,
                        trailingText = "›",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = onOpenLegal,
                    )
                }
            }

            item(key = "footer") {
                Spacer(modifier = Modifier.height(22.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "${AppInfo.NAME} · $versionName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "开发者 ${AppInfo.DEVELOPER}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            }
        }
    }

    dialog?.let { state ->
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(state.title) },
            text = { Text(state.message) },
            confirmButton = {
                if (state.downloadUrl != null) {
                    TextButton(
                        onClick = {
                            state.downloadUrl?.let { openExternal(context, it) }
                            dialog = null
                        },
                    ) { Text("下载最新安装包") }
                } else {
                    TextButton(onClick = { dialog = null }) { Text("知道了") }
                }
            },
            dismissButton = if (state.downloadUrl != null) {
                { TextButton(onClick = { dialog = null }) { Text("取消") } }
            } else {
                null
            },
        )
    }
}
