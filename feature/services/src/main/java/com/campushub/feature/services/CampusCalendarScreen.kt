package com.campushub.feature.services

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.EmptyState
import com.campushub.core.designsystem.ErrorState
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LoadingState
import com.campushub.core.designsystem.SectionHeader
import com.campushub.core.designsystem.StateTag
import com.campushub.core.designsystem.StateTone
import com.campushub.feature.chaoxing.ChaoxingTimetablePresenter
import java.time.LocalDate

/**
 * 校历与校园地图（参考湖理校园通「必备指南」的写法，把校历与地图放在同一个入口）：
 * - 校历：本学期周次与日期范围，来自教务课表 zclist（需登录学习通）；
 * - 校园地图：调用系统地图应用查看赤峰大学校区位置（不依赖登录）。
 */
@Composable
fun CampusCalendarScreen(
    presenter: ChaoxingTimetablePresenter,
    onBack: () -> Unit,
    onOpenChaoxing: () -> Unit,
) {
    LaunchedEffect(Unit) { presenter.ensureLoaded() }
    val context = LocalContext.current
    val table = presenter.timetable
    val today = remember { LocalDate.now() }
    val weeks = remember(table?.weeks) { table?.weeks?.sortedBy { it.week }.orEmpty() }
    val subtitle = table?.let { t ->
        listOfNotNull(
            t.semester.takeIf { it.isNotBlank() },
            "第 ${t.currentWeek} 周",
        ).joinToString(" · ")
    } ?: "赤峰大学 · 校历与校区地图"

    CampusPageScaffold(title = "校历与地图", subtitle = subtitle, onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "calendar-header") {
                SectionHeader(
                    title = "本学期校历",
                    modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                )
            }
            when {
                presenter.booting || (table == null && presenter.loading) -> {
                    item(key = "calendar-loading") {
                        LoadingState("正在加载校历…")
                    }
                }
                presenter.account == null -> {
                    item(key = "calendar-login") {
                        EmptyState(
                            title = "登录学习通后查看校历",
                            message = "校历周次来自学校教务系统，登录一次学习通即可同步；仅在本机展示。",
                            actionText = "去登录学习通",
                            onAction = onOpenChaoxing,
                        )
                    }
                }
                table == null -> {
                    item(key = "calendar-error") {
                        ErrorState(
                            message = presenter.error ?: "暂无校历数据",
                            onRetry = { presenter.refresh() },
                            actionText = "去学习通",
                            onAction = onOpenChaoxing,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                }
                else -> {
                    if (presenter.error != null) {
                        item(key = "calendar-banner") {
                            ErrorState(
                                message = presenter.error.orEmpty(),
                                onRetry = { presenter.refresh() },
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                            )
                        }
                    }
                    item(key = "calendar-today") {
                        CampusGroupCard(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "今天",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "${today.monthValue} 月 ${today.dayOfMonth} 日 · ${weekdayCn(today.dayOfWeek.value)}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                StateTag(
                                    text = "第 ${table.currentWeek} 周",
                                    tone = StateTone.POSITIVE,
                                )
                            }
                        }
                    }
                    if (weeks.isEmpty()) {
                        item(key = "calendar-empty") {
                            Text(
                                text = "教务系统未返回周次列表，可在课表页刷新后重试。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                        item(key = "calendar-weeks") {
                            CampusGroupCard(modifier = Modifier.padding(horizontal = 20.dp)) {
                                weeks.forEachIndexed { index, week ->
                                    val isCurrent = week.week == table.currentWeek
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                                                    else MaterialTheme.colorScheme.surfaceVariant,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = week.week.toString(),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "第 ${week.week} 周",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (isCurrent) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurface,
                                                )
                                                if (isCurrent) {
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    StateTag(text = "本周", tone = StateTone.POSITIVE)
                                                }
                                            }
                                            val range = week.dateRange.takeIf { it.isNotBlank() }
                                                ?: listOf(week.startDate, week.endDate)
                                                    .filter { it.isNotBlank() }
                                                    .joinToString(" ~ ")
                                            if (range.isNotBlank()) {
                                                Text(
                                                    text = range,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    if (index != weeks.lastIndex) Hairline()
                                }
                            }
                        }
                    }
                }
            }

            item(key = "map-header") {
                SectionHeader(
                    title = "校园地图",
                    modifier = Modifier.padding(start = CampusSpacing.page - 4.dp, end = CampusSpacing.page - 4.dp, top = 8.dp),
                )
            }
            item(key = "map") {
                CampusGroupCard(modifier = Modifier.padding(horizontal = 20.dp)) {
                    CampusListItem(
                        title = "校园地图",
                        subtitle = "在地图应用中查看赤峰大学校区位置",
                        glyph = "图",
                        accentArgb = 0xFF5B6ED6,
                        trailingText = "打开",
                        trailingTone = StateTone.NEUTRAL,
                        onClick = { openMap(context, "赤峰大学") },
                    )
                }
            }
            item(key = "footer") {
                FooterNote("校历周次与日期来自学校教务系统；节假日、调停课以学校通知为准。校园地图调用系统地图应用，需本机安装地图类应用。")
            }
        }
    }
}

private fun weekdayCn(dayOfWeek: Int): String = when (dayOfWeek) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    else -> "周日"
}
