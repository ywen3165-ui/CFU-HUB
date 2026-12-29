package com.campushub.feature.me

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.campushub.core.common.AppInfo
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.GlyphBadge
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

/** 「关于」二级页：应用信息、版本、开发者、GitHub 地址、检查更新、免责声明与隐私说明 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenUrl: (url: String, title: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: AppInfo.VERSION_NAME
    }
    var checking by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var updateIsError by remember { mutableStateOf(false) }
    var downloadUrl by remember { mutableStateOf<String?>(null) }

    fun runUpdateCheck() {
        if (checking) return
        checking = true
        updateMessage = null
        updateIsError = false
        downloadUrl = null
        scope.launch {
            try {
                when (val check = fetchLatestRelease()) {
                    ReleaseCheck.NotPublic -> {
                        updateMessage = "项目尚未公开（或仓库暂无 Release），当前版本 $versionName 已是最新；仓库公开后即可在此检查更新并下载最新安装包。"
                    }
                    is ReleaseCheck.Success -> {
                        val tag = check.tag.trim()
                        when {
                            tag.isBlank() -> updateMessage = "暂无 Release 版本信息"
                            normalizeVersion(tag) == normalizeVersion(versionName) ->
                                updateMessage = "已是最新版本（$versionName）"
                            else -> {
                                updateMessage = "发现新版本 $tag"
                                val url = check.apkUrl ?: check.htmlUrl
                                downloadUrl = url
                                if (url == null) updateMessage = "发现新版本 $tag（该 Release 未附 APK 下载地址）"
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                updateIsError = true
                updateMessage = "检查更新失败：${e.message ?: "网络错误"}"
            }
            checking = false
        }
    }

    CampusPageScaffold(title = "关于", subtitle = "${AppInfo.NAME} · $versionName", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
        ) {
            item(key = "header") {
                CampusCard(
                    modifier = Modifier.padding(horizontal = CampusSpacing.page, vertical = 8.dp),
                    contentPadding = PaddingValues(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphBadge(glyph = "赤", accentArgb = 0xFF3A86FF, size = 56.dp, fontSize = 22)
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = AppInfo.NAME,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "版本 $versionName · 开发者 ${AppInfo.DEVELOPER}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "info-header") {
                SectionHeader(
                    title = "版本与项目",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "info") {
                CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    LabelValueRow(label = "当前版本", value = versionName)
                    Hairline()
                    LabelValueRow(label = "开发者", value = AppInfo.DEVELOPER)
                    Hairline()
                    CampusListItem(
                        title = "GitHub 项目地址",
                        subtitle = AppInfo.GITHUB_URL,
                        trailingText = "›",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = { onOpenUrl(AppInfo.GITHUB_URL, "GitHub 项目") },
                    )
                    Hairline()
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { runUpdateCheck() },
                        enabled = !checking,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (checking) "正在检查更新…" else "检查更新")
                    }
                    updateMessage?.let { message ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (updateIsError) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    downloadUrl?.let { url ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { openExternal(context, url) }) {
                                Text("下载最新安装包")
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "检查更新会读取 GitHub Releases 的最新版本；当前项目尚未公开，此项为预留功能。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "legal-header") {
                SectionHeader(
                    title = "免责声明与隐私",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item(key = "legal") {
                CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    AboutParagraph("本应用仅在本机运行，不连接任何自建服务器，账号、课表与账单数据都只保存在这台设备上。")
                    Hairline()
                    AboutParagraph("凭证（Cookie、Token 等）使用 Android Keystore 的 AES-256-GCM 加密后落盘，应用不保存你的密码。")
                    Hairline()
                    AboutParagraph("签到、作业提交、开阀、下单等写操作只在本人点击确认后发起；不做代做、不批量提交、不模拟定位。")
                    Hairline()
                    AboutParagraph("校园码与使用码仅限本人使用，请勿截图或转发给他人。")
                    Hairline()
                    AboutParagraph("数据来自各学校官方系统，课表、成绩、余额与账单等信息以官方系统为准；本应用为非官方第三方客户端。")
                }
            }

            item(key = "footer") {
                FooterNote("${AppInfo.NAME} · 版本 $versionName · 开发者 ${AppInfo.DEVELOPER} · 仅本机运行")
            }
        }
    }
}

@Composable
private fun AboutParagraph(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 10.dp),
    )
}
