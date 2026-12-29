package com.campushub.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campushub.core.data.SettingsStore
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.EmptyState
import com.campushub.core.designsystem.ErrorState
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.GlyphBadge
import com.campushub.core.designsystem.LocalDockInsets
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.SectionHeader
import com.campushub.core.designsystem.SkeletonRows
import com.campushub.core.designsystem.StateTag
import com.campushub.core.designsystem.StateTone
import com.campushub.feature.chaoxing.ChaoxingTimetablePresenter
import com.campushub.service.chaoxing.protocol.ChaoxingJwLesson
import com.campushub.service.chaoxing.protocol.ChaoxingJwTimetable
import com.campushub.service.contract.CampusService
import com.campushub.service.quzhi.protocol.QzxyClient
import com.campushub.service.tmall.protocol.TmallClient
import com.campushub.service.wanxiao.protocol.WanxiaoClient
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import org.koin.core.context.GlobalContext

/**
 * 「今日」聚合首页：此刻 / 亮码入口 / 今日课程时间线 / 常用服务 / 低频摘要。
 * 只做展示与跳转，不直接显示二维码或完整使用码。
 */
@Composable
fun TodayScreen(
    timetablePresenter: ChaoxingTimetablePresenter,
    services: List<CampusService>,
    onOpenService: (String) -> Unit,
    onOpenCode: (String) -> Unit,
    onOpenTimetable: () -> Unit,
    onOpenChaoxing: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val presenter = remember {
        TodayPresenter(
            wanxiao = GlobalContext.get().get<WanxiaoClient>(),
            quzhi = GlobalContext.get().get<QzxyClient>(),
            tmall = GlobalContext.get().get<TmallClient>(),
            settings = GlobalContext.get().get<SettingsStore>(),
            scope = scope,
        )
    }

    LaunchedEffect(Unit) {
        timetablePresenter.ensureLoaded()
        presenter.refresh()
    }

    val table = timetablePresenter.timetable
    LaunchedEffect(table?.week, table?.currentWeek) {
        if (table != null && table.week != table.currentWeek) {
            timetablePresenter.goCurrentWeek()
        }
    }

    // 让「正在上课 / 下一节」的进度与倒计时随时间刷新
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            now = LocalTime.now()
        }
    }

    val today = LocalDate.now()
    val todayWeekday = today.dayOfWeek.value
    val todayLessons = remember(table, todayWeekday) {
        todayLessonsOf(table, todayWeekday)
    }

    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<List<DraftService>>(emptyList()) }

    val subtitle = when {
        table == null -> "学习通教务课表"
        else -> listOfNotNull(
            table.semester.takeIf { it.isNotBlank() },
            "第 ${table.currentWeek} 周",
        ).joinToString(" · ")
    }

    CampusPageScaffold(
        title = "${today.monthValue}月${today.dayOfMonth}日 · ${weekdayCn(todayWeekday)}",
        subtitle = subtitle,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp + LocalDockInsets.current.bottom),
            verticalArrangement = Arrangement.spacedBy(CampusSpacing.section),
        ) {
            item {
                CodeEntryRow(
                    presenter = presenter,
                    onOpenService = onOpenService,
                    onOpenCode = onOpenCode,
                )
            }

            item {
                NowCard(
                    timetablePresenter = timetablePresenter,
                    table = table,
                    lessons = todayLessons,
                    now = now,
                    todayWeekday = todayWeekday,
                    onOpenTimetable = onOpenTimetable,
                    onOpenChaoxing = onOpenChaoxing,
                )
            }

            item { SectionHeader(title = "今日课程") }

            item {
                TodayTimeline(
                    lessons = todayLessons,
                    onOpenTimetable = onOpenTimetable,
                )
            }

            item {
                SectionHeader(
                    title = "常用服务",
                    actionText = "编辑",
                    onAction = {
                        draft = buildDraft(services, presenter.favoriteServices)
                        editing = true
                    },
                )
            }

            item {
                FavoritesGrid(
                    services = services,
                    favoriteIds = presenter.favoriteServices,
                    onOpenService = onOpenService,
                )
            }

            if (presenter.wanxiaoLoggedIn || presenter.quzhiLoggedIn) {
                item { SectionHeader(title = "余额") }
                item {
                    CampusGroupCard {
                        if (presenter.wanxiaoLoggedIn) {
                            CampusListItem(
                                title = "完美校园 · 校园卡余额",
                                subtitle = presenter.wanxiaoError ?: "点击查看流水",
                                glyph = "校",
                                accentArgb = 0xFF4C7DF0,
                                trailingText = presenter.wanxiaoBalance
                                    ?.let { "¥" + String.format(Locale.CHINA, "%.2f", it) }
                                    ?: "—",
                                onClick = { onOpenService("wanxiao") },
                            )
                        }
                        if (presenter.wanxiaoLoggedIn && presenter.quzhiLoggedIn) Hairline()
                        if (presenter.quzhiLoggedIn) {
                            CampusListItem(
                                title = "趣智校园 · 钱包余额",
                                subtitle = presenter.quzhiError ?: "点击查看账单",
                                glyph = "趣",
                                accentArgb = 0xFF2F6F5E,
                                trailingText = presenter.quzhiBalance?.let { "¥$it" } ?: "—",
                                onClick = { onOpenService("quzhi") },
                            )
                        }
                    }
                }
            }

            presenter.error?.let { message ->
                item {
                    ErrorState(
                        message = message,
                        onRetry = { presenter.refresh() },
                    )
                }
            }

            item {
                FooterNote("数据仅保存在本机；课表来自学校教务系统，校园码与使用码仅限本人使用。")
            }
        }
    }

    if (editing) {
        FavoritesEditorDialog(
            draft = draft,
            onChange = { draft = it },
            onDismiss = { editing = false },
            onConfirm = {
                presenter.saveFavorites(draft.filter { it.selected }.map { it.id })
                editing = false
            },
        )
    }
}

