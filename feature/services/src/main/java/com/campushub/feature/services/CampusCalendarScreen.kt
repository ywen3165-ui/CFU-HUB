package com.campushub.feature.services

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.campushub.core.designsystem.CampusCard
import com.campushub.core.designsystem.CampusChip
import com.campushub.core.designsystem.CampusGroupCard
import com.campushub.core.designsystem.CampusListItem
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.EmptyState
import com.campushub.core.designsystem.FooterNote
import com.campushub.core.designsystem.LoadingState
import com.campushub.core.designsystem.LocalCampusStyle
import com.campushub.core.designsystem.SectionHeader
import com.campushub.core.designsystem.StateTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private enum class CalendarTab { INTERACTIVE, OFFICIAL }

/**
 * 校历与校园地图（参考不高山上 Bugaoshan 的校历系统）：
 * - 交互式校历：内置赤峰大学 2026-2027 学年校历 JSON，离线可用；学期下拉、当前周、下一事件倒计时、
 *   按日期排序的事件时间线（假期 / 开学 / 活动）与倒计时；右上角可手动刷新远端数据；
 * - 官方校历：应用内 WebView 打开赤峰大学官网《赤峰大学2026-2027学年校历》原文；
 * - 校园地图：内置赤峰学院校园示意图（易班学生工作站制），应用内全屏查看，支持双指缩放与拖动。
 */
@Composable
fun CampusCalendarScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { AcademicCalendarRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }

    var calendar by remember { mutableStateOf<AcademicCalendar?>(null) }
    var selectedIndex by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(CalendarTab.INTERACTIVE) }
    var refreshing by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var showMap by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { repository.loadLocal() }
        calendar = loaded
        selectedIndex = loaded.defaultSemesterIndex(today)
    }

    BackHandler(enabled = tab == CalendarTab.OFFICIAL && webView?.canGoBack() == true) {
        webView?.goBack()
    }

    val current = calendar
    val semester = current?.semesters?.getOrNull(selectedIndex)
    val subtitle = when {
        tab == CalendarTab.OFFICIAL -> "赤峰大学官网 · 2026-2027 学年校历"
        semester != null -> listOfNotNull(
            semester.name,
            semester.currentWeekOrNull(today)?.let { "第 $it 周" },
        ).joinToString(" · ")
        else -> "赤峰大学 · 2026-2027 学年校历"
    }

    fun refreshCalendar() {
        if (refreshing) return
        scope.launch {
            refreshing = true
            val refreshed = repository.refresh()
            if (refreshed != null) {
                calendar = refreshed
                selectedIndex = refreshed.defaultSemesterIndex(today)
                Toast.makeText(context, "校历已更新", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "刷新失败，继续使用本地校历", Toast.LENGTH_SHORT).show()
            }
            refreshing = false
        }
    }

    CampusPageScaffold(
        title = "校历与地图",
        subtitle = subtitle,
        onBack = onBack,
        actions = {
            if (tab == CalendarTab.INTERACTIVE) {
                TextButton(
                    onClick = { refreshCalendar() },
                    enabled = !refreshing && current != null,
                ) { Text(if (refreshing) "刷新中…" else "刷新") }
            } else {
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_CALENDAR_URL)))
                        }
                    },
                ) { Text("浏览器") }
            }
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = CampusSpacing.page, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CampusChip(
                text = "交互式校历",
                selected = tab == CalendarTab.INTERACTIVE,
                onClick = { tab = CalendarTab.INTERACTIVE },
            )
            CampusChip(
                text = "官方校历",
                selected = tab == CalendarTab.OFFICIAL,
                onClick = { tab = CalendarTab.OFFICIAL },
            )
        }

        if (tab == CalendarTab.OFFICIAL) {
            OfficialCalendarWebView(
                url = OFFICIAL_CALENDAR_URL,
                modifier = Modifier.fillMaxWidth().weight(1f),
                onWebViewCreated = { webView = it },
                onWebViewReleased = { webView = null },
            )
            return@CampusPageScaffold
        }

        when {
            current == null -> LoadingState("正在读取校历…")
            current.semesters.isEmpty() -> EmptyState(
                title = "暂无校历数据",
                message = "内置校历读取失败，请稍后重试或点击右上角刷新。",
            )
            semester == null -> EmptyState(
                title = "暂无校历数据",
                message = "请切换其他学期查看。",
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                item(key = "semester-selector") {
                    SemesterSelector(
                        semesters = current.semesters,
                        selectedIndex = selectedIndex,
                        onSelect = { selectedIndex = it },
                    )
                }
                item(key = "semester-header") {
                    SemesterHeaderCard(semester = semester, today = today)
                }
                item(key = "timeline-header") {
                    SectionHeader(
                        title = "学期日程",
                        modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp),
                    )
                }
                if (semester.events.isEmpty()) {
                    item(key = "timeline-empty") {
                        Text(
                            text = "该学期暂无日程安排。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = CampusSpacing.page, vertical = 8.dp),
                        )
                    }
                } else {
                    itemsIndexed(semester.events, key = { index, event -> "event-$index-${event.label}" }) { index, event ->
                        CalendarTimelineRow(
                            event = event,
                            today = today,
                            isLast = index == semester.events.lastIndex,
                        )
                    }
                }
                item(key = "map-header") {
                    SectionHeader(
                        title = "校园地图",
                        modifier = Modifier.padding(horizontal = CampusSpacing.page - 4.dp, vertical = 4.dp),
                    )
                }
                item(key = "map") {
                    CampusGroupCard(modifier = Modifier.padding(horizontal = CampusSpacing.page)) {
                        CampusListItem(
                            title = "校园地图",
                            subtitle = "赤峰学院校园示意图 · 支持双指缩放",
                            glyph = "图",
                            accentArgb = 0xFF5B6ED6,
                            trailingText = "查看",
                            trailingTone = StateTone.NEUTRAL,
                            onClick = { showMap = true },
                        )
                    }
                }
                item(key = "footer") {
                    FooterNote(
                        "校历依据赤峰大学官网《2026-2027学年校历》；法定节假日与调停课以学校当年通知为准。" +
                            "教学周按学校教务校历口径（周一～周日成行）计算。校园示意图由赤峰学院易班学生工作站制作。",
                    )
                }
            }
        }
    }

    if (showMap) {
        CampusMapDialog(onDismiss = { showMap = false })
    }
}

