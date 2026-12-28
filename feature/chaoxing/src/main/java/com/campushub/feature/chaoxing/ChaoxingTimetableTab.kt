package com.campushub.feature.chaoxing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.common.CampusResult
import com.campushub.service.chaoxing.protocol.ChaoxingAccount
import com.campushub.service.chaoxing.protocol.ChaoxingClient
import com.campushub.service.chaoxing.protocol.ChaoxingJwLesson
import com.campushub.service.chaoxing.protocol.ChaoxingJwPeriod
import com.campushub.service.chaoxing.protocol.ChaoxingJwTimetable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * 课表一级菜单的数据入口（挂到 CampusHubRoot 的底部「课表」tab 上，跨 tab 保留状态）。
 * 只读展示学习通/强智教务课表，不修改教务数据。
 */
class ChaoxingTimetablePresenter(
    private val client: ChaoxingClient,
    private val scope: CoroutineScope,
) {
    var account by mutableStateOf<ChaoxingAccount?>(null)
        private set
    var timetable by mutableStateOf<ChaoxingJwTimetable?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var booting by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    var showFullInfo by mutableStateOf(true)
    var showNonCurrent by mutableStateOf(false)

    var detailLessons by mutableStateOf<List<ChaoxingJwLesson>?>(null)
        private set

    private val cache = mutableMapOf<Int, ChaoxingJwTimetable>()

    /** 每次进入课表 tab 时调用：未登录则恢复本地会话，已登录但没数据则拉一次 */
    fun ensureLoaded() {
        if (booting || loading) return
        val live = client.account
        if (live == null) {
            if (account != null) {
                account = null
                timetable = null
                cache.clear()
                error = null
            }
            boot()
            return
        }
        if (account == null || account?.uid != live.uid) {
            account = live
            timetable = null
            cache.clear()
            error = null
        }
        if (timetable == null) loadTimetable(null)
    }

    private fun boot() {
        if (booting || loading) return
        booting = true
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { client.restoreSession() }.getOrNull()
            }
            booting = false
            if (saved != null) {
                account = saved
                if (timetable == null) loadTimetable(null)
            } else {
                account = null
            }
        }
    }

    fun refresh() {
        loadTimetable(timetable?.week, force = true)
    }

    fun retry() {
        loadTimetable(timetable?.week, force = true)
    }

    fun goCurrentWeek() {
        val t = timetable ?: return
        if (t.week != t.currentWeek) loadTimetable(t.currentWeek)
    }

    fun shiftWeek(delta: Int) {
        val t = timetable ?: return
        val target = t.week + delta
        val allowed = t.weeks.map { it.week }
        if (allowed.isNotEmpty()) {
            if (target !in allowed) return
        } else if (target !in 1..30) {
            return
        }
        loadTimetable(target)
    }

    fun openDetail(lessons: List<ChaoxingJwLesson>) {
        detailLessons = lessons
    }

    fun closeDetail() {
        detailLessons = null
    }

    private fun loadTimetable(week: Int?, force: Boolean = false) {
        if (loading) return
        if (!force && week != null) {
            cache[week]?.let {
                timetable = it
                error = null
                return
            }
        }
        loading = true
        error = null
        scope.launch {
            when (val result = client.fetchJwTimetable(week)) {
                is CampusResult.Success -> {
                    cache[result.data.week] = result.data
                    timetable = result.data
                    error = null
                }
                is CampusResult.Failure -> error = result.message
            }
            loading = false
        }
    }
}