// ---------------------------------------------------------------------------
// 亮码区：只显示状态，不显示二维码 / 完整使用码
// ---------------------------------------------------------------------------

@Composable
private fun CodeEntryRow(
    presenter: TodayPresenter,
    onOpenService: (String) -> Unit,
    onOpenCode: (String) -> Unit,
) {
    CampusCard(contentPadding = PaddingValues(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CodeEntry(
                modifier = Modifier.weight(1f),
                title = "校园码",
                status = if (presenter.wanxiaoLoggedIn) "已登录" else "未登录",
                action = if (presenter.wanxiaoLoggedIn) "点击亮码" else "去登录",
                tone = if (presenter.wanxiaoLoggedIn) StateTone.POSITIVE else StateTone.NEUTRAL,
                onClick = {
                    if (presenter.wanxiaoLoggedIn) onOpenCode("wanxiao") else onOpenService("wanxiao")
                },
            )
            val useCode = presenter.useCode
            CodeEntry(
                modifier = Modifier.weight(1f),
                title = "洗澡码",
                status = when {
                    !presenter.quzhiLoggedIn -> "未登录"
                    useCode == null -> "读取中"
                    useCode.enabled -> "已开启"
                    else -> "已关闭"
                },
                action = if (presenter.quzhiLoggedIn) "看大码" else "去登录",
                tone = when {
                    !presenter.quzhiLoggedIn -> StateTone.NEUTRAL
                    useCode?.enabled == true -> StateTone.POSITIVE
                    else -> StateTone.WARNING
                },
                onClick = {
                    if (presenter.quzhiLoggedIn) onOpenCode("quzhi") else onOpenService("quzhi")
                },
            )
            CodeEntry(
                modifier = Modifier.weight(1f),
                title = "饮水机",
                status = if (presenter.tmallLoggedIn) "${presenter.devicesCount} 台已存" else "未导入",
                action = if (presenter.tmallLoggedIn) "去接水" else "去导入",
                tone = if (presenter.tmallLoggedIn) StateTone.POSITIVE else StateTone.NEUTRAL,
                onClick = { onOpenService("tmall") },
            )
        }
    }
}

