package com.campushub.feature.services

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.CampusVisualStyle
import com.campushub.core.designsystem.EmptyState
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LocalCampusStyle
import com.campushub.core.designsystem.LocalDockInsets
import com.campushub.core.designsystem.StateTone
import com.campushub.service.contract.SessionState

/** 服务页选项的跳转目标 */
sealed interface ServiceTarget {
    /** 已有独立流程页的软件服务 */
    data class App(val id: String) : ServiceTarget

    /** 应用内页面：timetable / calendar / code/wanxiao / code/quzhi */
    data class Route(val route: String) : ServiceTarget

    /** 应用内网页（教务系统、学校官网等） */
    data class Web(val url: String, val title: String) : ServiceTarget

    /** 打开系统地图 */
    data class Map(val query: String) : ServiceTarget
}

/**
 * 一个「校园服务」选项：按学生要做的事组织，而不是按软件。
 * [tileTitle] 是网格视图里的短标题（≤4 字）；[subtitle] 用于搜索与列表视图说明。
 * [stateKey] 指向提供该服务的软件 id，用于展示登录状态。
 */
data class ServiceOption(
    val id: String,
    val title: String,
    val tileTitle: String = title,
    val subtitle: String,
    val glyph: String,
    val accentArgb: Long,
    val provider: String,
    val target: ServiceTarget,
    val stateKey: String? = null,
    val keywords: List<String> = emptyList(),
)

private data class ServiceSection(val title: String, val options: List<ServiceOption>)

private val SERVICE_SECTIONS = listOf(
    ServiceSection(
        title = "学业",
        options = listOf(
            ServiceOption(
                id = "chaoxing",
                title = "学习通",
                subtitle = "课程 · 作业 · 签到 · 考试",
                keywords = listOf("学习通", "课程", "作业", "签到", "考试", "通知", "晚点名"),
                glyph = "学",
                accentArgb = 0xFFE8633F,
                provider = "学习通",
                target = ServiceTarget.App("chaoxing"),
                stateKey = "chaoxing",
            ),
            ServiceOption(
                id = "timetable",
                title = "课表",
                subtitle = "周课表 · 当前课 · 下一节",
                keywords = listOf("课表", "周课表", "教务", "当前课", "下一节"),
                glyph = "表",
                accentArgb = 0xFF3A86FF,
                provider = "学习通",
                target = ServiceTarget.Route("timetable"),
                stateKey = "chaoxing",
            ),
            ServiceOption(
                id = "second_classroom",
                title = "第二课堂",
                subtitle = "活动报名 · 已签到 · 学分",
                keywords = listOf("到梦空间", "第二课堂", "活动", "报名", "签到", "关注", "学分", "成绩单"),
                glyph = "二",
                accentArgb = 0xFF8B7CF6,
                provider = "到梦空间",
                target = ServiceTarget.App("daomeng"),
                stateKey = "daomeng",
            ),
        ),
    ),
    ServiceSection(
        title = "生活服务",
        options = listOf(
            ServiceOption(
                id = "code_wanxiao",
                title = "校园码",
                subtitle = "26 位动态码 · 到店扫码",
                keywords = listOf("完美校园", "校园码", "付款", "二维码", "动态码", "食堂"),
                glyph = "码",
                accentArgb = 0xFF3FA796,
                provider = "完美校园",
                target = ServiceTarget.Route("code/wanxiao"),
                stateKey = "wanxiao",
            ),
            ServiceOption(
                id = "wanxiao_wallet",
                title = "校园卡余额与流水",
                tileTitle = "校园卡",
                subtitle = "余额 · 近 60 天消费流水",
                keywords = listOf("完美校园", "校园卡", "余额", "流水", "账单", "消费"),
                glyph = "卡",
                accentArgb = 0xFFE8A33D,
                provider = "完美校园",
                target = ServiceTarget.App("wanxiao"),
                stateKey = "wanxiao",
            ),
            ServiceOption(
                id = "express",
                title = "快递取件",
                subtitle = "身份码直达 · 取件码备忘",
                glyph = "递",
                accentArgb = 0xFFE05A7A,
                provider = "本机 / 官方 App",
                target = ServiceTarget.Route("express"),
                keywords = listOf("快递", "取件", "取件码", "驿站", "包裹", "菜鸟", "淘宝", "拼多多", "抖音", "京东"),
            ),
            ServiceOption(
                id = "use_code",
                title = "洗澡使用码",
                tileTitle = "洗澡码",
                subtitle = "8 位使用码 · 热水器输入",
                keywords = listOf("趣智校园", "洗澡", "使用码", "热水", "热水器"),
                glyph = "澡",
                accentArgb = 0xFF4FA3C4,
                provider = "趣智校园",
                target = ServiceTarget.Route("code/quzhi"),
                stateKey = "quzhi",
            ),
            ServiceOption(
                id = "hot_water",
                title = "热水与吹风",
                tileTitle = "热水吹风",
                subtitle = "开阀结算 · 吹风 · 账单",
                keywords = listOf("趣智校园", "热水", "吹风", "水控", "开阀", "账单", "设备"),
                glyph = "水",
                accentArgb = 0xFFF27059,
                provider = "趣智校园",
                target = ServiceTarget.App("quzhi"),
                stateKey = "quzhi",
            ),
            ServiceOption(
                id = "water_dispenser",
                title = "饮水机接水",
                tileTitle = "饮水机",
                subtitle = "扫码导入 · 解锁 · 暂停",
                keywords = listOf("天猫校园", "饮水机", "扫码", "接水", "解锁", "设备"),
                glyph = "饮",
                accentArgb = 0xFF6C8CD5,
                provider = "天猫校园",
                target = ServiceTarget.App("tmall"),
                stateKey = "tmall",
            ),
            ServiceOption(
                id = "campus_run",
                title = "校园跑记录",
                tileTitle = "校园跑",
                subtitle = "跑步统计 · 阳光跑记录",
                keywords = listOf("闪动校园", "跑步", "阳光跑", "围栏", "运动"),
                glyph = "跑",
                accentArgb = 0xFF7C9A4E,
                provider = "闪动校园",
                target = ServiceTarget.App("shandong"),
                stateKey = "shandong",
            ),
        ),
    ),
    ServiceSection(
        title = "校园资源",
        options = listOf(
            ServiceOption(
                id = "jwxt",
                title = "教务系统",
                subtitle = "强智教务 · cxjw.cfu.edu.cn",
                keywords = listOf("教务", "强智", "成绩", "考试", "jwc", "cxjw"),
                glyph = "教",
                accentArgb = 0xFF4A7BA6,
                provider = "网页",
                target = ServiceTarget.Web("https://cxjw.cfu.edu.cn/", "教务系统"),
            ),
            ServiceOption(
                id = "calendar_map",
                title = "校历与校园地图",
                tileTitle = "校历地图",
                subtitle = "周次范围 · 校区位置",
                keywords = listOf("校历", "地图", "周次", "校园地图", "校区"),
                glyph = "历",
                accentArgb = 0xFFD97757,
                provider = "本机",
                target = ServiceTarget.Route("calendar"),
                stateKey = "chaoxing",
            ),
            ServiceOption(
                id = "school_site",
                title = "学校官网",
                subtitle = "www.cfu.edu.cn",
                keywords = listOf("官网", "学校", "官方网站"),
                glyph = "网",
                accentArgb = 0xFF6488C4,
                provider = "网页",
                target = ServiceTarget.Web("https://www.cfu.edu.cn/", "学校官网"),
            ),
        ),
    ),
)

