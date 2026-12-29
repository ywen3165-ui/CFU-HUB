package com.campushub.feature.services

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.GlyphBadge
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.SectionHeader
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 快递取件页面：参考湖理校园通（HBPU-Hub）的「官方 App 身份码 / 待取快递深链 + 取件码备忘」。
 *
 * - 身份码与待取快递：只做快捷跳转，按「深链直达 → 打开 App → 网页兜底」顺序尝试，不保存任何平台账号。
 * - 取件码备忘：只保存在本机 SharedPreferences，可一键复制或删除，不读取短信。
 */
@Composable
fun ExpressScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { ExpressNotesStore(context.applicationContext) }
    var notes by remember { mutableStateOf(store.load()) }
    var notice by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }

    fun launch(entry: ExpressEntry) {
        notice = launchExpressEntry(context, entry).orEmpty()
    }

    CampusPageScaffold(
        title = "快递取件",
        subtitle = "身份码直达 · 取件码备忘",
        onBack = onBack,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                SectionHeader(
                    title = "身份码 · 一键直达",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = CampusSpacing.page),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ExpressLauncher.identityEntries.forEach { entry ->
                        ExpressIdentityCard(
                            entry = entry,
                            modifier = Modifier.weight(1f),
                            onClick = { launch(entry) },
                        )
                    }
                }
            }
            item {
                SectionHeader(
                    title = "待取快递",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            item {
                CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                    ExpressLauncher.pendingEntries.forEachIndexed { index, entry ->
                        CampusListItem(
                            title = entry.title,
                            subtitle = "打开${entry.app}查看待取件",
                            glyph = entry.glyph,
                            accentArgb = entry.accentArgb,
                            trailingText = "打开",
                            onClick = { launch(entry) },
                        )
                        if (index != ExpressLauncher.pendingEntries.lastIndex) Hairline()
                    }
                }
            }
            if (notice.isNotBlank()) {
                item {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = CampusSpacing.page, vertical = 4.dp),
                    )
                }
            }
            item {
                SectionHeader(
                    title = "取件码备忘",
                    actionText = "添加",
                    onAction = { showAdd = true },
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            if (notes.isEmpty()) {
                item {
                    CampusCard(
                        modifier = Modifier.padding(horizontal = CampusSpacing.page, vertical = 4.dp),
                    ) {
                        Text(
                            text = "还没有取件码",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "把驿站短信里的取件码记在这里，取件时一键复制；只保存在本机。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item {
                    CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                        notes.forEachIndexed { index, note ->
                            ExpressNoteRow(
                                note = note,
                                onCopy = { copyNoteCode(context, note) },
                                onDelete = {
                                    val updated = notes.filterNot { it.id == note.id }
                                    notes = updated
                                    store.save(updated)
                                },
                            )
                            if (index != notes.lastIndex) Hairline()
                        }
                    }
                }
            }
            item {
                Spacer(modifier = Modifier.height(10.dp))
                FooterNote("身份码由对应官方 App 提供，本应用仅做快捷跳转、不保存平台账号；取件码只保存在本机。")
            }
        }
    }

    if (showAdd) {
        AddExpressNoteDialog(
            onDismiss = { showAdd = false },
            onSave = { station, code, remark ->
                val note = ExpressNote(
                    id = System.currentTimeMillis(),
                    station = station.trim(),
                    code = code.trim(),
                    remark = remark.trim(),
                    createdAt = System.currentTimeMillis(),
                )
                val updated = listOf(note) + notes
                notes = updated
                store.save(updated)
                showAdd = false
            },
        )
    }
}

