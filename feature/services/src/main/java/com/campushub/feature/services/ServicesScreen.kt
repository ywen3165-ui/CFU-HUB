package com.campushub.feature.services

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.EmptyState
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.SectionHeader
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
 * [stateKey] 指向提供该服务的软件 id，用于展示登录状态。
 */
data class ServiceOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val glyph: String,
    val accentArgb: Long,
    val provider: String,
    val target: ServiceTarget,
    val stateKey: String? = null,
)

private data class ServiceSection(val title: String, val options: List<ServiceOption>)

private val SERVICE_SECTIONS = listOf(
    ServiceSection(
        title = "学习",
        options = listOf(
            ServiceOption(
                id = "chaoxing",
                title = "学习通",
                subtitle = "学习通 · 全部功能：课程 · 作业 · 签到 · 考试 · 通知 · 晚点名",
                glyph = "学",
                accentArgb = 0xFFE8633F,
                provider = "学习通",
                target = ServiceTarget.App("chaoxing"),
                stateKey = "chaoxing",
            ),
            ServiceOption(
                id = "timetable",
                title = "课表",
                subtitle = "学习通教务 · 周课表 · 当前课/下一节 · 周次切换",
                glyph = "表",
                accentArgb = 0xFF2F7FD0,
                provider = "学习通",
                target = ServiceTarget.Route("timetable"),
                stateKey = "chaoxing",
            ),
        ),
    ),
    ServiceSection(
        title = "第二课堂",
        options = listOf(
            ServiceOption(
                id = "second_classroom",
                title = "第二课堂",
                subtitle = "到梦空间 · 活动报名 · 已签到 · 我关注的 · 学分成绩单",
                glyph = "二",
                accentArgb = 0xFF6C5CE7,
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
                subtitle = "完美校园 · 17 开头 26 位动态码，到店/食堂扫码",
                glyph = "码",
                accentArgb = 0xFF2F6F5E,
                provider = "完美校园",
                target = ServiceTarget.Route("code/wanxiao"),
                stateKey = "wanxiao",
            ),
            ServiceOption(
                id = "wanxiao_wallet",
                title = "校园卡余额与流水",
                subtitle = "完美校园 · 余额 · 近 60 天消费流水（只读）",
                glyph = "卡",
                accentArgb = 0xFF2F6F5E,
                provider = "完美校园",
                target = ServiceTarget.App("wanxiao"),
                stateKey = "wanxiao",
            ),
            ServiceOption(
                id = "use_code",
                title = "洗澡使用码",
                subtitle = "趣智校园 · 8 位使用码，在热水器键盘输入",
                glyph = "澡",
                accentArgb = 0xFF128F86,
                provider = "趣智校园",
                target = ServiceTarget.Route("code/quzhi"),
                stateKey = "quzhi",
            ),
            ServiceOption(
                id = "hot_water",
                title = "热水与吹风",
                subtitle = "趣智校园 · 水控设备 · 开阀/启动/结算 · 本月账单",
                glyph = "水",
                accentArgb = 0xFF128F86,
                provider = "趣智校园",
                target = ServiceTarget.App("quzhi"),
                stateKey = "quzhi",
            ),
            ServiceOption(
                id = "water_dispenser",
                title = "饮水机接水",
                subtitle = "天猫校园 · 扫码导入设备 · 解锁接水 · 暂停/结束",
                glyph = "饮",
                accentArgb = 0xFFCC7A1E,
                provider = "天猫校园",
                target = ServiceTarget.App("tmall"),
                stateKey = "tmall",
            ),
            ServiceOption(
                id = "campus_run",
                title = "校园跑记录",
                subtitle = "闪动校园 · 个人信息 · 跑步统计 · 阳光跑记录 · 校园围栏",
                glyph = "跑",
                accentArgb = 0xFF4C9A5E,
                provider = "闪动校园",
                target = ServiceTarget.App("shandong"),
                stateKey = "shandong",
            ),
        ),
    ),
    ServiceSection(
        title = "教务与校园",
        options = listOf(
            ServiceOption(
                id = "jwxt",
                title = "教务系统",
                subtitle = "赤峰大学强智教务 · cxjw.cfu.edu.cn",
                glyph = "教",
                accentArgb = 0xFF2F6F5E,
                provider = "网页",
                target = ServiceTarget.Web("https://cxjw.cfu.edu.cn/", "教务系统"),
            ),
            ServiceOption(
                id = "calendar_map",
                title = "校历与校园地图",
                subtitle = "本学期周次与日期范围 · 赤峰大学校区位置",
                glyph = "历",
                accentArgb = 0xFFB7791F,
                provider = "本机",
                target = ServiceTarget.Route("calendar"),
                stateKey = "chaoxing",
            ),
            ServiceOption(
                id = "school_site",
                title = "学校官网",
                subtitle = "赤峰大学官方网站 · www.cfu.edu.cn",
                glyph = "网",
                accentArgb = 0xFF4A6FA5,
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
        subtitle.contains(keyword, ignoreCase = true) ||
        provider.contains(keyword, ignoreCase = true)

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
fun ServicesScreen(
    sessionStates: Map<String, SessionState>,
    onNavigate: (ServiceTarget) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val keyword = query.trim()
    val context = LocalContext.current

    val sections = remember(keyword) {
        SERVICE_SECTIONS.mapNotNull { section ->
            val rows = section.options.filter { keyword.isEmpty() || it.matches(keyword) }
            if (rows.isEmpty()) null else section.title to rows
        }
    }

    CampusPageScaffold(title = "服务", subtitle = "按服务选择 · 自动调用对应账号") {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("搜索服务，如 课表 / 校园码 / 校历") },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CampusSpacing.page, vertical = 8.dp),
        )

        if (sections.isEmpty()) {
            EmptyState(title = "没有匹配的服务", message = "换个关键词试试，例如 校历、洗澡码、官网")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                sections.forEach { (title, rows) ->
                    item(key = "header-$title") {
                        SectionHeader(
                            title = title,
                            modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                        )
                    }
                    item(key = "group-$title") {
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
                                    onClick = {
                                        when (val target = option.target) {
                                            is ServiceTarget.Map -> openMap(context, target.query)
                                            else -> onNavigate(target)
                                        }
                                    },
                                )
                                if (index != rows.lastIndex) Hairline()
                            }
                        }
                    }
                }
                item(key = "footer") {
                    FooterNote("服务按用途聚合，点开自动使用对应账号；账号登录态在「我的」管理。教务系统与学校官网为官方网页，数据以官方为准。")
                }
            }
        }
    }
}