/** 内置校园示意图全屏查看：双指缩放（1x–4x）、拖动、一键复位 */
@Composable
private fun CampusMapDialog(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E1116))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 4f)
                        scale = next
                        offset = if (next <= 1f) Offset.Zero else offset + pan
                    }
                },
        ) {
            Image(
                painter = painterResource(R.drawable.campus_map),
                contentDescription = "赤峰学院校园示意图",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 52.dp, bottom = 72.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "赤峰学院校园示意图",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) {
                    Text("关闭", color = Color.White)
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "缩放 ${(scale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    TextButton(onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    }) {
                        Text("复位", color = Color.White)
                    }
                }
                Text(
                    text = "双指缩放 · 拖动查看",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                )
            }
        }
    }
}

@Composable
private fun SemesterSelector(
    semesters: List<AcademicSemester>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = semesters.getOrNull(selectedIndex) ?: return
    Box(modifier = Modifier.padding(horizontal = CampusSpacing.page, vertical = 6.dp)) {
        CampusCard(
            onClick = { expanded = true },
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "学年学期",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = selected.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    text = "切换 ▾",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            semesters.forEachIndexed { index, item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = item.name,
                            fontWeight = if (index == selectedIndex) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (index == selectedIndex) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}

@Composable
private fun SemesterHeaderCard(
    semester: AcademicSemester,
    today: LocalDate,
) {
    val tokens = LocalCampusStyle.current
    val week = semester.currentWeekOrNull(today)
    val badgeText = when {
        week != null -> "第 $week 周"
        today.isBefore(semester.startDate) ->
            "距开学 ${ChronoUnit.DAYS.between(today, semester.startDate)} 天"
        else -> "已放假"
    }
    val nextEvent = semester.events
        .filter { !it.isActive(today) && !it.isFinished(today) }
        .minByOrNull { it.date }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd") }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = CampusSpacing.page, vertical = 6.dp),
        shape = tokens.groupShape,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = semester.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "开学 ${semester.startDate.format(dateFormatter)} · 共 ${semester.totalWeeks} 周",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
            )
            if (nextEvent != null) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f))
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "下一事件：${nextEvent.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "还有 ${nextEvent.daysFrom(today)} 天",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarTimelineRow(
    event: AcademicCalendarEvent,
    today: LocalDate,
    isLast: Boolean,
) {
    val active = event.isActive(today)
    val past = event.isFinished(today)
    val (dotColor, _) = calendarTagColors(event.tag)
    val dot = if (active) MaterialTheme.colorScheme.primary else if (past) {
        MaterialTheme.colorScheme.outlineVariant
    } else {
        dotColor
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CampusSpacing.page)
            .height(IntrinsicSize.Min),
    ) {
        Column(
            modifier = Modifier.width(22.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(if (active) MaterialTheme.colorScheme.surface else dot)
                    .border(if (active) 3.5.dp else 2.dp, dot, CircleShape),
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .width(2.dp)
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        CalendarEventCard(
            event = event,
            today = today,
            active = active,
            past = past,
            modifier = Modifier.weight(1f).padding(bottom = 12.dp),
        )
    }
}

@Composable
private fun CalendarEventCard(
    event: AcademicCalendarEvent,
    today: LocalDate,
    active: Boolean,
    past: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalCampusStyle.current
    val (tagBg, tagFg) = calendarTagColors(event.tag)
    val dateFormatter = remember { DateTimeFormatter.ofPattern("MM/dd") }
    val end = event.endDate
    val rangeText = if (end != null && end != event.date) {
        "${event.date.format(dateFormatter)} - ${end.format(dateFormatter)}"
    } else {
        event.date.format(dateFormatter)
    }
    val countdown = when {
        active -> if (today == event.date) "今天" else "进行中"
        past -> {
            val lastDay = event.endDate ?: event.date
            "已过 ${ChronoUnit.DAYS.between(lastDay, today)} 天"
        }
        else -> "还有 ${event.daysFrom(today)} 天"
    }
    Surface(
        modifier = modifier,
        shape = tokens.cardShape,
        color = tokens.cardColor,
        border = if (active) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            tokens.cardBorder
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(tagBg)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = calendarTagLabel(event.tag),
                            style = MaterialTheme.typography.labelSmall,
                            color = tagFg,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = rangeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (past) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = event.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (past) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            when {
                active -> Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = countdown,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                    )
                }
                past -> Text(
                    text = countdown,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                else -> Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = countdown,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun calendarTagLabel(tag: String): String = when (tag) {
    "holiday" -> "假期"
    "exam" -> "考试"
    "start" -> "开学"
    "course" -> "课程周"
    else -> "活动"
}

@Composable
private fun calendarTagColors(tag: String): Pair<Color, Color> = when (tag) {
    "holiday" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    "exam" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    "start" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    "course" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OfficialCalendarWebView(
    url: String,
    modifier: Modifier = Modifier,
    onWebViewCreated: (WebView) -> Unit,
    onWebViewReleased: () -> Unit,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val target = request?.url?.toString().orEmpty()
                        if (target.startsWith("http://") || target.startsWith("https://")) return false
                        return runCatching {
                            view?.context?.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                            true
                        }.getOrDefault(true)
                    }
                }
                loadUrl(url)
                onWebViewCreated(this)
            }
        },
        onRelease = { web ->
            web.stopLoading()
            web.destroy()
            onWebViewReleased()
        },
    )
}