private fun sessionLabel(state: SessionState): String = when (state) {
    SessionState.ACTIVE -> "已登录"
    SessionState.LOGIN_REQUIRED -> "待登录"
    SessionState.EXPIRED -> "登录态过期"
    SessionState.NOT_CONFIGURED -> "未接入"
}

private fun sessionTone(state: SessionState): StateTone = when (state) {
    SessionState.ACTIVE -> StateTone.POSITIVE
    SessionState.LOGIN_REQUIRED -> StateTone.WARNING
    SessionState.EXPIRED -> StateTone.ERROR
    SessionState.NOT_CONFIGURED -> StateTone.NEUTRAL
}

private fun ServiceOption.matches(keyword: String): Boolean =
    title.contains(keyword, ignoreCase = true) ||
        tileTitle.contains(keyword, ignoreCase = true) ||
        subtitle.contains(keyword, ignoreCase = true) ||
        provider.contains(keyword, ignoreCase = true) ||
        keywords.any { it.contains(keyword, ignoreCase = true) }

internal fun openMap(context: Context, query: String) {
    val uri = Uri.parse("geo:0,0?q=${Uri.encode(query)}")
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "没有找到可用的地图应用", Toast.LENGTH_SHORT).show()
    } catch (_: Exception) {
        Toast.makeText(context, "打开地图失败", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun statusColor(tone: StateTone): Color = when (tone) {
    StateTone.POSITIVE -> MaterialTheme.colorScheme.primary
    StateTone.WARNING -> MaterialTheme.colorScheme.onSurfaceVariant
    StateTone.ERROR -> MaterialTheme.colorScheme.error
    StateTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun ServicesScreen(
    sessionStates: Map<String, SessionState>,
    onNavigate: (ServiceTarget) -> Unit,
    gridView: Boolean = true,
    onToggleGridView: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    val keyword = query.trim()
    val context = LocalContext.current
    val dockInsets = LocalDockInsets.current
    val styleTokens = LocalCampusStyle.current
    val contentWidthDp = (LocalConfiguration.current.screenWidthDp - dockInsets.start.value).coerceAtLeast(320f)
    val gridColumns = remember(contentWidthDp) {
        when {
            contentWidthDp >= 840f -> 5
            contentWidthDp >= 600f -> 4
            else -> 3
        }
    }

    val sections = remember(keyword) {
        SERVICE_SECTIONS.mapNotNull { section ->
            val rows = section.options.filter { keyword.isEmpty() || it.matches(keyword) }
            if (rows.isEmpty()) null else section.title to rows
        }
    }

    fun openOption(option: ServiceOption) {
        when (val target = option.target) {
            is ServiceTarget.Map -> openMap(context, target.query)
            else -> onNavigate(target)
        }
    }

    CampusPageScaffold(
        title = "服务",
        subtitle = "学业 · 生活 · 校园资源",
        actions = {
            TextButton(onClick = onToggleGridView) {
                Text(if (gridView) "列表" else "网格")
            }
        },
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            shape = RoundedCornerShape(50),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = "清除搜索",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            placeholder = {
                Text(
                    text = "搜索服务或功能",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            colors = if (styleTokens.style == CampusVisualStyle.GLASS) {
                OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.85f),
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                )
            } else {
                OutlinedTextFieldDefaults.colors()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CampusSpacing.page, vertical = 8.dp),
        )

        if (sections.isEmpty()) {
            EmptyState(title = "没有匹配的服务", message = "换个关键词试试，例如 校历、洗澡码、官网")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp + dockInsets.bottom),
            ) {
                sections.forEach { (title, rows) ->
                    item(key = "header-$title") {
                        ServiceSectionHeader(
                            title = title,
                            modifier = Modifier.padding(horizontal = CampusSpacing.page, vertical = 6.dp),
                        )
                    }
                    if (gridView) {
                        item(key = "grid-$title") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rows.chunked(gridColumns).forEach { rowOptions ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        rowOptions.forEach { option ->
                                            val state = option.stateKey?.let { sessionStates[it] }
                                            val statusText = if (state != null) sessionLabel(state) else option.provider
                                            val tone = if (state != null) sessionTone(state) else StateTone.NEUTRAL
                                            ServiceGridTile(
                                                option = option,
                                                statusText = statusText,
                                                statusTone = tone,
                                                modifier = Modifier.weight(1f),
                                                onClick = { openOption(option) },
                                            )
                                        }
                                        repeat(gridColumns - rowOptions.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "list-$title") {
                            CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                                rows.forEachIndexed { index, option ->
                                    val state = option.stateKey?.let { sessionStates[it] }
                                    val trailing = if (state != null) sessionLabel(state) else option.provider
                                    val tone = if (state != null) sessionTone(state) else StateTone.NEUTRAL
                                    CampusListItem(
                                        title = option.title,
                                        subtitle = option.subtitle,
                                        glyph = option.glyph,
                                        accentArgb = option.accentArgb,
                                        trailingText = trailing,
                                        trailingTone = tone,
                                        onClick = { openOption(option) },
                                    )
                                    if (index != rows.lastIndex) Hairline()
                                }
                            }
                        }
                    }
                }
                item(key = "footer") {
                    Spacer(modifier = Modifier.height(8.dp))
                    FooterNote("服务按用途聚合，点开自动使用对应账号；账号登录态在「我的」管理。教务系统与学校官网为官方网页，数据以官方为准。")
                }
            }
        }
    }
}

/** 分区标题：主题色短竖条 + 加粗主题色文字（参考不高山上 CampusSectionHeader） */
@Composable
private fun ServiceSectionHeader(title: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(width = 4.dp, height = 16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp,
        )
    }
}

/** 网格入口卡：柔和强调色图标容器 + 短标题 + 登录状态（参考不高山上 CampusGridCard） */
@Composable
private fun ServiceGridTile(
    option: ServiceOption,
    statusText: String,
    statusTone: StateTone,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = LocalCampusStyle.current
    val dark = tokens.dark
    val accent = Color(option.accentArgb)
    val shape = tokens.tileShape
    Column(
        modifier = modifier
            .aspectRatio(0.82f)
            .clip(shape)
            .background(tokens.tileColor)
            .border(tokens.tileBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(accent.copy(alpha = if (dark) 0.24f else 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = option.glyph,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = option.tileTitle,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = statusText,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            color = statusColor(statusTone),
            maxLines = 1,
        )
    }
}
