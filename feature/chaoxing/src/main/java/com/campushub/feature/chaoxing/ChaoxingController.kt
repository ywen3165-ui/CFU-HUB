package com.campushub.feature.chaoxing

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.campushub.core.common.CampusResult
import com.campushub.service.chaoxing.protocol.ChaoxingAccount
import com.campushub.service.chaoxing.protocol.ChaoxingActiveInfo
import com.campushub.service.chaoxing.protocol.ChaoxingActivity
import com.campushub.service.chaoxing.protocol.ChaoxingClient
import com.campushub.service.chaoxing.protocol.ChaoxingCourse
import com.campushub.service.chaoxing.protocol.ChaoxingEveningCheck
import com.campushub.service.chaoxing.protocol.ChaoxingJwTimetable
import com.campushub.service.chaoxing.protocol.ChaoxingNotice
import com.campushub.service.chaoxing.protocol.ChaoxingPreSignStatus
import com.campushub.service.chaoxing.protocol.ChaoxingSignFailureCode
import com.campushub.service.chaoxing.protocol.ChaoxingSignOutcome
import com.campushub.service.chaoxing.protocol.ChaoxingSignRequest
import com.campushub.service.chaoxing.protocol.ChaoxingSignType
import com.campushub.service.chaoxing.protocol.ChaoxingTaskItem
import com.campushub.service.chaoxing.protocol.ChaoxingWorkAnswer
import com.campushub.service.chaoxing.protocol.ChaoxingWorkDetail
import com.campushub.service.chaoxing.protocol.ChaoxingWorkFile
import com.campushub.service.chaoxing.protocol.ChaoxingWorkImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ChaoxingStage {
    data object Boot : ChaoxingStage
    data object Login : ChaoxingStage
    data object Home : ChaoxingStage
    data object Timetable : ChaoxingStage
    data object EveningCheck : ChaoxingStage
    data class Work(
        val course: ChaoxingCourse,
        val item: ChaoxingTaskItem,
    ) : ChaoxingStage
    data class Course(
        val course: ChaoxingCourse,
        val loading: Boolean = true,
        val activities: List<ChaoxingActivity> = emptyList(),
        val works: List<ChaoxingTaskItem> = emptyList(),
        val exams: List<ChaoxingTaskItem> = emptyList(),
        val error: String? = null,
        val tasksError: String? = null,
    ) : ChaoxingStage
}

/** 晚点名打卡用的真实定位（系统定位 + 反查地址） */
data class EveningLocation(
    val latitude: Double,
    val longitude: Double,
    val address: String,
)

/** 已选待上传的作业图片（提交时压缩为 JPEG 后上传到学习通） */
data class PendingWorkImage(
    val bytes: ByteArray,
    val ext: String,
    val mime: String,
)

/** 已选待上传的作业文件附件（isAudio=true 表示简答题内录制的语音） */
data class PendingWorkFile(
    val bytes: ByteArray,
    val name: String,
    val mime: String,
    val isAudio: Boolean = false,
    val durationMs: Long = 0,
)

/** 界面上单题的草稿作答（提交时由控制器上传图片/附件并拼装） */
data class WorkDraftAnswer(
    val value: String = "",
    val blanks: List<String> = emptyList(),
    val images: List<PendingWorkImage> = emptyList(),
    val files: List<PendingWorkFile> = emptyList(),
)

data class SignDialogState(
    val activity: ChaoxingActivity,
    val loading: Boolean = true,
    val info: ChaoxingActiveInfo? = null,
    val preStatus: ChaoxingPreSignStatus? = null,
    val code: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String = "",
    val busy: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
    val signed: Boolean = false,
) {
    val signType: ChaoxingSignType
        get() = info?.signType ?: activity.signType
}

/**
 * 学习通界面状态机：登录 → 我的课程 → 课程签到活动 → 本人确认签到。
 * 只做本人账号的只读查询与“点击确认后”的签到；不做后台自动签、批量签或模拟定位。
 */