@Composable
private fun CodeEntry(
    title: String,
    status: String,
    action: String,
    tone: StateTone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        StateTag(text = status, tone = tone)
        Text(
            text = action,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------
// 此刻卡
// ---------------------------------------------------------------------------

@Composable
private fun NowCard(
    timetablePresenter: ChaoxingTimetablePresenter,
    table: ChaoxingJwTimetable?,
    lessons: List<TodayLesson>,
    now: LocalTime,
    todayWeekday: Int,
    onOpenTimetable: () -> Unit,
    onOpenChaoxing: () -> Unit,
) {
    val account = timetablePresenter.account
    val loading = timetablePresenter.loading || timetablePresenter.booting
    if (account == null && !loading) {
        // 首屏空态保持紧凑：只占一张卡的高度，让今日课程/常用服务尽量出现在首屏
        CampusCard {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "登",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "登录学习通后查看课表",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "登录一次即可同步，课表仅本机展示",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onOpenChaoxing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("去登录学习通")
                }
            }
        }
        return
    }
    if (table == null) {
        if (loading) {
            CampusCard { SkeletonRows(rows = 3) }
        } else {
            CampusCard {
                Text(
                    text = timetablePresenter.error ?: "暂无课表数据",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        return
    }
    val ready = table
    val current = lessons.firstOrNull { it.isRunningAt(now) }
    val next = lessons.firstOrNull { it.start?.isAfter(now) == true }
    CampusCard(onClick = onOpenTimetable) {
        when {
            current != null -> {
                StateTag(text = "正在上课", tone = StateTone.POSITIVE)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = current.lesson.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${current.lesson.placeText} · ${current.timeText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(10.dp))
                ProgressBar(fraction = current.progressAt(now))
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "还剩 ${current.minutesLeftAt(now)} 分钟",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            next != null -> {
                val minutes = next.minutesUntil(now)
                StateTag(
                    text = if (minutes != null) "$minutes 分钟后上课" else "下一节",
                    tone = StateTone.NEUTRAL,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = next.lesson.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${next.lesson.placeText} · ${next.timeText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            lessons.isEmpty() -> {
                StateTag(text = "今天没有课", tone = StateTone.NEUTRAL)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = nextCourseDayText(ready, todayWeekday) ?: "本周后面也没有课程安排。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            lessons.none { it.start != null } -> {
                StateTag(text = "今天有 ${lessons.size} 节课", tone = StateTone.NEUTRAL)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "教务系统暂未给出节次时间，点开课表可看详情。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> {
                StateTag(text = "今天的课已结束", tone = StateTone.NEUTRAL)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = nextCourseDayText(ready, todayWeekday) ?: "本周后面也没有课程安排。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "点击查看完整课表",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ProgressBar(fraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

// ---------------------------------------------------------------------------
// 今日课程时间线
// ---------------------------------------------------------------------------

@Composable
private fun TodayTimeline(
    lessons: List<TodayLesson>,
    onOpenTimetable: () -> Unit,
) {
    CampusGroupCard {
        if (lessons.isEmpty()) {
            Text(
                text = "今天没有课程安排",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = CampusSpacing.rowVertical),
            )
            return@CampusGroupCard
        }
        lessons.forEachIndexed { index, item ->
            if (index > 0) Hairline()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenTimetable)
                    .padding(vertical = CampusSpacing.rowVertical),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.timeText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(92.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.lesson.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.lesson.placeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 常用服务
// ---------------------------------------------------------------------------

@Composable
private fun FavoritesGrid(
    services: List<CampusService>,
    favoriteIds: List<String>,
    onOpenService: (String) -> Unit,
) {
    val favorites = favoriteIds.mapNotNull { id -> services.firstOrNull { it.descriptor.id == id } }
    CampusCard(contentPadding = PaddingValues(12.dp)) {
        if (favorites.isEmpty()) {
            Text(
                text = "还没有常用服务，点右上角「编辑」添加。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            return@CampusCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            favorites.chunked(4).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    row.forEach { service ->
                        val descriptor = service.descriptor
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenService(descriptor.id) }
                                .padding(vertical = 10.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            GlyphBadge(glyph = descriptor.glyph, accentArgb = descriptor.accentArgb)
                            Text(
                                text = descriptor.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(4 - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class DraftService(
    val id: String,
    val name: String,
    val glyph: String,
    val accentArgb: Long,
    val selected: Boolean,
)

private fun buildDraft(services: List<CampusService>, favoriteIds: List<String>): List<DraftService> {
    val picked = favoriteIds.mapNotNull { id -> services.firstOrNull { it.descriptor.id == id } }
    val rest = services.filter { service -> favoriteIds.none { it == service.descriptor.id } }
    return (picked + rest).map { service ->
        val descriptor = service.descriptor
        DraftService(
            id = descriptor.id,
            name = descriptor.name,
            glyph = descriptor.glyph,
            accentArgb = descriptor.accentArgb,
            selected = favoriteIds.any { it == descriptor.id },
        )
    }
}

@Composable
private fun FavoritesEditorDialog(
    draft: List<DraftService>,
    onChange: (List<DraftService>) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val selectedCount = draft.count { it.selected }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑常用服务") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "勾选要显示的服务，上下调整顺序；至少保留 1 个。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                draft.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = item.selected,
                            // 只剩一个已选服务时不允许再取消，保证至少保留 1 个
                            enabled = !item.selected || selectedCount > 1,
                            onCheckedChange = { checked ->
                                onChange(
                                    draft.toMutableList().also { list ->
                                        list[index] = item.copy(selected = checked)
                                    },
                                )
                            },
                        )
                        GlyphBadge(
                            glyph = item.glyph,
                            accentArgb = item.accentArgb,
                            size = 32.dp,
                            fontSize = 13,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(
                            onClick = {
                                onChange(
                                    draft.toMutableList().also { list ->
                                        val above = list[index - 1]
                                        list[index - 1] = list[index]
                                        list[index] = above
                                    },
                                )
                            },
                            enabled = index > 0,
                        ) { Text("上移") }
                        TextButton(
                            onClick = {
                                onChange(
                                    draft.toMutableList().also { list ->
                                        val below = list[index + 1]
                                        list[index + 1] = list[index]
                                        list[index] = below
                                    },
                                )
                            },
                            enabled = index < draft.lastIndex,
                        ) { Text("下移") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = selectedCount >= 1) { Text("完成") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

// ---------------------------------------------------------------------------
// 课程计算
// ---------------------------------------------------------------------------

private data class TodayLesson(
    val lesson: ChaoxingJwLesson,
    val start: LocalTime?,
    val end: LocalTime?,
) {
    val timeText: String
        get() = if (start != null && end != null) {
            "${start.format(ClockFormat)}-${end.format(ClockFormat)}"
        } else {
            lesson.periodText
        }

    fun isRunningAt(now: LocalTime): Boolean {
        val s = start ?: return false
        val e = end ?: return false
        return !now.isBefore(s) && now.isBefore(e)
    }

    fun progressAt(now: LocalTime): Float {
        val s = start ?: return 0f
        val e = end ?: return 0f
        val total = Duration.between(s, e).toSeconds().toFloat()
        if (total <= 0f) return 0f
        val passed = Duration.between(s, now).toSeconds().toFloat()
        return (passed / total).coerceIn(0f, 1f)
    }

    fun minutesLeftAt(now: LocalTime): Long {
        val e = end ?: return 0L
        return Duration.between(now, e).toMinutes().coerceAtLeast(0L)
    }

    fun minutesUntil(now: LocalTime): Long? {
        val s = start ?: return null
        return Duration.between(now, s).toMinutes().coerceAtLeast(0L)
    }
}

private val ClockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun todayLessonsOf(table: ChaoxingJwTimetable?, weekday: Int): List<TodayLesson> {
    if (table == null) return emptyList()
    return table.lessons
        .filter { it.weekday == weekday && it.activeInWeek(table.week) }
        .sortedWith(compareBy({ it.startPeriod }, { it.endPeriod }))
        .map { lesson ->
            TodayLesson(
                lesson = lesson,
                start = table.periods.firstOrNull { it.index == lesson.startPeriod }?.start?.let(::parseClock),
                end = table.periods.firstOrNull { it.index == lesson.endPeriod }?.end?.let(::parseClock),
            )
        }
}

/** 教务节次时间可能是 HH:mm 或 HH:mm:ss（也可能为空），解析失败返回 null */
private fun parseClock(text: String): LocalTime? {
    val value = text.trim()
    if (value.isEmpty()) return null
    return runCatching { LocalTime.parse(value) }.getOrNull()
        ?: runCatching { LocalTime.parse(value, DateTimeFormatter.ofPattern("HH:mm")) }.getOrNull()
        ?: runCatching { LocalTime.parse(value, DateTimeFormatter.ofPattern("HH:mm:ss")) }.getOrNull()
        ?: runCatching { LocalTime.parse(value, DateTimeFormatter.ofPattern("H:mm")) }.getOrNull()
        ?: runCatching { LocalTime.parse(value, DateTimeFormatter.ofPattern("H:mm:ss")) }.getOrNull()
}

/** 本周内下一个有课日的预告；没有则返回 null */
private fun nextCourseDayText(table: ChaoxingJwTimetable, todayWeekday: Int): String? {
    for (weekday in (todayWeekday + 1)..7) {
        val lessons = table.lessons
            .filter { it.weekday == weekday && it.activeInWeek(table.week) }
            .sortedWith(compareBy({ it.startPeriod }, { it.endPeriod }))
        if (lessons.isNotEmpty()) {
            val first = lessons.first()
            return "${weekdayCn(weekday)}有 ${lessons.size} 节课 · 首节「${first.name}」${first.placeText}"
        }
    }
    return null
}

private fun weekdayCn(weekday: Int): String = when (weekday) {
    1 -> "周一"
    2 -> "周二"
    3 -> "周三"
    4 -> "周四"
    5 -> "周五"
    6 -> "周六"
    else -> "周日"
}