@Composable
fun ChaoxingTimetableTab(
    presenter: ChaoxingTimetablePresenter,
    onOpenChaoxing: () -> Unit,
) {
    LaunchedEffect(Unit) { presenter.ensureLoaded() }
    val dark = isSystemInDarkTheme()
    Column(modifier = Modifier.fillMaxSize()) {
        TimetableTopBar(presenter, onOpenChaoxing)
        when {
            presenter.booting -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            presenter.account == null -> TimetableLoginPrompt(onOpenChaoxing)
            else -> {
                val table = presenter.timetable
                if (table != null) {
                    WeekSwitcher(presenter, table)
                    TimetableTools(presenter)
                }
                presenter.error?.let { message ->
                    TimetableErrorBanner(
                        message = message,
                        onRetry = { presenter.retry() },
                        onOpenChaoxing = onOpenChaoxing,
                    )
                }
                when {
                    table != null -> TimetableGridArea(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        presenter = presenter,
                        table = table,
                        dark = dark,
                    )
                    presenter.loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "正在加载教务课表…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    else -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "暂无课表数据",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
    presenter.detailLessons?.let { lessons ->
        LessonDetailDialog(
            lessons = lessons,
            table = presenter.timetable,
            onDismiss = { presenter.closeDetail() },
        )
    }
}

@Composable
private fun TimetableTopBar(presenter: ChaoxingTimetablePresenter, onOpenChaoxing: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "课表",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            val subtitle = when {
                presenter.booting -> "正在恢复学习通登录态…"
                presenter.account == null -> "学习通教务课表 · 尚未登录"
                else -> listOfNotNull(
                    presenter.timetable?.semester?.takeIf { it.isNotBlank() },
                    presenter.account?.name?.takeIf { it.isNotBlank() },
                    "赤峰大学教务",
                ).joinToString(" · ")
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (presenter.loading || presenter.booting) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(4.dp))
        }
        TextButton(
            onClick = { presenter.refresh() },
            enabled = presenter.account != null && !presenter.loading && !presenter.booting,
        ) { Text("刷新") }
        TextButton(onClick = onOpenChaoxing) { Text("学习通") }
    }
}

@Composable
private fun TimetableLoginPrompt(onOpenChaoxing: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "课",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "登录学习通后查看课表",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "课表来自赤峰大学教务系统，登录一次学习通即可自动同步；仅在本机展示，不修改教务数据。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onOpenChaoxing) { Text("去登录学习通") }
        }
    }
}

@Composable
private fun WeekSwitcher(presenter: ChaoxingTimetablePresenter, table: ChaoxingJwTimetable) {
    val weekList = table.weeks.map { it.week }
    val minWeek = weekList.minOrNull() ?: 1
    val maxWeek = weekList.maxOrNull() ?: 30
    val info = table.weeks.firstOrNull { it.week == table.week }
    val isCurrent = table.week == table.currentWeek
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = { presenter.shiftWeek(-1) },
            enabled = table.week > minWeek && !presenter.loading,
        ) { Text("‹", fontSize = 22.sp, fontWeight = FontWeight.Medium) }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "第 ${table.week} 周",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "本周",
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = !presenter.loading) { presenter.goCurrentWeek() }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "回到本周",
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            val weekSub = listOfNotNull(
                info?.dateRange?.takeIf { it.isNotBlank() },
                info?.startDate?.takeIf { it.isNotBlank() }?.let { "周一起" },
            ).joinToString(" · ")
            if (weekSub.isNotBlank()) {
                Text(
                    text = weekSub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TextButton(
            onClick = { presenter.shiftWeek(1) },
            enabled = table.week < maxWeek && !presenter.loading,
        ) { Text("›", fontSize = 22.sp, fontWeight = FontWeight.Medium) }
    }
}

@Composable
private fun TimetableTools(presenter: ChaoxingTimetablePresenter) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "点击课程看详情",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TogglePill(
            text = "完整信息",
            checked = presenter.showFullInfo,
            onClick = { presenter.showFullInfo = !presenter.showFullInfo },
        )
        Spacer(modifier = Modifier.width(6.dp))
        TogglePill(
            text = "显示非本周",
            checked = presenter.showNonCurrent,
            onClick = { presenter.showNonCurrent = !presenter.showNonCurrent },
        )
    }
}

@Composable
private fun TogglePill(text: String, checked: Boolean, onClick: () -> Unit) {
    val bg = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            color = fg,
            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
private fun TimetableErrorBanner(message: String, onRetry: () -> Unit, onOpenChaoxing: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onRetry) { Text("重试") }
            TextButton(onClick = onOpenChaoxing) { Text("去学习通") }
        }
    }
}

