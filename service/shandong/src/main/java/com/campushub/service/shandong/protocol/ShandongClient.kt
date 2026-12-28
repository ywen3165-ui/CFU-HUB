package com.campushub.service.shandong.protocol

import com.campushub.core.common.CampusResult
import com.campushub.core.data.CredentialStore
import com.campushub.core.network.CampusHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 闪动校园 8.8.x 只读协议客户端（对照官方 App 8.8.8 抓包与 Zolohacker/EasyRun 8.8.1 实现）。
 *
 * - 所有接口 POST https://api.huachenjie.com/run-front/<path>，JSON 体含公共参数，请求头带 `sign`、`Authorization`、`satoken`
 * - 登录前需要 AJ 滑块（blockPuzzle）：先 captcha/get 出题 → 人肉拖动后 captcha/check 校验拿 pointJson
 * - 短信登录：auth/loginCheck（取 phone 密文）→ account/getAuthCode（phone=密文 + sendType=1 + captchaPoint 换 ticket）
 *   → account/login_v3（phone=密文 + authCode + ticket）
 * - 密码登录：auth/loginCheck → auth/loginPassword（password 用字段密钥加密，带 captchaPoint）
 * - 只实现查询接口：用户信息、校园围栏、跑步统计、阳光跑/自由跑记录；不含轨迹模拟/代跑/上传打卡
 */
