package com.campushub.service.chaoxing.protocol

import kotlinx.serialization.Serializable

@Serializable
data class ChaoxingUnit(
    val fid: String,
    val name: String,
)

@Serializable
data class ChaoxingAccount(
    val uid: String,
    val puid: String,
    val name: String,
    val fid: String,
    val schoolName: String,
    val photoUrl: String = "",
    val units: List<ChaoxingUnit> = emptyList(),
)

data class ChaoxingCourse(
    val courseId: String,
    val classId: String,
    val cpi: String,
    val name: String,
    val teacher: String,
    val className: String = "",
    val imageUrl: String = "",
)

/** 签到类型，otherId 取值与学习通一致（SuperXD `ChaoxingSignType`） */
enum class ChaoxingSignType(val code: String, val label: String) {
    NORMAL("0", "普通签到"),
    QR_CODE("2", "二维码签到"),
    GESTURE("3", "手势签到"),
    LOCATION("4", "位置签到"),
    PASSWORD("5", "签到码签到"),
    UNKNOWN("", "签到"),
    ;

    companion object {
        fun fromCode(code: String?): ChaoxingSignType =
            entries.firstOrNull { it != UNKNOWN && it.code == code } ?: UNKNOWN
    }
}

/** 课堂签到活动（活动列表里的条目） */
data class ChaoxingActivity(
    val activeId: String,
    val courseId: String,
    val classId: String,
    val courseName: String,
    val title: String,
    val signType: ChaoxingSignType,
    val startTime: Long?,
    val endTime: Long?,
    val status: Int,
    val userStatus: Int,
    val ext: String,
) {
    val ongoing: Boolean get() = status == 1
}

/** 签到活动详情（getPPTActiveInfo） */
data class ChaoxingActiveInfo(
    val signType: ChaoxingSignType?,
    val title: String,
    val classId: String,
    val courseId: String,
    val startTime: Long?,
    val endTime: Long?,
    val needCaptcha: Boolean,
    val needFace: Boolean,
    val needLocation: Boolean,
    val needPhoto: Boolean,
    val refreshQrCode: Boolean,
    val locationRange: Int,
    val locationLatitude: Double?,
    val locationLongitude: Double?,
    val signCodeLength: Int,
)

enum class ChaoxingPreSignStatus(val label: String) {
    READY("可签到"),
    ALREADY_SIGNED("已签到"),
    EXPIRED("已截止"),
    NO_PERMISSION("不在该班级"),
}

/** 本人签到要提交的内容：不同类型填不同字段 */
data class ChaoxingSignRequest(
    val activeId: String,
    val courseId: String,
    val classId: String,
    val signType: ChaoxingSignType,
    val signCode: String? = null,
    val enc: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String? = null,
    val validate: String? = null,
)

sealed interface ChaoxingSignOutcome {
    data object Signed : ChaoxingSignOutcome
    data object NeedsCaptcha : ChaoxingSignOutcome
    data class Failed(val message: String, val code: ChaoxingSignFailureCode) : ChaoxingSignOutcome
}

enum class ChaoxingSignFailureCode {
    ALREADY_SIGNED,
    EXPIRED,
    WRONG_POSITION,
    QR_EXPIRED,
    FACE_REQUIRED,
    ENVIRONMENT,
    DUPLICATE_DEVICE,
    SERVER,
}

/** 学习通课表（kb.chaoxing.com/pc/curriculum/getMyLessons） */
data class ChaoxingLesson(
    val courseId: String,
    val classId: String,
    val courseName: String,
    val dayOfWeek: Int,
    val startMinute: Int,
    val endMinute: Int,
    val weeks: Set<Int>,
    val teacher: String,
    val location: String,
)

data class ChaoxingLessonTable(
    val lessons: List<ChaoxingLesson>,
    val firstWeekMillis: Long?,
)

/** 作业 / 考试列表条目（来自 HTML 列表页的 li[data]） */
data class ChaoxingTaskItem(
    val id: String,
    val title: String,
    val status: String,
    val detailUrl: String,
)

/** 通知 / 收件箱条目 */
data class ChaoxingNotice(
    val id: String,
    val title: String,
    val content: String,
    val timeMillis: Long?,
)

/** 赤峰大学教务课表：节次时间（jcsjszList） */
data class ChaoxingJwPeriod(
    val index: Int,
    val start: String,
    val end: String,
)

/** 教务周次（zclist） */
data class ChaoxingJwWeek(
    val week: Int,
    val dateRange: String,
    val startDate: String,
    val endDate: String,
)

/** 教务课表里的一门课（同一门课连续节次已合并为一条） */
data class ChaoxingJwLesson(
    val name: String,
    val teacher: String,
    val room: String,
    val building: String,
    val weekday: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeksText: String,
    val campus: String,
    val credits: String,
    val examType: String,
    val audience: String,
    val courseCode: String,
    /**
     * 上课周次（如 [4..19] 或 [5,7,9]）；空列表表示周次未知，按每周都显示处理。
     * 强智 getXskb 实测会返回整学期课程，展示某一周时必须用 [activeInWeek] 过滤。
     */
    val weekNumbers: List<Int> = emptyList(),
) {
    fun activeInWeek(week: Int): Boolean = weekNumbers.isEmpty() || week in weekNumbers

    val periodText: String get() = if (endPeriod > startPeriod) "第${startPeriod}-${endPeriod}节" else "第${startPeriod}节"

    val placeText: String get() = when {
        room.isNotBlank() -> room
        building.isNotBlank() -> building
        else -> "地点未公布"
    }
}

