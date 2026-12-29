package com.campushub.feature.chaoxing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.common.CampusResult
import com.campushub.core.designsystem.Hairline
import com.campushub.core.designsystem.LocalDockInsets
import com.campushub.service.chaoxing.protocol.ChaoxingAccount
import com.campushub.service.chaoxing.protocol.ChaoxingClient
import com.campushub.service.chaoxing.protocol.ChaoxingJwLesson
import com.campushub.service.chaoxing.protocol.ChaoxingJwPeriod
import com.campushub.service.chaoxing.protocol.ChaoxingJwTimetable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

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
    var showNonCurrent by mutableStateOf(true)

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

// 课表网格尺寸（对照不高山上课程表：节次列 35dp、单周表头 40dp、行高 72dp、课程卡不透明度 0.85）
private val GRID_SECTION_WIDTH = 35.dp
private val GRID_HEADER_HEIGHT = 40.dp
private val GRID_ROW_HEIGHT = 72.dp
private const val COURSE_COLOR_OPACITY = 0.85f

/** 课程色板（取自不高山上课程表的彩色卡片观感） */
private val COURSE_PALETTE = listOf(
    Color(0xFFF5A623),
    Color(0xFFE85D4A),
    Color(0xFF2E9E5B),
    Color(0xFF8E44AD),
    Color(0xFF179E9A),
    Color(0xFF1BA3C6),
    Color(0xFF1E88E5),
    Color(0xFF9CCC3C),
    Color(0xFFE84A6F),
    Color(0xFF7E57C2),
    Color(0xFFF2C200),
    Color(0xFFC0392B),
    Color(0xFF2D9CDB),
    Color(0xFF27AE60),
    Color(0xFFEB5757),
    Color(0xFF9B51E0),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChaoxingTimetableTab(
    presenter: ChaoxingTimetablePresenter,
    backgroundImagePath: String? = null,
    showWeekend: Boolean = true,
    onBackgroundImagePathChange: (String?) -> Unit = {},
    onShowWeekendChange: (Boolean) -> Unit = {},
    onOpenChaoxing: () -> Unit,
) {
    LaunchedEffect(Unit) { presenter.ensureLoaded() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = isSystemInDarkTheme()
    var showSettings by remember { mutableStateOf(false) }
    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var bgAspect by remember { mutableStateOf(0.72f) }

    val background by produceState<ImageBitmap?>(initialValue = null, backgroundImagePath) {
        value = withContext(Dispatchers.IO) {
            backgroundImagePath?.takeIf { it.isNotBlank() }?.let { decodeBackground(it) }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val source = withContext(Dispatchers.IO) { decodeSourceBitmap(context, uri) }
                if (source != null) {
                    pendingCropBitmap = source
                } else {
                    Toast.makeText(context, "读取图片失败，请换一张试试", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val table = presenter.timetable

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        TimetableTopBar(
            presenter = presenter,
            table = table,
            onRefresh = { presenter.refresh() },
            onOpenSettings = { showSettings = true },
        )
        when {
            presenter.booting -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            presenter.account == null -> TimetableLoginPrompt(onOpenChaoxing)
            else -> {
                presenter.error?.let { message ->
                    TimetableErrorBanner(
                        message = message,
                        onRetry = { presenter.retry() },
                        onOpenChaoxing = onOpenChaoxing,
                    )
                }
                when {
                    table == null && presenter.loading -> {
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
                    table == null -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "暂无课表数据",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    else -> {
                        // 背景图只铺在网格区域（与不高山上一致：顶栏保持纯色）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .onSizeChanged { size ->
                                    if (size.width > 0 && size.height > 0) {
                                        bgAspect = size.width.toFloat() / size.height.toFloat()
                                    }
                                },
                        ) {
                            val bg = background
                            if (bg != null) {
                                Image(
                                    bitmap = bg,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                                Box(
                                    modifier = Modifier.fillMaxSize().background(
                                        if (dark) Color.Black.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.30f),
                                    ),
                                )
                            }
                            Column(modifier = Modifier.fillMaxSize()) {
                                TimetableWeekdayHeader(
                                    table = table,
                                    showWeekend = showWeekend,
                                    hasBackground = bg != null,
                                )
                                TimetableGridBody(
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    presenter = presenter,
                                    table = table,
                                    showWeekend = showWeekend,
                                    hasBackground = bg != null,
                                    onLessonClick = { lessons -> presenter.openDetail(lessons) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }) {
            TimetableSettingsSheet(
                presenter = presenter,
                backgroundImagePath = backgroundImagePath,
                showWeekend = showWeekend,
                onPickBackground = { picker.launch("image/*") },
                onClearBackground = { onBackgroundImagePathChange(null) },
                onShowWeekendChange = onShowWeekendChange,
                onRefresh = {
                    presenter.refresh()
                    showSettings = false
                },
                onOpenChaoxing = {
                    showSettings = false
                    onOpenChaoxing()
                },
            )
        }
    }

    pendingCropBitmap?.let { source ->
        BackgroundCropDialog(
            bitmap = source,
            aspect = bgAspect,
            onDismiss = { pendingCropBitmap = null },
            onConfirm = { cropped ->
                pendingCropBitmap = null
                scope.launch {
                    val path = withContext(Dispatchers.IO) { saveBackgroundBitmap(context, cropped) }
                    if (path != null) {
                        onBackgroundImagePathChange(path)
                        Toast.makeText(context, "已应用裁切后的背景", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "保存背景失败，请重试", Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )
    }

    presenter.detailLessons?.let { lessons ->
        LessonDetailDialog(
            lessons = lessons,
            table = presenter.timetable,
            onDismiss = { presenter.closeDetail() },
        )
    }
}

/** 顶栏：第一行日期 + 刷新/设置图标；第二行「‹ 第 N 周 › 本周/回到本周」（窄屏两行，对照不高山上） */
@Composable
private fun TimetableTopBar(
    presenter: ChaoxingTimetablePresenter,
    table: ChaoxingJwTimetable?,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val today = remember { LocalDate.now() }
    val dateText = remember(today) { "${today.year}/${today.monthValue}/${today.dayOfMonth}" }
    val weeks = table?.weeks?.map { it.week }.orEmpty()
    val minWeek = weeks.minOrNull() ?: 1
    val maxWeek = weeks.maxOrNull() ?: 30
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .clickable { presenter.goCurrentWeek() }
                    .padding(vertical = 4.dp),
            )
            if (presenter.loading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(4.dp))
            }
            CompactIconButton(
                icon = Icons.Filled.Refresh,
                contentDescription = "刷新课表",
                enabled = presenter.account != null && !presenter.loading && !presenter.booting,
                onClick = onRefresh,
            )
            CompactIconButton(
                icon = Icons.Filled.Settings,
                contentDescription = "课表设置",
                onClick = onOpenSettings,
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (table != null) {
                val canPrev = table.week > minWeek && !presenter.loading
                val canNext = table.week < maxWeek && !presenter.loading
                val chevronColor = MaterialTheme.colorScheme.onSurface
                Text(
                    text = "‹",
                    fontSize = 20.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (canPrev) chevronColor else chevronColor.copy(alpha = 0.3f),
                    modifier = Modifier
                        .clickable(enabled = canPrev) { presenter.shiftWeek(-1) }
                        .padding(horizontal = 6.dp),
                )
                Text(
                    text = "第 ${table.week} 周",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable { presenter.goCurrentWeek() }
                        .padding(horizontal = 2.dp),
                )
                Text(
                    text = "›",
                    fontSize = 20.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (canNext) chevronColor else chevronColor.copy(alpha = 0.3f),
                    modifier = Modifier
                        .clickable(enabled = canNext) { presenter.shiftWeek(1) }
                        .padding(horizontal = 6.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                if (table.week == table.currentWeek) {
                    WeekBadge(text = "本周", clickable = false, onClick = {})
                } else {
                    WeekBadge(text = "回到本周", clickable = true, onClick = { presenter.goCurrentWeek() })
                }
            } else {
                Text(
                    text = "教务课表",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WeekBadge(text: String, clickable: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun CompactIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(40.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
            tint = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        )
    }
}

/** 表头：左侧 35dp 空列 + 周几/日期列（今日高亮；有背景图时表头透明） */
@Composable
private fun TimetableWeekdayHeader(
    table: ChaoxingJwTimetable,
    showWeekend: Boolean,
    hasBackground: Boolean,
) {
    val days = if (showWeekend) (1..7).toList() else (1..5).toList()
    val startDate = remember(table.week, table.weeks, table.startDate) {
        table.weeks.firstOrNull { it.week == table.week }?.startDate?.takeIf { it.isNotBlank() }
            ?: table.startDate
    }
    val today = remember { LocalDate.now() }
    val names = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    val lineColor = gridLineColor(hasBackground)
    val headerBg = if (hasBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHighest

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(GRID_HEADER_HEIGHT)
            .background(headerBg)
            .drawBehind {
                drawLine(lineColor, Offset(0f, size.height), Offset(size.width, size.height), 1.2f)
            },
    ) {
        Box(
            modifier = Modifier
                .width(GRID_SECTION_WIDTH)
                .fillMaxHeight()
                .drawBehind {
                    drawLine(lineColor, Offset(size.width, 0f), Offset(size.width, size.height), 1f)
                },
        )
        days.forEach { day ->
            val date = weekdayDate(startDate, day)
            val isToday = date != null && date == today
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        if (isToday) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f)
                        else Color.Transparent,
                    )
                    .drawBehind {
                        drawLine(lineColor, Offset(size.width, 0f), Offset(size.width, size.height), 1f)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = names[day - 1],
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = date?.let { "${it.monthValue}-${it.dayOfMonth}" }.orEmpty(),
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (isToday) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 网格主体：节次列 + 各天列（课程卡直接定位；非本周课程灰色半透明并加前缀） */
@Composable
private fun TimetableGridBody(
    modifier: Modifier,
    presenter: ChaoxingTimetablePresenter,
    table: ChaoxingJwTimetable,
    showWeekend: Boolean,
    hasBackground: Boolean,
    onLessonClick: (List<ChaoxingJwLesson>) -> Unit,
) {
    val periods = remember(table) { periodsFor(table) }
    val periodRows = remember(periods) { periods.mapIndexed { row, p -> p.index to row }.toMap() }
    val days = if (showWeekend) (1..7).toList() else (1..5).toList()
    val active = remember(table.lessons, table.week) { table.lessons.filter { it.activeInWeek(table.week) } }
    val nonCurrent = remember(table.lessons, table.week) {
        val activeByDay = table.lessons.filter { it.activeInWeek(table.week) }.groupBy { it.weekday }
        table.lessons.filter { !it.activeInWeek(table.week) }.filter { lesson ->
            activeByDay[lesson.weekday].orEmpty().none { other ->
                other.startPeriod <= lesson.endPeriod && lesson.startPeriod <= other.endPeriod
            }
        }
    }
    val lineColor = gridLineColor(hasBackground)

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 14.dp + LocalDockInsets.current.bottom),
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(GRID_ROW_HEIGHT * periods.size)) {
            // 节次列：序号 + 开始/结束时间
            Box(
                modifier = Modifier
                    .width(GRID_SECTION_WIDTH)
                    .fillMaxHeight()
                    .drawBehind {
                        val step = GRID_ROW_HEIGHT.toPx()
                        for (i in 0..periods.size) {
                            drawLine(lineColor, Offset(0f, step * i), Offset(size.width, step * i), 1f)
                        }
                        drawLine(lineColor, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1f)
                    },
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    periods.forEach { period ->
                        Column(
                            modifier = Modifier.fillMaxWidth().height(GRID_ROW_HEIGHT),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = period.index.toString(),
                                fontSize = 13.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            if (period.start.isNotBlank()) {
                                Text(
                                    text = period.start.take(5),
                                    fontSize = 11.sp,
                                    lineHeight = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            if (period.end.isNotBlank()) {
                                Text(
                                    text = period.end.take(5),
                                    fontSize = 11.sp,
                                    lineHeight = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            days.forEach { day ->
                TimetableDayColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    periods = periods,
                    periodRows = periodRows,
                    lineColor = lineColor,
                    active = active.filter { it.weekday == day },
                    inactive = if (presenter.showNonCurrent) nonCurrent.filter { it.weekday == day } else emptyList(),
                    fullInfo = presenter.showFullInfo,
                    onLessonClick = onLessonClick,
                )
            }
        }

        val activeCount = active.count { it.weekday in days }
        if (activeCount == 0) {
            Text(
                text = "这一周没有课程安排（可能是空周或尚未开课）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                textAlign = TextAlign.Center,
            )
        }
        Text(
            text = "数据来自学校教务系统（cxjw.cfu.edu.cn），仅本机展示；周次与调停课以教务系统为准。点课程看详情。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
        )
    }
}

@Composable
private fun TimetableDayColumn(
    modifier: Modifier,
    periods: List<ChaoxingJwPeriod>,
    periodRows: Map<Int, Int>,
    lineColor: Color,
    active: List<ChaoxingJwLesson>,
    inactive: List<ChaoxingJwLesson>,
    fullInfo: Boolean,
    onLessonClick: (List<ChaoxingJwLesson>) -> Unit,
) {
    Box(
        modifier = modifier.drawBehind {
            val step = GRID_ROW_HEIGHT.toPx()
            for (i in 0..periods.size) {
                drawLine(lineColor, Offset(0f, step * i), Offset(size.width, step * i), 1f)
            }
            drawLine(lineColor, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1f)
        },
    ) {
        inactive.forEach { lesson ->
            val startRow = periodRows[lesson.startPeriod]
            val endRow = periodRows[lesson.endPeriod]
            if (startRow != null && endRow != null && endRow >= startRow) {
                val span = endRow - startRow + 1
                LessonCard(
                    lesson = lesson,
                    active = false,
                    span = span,
                    fullInfo = fullInfo,
                    modifier = Modifier
                        .offset(y = GRID_ROW_HEIGHT * startRow + 1.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 1.dp)
                        .height(GRID_ROW_HEIGHT * span - 2.dp),
                    onClick = { onLessonClick(listOf(lesson)) },
                )
            }
        }
        active.forEach { lesson ->
            val startRow = periodRows[lesson.startPeriod]
            val endRow = periodRows[lesson.endPeriod]
            if (startRow != null && endRow != null && endRow >= startRow) {
                val span = endRow - startRow + 1
                // 同格若有多门本周课程，点击时一起列出详情
                val overlapping = active.filter {
                    it.weekday == lesson.weekday &&
                        it.startPeriod <= lesson.endPeriod && lesson.startPeriod <= it.endPeriod
                }
                LessonCard(
                    lesson = lesson,
                    active = true,
                    span = span,
                    fullInfo = fullInfo,
                    modifier = Modifier
                        .offset(y = GRID_ROW_HEIGHT * startRow + 1.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 1.dp)
                        .height(GRID_ROW_HEIGHT * span - 2.dp),
                    onClick = { onLessonClick(overlapping) },
                )
            }
        }
    }
}

/** 课程卡片：半透明彩色圆角块 + 标题（粗体）+ 地点/教师/周次（对照不高山上 CourseCard） */
@Composable
private fun LessonCard(
    lesson: ChaoxingJwLesson,
    active: Boolean,
    span: Int,
    fullInfo: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val base = courseColorFor(lesson.name)
    val bg = if (active) base.copy(alpha = COURSE_COLOR_OPACITY) else desaturate(base).copy(alpha = 0.12f)
    val effective = blendOver(bg, MaterialTheme.colorScheme.surface)
    val textColor = if (effective.luminance() > 0.45f) Color(0xDD000000) else Color.White
    val shape = RoundedCornerShape(8.dp)
    // 单节卡（约 70dp 高）：标题最多 3 行；跨节卡显示更多标题行
    val compact = span <= 1
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .then(if (!active) Modifier.border(0.5.dp, textColor.copy(alpha = 0.2f), shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = if (active) lesson.name else "【非本周】${lesson.name}",
                fontSize = 13.sp,
                lineHeight = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = if (compact) 3 else 6,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            val details = buildList {
                add(lesson.placeText)
                if (fullInfo) {
                    if (lesson.teacher.isNotBlank()) add(lesson.teacher)
                    if (lesson.weeksText.isNotBlank()) add(lesson.weeksText)
                }
            }
            details.forEach { detail ->
                Text(
                    text = detail,
                    fontSize = 11.sp,
                    lineHeight = 12.5.sp,
                    color = textColor.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.5.dp),
                )
            }
        }
    }
}

@Composable
private fun TimetableSettingsSheet(
    presenter: ChaoxingTimetablePresenter,
    backgroundImagePath: String?,
    showWeekend: Boolean,
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onShowWeekendChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenChaoxing: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(
            text = "课表设置",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        SheetActionRow(
            title = "自定义背景",
            subtitle = if (backgroundImagePath == null) "默认纯色背景，可选用相册图片并手动裁切" else "已设置自定义背景 · 可更换并重新裁切",
            actionText = if (backgroundImagePath == null) "选择图片" else "更换",
            onClick = onPickBackground,
        )
        if (backgroundImagePath != null) {
            Hairline()
            SheetActionRow(
                title = "恢复默认背景",
                subtitle = "移除自定义背景图片",
                actionText = "恢复",
                onClick = onClearBackground,
            )
        }
        Hairline()
        SheetSwitchRow(
            title = "显示周末",
            subtitle = "显示周六、周日两列",
            checked = showWeekend,
            onCheckedChange = onShowWeekendChange,
        )
        Hairline()
        SheetSwitchRow(
            title = "显示非本周课程",
            subtitle = "以灰色半透明显示其他周次课程",
            checked = presenter.showNonCurrent,
            onCheckedChange = { presenter.showNonCurrent = it },
        )
        Hairline()
        SheetSwitchRow(
            title = "完整信息",
            subtitle = "课程卡片显示地点、教师与周次",
            checked = presenter.showFullInfo,
            onCheckedChange = { presenter.showFullInfo = it },
        )
        Hairline()
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) { Text("刷新课表") }
            OutlinedButton(onClick = onOpenChaoxing, modifier = Modifier.weight(1f)) { Text("学习通") }
        }
    }
}

@Composable
private fun SheetActionRow(title: String, subtitle: String, actionText: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onClick) { Text(actionText) }
    }
}

@Composable
private fun SheetSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
    val dot = courseColorFor(lesson.name)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(9.dp).clip(CircleShape).background(dot),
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

// ---------------------------------------------------------------------------
// 工具函数
// ---------------------------------------------------------------------------

private fun periodsFor(table: ChaoxingJwTimetable): List<ChaoxingJwPeriod> {
    if (table.periods.isNotEmpty()) return table.periods.sortedBy { it.index }
    val maxPeriod = maxOf(12, table.lessons.maxOfOrNull { it.endPeriod } ?: 1)
    return (1..maxPeriod).map { ChaoxingJwPeriod(index = it, start = "", end = "") }
}

private fun gridLineColor(hasBackground: Boolean): Color =
    if (hasBackground) Color(0xFF8A98A5).copy(alpha = 0.42f) else Color(0xFF8A98A5).copy(alpha = 0.34f)

private fun weekdayDate(startDate: String, day: Int): LocalDate? = runCatching {
    if (startDate.isBlank()) null else LocalDate.parse(startDate).plusDays((day - 1).toLong())
}.getOrNull()

private fun courseColorFor(name: String): Color {
    val idx = ((name.hashCode() % COURSE_PALETTE.size) + COURSE_PALETTE.size) % COURSE_PALETTE.size
    return COURSE_PALETTE[idx]
}

private fun desaturate(color: Color): Color {
    val grey = (0.299f * color.red + 0.587f * color.green + 0.114f * color.blue).coerceIn(0f, 1f)
    return Color(grey, grey, grey, 1f)
}

private fun blendOver(foreground: Color, background: Color): Color {
    val a = foreground.alpha
    return Color(
        red = foreground.red * a + background.red * (1f - a),
        green = foreground.green * a + background.green * (1f - a),
        blue = foreground.blue * a + background.blue * (1f - a),
        alpha = 1f,
    )
}

private fun decodeBackground(path: String): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

/** 读取相册图片为 Bitmap（最长边压到 2048 内，避免大图裁切 OOM） */
private fun decodeSourceBitmap(context: Context, uri: Uri, maxDim: Int = 2048): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}.getOrNull()

/** 保存手动裁切后的背景图，新文件名保证 DataStore 路径变化能触发重新解码 */
private fun saveBackgroundBitmap(context: Context, bitmap: Bitmap): String? = runCatching {
    val dir = File(context.filesDir, "timetable").apply { mkdirs() }
    val file = File(dir, "background_${System.currentTimeMillis()}.jpg")
    file.outputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
    }
    file.absolutePath
}.getOrNull()