@Composable
private fun TimetableGridArea(
    modifier: Modifier,
    presenter: ChaoxingTimetablePresenter,
    table: ChaoxingJwTimetable,
    dark: Boolean,
) {
    val periods = remember(table) { periodsFor(table) }
    val periodRows = remember(periods) { periods.mapIndexed { row, p -> p.index to row }.toMap() }
    val startDate = remember(table) {
        table.weeks.firstOrNull { it.week == table.week }?.startDate?.takeIf { it.isNotBlank() }
            ?: table.startDate
    }
    val todayDay = remember(startDate) { todayWeekday(startDate) }
    val activeGroups = remember(table.lessons, table.week) { groupActiveLessons(table.lessons, table.week) }
    val minuteTick by produceState(0L) {
        while (true) {
            value = System.currentTimeMillis()
            delay(30_000L)
        }
    }
    val nowRow = remember(periods, minuteTick) { currentPeriodRow(periods) }
    val nonCurrent = remember(table.lessons, table.week) {
        table.lessons.filter { !it.activeInWeek(table.week) }
    }

    val todayTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val gridLine = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
    Column(modifier = modifier) {
        WeekdayHeader(startDate = startDate, todayDay = todayDay)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            val rowH = 54.dp
            val timeColW = 36.dp
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Column(modifier = Modifier.width(timeColW)) {
                    periods.forEachIndexed { row, period ->
                        val isNow = row == nowRow
                        Column(
                            modifier = Modifier.fillMaxWidth().height(rowH),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = period.index.toString(),
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                color = if (isNow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isNow) FontWeight.Bold else FontWeight.Medium,
                            )
                            if (period.start.isNotBlank()) {
                                Text(
                                    text = period.start.take(5),
                                    fontSize = 8.sp,
                                    lineHeight = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().height(rowH * periods.size),
                ) {
                    val fullWidth = maxWidth
                    val colW = fullWidth / 7
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val colStep = size.width / 7f
                        val rowStep = rowH.toPx()
                        if (todayDay in 1..7) {
                            drawRect(
                                color = todayTint,
                                topLeft = Offset(colStep * (todayDay - 1), 0f),
                                size = Size(colStep, size.height),
                            )
                        }
                        if (nowRow != null) {
                            drawRect(
                                color = todayTint,
                                topLeft = Offset(0f, rowStep * nowRow),
                                size = Size(size.width, rowStep),
                            )
                        }
                        val line = gridLine
                        for (i in 1..6) {
                            drawLine(
                                color = line,
                                start = Offset(colStep * i, 0f),
                                end = Offset(colStep * i, size.height),
                                strokeWidth = 1f,
                            )
                        }
                        for (i in 0..periods.size) {
                            drawLine(
                                color = line,
                                start = Offset(0f, rowStep * i),
                                end = Offset(size.width, rowStep * i),
                                strokeWidth = 1f,
                            )
                        }
                    }
                    if (presenter.showNonCurrent) {
                        nonCurrent.forEach { lesson ->
                            val startRow = periodRows[lesson.startPeriod]
                            val endRow = periodRows[lesson.endPeriod]
                            if (startRow != null && endRow != null && endRow >= startRow) {
                                LessonBlock(
                                    group = LessonGroup(
                                        lessons = listOf(lesson),
                                        weekday = lesson.weekday,
                                        startPeriod = lesson.startPeriod,
                                        endPeriod = lesson.endPeriod,
                                    ),
                                    startRow = startRow,
                                    endRow = endRow,
                                    colW = colW,
                                    rowH = rowH,
                                    colors = lessonColors(lesson.name, dark),
                                    fullInfo = presenter.showFullInfo,
                                    dimmed = true,
                                    onClick = { presenter.openDetail(listOf(lesson)) },
                                )
                            }
                        }
                    }
                    activeGroups.forEach { group ->
                        val startRow = periodRows[group.startPeriod]
                        val endRow = periodRows[group.endPeriod]
                        if (startRow != null && endRow != null && endRow >= startRow) {
                            LessonBlock(
                                group = group,
                                startRow = startRow,
                                endRow = endRow,
                                colW = colW,
                                rowH = rowH,
                                colors = lessonColors(group.lessons.first().name, dark),
                                fullInfo = presenter.showFullInfo,
                                dimmed = false,
                                onClick = { presenter.openDetail(group.lessons) },
                            )
                        }
                    }
                }
            }
            val emptyHint = if (activeGroups.isEmpty() && !presenter.showNonCurrent) {
                "这一周没有课程安排（可能是空周或尚未开课）"
            } else {
                null
            }
            if (emptyHint != null) {
                Text(
                    text = emptyHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 16.dp, end = 16.dp),
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = "数据来自学校教务系统（cxjw.cfu.edu.cn），仅本机展示；周次与调停课以教务系统为准。点课程可看教师/地点/周次等详情。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 20.dp),
            )
        }
    }
}

