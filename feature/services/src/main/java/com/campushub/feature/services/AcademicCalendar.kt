package com.campushub.feature.services

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max

/**
 * 赤峰大学校历（参考不高山上 Bugaoshan 的校历系统）：
 * - 内置 `assets/academic_calendar.json` 紧凑数据（2026-2027 学年两学期），离线可用；
 * - 读取顺序：本机缓存 → 内置数据；右上角「刷新」才尝试从 GitHub 拉最新 JSON；
 * - 教学周按赤峰大学校历「周一～周日」成行（第 1 周 = 包含学期起点的那一周）；
 *   参考不高山上 Bugaoshan 的校历数据/缓存/周次锚定设计，但赤峰大学官方周历是周一开头，因此锚定到周一；
 * - 官方校历页为赤峰大学官网 2026-07-17 发布的《赤峰大学2026-2027学年校历》。
 */
const val OFFICIAL_CALENDAR_URL = "https://www.cfu.edu.cn/yxb/2026/0717/c1347a39661/page.htm"
const val OFFICIAL_CALENDAR_HOST = "www.cfu.edu.cn"

private const val ASSET_NAME = "academic_calendar.json"
private const val PREFS_NAME = "academic_calendar_cache"
private const val KEY_CACHE = "json"
private const val REMOTE_URL =
    "https://raw.githubusercontent.com/ywen3165-ui/CFU-HUB/main/feature/services/src/main/assets/academic_calendar.json"

data class AcademicCalendarEvent(
    val date: LocalDate,
    val endDate: LocalDate?,
    val label: String,
    val tag: String,
) {
    private fun lastDay(): LocalDate = endDate ?: date

    fun isActive(target: LocalDate): Boolean =
        !target.isBefore(date) && !target.isAfter(lastDay())

    fun isFinished(target: LocalDate): Boolean = target.isAfter(lastDay())

    /** 正数表示距开始还有几天，负数表示已开始几天 */
    fun daysFrom(target: LocalDate): Int =
        ChronoUnit.DAYS.between(target, date).toInt()
}

data class AcademicSemester(
    val name: String,
    val startDate: LocalDate,
    val totalWeeks: Int,
    val events: List<AcademicCalendarEvent>,
) {
    /** 教学周块首日 = 第 1 周的周一 = 学期起点所在周的周一（赤峰大学校历按周一～周日成行） */
    val weekAnchor: LocalDate
        get() = startDate.minusDays((startDate.dayOfWeek.value - 1).toLong())

    /** 学期最后一天 = 第 totalWeeks 周的周日 */
    val endDate: LocalDate
        get() = weekAnchor.plusDays(totalWeeks * 7L - 1L)

    /** 目标日期的教学周；未开学或已放完假返回 null */
    fun currentWeekOrNull(target: LocalDate): Int? {
        if (target.isBefore(startDate)) return null
        val days = ChronoUnit.DAYS.between(weekAnchor, target).toInt()
        val week = max(1, Math.floorDiv(days, 7) + 1)
        if (week > totalWeeks) return null
        return week
    }

    fun isDateInSemester(target: LocalDate): Boolean =
        !target.isBefore(startDate) && !target.isAfter(endDate)
}

data class AcademicCalendar(
    val note: String,
    val semesters: List<AcademicSemester>,
) {
    /** 优先当前学期，其次最近的未来学期，最后回退到最后一个学期 */
    fun defaultSemesterIndex(today: LocalDate): Int {
        if (semesters.isEmpty()) return 0
        semesters.indexOfFirst { it.isDateInSemester(today) }.takeIf { it >= 0 }?.let { return it }
        semesters.indexOfFirst { it.startDate.isAfter(today) }.takeIf { it >= 0 }?.let { return it }
        return semesters.lastIndex
    }
}

class AcademicCalendarRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 本地读取：缓存 → 内置 asset（只有解析成功且学期非空才采用缓存） */
    fun loadLocal(): AcademicCalendar {
        val cached = prefs.getString(KEY_CACHE, null)
        if (!cached.isNullOrBlank()) {
            runCatching { parseCalendar(cached) }.getOrNull()
                ?.takeIf { it.semesters.isNotEmpty() }
                ?.let { return it }
        }
        val bundled = runCatching {
            appContext.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()
        return bundled?.let { runCatching { parseCalendar(it) }.getOrNull() }
            ?: AcademicCalendar(note = "", semesters = emptyList())
    }

    /** 仅手动刷新时联网；失败返回 null，保留本地版本 */
    suspend fun refresh(): AcademicCalendar? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(REMOTE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode != 200) return@runCatching null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val calendar = parseCalendar(body)
                if (calendar.semesters.isEmpty()) return@runCatching null
                prefs.edit().putString(KEY_CACHE, body).apply()
                calendar
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun parseCalendar(raw: String): AcademicCalendar {
        val root = JSONObject(raw)
        val note = root.optString("note")
        val semesters = mutableListOf<AcademicSemester>()
        val types = root.optJSONObject("eventTypes")
        val semestersArray = root.optJSONArray("semesters") ?: JSONArray()
        for (index in 0 until semestersArray.length()) {
            val item = semestersArray.optJSONObject(index) ?: continue
            val name = item.optString("n").ifBlank { item.optString("name") }
            val start = LocalDate.parse(item.optString("s").ifBlank { item.optString("startDate") })
            val weeks = item.optInt("w").takeIf { it > 0 } ?: item.optInt("totalWeeks", 20)
            val events = mutableListOf<AcademicCalendarEvent>()
            if (types != null) {
                val map = item.optJSONObject("e") ?: JSONObject()
                val keys = map.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val typeInfo = types.optJSONObject(key) ?: continue
                    val value = map.opt(key)
                    when (value) {
                        is String -> events += AcademicCalendarEvent(
                            date = LocalDate.parse(value),
                            endDate = null,
                            label = typeInfo.optString("l"),
                            tag = typeInfo.optString("t", "event"),
                        )
                        is JSONArray -> {
                            if (value.length() >= 1) {
                                val startDate = LocalDate.parse(value.optString(0))
                                val endDate = if (value.length() >= 2) {
                                    LocalDate.parse(value.optString(1))
                                } else {
                                    null
                                }
                                events += AcademicCalendarEvent(
                                    date = startDate,
                                    endDate = endDate,
                                    label = typeInfo.optString("l"),
                                    tag = typeInfo.optString("t", "event"),
                                )
                            }
                        }
                    }
                }
            } else {
                // 兼容已展开格式：events: [{date,endDate,label,tag}]
                val arr = item.optJSONArray("events") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val ev = arr.optJSONObject(i) ?: continue
                    val endRaw = ev.optString("endDate")
                    events += AcademicCalendarEvent(
                        date = LocalDate.parse(ev.optString("date")),
                        endDate = endRaw.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) },
                        label = ev.optString("label"),
                        tag = ev.optString("tag", "event"),
                    )
                }
            }
            semesters += AcademicSemester(
                name = name,
                startDate = start,
                totalWeeks = weeks,
                events = events.sortedWith(compareBy<AcademicCalendarEvent> { it.date }.thenBy { it.endDate ?: it.date }),
            )
        }
        return AcademicCalendar(note = note, semesters = semesters)
    }
}