class ShandongClient(
    private val credentials: CredentialStore,
    private val http: OkHttpClient = CampusHttp.createClient("shandong"),
    private val json: Json = CampusHttp.json,
) {
    @Volatile
    var session: ShandongSession? = null
        private set

    suspend fun restore(): ShandongSession? {
        val token = credentials.get(SERVICE, KEY_TOKEN) ?: return null
        val saved = ShandongSession(
            token = token,
            satoken = credentials.get(SERVICE, KEY_SATOKEN).orEmpty(),
            userId = credentials.get(SERVICE, KEY_USER_ID).orEmpty(),
            schoolCode = credentials.get(SERVICE, KEY_SCHOOL).orEmpty(),
            userName = readable(credentials.get(SERVICE, KEY_NAME).orEmpty()),
            phone = credentials.get(SERVICE, KEY_PHONE).orEmpty(),
        )
        session = saved
        return saved
    }

    suspend fun logout() {
        session = null
        credentials.clear(SERVICE)
    }

    private suspend fun deviceId(): String {
        credentials.get(SERVICE, KEY_DEVICE)?.takeIf { it.length == 16 }?.let { return it }
        val bytes = ByteArray(8).also { SecureRandom().nextBytes(it) }
        val generated = bytes.joinToString("") { "%02x".format(it) }
        credentials.put(SERVICE, KEY_DEVICE, generated)
        return generated
    }

    /** 获取 AJ 滑块验证题目（背景图 + 拼图块） */
    suspend fun fetchCaptcha(): CampusResult<ShandongCaptcha> = withContext(Dispatchers.IO) {
        try {
            val body = """{"captchaType":"blockPuzzle"}"""
            val request = Request.Builder()
                .url("$BASE/run-front/captcha/get")
                .headers(captchaHeaders())
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
            val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
            val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                ?: return@withContext CampusResult.Failure("滑块接口响应异常：${raw.take(100)}")
            val code = root["code"]?.jsonPrimitive?.contentOrNull
            val data = root["data"] as? JsonObject
            if (code != "0" || data == null) {
                return@withContext CampusResult.Failure(root["message"]?.jsonPrimitive?.contentOrNull ?: "获取滑块失败")
            }
            val token = data.str("token")
            val bg = data.str("originalImageUrl")
            val piece = data.str("jigsawImageUrl")
            if (token == null || bg == null || piece == null) {
                return@withContext CampusResult.Failure("滑块题目字段不完整")
            }
            CampusResult.Success(ShandongCaptcha(token = token, bgUrl = bg, pieceUrl = piece))
        } catch (e: Exception) {
            CampusResult.Failure("获取滑块失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /**
     * 校验滑块位置；成功返回可复用为 captchaPoint 的 pointJson。
     * [pieceLeft] 为拼图块左边缘在 310px 原图中的像素 x；
     * 8.8.8 的 pointJson = AES-128-ECB（固定密钥 Ukp3hmSe7BmMcgbE，AES-128-ECB）加密 {"x": pieceLeft+10, "y": 15}。
     */
    suspend fun verifyCaptcha(token: String, pieceLeft: Double): CampusResult<String> =
        withContext(Dispatchers.IO) {
            try {
                val pointJson = ShandongCrypto.checkPointJson(pieceLeft)
                val body = buildJsonObject {
                    put("captchaType", "blockPuzzle")
                    put("pointJson", pointJson)
                    put("token", token)
                }.toString()
                val request = Request.Builder()
                    .url("$BASE/run-front/captcha/check")
                    .headers(captchaHeaders())
                    .post(body.toRequestBody(JSON_MEDIA))
                    .build()
                val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
                val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                    ?: return@withContext CampusResult.Failure("滑块校验响应异常：${raw.take(80)}")
                val data = root["data"] as? JsonObject
                val result = data?.str("result") ?: root.str("result")
                if (result == "true") {
                    CampusResult.Success(pointJson)
                } else {
                    val code = root.str("code")
                    val msg = root.str("message")?.takeIf { it.isNotBlank() && it != "成功" && code != "0" }
                        ?: data?.str("message")?.takeIf { it.isNotBlank() }
                        ?: "滑块验证未通过，请微调拼图位置后重试"
                    CampusResult.Failure(msg)
                }
            } catch (e: Exception) {
                CampusResult.Failure("滑块校验失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /** 发短信验证码：auth/loginCheck 取 phone 密文 → account/getAuthCode（phone 密文 + sendType=1 + captchaPoint → ticket） */
    suspend fun sendSmsCode(phone: String, pointJson: String): CampusResult<String> = withContext(Dispatchers.IO) {
        try {
            val encryptedPhone = encryptedPhone(phone).getOrElse {
                return@withContext CampusResult.Failure(it.message ?: "loginCheck 失败")
            }
            val outcome = post(
                path = "account/getAuthCode",
                extraHeaders = formHeaders("account/getAuthCode", encrypted = true),
            ) {
                put("phone", encryptedPhone)
                put("sendType", "1")
                put("captchaPoint", pointJson)
            }
            if (outcome.code != "0") {
                return@withContext CampusResult.Failure(outcome.message ?: "发送验证码失败（code=${outcome.code}）")
            }
            val ticket = (outcome.data as? JsonObject)?.str("ticket")
                ?: return@withContext CampusResult.Failure("验证码接口未返回 ticket")
            CampusResult.Success(ticket)
        } catch (e: Exception) {
            CampusResult.Failure("发送验证码失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /** 短信验证码登录：account/login_v3（phone 密文 + authCode + ticket） */
    suspend fun loginBySms(phone: String, code: String, ticket: String): CampusResult<ShandongSession> =
        withContext(Dispatchers.IO) {
            try {
                val encryptedPhone = encryptedPhone(phone).getOrElse {
                    return@withContext CampusResult.Failure(it.message ?: "loginCheck 失败")
                }
                val outcome = post(
                    path = "account/login_v3",
                    extraHeaders = formHeaders("account/login_v3", encrypted = true),
                ) {
                    put("phone", encryptedPhone)
                    put("authCode", code.trim())
                    put("ticket", ticket)
                }
                finishLogin(outcome, phone.trim())
            } catch (e: Exception) {
                CampusResult.Failure("登录失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    /** 密码登录：auth/loginPassword */
    suspend fun login(phone: String, password: String, pointJson: String): CampusResult<ShandongSession> =
        withContext(Dispatchers.IO) {
            try {
                val outcome = post(
                    path = "auth/loginPassword",
                    extraHeaders = formHeaders("auth/loginPassword", encrypted = true),
                ) {
                    put("loginName", phone.trim())
                    put("password", ShandongCrypto.encryptField(password))
                    put("captchaPoint", pointJson)
                }
                if (outcome.code == "10101") {
                    return@withContext CampusResult.Failure("该账号需要短信验证，请改用“短信验证码登录”")
                }
                finishLogin(outcome, phone.trim())
            } catch (e: Exception) {
                CampusResult.Failure("登录失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }

    private suspend fun finishLogin(outcome: PostOutcome, phone: String): CampusResult<ShandongSession> {
        if (outcome.code != "0") {
            return CampusResult.Failure(outcome.message ?: "登录失败（code=${outcome.code}）")
        }
        val obj = outcome.data as? JsonObject
        val token = obj?.str("token").orEmpty()
        val satoken = obj?.str("satoken").orEmpty()
        if (token.isBlank()) return CampusResult.Failure("登录响应缺少 token")
        val saved = ShandongSession(
            token = token,
            satoken = satoken,
            userId = obj?.str("userId").orEmpty(),
            schoolCode = obj?.str("schoolCode").orEmpty(),
            userName = readable(obj?.str("userName").orEmpty()),
            phone = phone,
        )
        session = saved
        persist(saved)
        // 补全姓名/学校编码（失败不影响登录）
        runCatching { enrichSession(saved) }
        return CampusResult.Success(session ?: saved)
    }

    private suspend fun enrichSession(saved: ShandongSession) {
        val outcome = post(path = "account/queryCommonUserInfo", extraHeaders = formHeaders("account/queryCommonUserInfo", encrypted = false)) { }
        if (outcome.code != "0") return
        val flat = mutableMapOf<String, String>()
        // 宽松收集首层键值（敏感字段解密后再用）
        fun collect(el: JsonElement?, depth: Int) {
            if (depth > 3) return
            when (el) {
                is JsonObject -> el.forEach { (k, v) ->
                    if (v is JsonPrimitive) flat[k.lowercase()] = readable(v.contentOrNull.orEmpty()) else collect(v, depth + 1)
                }
                is JsonArray -> el.forEach { collect(it, depth + 1) }
                else -> Unit
            }
        }
        collect(outcome.data, 0)
        val name = listOf("username", "nickname", "realname", "name").firstNotNullOfOrNull { flat[it]?.takeIf { v -> v.isNotBlank() } }
        val school = listOf("schoolcode", "schoolid", "school_code").firstNotNullOfOrNull { flat[it]?.takeIf { v -> v.isNotBlank() } }
        val updated = saved.copy(
            userName = name ?: saved.userName,
            schoolCode = school ?: saved.schoolCode,
        )
        session = updated
        persist(updated)
    }

    private suspend fun persist(s: ShandongSession) {
        credentials.put(SERVICE, KEY_TOKEN, s.token)
        credentials.put(SERVICE, KEY_SATOKEN, s.satoken)
        credentials.put(SERVICE, KEY_USER_ID, s.userId)
        credentials.put(SERVICE, KEY_SCHOOL, s.schoolCode)
        credentials.put(SERVICE, KEY_NAME, s.userName)
        credentials.put(SERVICE, KEY_PHONE, s.phone)
    }

    /**
     * auth/loginCheck 返回的 phone 密文字符串原样透传。
     * 实测 8.8.8：account/getAuthCode 与 account/login_v3 的 `phone` 字段必须传这个密文，
     * 传明文手机号会被判为“手机号不能为空”。
     */
    private suspend fun encryptedPhone(phone: String): Result<String> {
        val outcome = post(
            path = "auth/loginCheck",
            extraHeaders = formHeaders("auth/loginCheck", encrypted = true),
        ) { put("loginName", phone.trim()) }
        if (outcome.code != "0") return Result.failure(IllegalStateException(outcome.message ?: "账号校验失败（code=${outcome.code}）"))
        val rawPhone = (outcome.data as? JsonObject)?.str("phone").orEmpty()
        return Result.success(rawPhone.ifBlank { phone.trim() })
    }

    /** 个人信息（敏感字段为 AES 密文，展示前用字段密钥解密） */
    suspend fun userInfo(): CampusResult<ShandongRows> = authed {
        val outcome = post(
            "account/queryCommonUserInfo",
            extraHeaders = formHeaders("account/queryCommonUserInfo", encrypted = false),
        ) { }
        if (outcome.code != "0") return@authed failure(outcome)
        val o = outcome.data as? JsonObject ?: return@authed CampusResult.Success(ShandongRows(emptyList()))
        val rows = buildList {
            val nick = readable(o.str("nickName").orEmpty()).ifBlank { readable(o.str("userName").orEmpty()) }
            add("姓名" to nick.ifBlank { "—" })
            add("手机号" to readable(o.str("phone").orEmpty()).ifBlank { "—" })
            add("性别" to when (o.str("sex")) { "1" -> "男"; "2" -> "女"; else -> "—" })
            add("学校" to readable(o.str("schoolName").orEmpty()).ifBlank { o.str("shortName").orEmpty().ifBlank { "—" } })
            add("学号" to readable(o.str("studentNumber").orEmpty()).ifBlank { "—" })
            add("校友ID" to o.str("alumniId").orEmpty().ifBlank { "—" })
            add("用户ID" to o.str("userId").orEmpty().ifBlank { "—" })
        }
        CampusResult.Success(ShandongRows(rows))
    }

    /** 跑步统计（sportType=2 阳光跑, timeType=3；里程/时长/消耗接口未标注单位，原样展示） */
    suspend fun runSummary(): CampusResult<ShandongRows> = authed {
        val outcome = post(
            "run/queryRunRecordCount",
            extraHeaders = formHeaders("run/queryRunRecordCount", encrypted = false),
        ) {
            put("sportType", "2")
            put("timeType", "3")
        }
        if (outcome.code != "0") return@authed failure(outcome)
        val o = outcome.data as? JsonObject ?: return@authed CampusResult.Success(ShandongRows(emptyList()))
        val rows = buildList {
            add("打卡天数" to (o.str("checkDays") ?: "—"))
            add("里程（接口原值）" to (o.str("totalDistance") ?: "—"))
            add("时长（接口原值）" to (o.str("totalDuration") ?: "—"))
            add("消耗（接口原值）" to (o.str("totalCalorie") ?: "—"))
            add("最佳配速" to paceText(o.str("bestPace")?.toDoubleOrNull()))
        }
        CampusResult.Success(ShandongRows(rows))
    }

    /** 阳光跑记录（第一页 20 条） */
    suspend fun sunRunRecords(page: Int = 1): CampusResult<List<ShandongRunRecord>> = authed {
        val outcome = post(
            "run/pageSunRunRecord",
            extraHeaders = formHeaders("run/pageSunRunRecord", encrypted = false),
        ) {
            put("pageNum", page.toString())
            put("pageSize", "20")
            put("semesterCode", "")
            put("runPlanCode", "")
        }
        if (outcome.code != "0") return@authed failure(outcome)
        CampusResult.Success(parseRecords((outcome.data as? JsonObject)?.get("list")))
    }

    /** 自由跑记录（客户端保留方法，UI 暂未接入） */
    suspend fun freeRunRecords(page: Int = 1): CampusResult<List<ShandongRunRecord>> = authed {
        val outcome = post(
            "run/pageFreeRunRecordList",
            extraHeaders = formHeaders("run/pageFreeRunRecordList", encrypted = false),
        ) {
            put("pageNum", page.toString())
            put("pageSize", "20")
            put("timeType", 3)
        }
        if (outcome.code != "0") return@authed failure(outcome)
        CampusResult.Success(parseRecords((outcome.data as? JsonObject)?.get("list")))
    }

    /** 校园围栏（含开放状态、打卡点要求、开放时间） */
    suspend fun fences(): CampusResult<List<ShandongFence>> = authed { current ->
        val code = current.schoolCode.ifBlank { return@authed CampusResult.Failure("登录信息缺少学校编码，请重新登录") }
        val outcome = post(
            "school/querySchoolFences",
            extraHeaders = formHeaders("school/querySchoolFences", encrypted = false),
        ) {
            put("schoolCode", code)
        }
        if (outcome.code != "0") return@authed failure(outcome)
        val arr = outcome.data as? JsonArray ?: return@authed CampusResult.Success(emptyList())
        val items = arr.mapNotNull { it as? JsonObject }.map { o ->
            val pts = (o["fenceList"] as? JsonArray)?.size ?: 0
            val required = o.str("requiredPointCounts") ?: "—"
            val optional = o.str("optionalPointCounts") ?: "—"
            val goal = o.str("totalGoalCounts") ?: "—"
            ShandongFence(
                name = o.str("fenceName").orEmpty().ifBlank { "未命名围栏" },
                campus = o.str("subSchoolName").orEmpty().ifBlank { "—" },
                open = o.str("openStatus") == "true",
                requirement = "必打 $required 点 · 选打 $optional 点 · 目标 $goal 点" + if (pts > 0) " · 围栏 $pts 个顶点" else "",
                center = "${o.str("lat").orEmpty()}, ${o.str("lng").orEmpty()}",
                hours = hoursText(o),
            )
        }
        CampusResult.Success(items)
    }

    // ---------------------------------------------------------------------

    private suspend fun <T> authed(block: suspend (ShandongSession) -> CampusResult<T>): CampusResult<T> {
        val current = session ?: return CampusResult.Failure("请先登录闪动校园")
        // 网络请求必须在 IO 线程执行（post 为同步 OkHttp 调用）
        return withContext(Dispatchers.IO) {
            try {
                block(current)
            } catch (e: Exception) {
                CampusResult.Failure("请求失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }
    }

    private data class PostOutcome(val code: String?, val data: JsonElement?, val message: String?)

    private suspend fun post(
        path: String,
        extraHeaders: Map<String, String> = emptyMap(),
        build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ): PostOutcome {
        val clean = path.trimStart('/').removePrefix("run-front/")
        val payload = commonParams {
            build()
        }
        val bodyText = payload.toString()
        val sign = ShandongCrypto.sign(bodyText)
        val builder = Request.Builder()
            .url("$BASE/run-front/$clean")
            .header("User-Agent", UA)
            .header("Content-Type", "application/json; charset=utf-8")
            .header("sign", sign)
        session?.let { current ->
            if (current.token.isNotBlank()) builder.header("Authorization", current.token)
            if (current.satoken.isNotBlank()) builder.header("satoken", current.satoken)
        }
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        builder.post(bodyText.toRequestBody(JSON_MEDIA))
        val raw = http.newCall(builder.build()).execute().use { it.body?.string().orEmpty() }
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: throw IllegalStateException("响应非 JSON：${raw.take(100)}")
        return PostOutcome(
            code = root["code"]?.jsonPrimitive?.contentOrNull,
            data = root["data"],
            message = root["message"]?.jsonPrimitive?.contentOrNull,
        )
    }

    private fun formHeaders(path: String, encrypted: Boolean): Map<String, String> {
        val parts = path.split("/")
        return mapOf(
            "app" to "run-front",
            "api" to parts.getOrElse(0) { "" },
            "v" to parts.getOrElse(1) { "" },
            "pv" to "2",
            "e" to if (encrypted) "1" else "0",
            "k" to "",
        )
    }

    private suspend fun commonParams(extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject {
        val dev = deviceId()
        return buildJsonObject {
            put("appVersion", ShandongCrypto.APP_VERSION)
            put("buildVersion", ShandongCrypto.BUILD_VERSION)
            put("appCode", ShandongCrypto.APP_CODE)
            put("deviceId", dev)
            put("platform", "2")
            put("modelName", MODEL)
            put("systemVersion", "15")
            put("channel", "other")
            put("timestamp", System.currentTimeMillis().toString())
            extra()
        }
    }

    private fun failure(outcome: PostOutcome): CampusResult.Failure {
        val msg = when (outcome.code) {
            "401", "1516" -> "登录已失效，请重新登录"
            else -> outcome.message?.takeIf { it.isNotBlank() && it != "成功" } ?: "请求失败（code=${outcome.code}）"
        }
        return CampusResult.Failure(msg)
    }

    /** 敏感字段（姓名/学校/学号/手机号）是 AES 字段密钥密文，能解密则展示明文 */
    private fun readable(value: String): String {
        val v = value.trim()
        if (v.length < 16 || v.length % 4 != 0) return value
        if (!v.all { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' }) return value
        val plain = ShandongCrypto.decryptField(v)
        if (plain == v || plain.isBlank()) return value
        if (plain.any { it.code < 32 || it == '\uFFFD' }) return value
        return plain
    }

    private fun parseRecords(element: JsonElement?): List<ShandongRunRecord> {
        val list = element as? JsonArray ?: return emptyList()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).apply {
            timeZone = TimeZone.getTimeZone("Asia/Shanghai")
        }
        return list.mapNotNull { it as? JsonObject }.map { o ->
            val status = o.str("status")
            val valid = status == "1"
            ShandongRunRecord(
                time = o.str("startTime")?.toLongOrNull()?.let { fmt.format(Date(it)) } ?: "—",
                distance = distanceText(o.str("distance") ?: o.str("validDistance")),
                duration = durationText(o.str("duration")),
                pace = paceText(o.str("pace")?.toDoubleOrNull()),
                steps = o.str("totalStep")?.let { "$it 步" } ?: "—",
                status = when (status) {
                    "1" -> "有效"
                    "0" -> "无效"
                    else -> status ?: "—"
                },
                valid = valid,
            )
        }
    }

    private fun distanceText(raw: String?): String {
        val m = raw?.toDoubleOrNull() ?: return "—"
        return if (m >= 1000) String.format(Locale.US, "%.2f 公里", m / 1000.0) else "${m.toInt()} 米"
    }

    private fun durationText(raw: String?): String {
        val s = raw?.toLongOrNull() ?: return "—"
        val m = s / 60
        val r = s % 60
        return if (m > 0) "$m 分 ${r} 秒" else "$r 秒"
    }

    private fun paceText(raw: Double?): String {
        if (raw == null || raw <= 0) return "—"
        val sec = Math.round(raw)
        return String.format(Locale.US, "%d'%02d\"", sec / 60, sec % 60)
    }

    private fun hoursText(o: JsonObject): String {
        val arr = (o["newOpenTimes"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        if (arr.isNotEmpty()) {
            val map = arr.associate { item ->
                val days = (item["openTimes"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty().joinToString("、")
                item.str("weekTime").orEmpty() to days
            }
            val distinct = map.values.distinct()
            return if (distinct.size == 1) "${map.keys.first()}至${map.keys.last()} ${distinct.first()}" else map.entries.joinToString("；") { "${it.key} ${it.value}" }
        }
        val legacy = (o["openTimes"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        return legacy.joinToString("；").ifBlank { "—" }
    }

    private fun captchaHeaders(): Headers = Headers.Builder()
        .add("Content-Type", "application/json")
        .add("Origin", "https://mh5.huachenjie.com")
        .add("Referer", "https://mh5.huachenjie.com/")
        .add("X-Requested-With", "com.huachenjie.shandong_school")
        .add("User-Agent", "Mozilla/5.0 (Linux; Android 15; TESTDEVICE Build/AQ3A.250226.002; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/150.0.7871.181 Mobile Safari/537.36 shandong/${ShandongCrypto.APP_VERSION}")
        .build()

    private fun JsonObject.str(key: String): String? = when (val v = this[key]) {
        is JsonPrimitive -> v.contentOrNull
        else -> null
    }

    companion object {
        private const val SERVICE = "shandong"
        private const val KEY_TOKEN = "token"
        private const val KEY_SATOKEN = "satoken"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_SCHOOL = "school_code"
        private const val KEY_NAME = "user_name"
        private const val KEY_PHONE = "phone"
        private const val KEY_DEVICE = "device_id"

        private const val BASE = "https://api.huachenjie.com"
        private const val MODEL = "Xiaomi|TESTDEVICE"
        private const val UA = "ShanDong/8.8.8 (Redmi;Android 15)"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