@Composable
private fun ExpressIdentityCard(
    entry: ExpressEntry,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    CampusCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GlyphBadge(glyph = entry.glyph, accentArgb = entry.accentArgb, size = 44.dp, fontSize = 18)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                text = entry.app,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ExpressNoteRow(
    note: ExpressNote,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = note.code,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = note.station,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = listOfNotNull(
                note.remark.takeIf { it.isNotBlank() },
                formatNoteTime(note.createdAt),
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TextButton(onClick = onCopy) { Text("复制") }
        TextButton(onClick = onDelete) {
            Text("删除", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun AddExpressNoteDialog(
    onDismiss: () -> Unit,
    onSave: (station: String, code: String, remark: String) -> Unit,
) {
    var station by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var remark by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加取件码") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = station,
                    onValueChange = { station = it; error = "" },
                    label = { Text("驿站 / 取件地点") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it; error = "" },
                    label = { Text("取件码") },
                    placeholder = { Text("如 3-2-1024") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = remark,
                    onValueChange = { remark = it },
                    label = { Text("备注（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error.isNotBlank()) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (station.isBlank() || code.isBlank()) {
                        error = "请填写驿站和取件码"
                    } else {
                        onSave(station, code, remark)
                    }
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun copyNoteCode(context: Context, note: ExpressNote) {
    runCatching {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("取件码", note.code))
    }
    Toast.makeText(context, "取件码已复制", Toast.LENGTH_SHORT).show()
}

private fun formatNoteTime(millis: Long): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm")
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
}.getOrDefault("")

data class ExpressNote(
    val id: Long,
    val station: String,
    val code: String,
    val remark: String,
    val createdAt: Long,
)

private class ExpressNotesStore(context: Context) {
    private val prefs = context.getSharedPreferences("express_notes", Context.MODE_PRIVATE)

    fun load(): List<ExpressNote> = runCatching {
        val array = JSONArray(prefs.getString(KEY_NOTES, "[]"))
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            ExpressNote(
                id = obj.optLong("id"),
                station = obj.optString("station"),
                code = obj.optString("code"),
                remark = obj.optString("remark"),
                createdAt = obj.optLong("createdAt"),
            )
        }
    }.getOrDefault(emptyList())

    fun save(notes: List<ExpressNote>) {
        runCatching {
            val array = JSONArray()
            notes.forEach { note ->
                array.put(
                    JSONObject()
                        .put("id", note.id)
                        .put("station", note.station)
                        .put("code", note.code)
                        .put("remark", note.remark)
                        .put("createdAt", note.createdAt),
                )
            }
            prefs.edit().putString(KEY_NOTES, array.toString()).apply()
        }
    }

    private companion object {
        const val KEY_NOTES = "notes"
    }
}

/** 深链与兜底顺序参考湖理校园通（HBPU-Hub）ExpressPage / QuickJump（MIT）。 */
data class ExpressLinkChain(val pkg: String, val uris: List<String>)

data class ExpressEntry(
    val title: String,
    val app: String,
    val glyph: String,
    val accentArgb: Long,
    val chains: List<ExpressLinkChain>,
    val openAppPkgs: List<String> = emptyList(),
    val webUri: String? = null,
)

object ExpressLauncher {
    private const val PKG_DOUYIN = "com.ss.android.ugc.aweme"
    private const val PKG_DOUYIN_LITE = "com.ss.android.ugc.aweme.lite"

    private const val TAOBAO_IDENTITY = "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/identity-code?x-ssr=true"
    private const val TAOBAO_PENDING = "https://pages-fast.m.taobao.com/wow/z/uniapp/1100333/last-mile-fe/m-end-school-tab/home"
    private const val PDD_PENDING = "https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0"

    val identityEntries: List<ExpressEntry> = listOf(
        ExpressEntry(
            title = "菜鸟身份码",
            app = "菜鸟裹裹",
            glyph = "菜",
            accentArgb = 0xFF4C8DF6,
            chains = listOf(
                ExpressLinkChain(
                    pkg = "com.cainiao.wireless",
                    uris = listOf("cainiao://desktop/station_code", "cainiao://client.main"),
                ),
            ),
            openAppPkgs = listOf("com.cainiao.wireless"),
        ),
        ExpressEntry(
            title = "淘宝身份码",
            app = "淘宝",
            glyph = "淘",
            accentArgb = 0xFFFF6A00,
            chains = listOf(
                ExpressLinkChain(
                    pkg = "com.taobao.taobao",
                    uris = listOf(
                        "taobao://m.taobao.com/tbopen/index.html?h5Url=" +
                            "https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1011717%2F" +
                            "last-mile-fe%2Fend-collect-platform%2Fidentity-code%3Fx-ssr%3Dtrue",
                        "tbopen://m.taobao.com/tbopen/index.html?h5Url=" +
                            "https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1011717%2F" +
                            "last-mile-fe%2Fend-collect-platform%2Fidentity-code%3Fx-ssr%3Dtrue",
                    ),
                ),
            ),
            webUri = TAOBAO_IDENTITY,
        ),
        ExpressEntry(
            title = "拼多多身份码",
            app = "拼多多",
            glyph = "拼",
            accentArgb = 0xFFE02E24,
            chains = listOf(
                ExpressLinkChain(
                    pkg = "com.xunmeng.pinduoduo",
                    uris = listOf(
                        "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE&entry_source=11&refer_page_name=login&refer_page_sn=10169",
                        "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE&entry_source=11",
                        "pinduoduo://com.xunmeng.pinduoduo/mdkd/package",
                    ),
                ),
            ),
            webUri = PDD_PENDING,
        ),
    )

    val pendingEntries: List<ExpressEntry> = listOf(
        ExpressEntry(
            title = "抖音待取快递",
            app = "抖音 / 抖音极速版",
            glyph = "抖",
            accentArgb = 0xFF5B6B8C,
            chains = listOf(
                ExpressLinkChain(
                    pkg = PKG_DOUYIN,
                    uris = listOf("snssdk1128://ecom_order_list", "snssdk1128://wallet"),
                ),
                ExpressLinkChain(
                    pkg = PKG_DOUYIN_LITE,
                    uris = listOf("snssdk2329://ecom_order_list", "snssdk2329://wallet"),
                ),
            ),
            openAppPkgs = listOf(PKG_DOUYIN, PKG_DOUYIN_LITE),
        ),
        ExpressEntry(
            title = "淘宝待取快递",
            app = "淘宝",
            glyph = "淘",
            accentArgb = 0xFFFF6A00,
            chains = listOf(
                ExpressLinkChain(
                    pkg = "com.taobao.taobao",
                    uris = listOf(
                        "taobao://m.taobao.com/tbopen/index.html?h5Url=" +
                            "https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1100333%2F" +
                            "last-mile-fe%2Fm-end-school-tab%2Fhome",
                        "tbopen://m.taobao.com/tbopen/index.html?h5Url=" +
                            "https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1100333%2F" +
                            "last-mile-fe%2Fm-end-school-tab%2Fhome",
                    ),
                ),
            ),
            webUri = TAOBAO_PENDING,
        ),
        ExpressEntry(
            title = "拼多多待取快递",
            app = "拼多多",
            glyph = "拼",
            accentArgb = 0xFFE02E24,
            chains = listOf(
                ExpressLinkChain(
                    pkg = "com.xunmeng.pinduoduo",
                    uris = listOf("pinduoduo://com.xunmeng.pinduoduo/mdkd/package"),
                ),
            ),
            openAppPkgs = listOf("com.xunmeng.pinduoduo"),
            webUri = PDD_PENDING,
        ),
        ExpressEntry(
            title = "京东待取快递",
            app = "京东",
            glyph = "京",
            accentArgb = 0xFFD9271E,
            chains = listOf(
                ExpressLinkChain(
                    pkg = "com.jingdong.app.mall",
                    uris = listOf(
                        "openjd://virtual?params=%7B%22category%22%3A%22jump%22%2C%22des%22%3A%22orderlist%22%7D",
                    ),
                ),
            ),
            openAppPkgs = listOf("com.jingdong.app.mall"),
            webUri = "https://order.jd.com/center/list.action",
        ),
    )
}

private fun tryOpenUri(context: Context, uri: String, pkg: String?): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
        if (pkg != null) setPackage(pkg)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    return runCatching { context.startActivity(intent); true }.getOrDefault(false)
}

/** 返回提示文案；null 表示已成功直达。 */
private fun launchExpressEntry(context: Context, entry: ExpressEntry): String? {
    for (chain in entry.chains) {
        for (uri in chain.uris) {
            if (tryOpenUri(context, uri, chain.pkg)) return null
        }
    }
    for (pkg in entry.openAppPkgs) {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (runCatching { context.startActivity(launch) }.isSuccess) {
            return "「${entry.title}」没有公开直达链接，已打开${entry.app}，请在 App 内查看"
        }
    }
    entry.webUri?.let { web ->
        for (chain in entry.chains) {
            if (tryOpenUri(context, web, chain.pkg)) return null
        }
        if (tryOpenUri(context, web, null)) return null
    }
    return "暂时无法打开「${entry.title}」，请确认已安装${entry.app}"
}