/** 某一周的教务课表（含周次选项、节次时间与合并后的课程列表） */
data class ChaoxingJwTimetable(
    val semester: String,
    val currentWeek: Int,
    val week: Int,
    val weekRange: String,
    val startDate: String,
    val weeks: List<ChaoxingJwWeek>,
    val periods: List<ChaoxingJwPeriod>,
    val lessons: List<ChaoxingJwLesson>,
) {
    fun timeRange(lesson: ChaoxingJwLesson): String {
        val start = periods.firstOrNull { it.index == lesson.startPeriod }?.start.orEmpty()
        val end = periods.firstOrNull { it.index == lesson.endPeriod }?.end.orEmpty()
        return if (start.isNotBlank() && end.isNotBlank()) "$start-$end" else ""
    }
}

/** 智慧学工查寝打卡的一个定位范围点（batch.qdwz） */
data class ChaoxingCheckRange(
    val lng: Double,
    val lat: Double,
    val radius: Double,
)

/** 智慧学工 · 晚点名（查寝定位打卡）当前状态 */
data class ChaoxingEveningCheck(
    val inWindow: Boolean,
    val message: String,
    /** 从服务器提示里解析出的查寝时段，如 "22:30–23:30" */
    val windowText: String,
    val date: String = "",
    val batchId: String = "",
    val buildingId: String = "",
    val bedId: String = "",
    val studentId: String = "",
    /** bqfs：1 = 定位打卡；其他值代表本次不是定位打卡方式 */
    val checkMode: String = "",
    /** 正常签到截止（cqjssj，HH:mm） */
    val normalEnd: String = "",
    /** 晚归签到截止（wgjssj，HH:mm） */
    val lateEnd: String = "",
    /** pzyq.status：0 无需拍照/人脸；1 需上传照片；2 需人脸识别 */
    val photoStatus: String = "0",
    val photoRules: String = "",
    val ranges: List<ChaoxingCheckRange> = emptyList(),
    val alreadyChecked: Boolean = false,
    /** 已打卡结果的展示文案，如「今日已完成在寝签到」 */
    val resultText: String = "",
    val resultTime: String = "",
    /** 服务器返回的其它批次字段（兜底展示） */
    val rawRows: List<Pair<String, String>> = emptyList(),
)

/** 作业详情页（task-work）解析结果 */
data class ChaoxingWorkPage(
    /** 形如 /work/phone/doHomeWork?courseId=...；空表示当前不可作答 */
    val doHomeWorkPath: String,
    val summary: String,
    val tip: String,
)

/** 作业选项（单选/多选/判断） */
data class ChaoxingWorkOption(
    val label: String,
    /** 提交值：单选/多选为字母 A/B/…；判断题为 true/false */
    val value: String,
    val text: String,
)

/** 作业中的一道题（doHomeWork 页面，一页一题） */
data class ChaoxingWorkQuestion(
    val id: String,
    val index: Int,
    /** 0=单选 1=多选 2=填空 3=判断 4=简答/论述 */
    val typeCode: String,
    val typeLabel: String,
    val content: String,
    val score: String,
    val options: List<ChaoxingWorkOption> = emptyList(),
    /** 填空题空号（从 1 开始） */
    val blanks: List<Int> = emptyList(),
    val isMulti: Boolean = false,
) {
    val isObjective: Boolean get() = typeCode == "0" || typeCode == "1" || typeCode == "3"
    val isFill: Boolean get() = typeCode == "2"
    val isSubjective: Boolean get() = typeCode == "4"
    val supportsSubmit: Boolean get() = typeCode in setOf("0", "1", "2", "3", "4")
}

/** 已上传的作业附件（upload-ans/ueditorupload/attachment） */
data class ChaoxingWorkFile(
    val objectId: String,
    val url: String,
    val name: String,
    val ext: String,
    val size: Long,
    val embedHtml: String,
)

/** 单题作答提交数据（controller 上传完图片/附件后组装） */
data class ChaoxingWorkAnswer(
    val questionId: String,
    /** 单选/多选/判断题的提交值；简答题为文字（图片/附件可另带） */
    val value: String = "",
    /** 填空题各空答案（按 blanks 顺序） */
    val blanks: List<String> = emptyList(),
    val images: List<ChaoxingWorkImage> = emptyList(),
    val files: List<ChaoxingWorkFile> = emptyList(),
)

/** 作业已上传的图片（doHomeWork 图片上传接口返回） */
data class ChaoxingWorkImage(
    val objectId: String,
    val url: String,
    val displayUrl: String,
    val ext: String,
)

/** 作业详情 + 提交所需隐藏字段（仅本机会话使用，随提交一次性发出） */
data class ChaoxingWorkDetail(
    val workId: String,
    val title: String,
    val status: String,
    val summary: String,
    val questions: List<ChaoxingWorkQuestion>,
    val canSubmitText: Boolean,
    val hint: String,
    val doHomeWorkUrl: String = "",
    val hidden: Map<String, String> = emptyMap(),
)
