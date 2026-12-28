package com.campushub.service.daomeng.protocol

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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.UUID

/**
 * 到梦空间协议客户端（App 5.0.0 协议，移植自 `dream-monitor/dmclient.py` + `dmcrypto.py`）。
 *
 * 5.0.1 新信封（dream-space-login-v2）：参数带 j0/i0 签名，AES-CBC + RSA 随机密钥后 `d=base64(段0 段1)`。
 * 登录：/v2/login/phone，phone + password(明文，整包 AES 加密) + j0 + i0；其余接口带 uid/token/version。
 * 积分：/v3/user/mine_homepage 的 accountList 里 accountTypeSchoolName == "积分" 的 accountMoney。
 */
class DaomengClient(
    private val credentials: CredentialStore,
    private val http: OkHttpClient = CampusHttp.createClient("daomeng"),
    private val json: Json = CampusHttp.json,
) {
    @Volatile
    var session: DaomengSession? = null
        private set

    @Volatile
    private var uuid: String = ""

    @Volatile
    private var jpush: String = ""

    @Volatile
    private var standardUa: String = ""

    @Volatile
    private var identityLoaded = false

    suspend fun restore(): DaomengSession? {
        ensureIdentity()
        val token = credentials.get(SERVICE, KEY_TOKEN)
        val uid = credentials.get(SERVICE, KEY_UID) ?: return null
        if (token.isNullOrBlank()) return null
        val saved = DaomengSession(uid = uid, token = token, name = credentials.get(SERVICE, KEY_NAME).orEmpty())
        session = saved
        return saved
    }

    suspend fun logout() {
        session = null
        credentials.remove(SERVICE, KEY_TOKEN)
        credentials.remove(SERVICE, KEY_UID)
        credentials.remove(SERVICE, KEY_NAME)
    }

    suspend fun login(account: String, password: String): CampusResult<DaomengSession> {
        ensureIdentity()
        return try {
            val params = linkedMapOf(
                "phone" to account.trim(),
                "password" to password,
            )
            val data = post("/v2/login/phone", params, auth = false)
            if (data is CampusResult.Failure) return data
            val obj = (data as CampusResult.Success).data as? JsonObject
                ?: return CampusResult.Failure("登录响应解析失败")
            val token = obj.str("token")
            val uid = obj.str("uid")
            if (token.isNullOrBlank() || uid.isNullOrBlank()) return CampusResult.Failure("登录失败：未返回 token/uid")
            val newSession = DaomengSession(uid = uid, token = token, name = obj.str("name").orEmpty())
            session = newSession
            credentials.put(SERVICE, KEY_TOKEN, token)
            credentials.put(SERVICE, KEY_UID, uid)
            credentials.put(SERVICE, KEY_NAME, newSession.name)
            CampusResult.Success(newSession)
        } catch (e: Exception) {
            CampusResult.Failure("登录请求失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    suspend fun activities(page: Int = 1): CampusResult<List<DaomengActivity>> {
        val data = authed { post("/v2/activity/activities", mapOf("page" to page.toString())) }
        return when (data) {
            is CampusResult.Failure -> data
            is CampusResult.Success -> CampusResult.Success(parseActivityList(data.data))
        }
    }

    suspend fun mine(page: Int = 1): CampusResult<List<DaomengActivity>> {
        val data = authed {
            post("/v2/activity/mine/list", mapOf("page" to page.toString(), "keyword" to "", "type" to "1"))
        }
        return when (data) {
            is CampusResult.Failure -> data
            is CampusResult.Success -> CampusResult.Success(parseActivityList(data.data))
        }
    }

    suspend fun points(): CampusResult<DaomengPoints> {
        val data = authed { post("/v3/user/mine_homepage", mapOf("page" to "1")) }
        return when (data) {
            is CampusResult.Failure -> data
            is CampusResult.Success -> {
                val obj = data.data as? JsonObject ?: return CampusResult.Failure("积分响应解析失败")
                val accounts = obj.arr("accountList") ?: JsonArray(emptyList())
                val items = accounts.mapNotNull { it as? JsonObject }
                val picked = items.firstOrNull { it.str("accountTypeSchoolName") == "积分" }
                    ?: items.firstOrNull { it.str("accountTypeName") in listOf("积分", "学分") }
                    ?: items.firstOrNull()
                CampusResult.Success(
                    DaomengPoints(
                        text = picked?.str("accountMoney").orEmpty().ifBlank { "0" },
                        label = picked?.str("accountTypeSchoolName")?.ifBlank { null }
                            ?: picked?.str("accountTypeName")?.ifBlank { null } ?: "积分",
                        cardName = obj.str("cardName").orEmpty(),
                        schoolRank = obj.str("schoolRank").orEmpty(),
                        practiceNumber = obj.str("practiceNumber").orEmpty(),
                    ),
                )
            }
        }
    }

    /** 提交报名（仅本人点击确认后调用） */
    suspend fun submit(activityId: String, data: String = "[]", remark: String = ""): CampusResult<Unit> {
        val result = authed {
            post(
                "/v2/signup/submit",
                mapOf(
                    "activityId" to activityId,
                    "data" to data,
                    "remark" to remark,
                    "useNumber" to "0",
                    "jPushId" to jpush,
                ),
            )
        }
        return when (result) {
            is CampusResult.Failure -> result
            is CampusResult.Success -> CampusResult.Success(Unit)
        }
    }

    /** 取消报名：参数是 signUpId（详情里的字段），不是 activityId */
    suspend fun cancel(signUpId: String): CampusResult<Unit> {
        val result = authed { post("/v2/signup/cancel", mapOf("signUpId" to signUpId)) }
        return when (result) {
            is CampusResult.Failure -> result
            is CampusResult.Success -> CampusResult.Success(Unit)
        }
    }

    /** 设备指纹：首次生成 uuid / jPushId 并长期复用（到梦空间风控按设备指纹记） */
    private suspend fun ensureIdentity() {
        if (identityLoaded) return
        var savedUuid = credentials.get(SERVICE, KEY_UUID)
        var savedJpush = credentials.get(SERVICE, KEY_JPUSH)
        if (savedUuid.isNullOrBlank()) {
            savedUuid = UUID.randomUUID().toString().replace("-", "")
            credentials.put(SERVICE, KEY_UUID, savedUuid)
        }
        if (savedJpush.isNullOrBlank()) {
            savedJpush = "%012x%s".format(
                System.currentTimeMillis() and 0xFFFFFFFFFFFFL,
                UUID.randomUUID().toString().replace("-", "").take(8),
            )
            credentials.put(SERVICE, KEY_JPUSH, savedJpush)
        }
        uuid = savedUuid
        jpush = savedJpush
        val now = System.currentTimeMillis()
        standardUa = buildString {
            append("{\"channelName\":\"yingyongbao\",\"countryCode\":\"CN\",")
            append("\"createTime\":").append(now - 86_400_000L).append(",")
            append("\"device\":\"V2301A\",\"hardware\":\"qcom/sm8475\",")
            append("\"jPushId\":\"").append(jpush).append("\",")
            append("\"modifyTime\":").append(now - 3_600_000L).append(",")
            append("\"operator\":\"wifi\",\"screenResolution\":\"1260-2800\",")
            append("\"startTime\":").append(now - 600_000L).append(",")
            append("\"sysVersion\":\"Android 15 35\",\"system\":\"android\",")
            append("\"uuid\":\"").append(uuid).append("\",")
            append("\"version\":\"").append(VERSION).append("\"}")
        }
        identityLoaded = true
    }

    private suspend fun <T> authed(block: suspend () -> CampusResult<T>): CampusResult<T> {
        if (session == null) restore()
        if (session == null) return CampusResult.Failure("请先登录到梦空间")
        return try {
            block()
        } catch (e: Exception) {
            CampusResult.Failure(e.message ?: e::class.java.simpleName, e)
        }
    }

    private suspend fun post(
        path: String,
        extra: Map<String, String>,
        auth: Boolean = true,
    ): CampusResult<JsonElement?> = withContext(Dispatchers.IO) {
        ensureIdentity()
        try {
            val params = linkedMapOf<String, String>()
            val current = session
            if (auth && current != null) {
                params["uid"] = current.uid
                params["token"] = current.token
                params["version"] = VERSION
            } else if (!auth) {
                params.putAll(extra)
            }
            if (auth) params.putAll(extra)
            val body = DaomengCrypto.makeD(DaomengCrypto.withSign(params))
            val form = FormBody.Builder().add("d", body).build()
            val request = Request.Builder()
                .url(HOST + path)
                .header("standardUA", standardUa)
                .header("user-agent", "okhttp/3.11.0")
                .post(form)
                .build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext CampusResult.Failure("请求失败（HTTP ${response.code}）")
                }
                val root = try {
                    json.parseToJsonElement(text).jsonObject
                } catch (_: Exception) {
                    return@withContext CampusResult.Failure("响应格式异常：${text.take(80)}")
                }
                val code = root.str("code").orEmpty()
                if (code == "100") {
                    return@withContext CampusResult.Success(root["data"])
                }
                val msg = root.obj("actionSheet")?.str("content")
                    ?: root.str("msg")
                    ?: ""
                val friendly = when (code) {
                    "10005", "10004", "10007" -> "登录已失效，请重新登录"
                    "11001" -> "请求签名校验失败（$code）"
                    "11002" -> "参数错误（11002）${if (msg.isNotBlank()) "：$msg" else ""}"
                    "2000011" -> "已经报名过了"
                    "-2000" -> "设备指纹或业务校验失败（-2000）${if (msg.isNotBlank()) "：$msg" else ""}"
                    else -> msg.ifBlank { "请求失败（$code）" }
                }
                CampusResult.Failure(friendly)
            }
        } catch (e: Exception) {
            CampusResult.Failure("网络请求失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    private fun parseActivityList(data: JsonElement?): List<DaomengActivity> {
        val array: JsonArray = when (data) {
            is JsonArray -> data
            is JsonObject -> data.arr("list") ?: data.arr("activityList") ?: data.arr("records") ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val aid = obj.str("aid") ?: obj.str("id") ?: obj.str("activityId") ?: return@mapNotNull null
            val canJoin = obj.bool("canJoin") ?: (obj.str("ableJoinFlag") == "1" || obj.str("canJoin") == "1")
            DaomengActivity(
                aid = aid,
                name = obj.str("name") ?: obj.str("activityName") ?: "未命名活动",
                statusText = obj.str("statusText").orEmpty(),
                credit = obj.str("credit") ?: obj.str("creditText").orEmpty(),
                score = obj.str("score") ?: obj.str("scoreText").orEmpty(),
                organizer = obj.str("organizerName") ?: obj.str("organizer") ?: obj.str("orgName").orEmpty(),
                startTime = obj.str("startTime") ?: obj.str("actStartTime").orEmpty(),
                endTime = obj.str("endTime") ?: obj.str("actEndTime").orEmpty(),
                canJoin = canJoin,
            )
        }
    }

    companion object {
        private const val HOST = "https://appdmkj.5idream.net"
        private const val VERSION = "5.0.1"
        private const val SERVICE = "daomeng"
        private const val KEY_TOKEN = "token"
        private const val KEY_UID = "uid"
        private const val KEY_NAME = "name"
        private const val KEY_UUID = "uuid"
        private const val KEY_JPUSH = "jpush"
    }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
