package com.campushub.service.chaoxing.protocol

import com.campushub.core.common.CampusResult
import com.campushub.core.common.SchoolConfig
import com.campushub.core.network.CampusHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MultipartBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.Base64
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * 学习通 HTTP 协议客户端（M1）。
 *
 * 通用协议来自公开参考项目：
 * - 登录 / 账号信息 / 我的课程：SuperXD `chaoxing_client.dart`、course_helper `login.dart`
 * - 活动列表 / 签到详情 / preSign / 本人签到：SuperXD `chaoxing_activity.dart`、`chaoxing_signer.dart`
 * - 课表（学习通侧）：SuperXD `chaoxing_lessons.dart`
 * - 公共参数 / inf_enc：course_helper `utils/encrypt.dart`
 *
 * Cookie 由 [ChaoxingCookieJar] 持有，登录后连同账号信息写入 [ChaoxingSessionStore]（Keystore 加密）。
 */
class ChaoxingClient(
    val cookieJar: ChaoxingCookieJar = ChaoxingCookieJar(),
    private val sessionStore: ChaoxingSessionStore? = null,
    private val http: OkHttpClient = CampusHttp.createClient("chaoxing", cookieJar = cookieJar),
    private val json: Json = CampusHttp.json,
) {
    @Volatile
    var account: ChaoxingAccount? = null
        private set

    @Volatile
    private var deviceCode: String? = null

    @Volatile
    private var xgxtToken: String? = null

    @Volatile
    private var xgxtTokenAt: Long = 0L

    /** 恢复本地会话（Cookie + 账号），不发起网络请求；是否需要重登由后续业务请求判断 */
    suspend fun restoreSession(): ChaoxingAccount? {
        val store = sessionStore ?: return account
        store.loadCookies()?.let { cookieJar.decode(it) }
        val saved = store.loadAccount()
        if (saved != null) account = saved
        return saved
    }

    suspend fun logout() {
        cookieJar.clear()
        account = null
        xgxtToken = null
        sessionStore?.clear()
    }

    suspend fun login(accountName: String, password: String): CampusResult<ChaoxingAccount> =
        withContext(Dispatchers.IO) {
            try {
                val form = FormBody.Builder()
                    .add("fid", "-1")
                    .add("uname", ChaoxingCrypto.aesCbcEncrypt(accountName.trim()))
                    .add("password", ChaoxingCrypto.aesCbcEncrypt(password))
                    .add("refer", "https://i.chaoxing.com")
                    .add("t", "true")
                    .add("forbidotherlogin", "0")
                    .add("validate", "")
                    .add("doubleFactorLogin", "0")
                    .add("independentId", "0")
                    .add("independentNameId", "0")
                    .build()
                val body = execute(
                    Request.Builder()
                        .url(LOGIN_URL)
                        .header("User-Agent", NATIVE_UA)
                        .post(form)
                        .build(),
                )
                val root = json.parseToJsonElement(body).jsonObject
                val ok = root.primitive("status")?.booleanOrNull == true
                if (!ok) {
                    val message = root.str("errorMsg") ?: root.str("msg2")
                        ?: "登录失败，请核对账号密码（可能需要验证码或滑块）"
                    return@withContext CampusResult.Failure(message)
                }
                val result = fetchAccountBlocking()
                if (result is CampusResult.Success) {
                    account = result.data
                    persist()
                }
                result
            } catch (e: Exception) {
                CampusResult.Failure("登录请求失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    suspend fun fetchAccount(): CampusResult<ChaoxingAccount> = withContext(Dispatchers.IO) {
        try {
            val result = fetchAccountBlocking()
            if (result is CampusResult.Success) {
                account = result.data
                persist()
            }
            result
        } catch (e: Exception) {
            CampusResult.Failure("获取账号信息失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /** 我的课程（学生身份）：mooc1-api.chaoxing.com/mycourse/backclazzdata */
    suspend fun fetchCourses(): CampusResult<List<ChaoxingCourse>> = withContext(Dispatchers.IO) {
        try {
            val body = execute(
                Request.Builder()
                    .url(COURSES_URL)
                    .header("User-Agent", NATIVE_UA)
                    .get()
                    .build(),
            )
            val root = json.parseToJsonElement(body).jsonObject
            if (root.str("result") != "1") {
                return@withContext CampusResult.Failure(root.str("msg") ?: "获取课程列表失败")
            }
            val courses = mutableListOf<ChaoxingCourse>()
            root.arr("channelList")?.forEach { element ->
                val channel = element as? JsonObject ?: return@forEach
                val content = channel.obj("content") ?: return@forEach
                // content.state == 0 表示在修课程；退课/归档课程跳过
                val state = content.str("state")?.toIntOrNull() ?: 0
                if (state != 0) return@forEach
                val data = content.obj("course")?.arr("data")?.firstOrNull() as? JsonObject ?: return@forEach
                val courses0 = data
                courses.add(
                    ChaoxingCourse(
                        courseId = courses0.str("id").orEmpty(),
                        classId = content.str("id").orEmpty(),
                        cpi = content.str("cpi").orEmpty(),
                        name = courses0.str("name") ?: content.str("name") ?: "未知课程",
                        teacher = courses0.str("teacherfactor") ?: "未知教师",
                        className = content.str("name") ?: "",
                        imageUrl = courses0.str("imageurl").orEmpty(),
                    ),
                )
            }
            persist()
            CampusResult.Success(courses)
        } catch (e: Exception) {
            CampusResult.Failure("获取课程列表失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /**
     * 课堂签到活动列表（近 7 天）：mobilelearn.chaoxing.com/v2/apis/active/student/activelist
     * 仅保留签到类活动（type 2 / 74），其余活动（作业、讨论等）在解析时跳过。
     */
    suspend fun fetchActivities(course: ChaoxingCourse): CampusResult<List<ChaoxingActivity>> =
        withContext(Dispatchers.IO) {
            try {
                val url = "$ACTIVE_LIST_URL?fid=0&showNotStartedActive=0" +
                    "&courseId=${course.courseId}&classId=${course.classId}"
                val body = execute(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", NATIVE_UA)
                        .get()
                        .build(),
                )
                val list = ChaoxingParsing.parseActivities(body, course.courseId, course.classId, course.name)
                    ?: return@withContext CampusResult.Failure(describeError(body, "活动列表解析失败"))
                CampusResult.Success(list)
            } catch (e: Exception) {
                CampusResult.Failure("获取签到活动失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /** 签到活动详情（签到类型、是否需要位置/拍照/人脸/验证码） */
    suspend fun fetchActiveInfo(activeId: String): CampusResult<ChaoxingActiveInfo> =
        withContext(Dispatchers.IO) {
            try {
                val body = execute(
                    Request.Builder()
                        .url("$ACTIVE_INFO_URL?activeId=$activeId")
                        .header("User-Agent", NATIVE_UA)
                        .get()
                        .build(),
                )
                val info = ChaoxingParsing.parseActiveInfo(body)
                    ?: return@withContext CampusResult.Failure(describeError(body, "签到详情解析失败"))
                CampusResult.Success(info)
            } catch (e: Exception) {
                CampusResult.Failure("获取签到详情失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /**
     * 签到前检查：POST newsign/preSign，返回“可签到 / 已签到 / 已截止 / 不在班级”。
     * 该请求不产生真实签到，仅用于打开签到确认页时展示状态。
     */
    suspend fun preSign(activity: ChaoxingActivity): CampusResult<ChaoxingPreSignStatus> =
        withContext(Dispatchers.IO) {
            val current = account ?: return@withContext CampusResult.Failure("请先登录学习通")
            try {
                val url = preSignUrl(
                    courseId = activity.courseId,
                    classId = activity.classId,
                    activeId = activity.activeId,
                    puid = current.puid,
                )
                val form = FormBody.Builder().add("ext", activity.ext).build()
                val noRedirect = http.newBuilder().followRedirects(false).build()
                noRedirect.newCall(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", NATIVE_UA)
                        .header("Referer", url)
                        .post(form)
                        .build(),
                ).execute().use { response ->
                    if (response.code == 302) {
                        return@withContext CampusResult.Success(ChaoxingPreSignStatus.NO_PERMISSION)
                    }
                    if (response.code == 403) {
                        return@withContext CampusResult.Failure("学习通会话已失效，请重新登录")
                    }
                    if (!response.isSuccessful) {
                        return@withContext CampusResult.Failure("签到检查失败：HTTP ${response.code}")
                    }
                    val html = response.body?.string().orEmpty()
                    CampusResult.Success(ChaoxingParsing.parsePreSignStatus(html))
                }
            } catch (e: Exception) {
                CampusResult.Failure("签到检查失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /** 手势 / 签到码预校验 */
    suspend fun checkSignCode(activeId: String, signCode: String): CampusResult<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val body = execute(
                    Request.Builder()
                        .url("$CHECK_SIGN_CODE_URL?activeId=$activeId&signCode=${encode(signCode)}")
                        .header("User-Agent", NATIVE_UA)
                        .get()
                        .build(),
                )
                CampusResult.Success(ChaoxingParsing.parseCheckSignCode(body))
            } catch (e: Exception) {
                CampusResult.Failure("签到码校验失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /**
     * 本人签到提交：POST pptSign/stuSignajax。
     * 只在用户于确认弹窗点击后调用；不提供批量、代签或后台自动签。
     */
    suspend fun sign(request: ChaoxingSignRequest): CampusResult<ChaoxingSignOutcome> =
        withContext(Dispatchers.IO) {
            val current = account ?: return@withContext CampusResult.Failure("请先登录学习通")
            try {
                val params = buildSignParams(current, request)
                val referer = preSignUrl(
                    courseId = request.courseId,
                    classId = request.classId,
                    activeId = request.activeId,
                    puid = current.puid,
                )
                val form = FormBody.Builder().apply {
                    params.forEach { (key, value) -> add(key, value) }
                }.build()
                val body = execute(
                    Request.Builder()
                        .url(SIGN_URL)
                        .header("User-Agent", NATIVE_UA)
                        .header("Origin", ORIGIN)
                        .header("Referer", referer)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .post(form)
                        .build(),
                )
                persist()
                CampusResult.Success(ChaoxingParsing.parseSignOutcome(body))
            } catch (e: Exception) {
                CampusResult.Failure("签到提交失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /** 课程作业列表：/work/task-list（HTML 列表页） */
    suspend fun fetchWorks(course: ChaoxingCourse): CampusResult<List<ChaoxingTaskItem>> =
        fetchTaskList(course, "https://mooc1-api.chaoxing.com/work/task-list")

    /** 课程考试列表：/exam-ans/exam/phone/task-list（HTML 列表页） */
    suspend fun fetchExams(course: ChaoxingCourse): CampusResult<List<ChaoxingTaskItem>> =
        fetchTaskList(course, "https://mooc1-api.chaoxing.com/exam-ans/exam/phone/task-list")

    private suspend fun fetchTaskList(course: ChaoxingCourse, base: String): CampusResult<List<ChaoxingTaskItem>> =
        withContext(Dispatchers.IO) {
            try {
                val url = "$base?courseId=${course.courseId}&classId=${course.classId}&cpi=${course.cpi}"
                val body = execute(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", NATIVE_UA)
                        .header("Referer", "https://mooc1-api.chaoxing.com/")
                        .get()
                        .build(),
                )
                if (body.contains("passport2") || body.contains("用户登录")) {
                    return@withContext CampusResult.Failure("学习通会话已失效，请重新登录")
                }
                CampusResult.Success(ChaoxingParsing.parseTaskItems(body))
            } catch (e: Exception) {
                CampusResult.Failure("获取列表失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /**
     * 作业详情（只读查询）：task-list 的 detailUrl（mtaskmsgspecial）→ 302 task-work →
     * 解析「开始答题」doHomeWork 地址 → 逐页（index=0..total-1）抓取题目。
     * 支持单选/多选/判断/填空/简答（含已提交作业的修改答案入口）。
     */
    suspend fun fetchWorkDetail(course: ChaoxingCourse, item: ChaoxingTaskItem): CampusResult<ChaoxingWorkDetail> =
        withContext(Dispatchers.IO) {
            try {
                val listReferer = "https://mooc1-api.chaoxing.com/work/task-list?courseId=${course.courseId}&classId=${course.classId}&cpi=${course.cpi}"
                var workHtml = ""
                var workPageUrl = item.detailUrl
                http.newCall(
                    Request.Builder()
                        .url(item.detailUrl)
                        .header("User-Agent", WEBVIEW_UA)
                        .header("X-Requested-With", "com.chaoxing.mobile")
                        .header("Referer", listReferer)
                        .get()
                        .build(),
                ).execute().use { resp ->
                    workPageUrl = resp.request.url.toString()
                    workHtml = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException("作业详情失败：HTTP ${resp.code}")
                }
                if (workHtml.contains("passport2") || workHtml.contains("用户登录")) {
                    return@withContext CampusResult.Failure("学习通会话已失效，请重新登录")
                }
                val page = ChaoxingParsing.parseWorkPage(workHtml)
                    ?: return@withContext CampusResult.Failure("作业详情响应异常")
                if (page.doHomeWorkPath.isBlank()) {
                    return@withContext CampusResult.Success(
                        ChaoxingWorkDetail(
                            workId = item.id,
                            title = item.title,
                            status = item.status,
                            summary = page.summary,
                            questions = emptyList(),
                            canSubmitText = false,
                            hint = page.tip,
                        ),
                    )
                }
                val doPath = if (page.doHomeWorkPath.startsWith("/mooc-ans")) page.doHomeWorkPath else "/mooc-ans${page.doHomeWorkPath}"
                val doUrl = "https://mooc1-api.chaoxing.com$doPath"
                val baseHtml = fetchWorkPageHtml(doUrl, workPageUrl)
                if (baseHtml.contains("passport2") || baseHtml.contains("用户登录")) {
                    return@withContext CampusResult.Failure("学习通会话已失效，请重新登录")
                }
                val hidden = ChaoxingParsing.extractWorkHidden(baseHtml).toMutableMap()
                val total = ChaoxingParsing.parseWorkTotal(baseHtml)
                val questions = mutableListOf<ChaoxingWorkQuestion>()
                var parseError: String? = null
                // 注意：不带 index 的 doHomeWork 会返回「上次停留的题」而非第 1 题，
                // 所以每一题（含第 1 题）都必须显式带 index 抓取。
                for (idx in 0 until total) {
                    val pageUrl = workPageUrl(doUrl, hidden, idx)
                    val html = fetchWorkPageHtml(pageUrl, workPageUrl)
                    if (html.contains("passport2") || html.contains("用户登录")) {
                        return@withContext CampusResult.Failure("学习通会话已失效，请重新登录")
                    }
                    val q = ChaoxingParsing.parseWorkQuestion(html)
                    if (q == null) {
                        parseError = "第 ${idx + 1} 题解析失败（页面结构可能变化）"
                        break
                    }
                    if (questions.any { it.id == q.id }) {
                        parseError = "第 ${idx + 1} 题抓取异常（服务端返回了重复题目），请刷新重试或到官方端作答"
                        break
                    }
                    questions += q
                    hidden.putAll(ChaoxingParsing.extractWorkHidden(html))
                }
                val allSupported = questions.isNotEmpty() && questions.all { it.supportsSubmit }
                val fieldsOk = hidden["enc"].orEmpty().isNotBlank() &&
                    hidden["encWork"].orEmpty().isNotBlank() &&
                    hidden["workRelationAnswerId"].orEmpty().isNotBlank()
                val canSubmit = parseError == null && allSupported && fieldsOk
                val hint = when {
                    parseError != null -> "$parseError，请刷新重试或到官方端完成"
                    questions.isEmpty() -> "未解析到题目，请到官方端作答"
                    !allSupported -> "含暂不支持自动作答的题型（${questions.filter { !it.supportsSubmit }.joinToString("、") { it.typeLabel }}），请到官方端完成"
                    !fieldsOk -> "页面缺少提交所需字段（enc/encWork/answerId），请刷新后重试或到官方端完成"
                    else -> ""
                }
                CampusResult.Success(
                    ChaoxingWorkDetail(
                        workId = item.id,
                        title = item.title,
                        status = item.status,
                        summary = page.summary,
                        questions = questions,
                        canSubmitText = canSubmit,
                        hint = hint,
                        doHomeWorkUrl = doUrl,
                        hidden = hidden,
                    ),
                )
            } catch (e: Exception) {
                CampusResult.Failure("获取作业详情失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /**
     * 构造第 index 题答题页地址，参数与页面 JS getTheNextQuestion 跳转一致：
     * doHomeWork?courseId&classId&workId&workAnswerId(<workRelationAnswerId>)&knowledgeid&enc&mooc=1&source=0&index=N
     * 注意必须带 workAnswerId（当前答题记录），否则服务端可能忽略 index 返回第一题。
     */
    private fun workPageUrl(baseUrl: String, hidden: Map<String, String>, index: Int): String {
        val base = baseUrl.toHttpUrlOrNull() ?: return baseUrl
        val courseId = hidden["courseId"] ?: base.queryParameter("courseId").orEmpty()
        val classId = hidden["classId"] ?: base.queryParameter("classId").orEmpty()
        val workId = hidden["workRelationId"] ?: hidden["workId"] ?: base.queryParameter("workId") ?: base.queryParameter("workRelationId").orEmpty()
        val answerId = hidden["workRelationAnswerId"].orEmpty()
        val knowledgeId = hidden["knowledgeid"] ?: "0"
        val enc = hidden["enc"].orEmpty()
        return "https://mooc1-api.chaoxing.com/mooc-ans/work/phone/doHomeWork" +
            "?courseId=$courseId&classId=$classId&workId=$workId&workAnswerId=$answerId" +
            "&knowledgeid=$knowledgeId&enc=$enc&mooc=1&source=0&index=$index"
    }

    private fun fetchWorkPageHtml(url: String, referer: String?): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", WEBVIEW_UA)
            .header("X-Requested-With", "com.chaoxing.mobile")
            .get()
        if (!referer.isNullOrBlank()) builder.header("Referer", referer)
        return http.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("作业页面加载失败：HTTP ${resp.code}")
            text
        }
    }

    /**
     * 上传作业图片（doHomeWork 页面「拍照/相册」走的上传接口）。
     * 端点与表单复刻自答题页 JS：POST {uploadDomain}/edit/uploadBase64?uid&enc2&t&uploadtype=work
     * multipart: fileType=<ext>, filePart=<图片字节>；成功后把返回的图片地址以 <img class="ans-ued-img"> 写进答案 HTML。
     */
    suspend fun uploadWorkImage(
        detail: ChaoxingWorkDetail,
        bytes: ByteArray,
        ext: String,
        mime: String,
    ): CampusResult<ChaoxingWorkImage> = withContext(Dispatchers.IO) {
        try {
            val h = detail.hidden
            val uploadEnc = h["uploadEnc"].orEmpty()
            val uploadUid = h["uploadUid"].orEmpty()
            val uploadTime = h["currentTime"].orEmpty()
            if (uploadEnc.isBlank() || uploadUid.isBlank()) {
                return@withContext CampusResult.Failure("答题页缺少上传令牌，请刷新作业详情后重试")
            }
            val safeExt = ext.lowercase().ifBlank { "jpg" }
            val uploadMedia = mime.toMediaType()
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("fileType", safeExt)
                .addFormDataPart("filePart", "work_${System.currentTimeMillis()}.$safeExt", bytes.toRequestBody(uploadMedia))
                .build()
            val url = "https://mooc1-api.chaoxing.com/upload-ans/edit/uploadBase64" +
                "?uid=${encode(uploadUid)}&enc2=${encode(uploadEnc)}&t=${encode(uploadTime)}&uploadtype=work"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", WEBVIEW_UA)
                .header("X-Requested-With", "com.chaoxing.mobile")
                .header("Referer", detail.doHomeWorkUrl)
                .post(multipart)
                .build()
            val raw = execute(req)
            val root = ChaoxingParsing.parseObject(raw)
            val statusPrim = root?.get("status") as? JsonPrimitive
            val ok = statusPrim?.booleanOrNull == true || statusPrim?.contentOrNull == "true"
            if (!ok) {
                val msg = root?.str("msg") ?: root?.str("message") ?: raw.take(120)
                return@withContext CampusResult.Failure("图片上传失败：$msg")
            }
            val objectId = root?.str("objectid") ?: root?.str("objectId") ?: ""
            var rawUrl = root?.str("url") ?: root?.str("previewUrl") ?: ""
            if (rawUrl.isBlank() && objectId.isNotBlank()) {
                rawUrl = "https://p.ananas.chaoxing.com/star4/$objectId/origin.$safeExt"
            }
            if (rawUrl.isBlank()) {
                return@withContext CampusResult.Failure("图片上传成功但未返回地址")
            }
            val displayUrl = rawUrl.replace("origin", "750_1024")
            CampusResult.Success(ChaoxingWorkImage(objectId = objectId, url = rawUrl, displayUrl = displayUrl, ext = safeExt))
        } catch (e: Exception) {
            CampusResult.Failure("图片上传失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /**
     * 上传作业文件附件（Word/PDF/zip/图片等任意文件）。
     * 端点复刻自学习通 ueditor 上传：POST /upload-ans/ueditorupload/attachment?t&enc2&uid&uploadtype=work
     * multipart 字段 upfile；成功后按超星附件卡片（iframe.attach-iframe）嵌入答案 HTML。
     */
    suspend fun uploadWorkAttachment(
        detail: ChaoxingWorkDetail,
        bytes: ByteArray,
        filename: String,
        mime: String,
    ): CampusResult<ChaoxingWorkFile> = withContext(Dispatchers.IO) {
        try {
            val h = detail.hidden
            val uploadEnc = h["uploadEnc"].orEmpty()
            val uploadUid = h["uploadUid"].orEmpty()
            val uploadTime = h["currentTime"].orEmpty()
            if (uploadEnc.isBlank() || uploadUid.isBlank()) {
                return@withContext CampusResult.Failure("答题页缺少上传令牌，请刷新作业详情后重试")
            }
            val safeName = filename.trim().ifBlank { "attachment_${System.currentTimeMillis()}.bin" }
            val ext = safeName.substringAfterLast('.', "").lowercase()
            val media = mime.takeIf { it.isNotBlank() }?.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("upfile", safeName, bytes.toRequestBody(media))
                .build()
            val url = "https://mooc1-api.chaoxing.com/upload-ans/ueditorupload/attachment" +
                "?t=${encode(uploadTime)}&enc2=${encode(uploadEnc)}&uid=${encode(uploadUid)}&uploadtype=work"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", WEBVIEW_UA)
                .header("X-Requested-With", "com.chaoxing.mobile")
                .header("Origin", "https://mooc1-api.chaoxing.com")
                .header("Referer", detail.doHomeWorkUrl)
                .post(multipart)
                .build()
            val raw = execute(req)
            val root = ChaoxingParsing.parseObject(raw)
            if (root?.str("state") != "SUCCESS") {
                val state = root?.str("state").orEmpty()
                val msg = root?.str("msg") ?: root?.str("message").orEmpty()
                // 服务端拒绝时 state 是原因（如「暂不支持此类型文件」），msg 常只是「no permission」
                val detail = listOf(state, msg).filter { it.isNotBlank() && it != "SUCCESS" }.distinct().joinToString("，")
                return@withContext CampusResult.Failure("附件上传失败：${detail.ifBlank { raw.take(120) }}")
            }
            val objectId = root.str("objectid") ?: root.str("objectId") ?: ""
            val rawUrl = root.str("url").orEmpty()
            val fullUrl = when {
                rawUrl.startsWith("http") -> rawUrl
                rawUrl.startsWith("/") -> "https://mooc1-api.chaoxing.com$rawUrl"
                rawUrl.isNotBlank() -> "https://mooc1-api.chaoxing.com/$rawUrl"
                else -> ""
            }
            if (objectId.isBlank() || fullUrl.isBlank()) {
                return@withContext CampusResult.Failure("附件上传成功但返回字段不完整")
            }
            val name = root.str("original")?.takeIf { it.isNotBlank() } ?: safeName
            val size = root.str("size")?.toLongOrNull() ?: bytes.size.toLong()
            val embed = buildAttachmentHtml(objectId = objectId, name = name, ext = ext, size = size)
            CampusResult.Success(
                ChaoxingWorkFile(
                    objectId = objectId,
                    url = fullUrl,
                    name = name,
                    ext = ext,
                    size = size,
                    embedHtml = embed,
                ),
            )
        } catch (e: Exception) {
            CampusResult.Failure("附件上传失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /**
     * 上传语音作答（简答题「录音」用的通道）。
     * 页面 JS voiceRecordHandler → uploadFile → POST /upload-ans/edit/uploadBase64（同图片上传接口，
     * fileType=m4a），成功后把答案写成 audioplay iframe（class="ans-insertaudio-module"）。
     */
    suspend fun uploadWorkAudio(
        detail: ChaoxingWorkDetail,
        bytes: ByteArray,
        filename: String,
        mime: String,
    ): CampusResult<ChaoxingWorkFile> = withContext(Dispatchers.IO) {
        try {
            val h = detail.hidden
            val uploadEnc = h["uploadEnc"].orEmpty()
            val uploadUid = h["uploadUid"].orEmpty()
            val uploadTime = h["currentTime"].orEmpty()
            if (uploadEnc.isBlank() || uploadUid.isBlank()) {
                return@withContext CampusResult.Failure("答题页缺少上传令牌，请刷新作业详情后重试")
            }
            val safeName = filename.trim().ifBlank { "voice_${System.currentTimeMillis()}.m4a" }
            val ext = safeName.substringAfterLast('.', "m4a").lowercase().ifBlank { "m4a" }
            val media = mime.takeIf { it.isNotBlank() }?.toMediaTypeOrNull() ?: "audio/mp4".toMediaType()
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("fileType", ext)
                .addFormDataPart("filePart", safeName, bytes.toRequestBody(media))
                .build()
            val url = "https://mooc1-api.chaoxing.com/upload-ans/edit/uploadBase64" +
                "?uid=${encode(uploadUid)}&enc2=${encode(uploadEnc)}&t=${encode(uploadTime)}&uploadtype=work"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", WEBVIEW_UA)
                .header("X-Requested-With", "com.chaoxing.mobile")
                .header("Referer", detail.doHomeWorkUrl)
                .post(multipart)
                .build()
            val raw = execute(req)
            val root = ChaoxingParsing.parseObject(raw)
            val statusPrim = root?.get("status") as? JsonPrimitive
            val ok = statusPrim?.booleanOrNull == true || statusPrim?.contentOrNull == "true"
            if (!ok) {
                val msg = root?.str("msg") ?: root?.str("message") ?: raw.take(120)
                return@withContext CampusResult.Failure("语音上传失败：$msg")
            }
            val objectId = root?.str("objectid") ?: root?.str("objectId") ?: ""
            if (objectId.isBlank()) {
                return@withContext CampusResult.Failure("语音上传成功但未返回文件标识")
            }
            val objectUrl = "https://mooc1-api.chaoxing.com/ananas/common-modules/audioplay/audioplay.html?objectid=$objectId"
            CampusResult.Success(
                ChaoxingWorkFile(
                    objectId = objectId,
                    url = objectUrl,
                    name = safeName,
                    ext = ext,
                    size = bytes.size.toLong(),
                    embedHtml = buildAudioHtml(objectId, safeName),
                ),
            )
        } catch (e: Exception) {
            CampusResult.Failure("语音上传失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /** 超星答案内语音条 HTML（复刻 add-audio.js audioIframeStr） */
    private fun buildAudioHtml(objectId: String, name: String): String {
        fun attr(v: String): String = v
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;")
        val oid = attr(objectId)
        val safeName = attr(name)
        return "<p><iframe data=\"$oid\" height=\"62px\" width=\"auto\" frameborder=\"0\" allowtransparency=\"true\" " +
            "style=\"background-color:transparent;border-radius: 3px;overflow: hidden;z-index: 0;\" scrolling=\"no\" " +
            "src=\"/ananas/common-modules/audioplay/audioplay.html?objectid=$oid\" name=\"$safeName\" " +
            "class=\"ans-insertaudio-module\" module=\"_insertaudio\" filename=\"$safeName\"></iframe></p>"
    }

    /** 超星编辑器附件卡片 HTML（参照 FuckChaoxing buildAttachmentHtml；网页端与手机端可显示/下载） */
    private fun buildAttachmentHtml(objectId: String, name: String, ext: String, size: Long): String {
        val meta = "{\"objectid\":\"${jsonEscape(objectId)}\",\"name\":\"${jsonEscape(name)}\",\"type\":\"${jsonEscape(ext)}\",\"size\":\"$size\"}"
        val encoded = URLEncoder.encode(meta, "UTF-8").replace("+", "%20")
        val b64 = Base64.getEncoder().encodeToString(encoded.toByteArray(Charsets.UTF_8))
        fun attr(v: String): String = v
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;")
        return "<div class=\"editor-iframe\" contenteditable=\"false\">" +
            "<iframe frameborder=\"0\" scrolling=\"no\" src=\"/ananas/common-modules/attachment/insertCloud.html\"" +
            " class=\"attach-iframe\" module=\"insertAttach\"" +
            " objectid=\"${attr(objectId)}\" filename=\"${attr(name)}\" filetype=\"${attr(ext)}\" filesize=\"$size\"" +
            " name=\"$b64\" style=\"display: block; max-width: 620px; width: 100%; height: 74px;\"></iframe></div>"
    }

    private fun jsonEscape(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    /**
     * 提交本人作业（仅本人确认后调用）。
     * 手机端流程：逐题 tempSave=true 保存 → 回读最后一题最新隐藏字段 → 最后一题 tempSave=false 正式交卷。
     * 支持单选/多选/判断/填空/简答（简答可带图片与附件）；source 固定为 "1"（照抄页面 0 会报“无效的作答记录”）。
     */
    suspend fun submitWork(
        course: ChaoxingCourse,
        detail: ChaoxingWorkDetail,
        answers: List<ChaoxingWorkAnswer>,
    ): CampusResult<String> = withContext(Dispatchers.IO) {
        try {
            val answerMap = answers.associateBy { it.questionId }
            if (detail.questions.isEmpty()) return@withContext CampusResult.Failure("作业没有可作答的题目")
            // 1) 校验答案齐全
            for (q in detail.questions) {
                val a = answerMap[q.id] ?: return@withContext CampusResult.Failure("请先完成第 ${q.index + 1} 题")
                val err = validateWorkAnswer(q, a)
                if (err != null) return@withContext CampusResult.Failure("第 ${q.index + 1} 题：$err")
            }
            // 2) 逐题保存 tempSave=true
            for (q in detail.questions) {
                val a = answerMap.getValue(q.id)
                val saved = postWorkQuestion(
                    course = course,
                    detail = detail,
                    hidden = detail.hidden,
                    question = q,
                    answer = a,
                    tempSave = true,
                    referer = detail.doHomeWorkUrl,
                )
                if (!saved) {
                    return@withContext CampusResult.Failure("第 ${q.index + 1} 题保存失败：${lastWorkError ?: "服务端未确认"}")
                }
            }
            // 3) 最后交卷：回读最后一题最新页面字段（encWork/answerId 可能变化）
            val lastQ = detail.questions.maxByOrNull { it.index } ?: detail.questions.last()
            val lastA = answerMap.getValue(lastQ.id)
            var finalQ = lastQ
            var finalHidden = detail.hidden
            try {
                val freshHtml = fetchWorkPageHtml(workPageUrl(detail.doHomeWorkUrl, detail.hidden, lastQ.index), detail.doHomeWorkUrl)
                val freshQ = ChaoxingParsing.parseWorkQuestion(freshHtml)
                if (freshQ != null && freshQ.id == lastQ.id) {
                    finalQ = freshQ
                    finalHidden = detail.hidden + ChaoxingParsing.extractWorkHidden(freshHtml)
                }
            } catch (_: Exception) {
            }
            val finalOk = postWorkQuestion(
                course = course,
                detail = detail,
                hidden = finalHidden,
                question = finalQ,
                answer = lastA,
                tempSave = false,
                referer = detail.doHomeWorkUrl,
                captureResponse = true,
            )
            if (!finalOk) {
                return@withContext CampusResult.Failure("交卷失败：${lastWorkError ?: "服务端未确认"}")
            }
            val stuStatus = lastWorkStuStatus
            when (stuStatus) {
                "5" -> CampusResult.Failure("平台返回「待重做」（stuStatus=5），可能未成功交卷，请到官方端核对")
                "3" -> CampusResult.Success("作业已提交，等待老师批阅")
                else -> CampusResult.Success("作业已提交")
            }
        } catch (e: Exception) {
            CampusResult.Failure("提交失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    @Volatile
    private var lastWorkError: String? = null

    @Volatile
    private var lastWorkStuStatus: String? = null

    private fun validateWorkAnswer(q: ChaoxingWorkQuestion, a: ChaoxingWorkAnswer): String? = when (q.typeCode) {
        "0" -> if (a.value.isBlank()) "请选择一个选项" else null
        "1" -> if (a.value.filter { it.isLetter() }.length < 1) "请至少选择一个选项" else null
        "3" -> if (a.value != "true" && a.value != "false") "请选择对或错" else null
        "2" -> when {
            a.blanks.size < q.blanks.size -> "请填写全部 ${q.blanks.size} 个空"
            a.blanks.take(q.blanks.size).any { it.isBlank() } -> "每个空都需要填写"
            else -> null
        }
        "4" -> if (a.value.isBlank() && a.images.isEmpty() && a.files.isEmpty()) "请填写文字答案或上传图片/附件" else null
        else -> "暂不支持该题型"
    }

    private fun buildSubjectiveHtml(a: ChaoxingWorkAnswer): String = buildString {
        val text = a.value.trim()
        if (text.isNotEmpty()) {
            append("<p>").append(escapeHtml(text).replace("\n", "<br/>")).append("</p>")
        }
        a.images.forEach { img ->
            append("<p><img class=\"ans-ued-img\" src=\"").append(escapeHtml(img.displayUrl)).append("\"></p>")
        }
        a.files.forEach { file -> append(file.embedHtml) }
    }

    private fun postWorkQuestion(
        course: ChaoxingCourse,
        detail: ChaoxingWorkDetail,
        hidden: Map<String, String>,
        question: ChaoxingWorkQuestion,
        answer: ChaoxingWorkAnswer,
        tempSave: Boolean,
        referer: String,
        captureResponse: Boolean = false,
    ): Boolean {
        val id = question.id
        val builder = FormBody.Builder()
            .add("workExamUploadUrl", hidden["workExamUploadUrl"].orEmpty())
            .add("workExamUploadCrcUrl", hidden["workExamUploadCrcUrl"].orEmpty())
            .add("workRelationAnswerId", hidden["workRelationAnswerId"].orEmpty())
            .add("knowledgeid", hidden["knowledgeid"] ?: "0")
            .add("enc", hidden["enc"].orEmpty())
            .add("source", "1")
            .add("encWork", hidden["encWork"].orEmpty())
            .add("vx", hidden["vx"] ?: "0")
            .add("courseId", course.courseId)
            .add("workRelationId", hidden["workRelationId"] ?: detail.workId)
            .add("classId", course.classId)
            .add("workTimesEnc", hidden["workTimesEnc"].orEmpty())
            .add("type$id", question.typeCode)
            .add("score$id", question.score.ifBlank { "0.0" })
            .add("questionId", id)
            .add("index", question.index.toString())
            .add("tempSave", if (tempSave) "true" else "false")
        when (question.typeCode) {
            "0", "3" -> builder.add("answer$id", answer.value)
            "1" -> builder.add("answers$id", answer.value.filter { it.isLetter() }.uppercase().toCharArray().distinct().sorted().joinToString(""))
            "2" -> {
                builder.add("blankNum$id", question.blanks.joinToString(",") + ",")
                question.blanks.forEachIndexed { pos, blankNo ->
                    val text = answer.blanks.getOrNull(pos).orEmpty().trim()
                    val html = "<p>" + escapeHtml(text).replace("\n", "<br/>") + "</p>"
                    builder.add("answer$id$blankNo", html)
                }
            }
            "4" -> {
                val html = buildSubjectiveHtml(answer)
                builder.add("answer$id", html)
                builder.add("editorValue", html)
            }
        }
        val req = Request.Builder()
            .url("https://mooc1-api.chaoxing.com/mooc-ans/work/phone/doNormalHomeWorkSubmit?tempSave=$tempSave")
            .header("User-Agent", WEBVIEW_UA)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", referer)
            .post(builder.build())
            .build()
        val raw = execute(req)
        val root = ChaoxingParsing.parseObject(raw)
        val ok = (root?.get("status") as? JsonPrimitive)?.booleanOrNull == true
        if (!ok) {
            lastWorkError = root?.str("msg") ?: root?.str("message") ?: raw.take(120)
        }
        if (captureResponse) {
            lastWorkStuStatus = root?.str("stuStatus")
        }
        return ok
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /** 收件箱 / 通知：notice.chaoxing.com/apis/notice/pullNoticeData_v2（近 30 天） */
    suspend fun fetchNotices(): CampusResult<List<ChaoxingNotice>> = withContext(Dispatchers.IO) {
        val current = account ?: return@withContext CampusResult.Failure("请先登录学习通")
        try {
            val now = System.currentTimeMillis()
            val since = now - 30L * 24 * 3600 * 1000
            val query = ChaoxingCrypto.encParams(
                linkedMapOf(
                    "maxW" to "1000",
                    "lastTime" to since.toString(),
                    "puid" to current.puid,
                    "lastId" to "",
                    "tagTime" to since.toString(),
                ),
            ).entries.joinToString("&") { (k, v) -> "${ChaoxingCrypto.encodeComponent(k)}=${ChaoxingCrypto.encodeComponent(v)}" }
            val body = execute(
                Request.Builder()
                    .url("https://notice.chaoxing.com/apis/notice/pullNoticeData_v2?$query")
                    .header("User-Agent", NATIVE_UA)
                    .get()
                    .build(),
            )
            val notices = ChaoxingParsing.parseNotices(body)
                ?: return@withContext CampusResult.Failure(describeError(body, "通知解析失败"))
            CampusResult.Success(notices)
        } catch (e: Exception) {
            CampusResult.Failure("获取通知失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /** 学习通课表（kb.chaoxing.com/pc/curriculum/getMyLessons）；学校教务课表另走教务接口 */
    suspend fun fetchLessons(): CampusResult<ChaoxingLessonTable> = withContext(Dispatchers.IO) {
        try {
            val body = execute(
                Request.Builder()
                    .url("$LESSONS_URL?curTime=${System.currentTimeMillis()}")
                    .header("User-Agent", NATIVE_UA)
                    .get()
                    .build(),
            )
            val table = ChaoxingParsing.parseLessons(body)
                ?: return@withContext CampusResult.Failure(describeError(body, "课表解析失败"))
            CampusResult.Success(table)
        } catch (e: Exception) {
            CampusResult.Failure("获取课表失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    // ------------------------------------------------------------------
    // 赤峰大学教务课表（强智 admin 接口）：纯 HTTP 复现 App 内 WebView 的 SSO 链路
    //   GET v1.chaoxing.com/mobile/openRecentApp?incode&mappId
    //     → 302 vkb.jw.chaoxing.com/admin/api/xxtlogin → 302 cxjw.cfu.edu.cn/admin/login2?enc1=...
    //     → 302 /admin/api/getKbxx（下发教务 Cookie，页面隐藏域含 xnxq / userId / xqid / role）
    //   POST /admin/api/getZclistByXnxq → dqzc（当前周）/ zclist（周次+日期范围）/ jcsjszList（节次时间）
    //   GET  /admin/api/getXskb?xnxq&userId&xqid&week&role → data.kckbData（每节一条，连续节次合并）
    // ------------------------------------------------------------------

    /** 教务课表；[week] 为空时取当前周（dqzc） */
    suspend fun fetchJwTimetable(week: Int? = null): CampusResult<ChaoxingJwTimetable> = withContext(Dispatchers.IO) {
        try {
            val page = openJwSession()
            val zcForm = FormBody.Builder()
                .add("xnxq", page.xnxq)
                .add("role", page.role)
                .add("userId", page.userId)
                .add("xqid", page.xqid)
                .build()
            val zcBody = jwCall(
                Request.Builder()
                    .url("https://${SchoolConfig.JW_HOST}/admin/api/getZclistByXnxq")
                    .header("User-Agent", WEBVIEW_UA)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", page.referer)
                    .post(zcForm)
                    .build(),
                "教务周次查询",
            )
            val zcRoot = parseJsonObject(zcBody) ?: return@withContext CampusResult.Failure("教务周次响应异常")
            if (zcRoot.str("ret") != "0") {
                return@withContext CampusResult.Failure(zcRoot.str("msg")?.takeIf { it.isNotBlank() } ?: "获取教务周次失败")
            }
            val zcData = zcRoot.obj("data")
            val currentWeek = zcData?.str("dqzc")?.toIntOrNull() ?: 1
            val weekList = zcData?.arr("zclist")?.mapNotNull { it as? JsonObject }?.mapNotNull { o ->
                val w = o.str("zc")?.toIntOrNull() ?: return@mapNotNull null
                ChaoxingJwWeek(
                    week = w,
                    dateRange = o.str("rqfw").orEmpty(),
                    startDate = o.str("minrq").orEmpty().take(10),
                    endDate = o.str("maxrq").orEmpty().take(10),
                )
            }.orEmpty()
            val periods = zcData?.arr("jcsjszList")?.mapNotNull { it as? JsonObject }?.mapNotNull { o ->
                val idx = o.str("jc")?.toIntOrNull() ?: return@mapNotNull null
                ChaoxingJwPeriod(index = idx, start = o.str("kssj").orEmpty(), end = o.str("jssj").orEmpty())
            }.orEmpty().sortedBy { it.index }
            val targetWeek = (week ?: currentWeek).let { w -> if (weekList.isEmpty() || weekList.any { it.week == w }) w else currentWeek }
            val query = "xnxq=${encode(page.xnxq)}&userId=${encode(page.userId)}&xqid=${encode(page.xqid)}&week=$targetWeek&role=${encode(page.role)}"
            val kbBody = jwCall(
                Request.Builder()
                    .url("https://${SchoolConfig.JW_HOST}/admin/api/getXskb?$query")
                    .header("User-Agent", WEBVIEW_UA)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", page.referer)
                    .get()
                    .build(),
                "教务课表查询",
            )
            val kbRoot = parseJsonObject(kbBody) ?: return@withContext CampusResult.Failure("教务课表响应异常")
            if (kbRoot.str("ret") != "0") {
                return@withContext CampusResult.Failure(kbRoot.str("msg")?.takeIf { it.isNotBlank() } ?: "获取教务课表失败")
            }
            val lessons = ChaoxingParsing.parseJwLessons(kbRoot.obj("data")?.arr("kckbData"))
            val weekInfo = weekList.firstOrNull { it.week == targetWeek }
            persist()
            CampusResult.Success(
                ChaoxingJwTimetable(
                    semester = page.xnxq,
                    currentWeek = currentWeek,
                    week = targetWeek,
                    weekRange = weekInfo?.dateRange.orEmpty(),
                    startDate = weekInfo?.startDate.orEmpty(),
                    weeks = weekList,
                    periods = periods,
                    lessons = lessons,
                ),
            )
        } catch (e: Exception) {
            CampusResult.Failure(e.message?.takeIf { it.isNotBlank() } ?: "获取教务课表失败", e)
        }
    }

    private data class JwKbPage(
        val xnxq: String,
        val userId: String,
        val xqid: String,
        val role: String,
        val referer: String,
    )

    /** 走 openRecentApp → xxtlogin → login2 → getKbxx，Cookie 由 CookieJar 自动保存/携带 */
    private fun openJwSession(): JwKbPage {
        val noRedirect = http.newBuilder().followRedirects(false).followSslRedirects(false).build()
        var url = "https://v1.chaoxing.com/mobile/openRecentApp?incode=${encode(SchoolConfig.CHAOXING_INCODE)}&mappId=${SchoolConfig.JW_SSO_APP_ID}"
        for (step in 0 until 8) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", WEBVIEW_UA)
                .header("X-Requested-With", "com.chaoxing.mobile")
                .get()
                .build()
            val code: Int
            val location: String?
            val body: String
            noRedirect.newCall(request).execute().use { resp ->
                code = resp.code
                location = resp.header("Location")
                body = resp.body?.string().orEmpty()
            }
            if (code in 300..399 && !location.isNullOrBlank()) {
                url = request.url.resolve(location)?.toString() ?: throw IllegalStateException("教务 SSO 跳转地址异常")
                continue
            }
            if (code !in 200..299) throw IllegalStateException("教务 SSO 失败：HTTP $code")
            if (!url.contains("/admin/api/getKbxx")) {
                throw IllegalStateException("教务 SSO 未跳转成功（学习通登录态可能已失效，请重新登录学习通后再试）")
            }
            val xnxq = hiddenValue(body, "xnxq")
            val userId = hiddenValue(body, "userId")
            val xqid = hiddenValue(body, "xqid1")
            val role = hiddenValue(body, "role").ifBlank { "xs" }
            if (xnxq.isBlank() || userId.isBlank()) {
                throw IllegalStateException("教务课表页缺少 xnxq / userId（页面结构可能已变化）")
            }
            return JwKbPage(xnxq = xnxq, userId = userId, xqid = xqid, role = role, referer = url)
        }
        throw IllegalStateException("教务 SSO 重定向次数过多")
    }

    private fun jwCall(request: Request, label: String): String {
        http.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("$label 失败：HTTP ${resp.code}")
            if (text.contains("Student Access Denied")) throw IllegalStateException("$label 失败：教务拒绝访问（Cookie 无效）")
            if (text.contains("passport2") && text.contains("登录")) throw IllegalStateException("$label 失败：学习通会话已失效，请重新登录")
            return text
        }
    }

    private fun hiddenValue(html: String, id: String): String =
        Regex("id=\"$id\"[^>]*value=\"([^\"]*)\"").find(html)?.groupValues?.get(1).orEmpty()

    private fun parseJsonObject(text: String): JsonObject? =
        runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()

    // ------------------------------------------------------------------
    // 智慧学工（xgxt.cfu.edu.cn）· 晚点名打卡 = 查寝定位打卡
    //   学习通 Cookie → passport2.chaoxing.com/api/otherdomaincookie → 302 xgxt /passport/api/302ohterdomain
    //   （下发 345978userinfo/345978UID/345978enc 等 Cookie）→ GET /pedestal/user/ermLogin 取 x-token
    //   → GET /housemaster/sg/roomCheckPunch/getStudentInfo?cqfs=1
    //   → POST /housemaster/sg/roomCheckPunch/clockIn {jsonStr: DES-ECB-hex(payload, key=QRCODENC)}
    // ------------------------------------------------------------------

    /** 晚点名（查寝定位打卡）当前状态：未到时间 / 可打卡 / 今日已打卡 */
    suspend fun fetchEveningCheck(): CampusResult<ChaoxingEveningCheck> = withContext(Dispatchers.IO) {
        try {
            val token = ensureXgxtToken()
            val body = xgxtCall("$XGXT_BASE/housemaster/sg/roomCheckPunch/getStudentInfo?cqfs=1", token)
            val check = ChaoxingParsing.parseEveningCheck(body)
                ?: return@withContext CampusResult.Failure("晚点名接口响应异常：${body.take(80)}")
            CampusResult.Success(check)
        } catch (e: Exception) {
            CampusResult.Failure(e.message?.takeIf { it.isNotBlank() } ?: "获取晚点名状态失败", e)
        }
    }

    /**
     * 提交晚点名打卡（仅本人确认后调用）。
     * 必须使用真实定位：经纬度由系统定位得到，且必须落在服务器下发的查寝范围内才会提交；
     * 不伪造坐标、不代理打卡；要求拍照/人脸识别时请到官方端完成。
     */
    suspend fun submitEveningCheck(latitude: Double, longitude: Double, address: String): CampusResult<String> =
        withContext(Dispatchers.IO) {
            try {
                val token = ensureXgxtToken()
                val body = xgxtCall("$XGXT_BASE/housemaster/sg/roomCheckPunch/getStudentInfo?cqfs=1", token)
                val check = ChaoxingParsing.parseEveningCheck(body)
                    ?: return@withContext CampusResult.Failure("晚点名接口响应异常")
                if (!check.inWindow || check.batchId.isBlank()) {
                    return@withContext CampusResult.Failure(check.message.ifBlank { "当前不在查寝时间" })
                }
                if (check.alreadyChecked) {
                    return@withContext CampusResult.Failure(check.resultText.ifBlank { "今日已完成打卡" })
                }
                if (check.photoStatus == "1" || check.photoStatus == "2") {
                    val need = if (check.photoStatus == "1") "拍照上传" else "人脸识别"
                    return@withContext CampusResult.Failure("本次查寝要求${need}，请到官方学习通/智慧学工完成")
                }
                if (check.checkMode.isNotBlank() && check.checkMode != "1") {
                    return@withContext CampusResult.Failure("本次查寝方式不是定位打卡（bqfs=${check.checkMode}），请到官方端完成")
                }
                if (check.ranges.isEmpty()) {
                    return@withContext CampusResult.Failure("查寝范围未下发或无法解析，请到官方端完成打卡")
                }
                val distances = check.ranges.map { it to haversineMeters(latitude, longitude, it.lat, it.lng) }
                val allowed = distances.any { (range, d) -> d <= range.radius }
                if (!allowed) {
                    val nearest = distances.minOf { it.second }
                    return@withContext CampusResult.Failure(String.format(Locale.US, "当前位置不在查寝范围内（距最近范围点约 %.0f 米）", nearest))
                }
                val now = ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
                val jg = eveningJg(check, now)
                    ?: return@withContext CampusResult.Failure("查寝时间已过（正常截止 ${check.normalEnd}，晚归截止 ${check.lateEnd}）")
                val deviceUid = sessionStore?.getOrCreateXgxtDeviceUid() ?: "00000000000000000000000000000000"
                val time = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                val payload = buildString {
                    append("{\"jg\":\"").append(jg).append("\",\"sj\":\"").append(time).append("\"")
                    append(",\"rq\":\"").append(escapeJson(check.date)).append("\"")
                    append(",\"pcId\":\"").append(escapeJson(check.batchId)).append("\"")
                    append(",\"ldId\":\"").append(escapeJson(check.buildingId)).append("\"")
                    append(",\"cwId\":\"").append(escapeJson(check.bedId)).append("\"")
                    append(",\"xsId\":\"").append(escapeJson(check.studentId)).append("\"")
                    append(",\"cqfs\":\"1\"")
                    append(",\"dkwz\":\"").append(escapeJson(address)).append("\"")
                    append(",\"kzJson\":{\"device_uid\":\"").append(deviceUid).append("\"}}")
                }
                val jsonStr = ChaoxingCrypto.desEncryptHex(payload, XGXT_DES_KEY)
                val reqBody = "{\"jsonStr\":\"" + jsonStr + "\"}"
                val resp = xgxtPost("$XGXT_BASE/housemaster/sg/roomCheckPunch/clockIn", token, reqBody)
                val root = parseJsonObject(resp)
                if (root?.str("success") == "true") {
                    CampusResult.Success("晚点名打卡成功")
                } else {
                    CampusResult.Failure(root?.str("message")?.takeIf { it.isNotBlank() } ?: "晚点名打卡失败：${resp.take(80)}")
                }
            } catch (e: Exception) {
                CampusResult.Failure("晚点名打卡失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /** jg 取值与 H5 一致：正常截止前=1（在寝）；晚归截止前=2（晚归）；过后=null */
    private fun eveningJg(check: ChaoxingEveningCheck, now: ZonedDateTime): String? {
        fun minutesOf(hhmm: String): Int? {
            val parts = hhmm.trim().split(":")
            val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
            return h * 60 + m
        }
        val normal = minutesOf(check.normalEnd)
        val late = minutesOf(check.lateEnd)
        val cur = now.hour * 60 + now.minute + now.second / 60.0
        return when {
            normal == null && late == null -> "1"
            normal != null && cur < normal -> "1"
            late != null && cur < late -> "2"
            else -> null
        }
    }

    private fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2)
        return 2 * r * Math.asin(Math.sqrt(a))
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    /** 用学习通登录态换智慧学工 Cookie，再取 x-token（结果缓存；失败不清空已存 Cookie） */
    private fun ensureXgxtToken(): String {
        val cached = xgxtToken
        if (cached != null && System.currentTimeMillis() - xgxtTokenAt < 5 * 60 * 1000L) return cached
        val noRedirect = http.newBuilder().followRedirects(false).followSslRedirects(false).build()
        val fid = SchoolConfig.CHAOXING_FID
        val domain = encode("https://xgxt.cfu.edu.cn/passport")
        val back = encode("https://sso.chaoxing.com/apis/login/setOk.do?speFid=$fid&fid=$fid")
        var url = "https://passport2.chaoxing.com/api/otherdomaincookie?domain=$domain&backurl=$back&fid=$fid"
        for (step in 0 until 6) {
            val req = Request.Builder().url(url)
                .header("User-Agent", WEBVIEW_UA)
                .header("X-Requested-With", "com.chaoxing.mobile")
                .get()
                .build()
            val code: Int
            val location: String?
            noRedirect.newCall(req).execute().use { resp ->
                code = resp.code
                location = resp.header("Location")
                resp.body?.string()
            }
            if (code in 300..399 && !location.isNullOrBlank()) {
                url = req.url.resolve(location)?.toString() ?: break
                continue
            }
            if (code !in 200..299) throw IllegalStateException("智慧学工单点失败：HTTP $code")
            break
        }
        val loginBody = xgxtCall("$XGXT_BASE/pedestal/user/ermLogin", null)
        val root = parseJsonObject(loginBody)
        val token = root?.obj("data")?.str("token").orEmpty()
        if (root?.str("success") != "true" || token.isBlank()) {
            val msg = root?.str("message")?.takeIf { it.isNotBlank() }
            throw IllegalStateException(if (msg != null) "智慧学工登录失败：$msg" else "智慧学工登录失败（学习通登录态可能已失效，请重新登录学习通）")
        }
        xgxtToken = token
        xgxtTokenAt = System.currentTimeMillis()
        return token
    }

    private fun xgxtCall(url: String, token: String?): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", WEBVIEW_UA)
            .header("X-Requested-With", "com.chaoxing.mobile")
            .header("Referer", "$XGXT_BASE/mobile/")
        if (!token.isNullOrBlank()) builder.header("x-token", token)
        http.newCall(builder.get().build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("智慧学工接口失败：HTTP ${resp.code}")
            return text
        }
    }

    private fun xgxtPost(url: String, token: String, jsonBody: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", WEBVIEW_UA)
            .header("X-Requested-With", "com.chaoxing.mobile")
            .header("Referer", "$XGXT_BASE/mobile/")
            .header("x-token", token)
            .header("Content-Type", "application/json; charset=UTF-8")
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("智慧学工接口失败：HTTP ${resp.code}")
            return text
        }
    }

    private suspend fun buildSignParams(
        current: ChaoxingAccount,
        request: ChaoxingSignRequest,
    ): Map<String, String> {
        val device = currentDeviceCode()
        val fid = current.fid.ifBlank { "0" }
        val name = current.name
        val uid = current.puid
        val base = linkedMapOf(
            "activeId" to request.activeId,
            "courseId" to request.courseId,
            "uid" to uid,
            "clientip" to "",
            "appType" to "15",
            "deviceCode" to device,
            "fid" to fid,
            "name" to name,
        )
        return when (request.signType) {
            ChaoxingSignType.GESTURE, ChaoxingSignType.PASSWORD -> {
                base + linkedMapOf(
                    "latitude" to "-1",
                    "longitude" to "-1",
                    "signCode" to (request.signCode ?: error("请先填写签到码")),
                ) + request.validate?.takeIf { it.isNotBlank() }?.let { mapOf("validate" to it) }.orEmpty()
            }
            ChaoxingSignType.LOCATION -> {
                val latitude = request.latitude ?: error("位置签到需要先填写经纬度")
                val longitude = request.longitude ?: error("位置签到需要先填写经纬度")
                val address = request.address.orEmpty()
                val locationResult = buildLocationResult(latitude, longitude)
                base + linkedMapOf(
                    "address" to address,
                    "latitude" to String.format("%.6f", latitude),
                    "longitude" to String.format("%.6f", longitude),
                    "ifTiJiao" to "1",
                    "vpProbability" to "-1",
                    "vpStrategy" to "",
                    "locationResult" to locationResult,
                    "currentFaceId" to "",
                    "ifCFP" to "0",
                    "faceEnc" to "",
                ) + request.validate?.takeIf { it.isNotBlank() }?.let { mapOf("validate" to it) }.orEmpty()
            }
            ChaoxingSignType.QR_CODE -> {
                val latitude = request.latitude
                val longitude = request.longitude
                base + linkedMapOf(
                    "enc" to (request.enc ?: error("缺少二维码参数")),
                    "latitude" to "-1",
                    "longitude" to "-1",
                    "vpProbability" to "-1",
                    "vpStrategy" to "",
                ) + if (latitude != null && longitude != null) {
                    mapOf("locationResult" to buildLocationResult(latitude, longitude))
                } else {
                    emptyMap()
                } + request.validate?.takeIf { it.isNotBlank() }?.let { mapOf("validate" to it) }.orEmpty()
            }
            ChaoxingSignType.NORMAL, ChaoxingSignType.UNKNOWN -> {
                base + linkedMapOf(
                    "useragent" to "",
                    "latitude" to "-1",
                    "longitude" to "-1",
                ) + request.validate?.takeIf { it.isNotBlank() }?.let { mapOf("validate" to it) }.orEmpty()
            }
        }
    }

    private fun buildLocationResult(latitude: Double, longitude: Double): String =
        """{"result":1,"latitude":$latitude,"longitude":$longitude,"mockData":{"strategy":0,"probability":-1}}"""

    private suspend fun currentDeviceCode(): String {
        deviceCode?.let { return it }
        val oaid = sessionStore?.getOrCreateOaid()
            ?: UUID.randomUUID().toString().replace("-", "")
        return ChaoxingCrypto.deviceCodeFromOaid(oaid).also { deviceCode = it }
    }

    private suspend fun persist() {
        val store = sessionStore ?: return
        val current = account ?: return
        store.save(cookieJar.encode(), current)
    }

    private fun fetchAccountBlocking(): CampusResult<ChaoxingAccount> {
        val body = execute(
            Request.Builder()
                .url(ACCOUNT_URL)
                .header("User-Agent", NATIVE_UA)
                .get()
                .build(),
        )
        val root = json.parseToJsonElement(body).jsonObject
        val info = root["msg"] as? JsonObject
            ?: return CampusResult.Failure(root.str("errorMsg") ?: "登录态无效，请重新登录")
        val uid = info.str("uid")
        val puid = info.str("puid") ?: uid
        if (uid.isNullOrBlank() || puid.isNullOrBlank()) {
            return CampusResult.Failure(info.str("errorMsg") ?: "登录态无效，请重新登录")
        }
        val fid = info.str("fid").orEmpty()
        val schoolName = info.str("schoolname") ?: ""
        val units = buildList {
            if (fid.isNotBlank()) add(ChaoxingUnit(fid = fid, name = schoolName))
            (info["unitConfigInfos"] as? JsonArray)?.forEach { unit ->
                val obj = unit as? JsonObject ?: return@forEach
                val unitFid = obj.str("fid") ?: return@forEach
                if (none { it.fid == unitFid }) {
                    add(ChaoxingUnit(fid = unitFid, name = obj.str("schoolname") ?: "未知学校"))
                }
            }
        }
        return CampusResult.Success(
            ChaoxingAccount(
                uid = uid,
                puid = puid,
                name = info.str("name") ?: "学习通用户",
                fid = fid,
                schoolName = schoolName,
                photoUrl = info.str("pic").orEmpty().replace("http://", "https://"),
                units = units,
            ),
        )
    }

    private fun describeError(body: String, fallback: String): String {
        val root = ChaoxingParsing.parseObject(body) ?: return fallback
        val msg = root.str("msg") ?: root.str("errorMsg") ?: root.str("message")
        if (!msg.isNullOrBlank()) return msg
        return if (root.str("result") == "0") "会话已失效，请重新登录" else fallback
    }

    private fun execute(request: Request): String {
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            return text
        }
    }

    companion object {
        const val NATIVE_UA =
            "Dalvik/2.1.0 (Linux; U; Android 15; TESTDEVICE Build/AQ3A.250226.002) (schild:000000000000)"

        /** 学习通 WebView / 学校 H5 页面 UA（教务 SSO 链路使用） */
        const val WEBVIEW_UA =
            "Mozilla/5.0 (Linux; Android 15; TESTDEVICE Build/AQ3A.250226.002; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/150.0.7871.181 Mobile Safari/537.36"

        private const val LOGIN_URL = "https://passport2.chaoxing.com/fanyalogin"
        private const val ACCOUNT_URL = "https://sso.chaoxing.com/apis/login/userLogin4Uname.do"
        private const val COURSES_URL =
            "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&getTchClazzType=1&mcode="
        private const val ACTIVE_LIST_URL =
            "https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist"
        private const val ACTIVE_INFO_URL =
            "https://mobilelearn.chaoxing.com/v2/apis/active/getPPTActiveInfo"
        private const val PRE_SIGN_URL = "https://mobilelearn.chaoxing.com/newsign/preSign"
        private const val SIGN_URL = "https://mobilelearn.chaoxing.com/pptSign/stuSignajax"
        private const val CHECK_SIGN_CODE_URL =
            "https://mobilelearn.chaoxing.com/widget/sign/pcStuSignController/checkSignCode"
        private const val LESSONS_URL = "https://kb.chaoxing.com/pc/curriculum/getMyLessons"
        private const val XGXT_BASE = "https://xgxt.cfu.edu.cn"
        private const val XGXT_DES_KEY = "QRCODENC"
        private const val ORIGIN = "https://mobilelearn.chaoxing.com"

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

        private fun preSignUrl(courseId: String, classId: String, activeId: String, puid: String): String =
            "$PRE_SIGN_URL?courseId=$courseId&classId=$classId&activePrimaryId=$activeId" +
                "&general=1&sys=1&ls=1&appType=15&uid=$puid&isTeacherViewOpen=0"
    }
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.primitive(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