@Composable
private fun WeekdayHeader(startDate: String, todayDay: Int) {
    val dates = remember(startDate) {
        if (startDate.isBlank()) emptyList()
        else (1..7).map { day -> weekdayDateLabel(startDate, day) }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(modifier = Modifier.width(36.dp))
        listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日").forEachIndexed { index, label ->
            val day = index + 1
            val isToday = day == todayDay
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isToday) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = if (isToday) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
                Text(
                    text = dates.getOrElse(index) { "" },
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

private data class LessonGroup(
    val lessons: List<ChaoxingJwLesson>,
    val weekday: Int,
    val startPeriod: Int,
    val endPeriod: Int,
)

@Composable
private fun LessonBlock(
    group: LessonGroup,
    startRow: Int,
    endRow: Int,
    colW: Dp,
    rowH: Dp,
    colors: LessonColors,
    fullInfo: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
) {
    val spanRows = (endRow - startRow + 1).coerceAtLeast(1)
    val first = group.lessons.first()
    val bgAlpha = if (dimmed) 0.35f else 1f
    Box(
        modifier = Modifier
            .offset(x = colW * (group.weekday - 1) + 2.dp, y = rowH * startRow + 2.dp)
            .width(colW - 4.dp)
            .height(rowH * spanRows - 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.bg.copy(alpha = bgAlpha))
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = first.name,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.fg.copy(alpha = if (dimmed) 0.55f else 1f),
                maxLines = if (spanRows >= 2) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            val room = first.room.ifBlank { first.building }.takeIf { it.isNotBlank() }
            if (room != null) {
                Text(
                    text = room,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    color = colors.fg.copy(alpha = if (dimmed) 0.5f else 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (fullInfo && spanRows >= 3) {
                val detail = listOf(first.teacher, first.weeksText)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        color = colors.fg.copy(alpha = if (dimmed) 0.45f else 0.76f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (group.lessons.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(50))
                    .background(colors.fg)
                    .padding(horizontal = 3.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+${group.lessons.size - 1}",
                    fontSize = 7.sp,
                    lineHeight = 9.sp,
                    color = colors.bg,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun LessonDetailDialog(
    lessons: List<ChaoxingJwLesson>,
    table: ChaoxingJwTimetable?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (lessons.size == 1) "课程详情" else "该时段有 ${lessons.size} 门课",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                lessons.forEachIndexed { index, lesson ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                    LessonDetailBlock(lesson = lesson, table = table)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun LessonDetailBlock(lesson: ChaoxingJwLesson, table: ChaoxingJwTimetable?) {
    val colors = lessonColors(lesson.name, isSystemInDarkTheme())
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(9.dp).clip(CircleShape).background(colors.fg),
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = lesson.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        val timeText = listOfNotNull(
            lesson.periodText,
            table?.timeRange(lesson)?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        DetailRow("节次", timeText)
        DetailRow("教师", lesson.teacher)
        val place = listOf(lesson.room, lesson.building, lesson.campus)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")
        DetailRow("地点", place)
        val weekText = buildString {
            append(lesson.weeksText)
            if (table != null && !lesson.activeInWeek(table.week)) {
                append("（非本周 · 当前查看第 ${table.week} 周）")
            }
        }
        DetailRow("周次", weekText)
        DetailRow("学分", lesson.credits)
        DetailRow("考核", lesson.examType)
        DetailRow("班级", lesson.audience)
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(38.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun periodsFor(table: ChaoxingJwTimetable): List<ChaoxingJwPeriod> {
    if (table.periods.isNotEmpty()) return table.periods.sortedBy { it.index }
    val maxPeriod = maxOf(12, table.lessons.maxOfOrNull { it.endPeriod } ?: 1)
    return (1..maxPeriod).map { ChaoxingJwPeriod(index = it, start = "", end = "") }
}

/** 当前节次所在行（正在上课时高亮整行）；不在上课时间返回 null */
private fun currentPeriodRow(periods: List<ChaoxingJwPeriod>): Int? {
    val now = java.time.LocalTime.now()
    periods.forEachIndexed { row, period ->
        val start = parseClock(period.start) ?: return@forEachIndexed
        val end = parseClock(period.end) ?: return@forEachIndexed
        if (!now.isBefore(start) && now.isBefore(end)) return row
    }
    return null
}

private fun parseClock(text: String): java.time.LocalTime? = runCatching {
    val parts = text.trim().split(':')
    if (parts.size < 2) return null
    java.time.LocalTime.of(parts[0].toInt(), parts[1].toInt())
}.getOrNull()

private fun groupActiveLessons(lessons: List<ChaoxingJwLesson>, week: Int): List<LessonGroup> {
    return lessons.filter { it.activeInWeek(week) }
        .groupBy { it.weekday }
        .flatMap { (_, dayLessons) ->
            val sorted = dayLessons.sortedWith(compareBy({ it.startPeriod }, { it.endPeriod }))
            val groups = mutableListOf<MutableList<ChaoxingJwLesson>>()
            sorted.forEach { lesson ->
                val hit = groups.firstOrNull { group ->
                    group.any { it.startPeriod <= lesson.endPeriod && lesson.startPeriod <= it.endPeriod }
                }
                if (hit != null) hit.add(lesson) else groups.add(mutableListOf(lesson))
            }
            groups.map { group ->
                LessonGroup(
                    lessons = group,
                    weekday = group.first().weekday,
                    startPeriod = group.minOf { it.startPeriod },
                    endPeriod = group.maxOf { it.endPeriod },
                )
            }
        }
}

private fun weekdayDateLabel(startDate: String, day: Int): String = runCatching {
    val start = LocalDate.parse(startDate)
    val d = start.plusDays((day - 1).toLong())
    "${d.monthValue}.${d.dayOfMonth}"
}.getOrDefault("")

private fun todayWeekday(startDate: String): Int = runCatching {
    val start = LocalDate.parse(startDate)
    val today = LocalDate.now()
    val diff = java.time.temporal.ChronoUnit.DAYS.between(start, today)
    if (diff in 0L..6L) (diff + 1).toInt() else 0
}.getOrDefault(0)

private data class LessonColors(val bg: Color, val fg: Color)

private val LightLessonPalette = listOf(
    LessonColors(Color(0xFFE3F1FB), Color(0xFF174A7E)),
    LessonColors(Color(0xFFE6F4E9), Color(0xFF1E5631)),
    LessonColors(Color(0xFFFFF1DF), Color(0xFF8A4B00)),
    LessonColors(Color(0xFFF3E8FA), Color(0xFF6A1B9A)),
    LessonColors(Color(0xFFFCE8E8), Color(0xFF9C1C1C)),
    LessonColors(Color(0xFFDFF5F7), Color(0xFF006064)),
    LessonColors(Color(0xFFFFF8D6), Color(0xFF6D5A00)),
    LessonColors(Color(0xFFE8ECEF), Color(0xFF37474F)),
)

private val DarkLessonPalette = listOf(
    LessonColors(Color(0xFF1D3A55), Color(0xFFCDE4FF)),
    LessonColors(Color(0xFF1E3E2A), Color(0xFFC8F0D1)),
    LessonColors(Color(0xFF4A3312), Color(0xFFFFDCB0)),
    LessonColors(Color(0xFF3B2549), Color(0xFFE8D4FF)),
    LessonColors(Color(0xFF4A2226), Color(0xFFFFD2D4)),
    LessonColors(Color(0xFF123C42), Color(0xFFB8ECF2)),
    LessonColors(Color(0xFF433E17), Color(0xFFFFF0B3)),
    LessonColors(Color(0xFF2C343A), Color(0xFFD8E2EA)),
)

private fun lessonColors(name: String, dark: Boolean): LessonColors {
    val palette = if (dark) DarkLessonPalette else LightLessonPalette
    val idx = ((name.hashCode() % palette.size) + palette.size) % palette.size
    return palette[idx]
}