class ChaoxingController(
    private val client: ChaoxingClient,
    private val scope: CoroutineScope,
) {
    var stage by mutableStateOf<ChaoxingStage>(ChaoxingStage.Boot)
        private set
    var account by mutableStateOf<ChaoxingAccount?>(null)
        private set
    var loginBusy by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
        private set
    var courses by mutableStateOf<List<ChaoxingCourse>>(emptyList())
        private set
    var coursesLoading by mutableStateOf(false)
        private set
    var coursesError by mutableStateOf<String?>(null)
        private set
    var notices by mutableStateOf<List<ChaoxingNotice>>(emptyList())
        private set
    var noticesLoading by mutableStateOf(false)
        private set
    var noticesError by mutableStateOf<String?>(null)
        private set
    var dialog by mutableStateOf<SignDialogState?>(null)
        private set

    // 赤峰大学教务课表
    var timetable by mutableStateOf<ChaoxingJwTimetable?>(null)
        private set
    var timetableLoading by mutableStateOf(false)
        private set
    var timetableError by mutableStateOf<String?>(null)
        private set

    // 作业详情与提交
    var workDetail by mutableStateOf<ChaoxingWorkDetail?>(null)
        private set
    var workLoading by mutableStateOf(false)
        private set
    var workError by mutableStateOf<String?>(null)
        private set
    var workSubmitting by mutableStateOf(false)
        private set
    var workNotice by mutableStateOf<String?>(null)
        private set
    var workNoticeIsError by mutableStateOf(false)
        private set
    var workSubmitted by mutableStateOf(false)
        private set
    var workEditing by mutableStateOf(false)
        private set
    var workModifyAvailable by mutableStateOf(false)
        private set

    // 晚点名打卡（查寝定位）
    var eveningCheck by mutableStateOf<ChaoxingEveningCheck?>(null)
        private set
    var eveningLoading by mutableStateOf(false)
        private set
    var eveningError by mutableStateOf<String?>(null)
        private set
    var eveningSubmitting by mutableStateOf(false)
        private set
    var eveningNotice by mutableStateOf<String?>(null)
        private set
    var eveningNoticeIsError by mutableStateOf(false)
        private set
    var eveningLocation by mutableStateOf<EveningLocation?>(null)
        private set

    init {
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { client.restoreSession() }.getOrNull()
            }
            if (saved != null) {
                account = saved
                stage = ChaoxingStage.Home
                loadCourses()
                loadNotices()
            } else {
                stage = ChaoxingStage.Login
            }
        }
    }

    fun login(uname: String, password: String) {
        if (loginBusy) return
        loginError = null
        loginBusy = true
        scope.launch {
            when (val result = client.login(uname, password)) {
                is CampusResult.Success -> {
                    loginBusy = false
                    account = result.data
                    stage = ChaoxingStage.Home
                    courses = emptyList()
                    notices = emptyList()
                    loadCourses()
                    loadNotices()
                }
                is CampusResult.Failure -> {
                    loginBusy = false
                    loginError = result.message
                }
            }
        }
    }

    fun logout() {
        scope.launch {
            runCatching { client.logout() }
            account = null
            courses = emptyList()
            coursesError = null
            notices = emptyList()
            noticesError = null
            dialog = null
            timetable = null
            timetableError = null
            timetableLoading = false
            eveningCheck = null
            eveningError = null
            eveningNotice = null
            eveningLocation = null
            workDetail = null
            workError = null
            workNotice = null
            workSubmitted = false
            workEditing = false
            workModifyAvailable = false
            stage = ChaoxingStage.Login
        }
    }

    fun loadCourses() {
        if (coursesLoading) return
        coursesLoading = true
        coursesError = null
        scope.launch {
            when (val result = client.fetchCourses()) {
                is CampusResult.Success -> {
                    courses = result.data
                    coursesLoading = false
                }
                is CampusResult.Failure -> {
                    coursesLoading = false
                    coursesError = result.message
                }
            }
        }
    }

    fun loadNotices() {
        if (noticesLoading) return
        noticesLoading = true
        noticesError = null
        scope.launch {
            when (val result = client.fetchNotices()) {
                is CampusResult.Success -> notices = result.data
                is CampusResult.Failure -> noticesError = result.message
            }
            noticesLoading = false
        }
    }

    fun openCourse(course: ChaoxingCourse) {
        stage = ChaoxingStage.Course(course = course)
        loadActivities(course)
    }

    private fun loadActivities(course: ChaoxingCourse) {
        stage = ChaoxingStage.Course(course = course, loading = true)
        scope.launch {
            val result = client.fetchActivities(course)
            val current = stage as? ChaoxingStage.Course
            if (current == null || current.course.courseId != course.courseId) return@launch
            val worksResult = client.fetchWorks(course)
            val examsResult = client.fetchExams(course)
            val works = (worksResult as? CampusResult.Success)?.data.orEmpty()
            val exams = (examsResult as? CampusResult.Success)?.data.orEmpty()
            val tasksError = (worksResult as? CampusResult.Failure)?.message
                ?: (examsResult as? CampusResult.Failure)?.message
            stage = when (result) {
                is CampusResult.Success -> ChaoxingStage.Course(
                    course = course,
                    loading = false,
                    activities = result.data,
                    works = works,
                    exams = exams,
                    tasksError = tasksError,
                )
                is CampusResult.Failure -> ChaoxingStage.Course(
                    course = course,
                    loading = false,
                    error = result.message,
                    works = works,
                    exams = exams,
                    tasksError = tasksError,
                )
            }
        }
    }

    fun reloadActivities() {
        val current = stage as? ChaoxingStage.Course ?: return
        loadActivities(current.course)
    }

    fun back() {
        when (val current = stage) {
            is ChaoxingStage.Work -> openCourse(current.course)
            is ChaoxingStage.Course, ChaoxingStage.Timetable, ChaoxingStage.EveningCheck -> {
                stage = ChaoxingStage.Home
            }
            else -> Unit
        }
    }

    // ---- 作业详情与本人提交 ----

    fun openWork(course: ChaoxingCourse, item: ChaoxingTaskItem) {
        stage = ChaoxingStage.Work(course = course, item = item)
        workDetail = null
        workError = null
        workNotice = null
        workNoticeIsError = false
        workSubmitted = false
        workEditing = false
        workModifyAvailable = false
        loadWorkDetail()
    }

    fun loadWorkDetail() {
        val current = stage as? ChaoxingStage.Work ?: return
        if (workLoading) return
        workLoading = true
        workError = null
        scope.launch {
            val result = try {
                client.fetchWorkDetail(current.course, current.item)
            } catch (e: Exception) {
                CampusResult.Failure("获取作业详情失败：${e.message ?: e::class.java.simpleName}", e)
            }
            val still = stage as? ChaoxingStage.Work
            if (still != null && still.item.id == current.item.id) {
                when (result) {
                    is CampusResult.Success -> {
                        val data = result.data
                        val status = current.item.status
                        val pending = status.isBlank() || status == "未交" || status == "未提交"
                        workEditing = false
                        workModifyAvailable = data.canSubmitText && !pending
                        workDetail = if (data.canSubmitText && !pending) {
                            data.copy(
                                canSubmitText = false,
                                hint = "该作业状态为「$status」，当前仅查看题目；如需修改答案可点下方「修改答案」。",
                            )
                        } else {
                            data
                        }
                    }
                    is CampusResult.Failure -> workError = result.message
                }
            }
            workLoading = false
        }
    }

    fun startModifyWork() {
        if (!workModifyAvailable || workSubmitting) return
        workEditing = true
        workNotice = null
        workNoticeIsError = false
    }

    fun setWorkNotice(message: String?, isError: Boolean) {
        workNotice = message
        workNoticeIsError = isError
    }

    /** 提交本人作业（仅本人确认后调用；支持全题型 + 图片/附件上传） */
    fun submitWork(answers: Map<String, WorkDraftAnswer>) {
        val current = stage as? ChaoxingStage.Work ?: return
        val detail = workDetail ?: return
        if (workSubmitting) return
        if (!detail.canSubmitText && !workEditing) {
            workNotice = detail.hint.ifBlank { "该作业当前不可提交" }
            workNoticeIsError = true
            return
        }
        workSubmitting = true
        workNotice = null
        workNoticeIsError = false
        scope.launch {
            val prepared = mutableListOf<ChaoxingWorkAnswer>()
            for (q in detail.questions) {
                val draft = answers[q.id]
                if (draft == null) {
                    workNotice = "第 ${q.index + 1} 题尚未作答"
                    workNoticeIsError = true
                    workSubmitting = false
                    return@launch
                }
                val uploadedImages = mutableListOf<com.campushub.service.chaoxing.protocol.ChaoxingWorkImage>()
                for ((idx, image) in draft.images.withIndex()) {
                    val up = try {
                        client.uploadWorkImage(detail, image.bytes, image.ext, image.mime)
                    } catch (e: Exception) {
                        CampusResult.Failure("第 ${idx + 1} 张图片上传失败：${e.message ?: e::class.java.simpleName}", e)
                    }
                    if (up is CampusResult.Failure) {
                        workNotice = "第 ${q.index + 1} 题：${up.message}"
                        workNoticeIsError = true
                        workSubmitting = false
                        return@launch
                    }
                    uploadedImages += (up as CampusResult.Success).data
                }
                val uploadedFiles = mutableListOf<ChaoxingWorkFile>()
                for (file in draft.files) {
                    val up = try {
                        if (file.isAudio) {
                            client.uploadWorkAudio(detail, file.bytes, file.name, file.mime)
                        } else {
                            client.uploadWorkAttachment(detail, file.bytes, file.name, file.mime)
                        }
                    } catch (e: Exception) {
                        CampusResult.Failure("附件 ${file.name} 上传失败：${e.message ?: e::class.java.simpleName}", e)
                    }
                    if (up is CampusResult.Failure) {
                        workNotice = "第 ${q.index + 1} 题：${up.message}"
                        workNoticeIsError = true
                        workSubmitting = false
                        return@launch
                    }
                    uploadedFiles += (up as CampusResult.Success).data
                }
                prepared += ChaoxingWorkAnswer(
                    questionId = q.id,
                    value = draft.value,
                    blanks = draft.blanks,
                    images = uploadedImages,
                    files = uploadedFiles,
                )
            }
            val submittable = if (detail.canSubmitText) detail else detail.copy(canSubmitText = true, hint = "")
            val result = try {
                client.submitWork(current.course, submittable, prepared)
            } catch (e: Exception) {
                CampusResult.Failure("提交失败：${e.message ?: e::class.java.simpleName}", e)
            }
            when (result) {
                is CampusResult.Success -> {
                    workNotice = result.data
                    workNoticeIsError = false
                    workSubmitted = true
                    workEditing = false
                    workModifyAvailable = false
                }
                is CampusResult.Failure -> {
                    workNotice = result.message
                    workNoticeIsError = true
                }
            }
            workSubmitting = false
        }
    }

    // ---- 教务课表 ----

    /** 打开课表页：首次进入加载当前周 */
    fun openTimetable() {
        stage = ChaoxingStage.Timetable
        if (timetable == null && !timetableLoading) loadTimetable(null)
    }

    /** 加载指定周（null = 当前周） */
    fun loadTimetable(week: Int?) {
        if (timetableLoading) return
        timetableLoading = true
        timetableError = null
        scope.launch {
            when (val result = client.fetchJwTimetable(week)) {
                is CampusResult.Success -> timetable = result.data
                is CampusResult.Failure -> timetableError = result.message
            }
            timetableLoading = false
        }
    }

    /** 上一周 / 下一周切换（按学校返回的周次列表边界收敛） */
    fun shiftWeek(delta: Int) {
        val current = timetable ?: return
        val weeks = current.weeks.map { it.week }
        val target = if (weeks.isEmpty()) {
            current.week + delta
        } else {
            val idx = weeks.indexOf(current.week).let { if (it < 0) weeks.indexOfFirst { w -> w >= current.week } else it }
            weeks.getOrNull((idx + delta).coerceIn(0, weeks.lastIndex)) ?: return
        }
        if (target == current.week) return
        loadTimetable(target)
    }

    fun reloadTimetable() {
        loadTimetable(timetable?.week)
    }

    // ---- 晚点名打卡（智慧学工 · 查寝定位打卡） ----

    fun openEveningCheck() {
        stage = ChaoxingStage.EveningCheck
        eveningNotice = null
        if (eveningCheck == null && !eveningLoading) loadEveningCheck()
    }

    fun loadEveningCheck() {
        if (eveningLoading) return
        eveningLoading = true
        eveningError = null
        scope.launch {
            when (val result = client.fetchEveningCheck()) {
                is CampusResult.Success -> eveningCheck = result.data
                is CampusResult.Failure -> eveningError = result.message
            }
            eveningLoading = false
        }
    }

    fun updateEveningLocation(latitude: Double, longitude: Double, address: String) {
        eveningLocation = EveningLocation(latitude, longitude, address)
        eveningNotice = null
    }

    fun setEveningNotice(message: String?, isError: Boolean) {
        eveningNotice = message
        eveningNoticeIsError = isError
    }

    /** 本人确认后提交晚点名打卡（仅使用系统真实定位；是否在范围内由客户端与服务端双重校验） */
    fun submitEveningCheck() {
        if (eveningSubmitting) return
        val location = eveningLocation ?: run {
            setEveningNotice("请先获取当前位置，确认在查寝范围内后再打卡", true)
            return
        }
        eveningSubmitting = true
        eveningNotice = null
        scope.launch {
            when (val result = client.submitEveningCheck(location.latitude, location.longitude, location.address)) {
                is CampusResult.Success -> {
                    eveningNotice = result.data
                    eveningNoticeIsError = false
                    eveningLoading = false
                    when (val refreshed = client.fetchEveningCheck()) {
                        is CampusResult.Success -> eveningCheck = refreshed.data
                        is CampusResult.Failure -> eveningError = refreshed.message
                    }
                }
                is CampusResult.Failure -> {
                    eveningNotice = result.message
                    eveningNoticeIsError = true
                }
            }
            eveningSubmitting = false
        }
    }

    fun openSign(activity: ChaoxingActivity) {
        dialog = SignDialogState(activity = activity)
        scope.launch {
            val infoResult = client.fetchActiveInfo(activity.activeId)
            val preResult = client.preSign(activity)
            val current = dialog ?: return@launch
            if (current.activity.activeId != activity.activeId) return@launch
            val errors = listOfNotNull(
                (infoResult as? CampusResult.Failure)?.message,
                (preResult as? CampusResult.Failure)?.message,
            )
            dialog = current.copy(
                loading = false,
                info = (infoResult as? CampusResult.Success)?.data,
                preStatus = (preResult as? CampusResult.Success)?.data,
                message = errors.firstOrNull { it.isNotBlank() },
                messageIsError = errors.isNotEmpty(),
            )
        }
    }

    fun dismissDialog() {
        dialog = null
    }

    fun updateDialog(transform: (SignDialogState) -> SignDialogState) {
        dialog = dialog?.let(transform)
    }

    fun confirmSign() {
        val current = dialog ?: return
        if (current.busy || current.signed || current.loading) return
        if (current.preStatus != ChaoxingPreSignStatus.READY) return
        val type = current.signType
        if ((type == ChaoxingSignType.GESTURE || type == ChaoxingSignType.PASSWORD) && current.code.isBlank()) return
        if (type == ChaoxingSignType.LOCATION && (current.latitude == null || current.longitude == null)) return
        if (type == ChaoxingSignType.QR_CODE) return
        val request = ChaoxingSignRequest(
            activeId = current.activity.activeId,
            courseId = current.activity.courseId,
            classId = current.activity.classId,
            signType = type,
            signCode = current.code.trim().takeIf { it.isNotEmpty() && (type == ChaoxingSignType.GESTURE || type == ChaoxingSignType.PASSWORD) },
            latitude = current.latitude,
            longitude = current.longitude,
            address = current.address.takeIf { it.isNotBlank() },
        )
        dialog = current.copy(busy = true, message = null, messageIsError = false)
        scope.launch {
            if (type == ChaoxingSignType.GESTURE || type == ChaoxingSignType.PASSWORD) {
                val check = client.checkSignCode(current.activity.activeId, current.code.trim())
                if (check is CampusResult.Success && !check.data) {
                    dialog = dialog?.copy(
                        busy = false,
                        message = "签到码不正确，请核对老师给出的签到码",
                        messageIsError = true,
                    )
                    return@launch
                }
            }
            dialog = when (val result = client.sign(request)) {
                is CampusResult.Failure -> dialog?.copy(busy = false, message = result.message, messageIsError = true)
                is CampusResult.Success -> when (val outcome = result.data) {
                    ChaoxingSignOutcome.Signed -> dialog?.copy(
                        busy = false,
                        signed = true,
                        message = "签到成功",
                        messageIsError = false,
                    )
                    ChaoxingSignOutcome.NeedsCaptcha -> dialog?.copy(
                        busy = false,
                        message = "老师开启了安全验证，请按提示在官方客户端完成本次签到",
                        messageIsError = true,
                    )
                    is ChaoxingSignOutcome.Failed -> dialog?.copy(
                        busy = false,
                        message = outcome.message,
                        messageIsError = outcome.code != ChaoxingSignFailureCode.ALREADY_SIGNED,
                    )
                }
            }
            if (dialog?.signed == true) {
                // 成功后静默刷新当前课程活动列表
                val currentStage = stage as? ChaoxingStage.Course
                if (currentStage != null) reloadActivities()
            }
        }
    }

    fun updateLocation(latitude: Double, longitude: Double, address: String) {
        dialog = dialog?.copy(latitude = latitude, longitude = longitude, address = address)
    }
}
