package com.campushub.service.quzhi.protocol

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
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 趣智校园协议客户端（M2）。
 *
 * 协议来自公开文档 `yehu-imei/linyu` 的 `API-qzxy.md`（MIT）与社区实现：
 * - 认证：loginCode 会话 + 每个请求都带完整认证参数（GET query / POST form）
 * - 密码：MD5 后 10 位大写；短信签名：MD5(前3位+后4位+"klcx")
 * - 联网水表（热水器）与联网吹风机（modeOrder + 套餐）共用 downRateResult / closeOrder / consume 查询
 * - 金额坑：`consumeOrder/result/query` 的 consumeMoney 单位是厘（÷1000），账单列表是元
 */
class QzxyClient(
    private val credentials: CredentialStore,
    private val http: OkHttpClient = CampusHttp.createClient("quzhi"),
    private val json: Json = CampusHttp.json,
) {
    @Volatile
    var session: QzxySession? = null
        private set

    suspend fun restore(): QzxySession? {
        val loginCode = credentials.get(SERVICE, KEY_LOGIN_CODE) ?: return null
        val saved = QzxySession(
            loginCode = loginCode,
            userId = credentials.get(SERVICE, KEY_USER_ID).orEmpty(),
            accountId = credentials.get(SERVICE, KEY_ACCOUNT_ID).orEmpty(),
            projectId = credentials.get(SERVICE, KEY_PROJECT_ID).orEmpty(),
            telephone = credentials.get(SERVICE, KEY_TELEPHONE).orEmpty(),
            name = credentials.get(SERVICE, KEY_NAME).orEmpty(),
        )
        session = saved
        return saved
    }

    suspend fun logout() {
        session = null
        credentials.clear(SERVICE)
    }

    suspend fun login(telephone: String, password: String): CampusResult<QzxySession> {
        val phone = telephone.trim()
        val form = FormBody.Builder()
            .add("telephone", phone)
            .add("password", QzxyCrypto.encryptPassword(password))
            .add("phoneSystem", QzxyCrypto.PHONE_SYSTEM)
            .add("type", "0")
            .add("version", QzxyCrypto.VERSION)
            .build()
        val raw = postRaw("/user/login", form)
        return when (raw) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> parseLogin(raw.body)
        }
    }

    suspend fun sendSmsCode(telephone: String): CampusResult<Unit> {
        val phone = telephone.trim()
        if (phone.length < 7) return CampusResult.Failure("请输入 11 位手机号")
        val result = getRaw(
            "/user/verification/code/get",
            mapOf(
                "telephone" to phone,
                "typeId" to "3",
                "platform" to "1",
                "secret" to QzxyCrypto.smsSecret(phone),
            ),
            auth = null,
        )
        return when (result) {
            is RawResult.Error -> CampusResult.Failure(result.message)
            is RawResult.Body -> when (val env = parseEnvelope(result.body)) {
                is Envelope.Ok -> CampusResult.Success(Unit)
                is Envelope.Err -> CampusResult.Failure(env.message.ifBlank { "验证码发送失败" })
            }
        }
    }

    suspend fun loginBySms(telephone: String, code: String): CampusResult<QzxySession> {
        val form = FormBody.Builder()
            .add("telephone", telephone.trim())
            .add("smsCode", code.trim())
            .add("type", "5")
            .add("phoneSystem", QzxyCrypto.PHONE_SYSTEM)
            .add("version", QzxyCrypto.VERSION)
            .build()
        val raw = postRaw("/user/registerAndLogin", form)
        return when (raw) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> parseLogin(raw.body)
        }
    }

    suspend fun wallet(): CampusResult<QzxyWallet> = authed { session ->
        when (val r = getData("/account/wallet", emptyMap(), session)) {
            is CampusResult.Failure -> r
            is CampusResult.Success -> {
                val obj = r.data as? JsonObject
                if (obj == null) CampusResult.Failure("余额响应解析失败") else CampusResult.Success(
                    QzxyWallet(
                        money = obj.str("money") ?: "0.00",
                        realMoney = obj.str("accountRealMoney") ?: "0",
                        givenMoney = obj.str("accountGivenMoney") ?: "0",
                    ),
                )
            }
        }
    }

    suspend fun deviceByMac(mac: String): CampusResult<QzxyDeviceInfo> = authed { session ->
        when (val r = getData("/device/info/mac", mapOf("macAddress" to mac.trim().uppercase()), session)) {
            is CampusResult.Failure -> r
            is CampusResult.Success -> {
                val obj = r.data as? JsonObject
                if (obj == null) {
                    CampusResult.Failure("设备查询失败：返回为空")
                } else {
                    val info = parseDevice(obj)
                    saveLastDevice(info)
                    CampusResult.Success(info)
                }
            }
        }
    }

    suspend fun startShower(snCode: String): CampusResult<Unit> = authed { session ->
        postAction(
            "/order/tcpDevice/downRate/rateOrder",
            mapOf("xfModel" to "0", "snCode" to snCode.trim()),
            session,
        )
    }

    suspend fun startDryer(snCode: String, modeId: String): CampusResult<Unit> = authed { session ->
        postAction(
            "/order/tcpDevice/downRate/modeOrder",
            mapOf("xfModel" to modeId, "snCode" to snCode.trim()),
            session,
        )
    }

    /**
     * 确认开阀/启动结果；`errorCode=1`（网络通讯慢）不是失败，返回 Success(null) 供调用方短轮询。
     */
    suspend fun confirmOpen(snCode: String): CampusResult<QzxyOpenResult?> = authed { session ->
        val raw = postRaw("/order/tcpDevice/query/downRateResult", formOf(mapOf("snCode" to snCode.trim()), session))
        when (raw) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> when (val env = parseEnvelope(raw.body)) {
                is Envelope.Ok -> {
                    val obj = env.data as? JsonObject
                    if (obj == null) {
                        CampusResult.Failure("开阀结果解析失败")
                    } else {
                        CampusResult.Success(
                            QzxyOpenResult(
                                orderNo = obj.str("orderNo")?.takeIf { it.isNotBlank() },
                                state = obj.int("state"),
                                result = obj.int("result"),
                                preDeductMoney = obj.dbl("preDeductMoney") ?: 0.0,
                                consumeDate = obj.str("consumeDate").orEmpty(),
                                autoDisConTime = obj.str("autoDisConTime")?.toIntOrNull(),
                            ),
                        )
                    }
                }
                is Envelope.Err -> if (env.code == 1) {
                    CampusResult.Success(null)
                } else {
                    CampusResult.Failure(env.describe())
                }
            }
        }
    }

    suspend fun closeOrder(snCode: String, orderNo: String): CampusResult<Unit> = authed { session ->
        val raw = postRaw(
            "/order/tcpDevice/closeOrder",
            formOf(mapOf("snCode" to snCode.trim(), "orderNo" to orderNo), session),
        )
        when (raw) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> when (val env = parseEnvelope(raw.body)) {
                is Envelope.Ok -> CampusResult.Success(Unit)
                is Envelope.Err -> {
                    val msg = env.describe()
                    // 307 / “已在” 视作已受理，交给状态复核
                    if (env.code == 307 || msg.contains("已在")) CampusResult.Success(Unit) else CampusResult.Failure(msg)
                }
            }
        }
    }

    suspend fun queryUsing(snCode: String): CampusResult<QzxyActiveOrder> = authed { session ->
        val raw = postRaw("/order/tcpDevice/query/rateOrder/using", formOf(mapOf("xfModel" to "0", "snCode" to snCode.trim()), session))
        when (raw) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> {
                val root = parseObject(raw.body) ?: return@authed CampusResult.Failure("响应格式异常")
                val data = root["data"] as? JsonObject
                val code = root.str("errorCode")?.toIntOrNull() ?: 0
                val success = root.bool("success") == true
                if (data == null) {
                    if (code == 0 || code == 307) {
                        CampusResult.Success(QzxyActiveOrder(orderNo = null, state = 0, snCode = snCode, isOwner = false, errorCode = code))
                    } else {
                        CampusResult.Failure(root.str("errorMessage")?.ifBlank { "查询进行中订单失败（$code）" } ?: "查询进行中订单失败（$code）")
                    }
                } else {
                    CampusResult.Success(
                        QzxyActiveOrder(
                            orderNo = data.str("orderNo")?.takeIf { it.isNotBlank() },
                            state = data.int("state"),
                            snCode = data.str("snCode")?.takeIf { it.isNotBlank() } ?: snCode,
                            isOwner = data.bool("isOwner") == true,
                            errorCode = code,
                        ),
                    )
                }
            }
        }
    }

    suspend fun consumeResult(snCode: String, orderNo: String): CampusResult<QzxyConsumeResult> = authed { session ->
        when (val r = postData("/order/consumeOrder/result/query", mapOf("snCode" to snCode.trim(), "orderNo" to orderNo), session)) {
            is CampusResult.Failure -> r
            is CampusResult.Success -> {
                val obj = r.data as? JsonObject
                if (obj == null) {
                    CampusResult.Failure("结算结果尚未生成")
                } else {
                    CampusResult.Success(
                        QzxyConsumeResult(
                            orderNo = obj.str("orderNo") ?: orderNo,
                            consumeMoneyLi = obj.dbl("consumeMoney") ?: 0.0,
                            consumeTime = obj.str("consumeTime") ?: obj.str("consumeDate").orEmpty(),
                        ),
                    )
                }
            }
        }
    }

    suspend fun billList(month: String): CampusResult<List<QzxyBill>> = authed { session ->
        when (val r = getData("/order/query/account/bill/list", mapOf("month" to month, "billRequestType" to "2"), session)) {
            is CampusResult.Failure -> r
            is CampusResult.Success -> {
                val array = r.data as? JsonArray ?: return@authed CampusResult.Success(emptyList())
                val bills = array.mapNotNull { element ->
                    val wrapper = element as? JsonObject ?: return@mapNotNull null
                    val dto = wrapper.obj("consumeBillDTO") ?: wrapper
                    QzxyBill(
                        orderId = dto.str("orderId").orEmpty(),
                        consumeDate = dto.str("consumeDate").orEmpty(),
                        consumeMoney = dto.str("consumeMoney") ?: "0.00",
                        description = dto.str("description").orEmpty(),
                    )
                }
                CampusResult.Success(bills)
            }
        }
    }

    /** 洗澡使用码：当前码、开关状态、生效时间、今日是否还能领取新码（只读，不改码） */
    suspend fun useCode(): CampusResult<QzxyUseCode> = authed { session ->
        when (val r = getData("/account/useCode/new", emptyMap(), session)) {
            is CampusResult.Failure -> r
            is CampusResult.Success -> {
                val obj = r.data as? JsonObject
                if (obj == null) {
                    CampusResult.Failure("使用码信息解析失败")
                } else {
                    CampusResult.Success(QzxyUseCodeParsing.parseUseCode(obj))
                }
            }
        }
    }

    /**
     * 「换一个」候选使用码：不会改动当前生效的码，只扣当日换码次数（每天 20 次）；
     * 候选码 3 分钟内需 [setUseCode] 确定领取，否则作废。
     */
    suspend fun generateUseCode(): CampusResult<QzxyUseCodeCandidate> = authed { session ->
        when (val raw = postRaw("/account/useCode/new/generate", formOf(emptyMap(), session))) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> when (val env = parseEnvelope(raw.body)) {
                is Envelope.Err -> if (env.code == 79) {
                    CampusResult.Failure("今日换码次数已用完，请明天再来")
                } else {
                    CampusResult.Failure(env.describe())
                }
                is Envelope.Ok -> {
                    val candidate = QzxyUseCodeParsing.parseCandidate(env.data as? JsonObject)
                    if (candidate == null) {
                        CampusResult.Failure("换码失败：服务端未返回新使用码")
                    } else {
                        CampusResult.Success(candidate)
                    }
                }
            }
        }
    }

    /** 「确定领取」：把候选码设为当前生效的使用码（每天仅可领取一次；同时改写 useCodeStartTime） */
    suspend fun setUseCode(code: String): CampusResult<Unit> = authed { session ->
        postAction("/account/useCode/new/set", mapOf("useCode" to code.trim()), session)
    }

    /** 开启 / 关闭使用码（服务端同样会改写 useCodeStartTime） */
    suspend fun setUseCodeEnabled(enabled: Boolean): CampusResult<Unit> = authed { session ->
        postAction(
            "/account/useCode/new/status/update",
            mapOf("useCodeStatus" to if (enabled) "1" else "0"),
            session,
        )
    }

    suspend fun modes(device: QzxyDeviceInfo): CampusResult<List<QzxyMode>> = authed { session ->
        val params = mapOf(
            "smallTypeId" to device.smallTypeId.toString(),
            "deviceId" to device.deviceId,
        )
        when (val r = getData("/device/mode/list", params, session)) {
            is CampusResult.Failure -> r
            is CampusResult.Success -> {
                val array = r.data as? JsonArray ?: return@authed CampusResult.Success(emptyList())
                val modes = array.mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    QzxyMode(
                        modeId = obj.str("modeId") ?: return@mapNotNull null,
                        modeName = obj.str("modeName").orEmpty(),
                        modeMoneyYuan = obj.dbl("modeMoneyYuan")
                            ?: ((obj.dbl("modeMoney") ?: 0.0) / 1000.0),
                        modeTimeQuantity = obj.str("modeTimeQuantity")?.toIntOrNull() ?: 0,
                        modeTimeMinute = obj.str("modeTimeMinute").orEmpty(),
                    )
                }
                CampusResult.Success(modes)
            }
        }
    }

    /** 上次使用的设备信息（仅本机保存） */
    suspend fun lastDevice(): QzxyDeviceInfo? {
        val mac = credentials.get(SERVICE, KEY_LAST_MAC) ?: return null
        val sn = credentials.get(SERVICE, KEY_LAST_SN) ?: return null
        val name = credentials.get(SERVICE, KEY_LAST_NAME).orEmpty()
        return QzxyDeviceInfo(
            deviceId = credentials.get(SERVICE, KEY_LAST_DEVICE_ID).orEmpty(),
            deviceName = name,
            snCode = sn,
            macAddress = mac,
            withholdMoney = 0.0,
            onlineStatusId = 0,
            projectId = "",
            bigTypeId = credentials.get(SERVICE, KEY_LAST_BIG_TYPE)?.toIntOrNull() ?: 0,
            smallTypeId = credentials.get(SERVICE, KEY_LAST_SMALL_TYPE)?.toIntOrNull() ?: 0,
            communicationTypeId = 0,
            isBle = false,
        )
    }

    private suspend fun saveLastDevice(info: QzxyDeviceInfo) {
        runCatching {
            credentials.put(SERVICE, KEY_LAST_MAC, info.macAddress)
            credentials.put(SERVICE, KEY_LAST_SN, info.snCode)
            credentials.put(SERVICE, KEY_LAST_NAME, info.deviceName)
            credentials.put(SERVICE, KEY_LAST_DEVICE_ID, info.deviceId)
            credentials.put(SERVICE, KEY_LAST_BIG_TYPE, info.bigTypeId.toString())
            credentials.put(SERVICE, KEY_LAST_SMALL_TYPE, info.smallTypeId.toString())
        }
    }

    private suspend fun parseLogin(body: String): CampusResult<QzxySession> {
        return when (val env = parseEnvelope(body)) {
            is Envelope.Err -> CampusResult.Failure(env.describe())
            is Envelope.Ok -> {
                val data = env.data as? JsonObject ?: return CampusResult.Failure("登录响应解析失败")
                val loginCode = data.str("loginCode")
                if (loginCode.isNullOrBlank()) return CampusResult.Failure("登录失败：未返回登录凭证")
                val account = data.obj("userAccount") ?: data
                val newSession = QzxySession(
                    loginCode = loginCode,
                    userId = data.str("userId").orEmpty(),
                    accountId = account.str("accountId").orEmpty(),
                    projectId = account.str("projectId").orEmpty(),
                    telephone = data.str("telephone") ?: account.str("telephone").orEmpty(),
                    name = account.str("name").orEmpty(),
                )
                session = newSession
                runCatching {
                    credentials.put(SERVICE, KEY_LOGIN_CODE, newSession.loginCode)
                    credentials.put(SERVICE, KEY_USER_ID, newSession.userId)
                    credentials.put(SERVICE, KEY_ACCOUNT_ID, newSession.accountId)
                    credentials.put(SERVICE, KEY_PROJECT_ID, newSession.projectId)
                    credentials.put(SERVICE, KEY_TELEPHONE, newSession.telephone)
                    credentials.put(SERVICE, KEY_NAME, newSession.name)
                }
                CampusResult.Success(newSession)
            }
        }
    }

    private fun parseDevice(obj: JsonObject): QzxyDeviceInfo = QzxyDeviceInfo(
        deviceId = obj.str("deviceId").orEmpty(),
        deviceName = obj.str("deviceName").orEmpty(),
        snCode = obj.str("snCode").orEmpty(),
        macAddress = obj.str("macAddress").orEmpty(),
        withholdMoney = obj.dbl("withholdMoney") ?: 0.0,
        onlineStatusId = obj.str("onlineStatusId")?.toIntOrNull() ?: 0,
        projectId = obj.str("projectId").orEmpty(),
        bigTypeId = obj.str("bigTypeId")?.toIntOrNull() ?: 0,
        smallTypeId = obj.str("smallTypeId")?.toIntOrNull() ?: 0,
        communicationTypeId = obj.str("communicationTypeId")?.toIntOrNull() ?: 0,
        isBle = obj.bool("isBle") ?: (obj.str("isBle") == "1"),
    )

    private suspend fun <T> authed(block: suspend (QzxySession) -> CampusResult<T>): CampusResult<T> {
        val current = session ?: restore() ?: return CampusResult.Failure("请先登录趣智校园")
        return try {
            block(current)
        } catch (e: Exception) {
            CampusResult.Failure(e.message ?: e::class.java.simpleName, e)
        }
    }

    private suspend fun getData(path: String, params: Map<String, String>, session: QzxySession): CampusResult<JsonElement?> {
        return when (val raw = getRaw(path, params + QzxyCrypto.authParams(session), session)) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> when (val env = parseEnvelope(raw.body)) {
                is Envelope.Ok -> CampusResult.Success(env.data)
                is Envelope.Err -> CampusResult.Failure(env.describe())
            }
        }
    }

    private suspend fun postData(path: String, fields: Map<String, String>, session: QzxySession): CampusResult<JsonElement?> {
        return when (val raw = postRaw(path, formOf(fields, session))) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> when (val env = parseEnvelope(raw.body)) {
                is Envelope.Ok -> CampusResult.Success(env.data)
                is Envelope.Err -> CampusResult.Failure(env.describe())
            }
        }
    }

    private suspend fun postAction(path: String, fields: Map<String, String>, session: QzxySession): CampusResult<Unit> {
        val raw = postRaw(path, formOf(fields, session))
        return when (raw) {
            is RawResult.Error -> CampusResult.Failure(raw.message)
            is RawResult.Body -> when (val env = parseEnvelope(raw.body)) {
                is Envelope.Ok -> CampusResult.Success(Unit)
                is Envelope.Err -> CampusResult.Failure(env.describe())
            }
        }
    }

    private fun formOf(fields: Map<String, String>, session: QzxySession): FormBody {
        val builder = FormBody.Builder()
        (fields + QzxyCrypto.authParams(session)).forEach { (key, value) -> builder.add(key, value) }
        return builder.build()
    }

    private suspend fun getRaw(
        path: String,
        params: Map<String, String>,
        auth: QzxySession?,
    ): RawResult = withContext(Dispatchers.IO) {
        try {
            val url = (BASE_URL + path).toHttpUrl().newBuilder().apply {
                params.forEach { (key, value) -> addQueryParameter(key, value) }
            }.build()
            val builder = Request.Builder().url(url).header("User-Agent", UA).get()
            applyProjectHeaders(builder, auth)
            executeRaw(builder.build())
        } catch (e: Exception) {
            RawResult.Error(e.message ?: e::class.java.simpleName)
        }
    }

    private suspend fun postRaw(path: String, form: FormBody): RawResult = withContext(Dispatchers.IO) {
        try {
            val builder = Request.Builder()
                .url(BASE_URL + path)
                .header("User-Agent", UA)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .post(form)
            applyProjectHeaders(builder, session)
            executeRaw(builder.build())
        } catch (e: Exception) {
            RawResult.Error(e.message ?: e::class.java.simpleName)
        }
    }

    private fun applyProjectHeaders(builder: Request.Builder, session: QzxySession?) {
        val projectId = session?.projectId
        if (!projectId.isNullOrBlank() && projectId != "0") {
            builder.header("Config-Project", projectId)
            builder.header("Config-Keys", CONFIG_KEYS)
        }
    }

    private fun executeRaw(request: Request): RawResult {
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 401 || response.code == 403) {
                return RawResult.Error("登录已失效，请重新登录")
            }
            if (!response.isSuccessful) {
                return RawResult.Error("请求失败（HTTP ${response.code}）")
            }
            return RawResult.Body(body)
        }
    }

    private fun parseObject(body: String): JsonObject? = try {
        json.parseToJsonElement(body).jsonObject
    } catch (_: Exception) {
        null
    }

    private fun parseEnvelope(body: String): Envelope {
        val root = parseObject(body) ?: return Envelope.Err(-1, "响应格式异常")
        val success = root.bool("success") == true
        val code = root.str("errorCode")?.toDoubleOrNull()?.toInt() ?: 0
        val message = root.str("errorMessage") ?: root.str("msg") ?: ""
        return if (success && code == 0) {
            Envelope.Ok(root["data"])
        } else {
            Envelope.Err(code, message.ifBlank { "请求失败（错误码 $code）" })
        }
    }

    private sealed interface RawResult {
        data class Body(val body: String) : RawResult
        data class Error(val message: String) : RawResult
    }

    private sealed interface Envelope {
        data class Ok(val data: JsonElement?) : Envelope
        data class Err(val code: Int, val message: String) : Envelope {
            fun describe(): String {
                val expired = code == 401 || code == 403 ||
                    listOf("登录", "token", "失效", "过期", "认证", "未登录", "请重新").any { message.contains(it) }
                return if (expired) "登录已失效，请重新登录" else message
            }
        }
    }

    companion object {
        private const val BASE_URL = "https://v3-api.china-qzxy.cn"
        private const val UA = "okhttp/4.12.0"
        private const val SERVICE = "quzhi"
        private const val CONFIG_KEYS =
            "module_list,advertise_type,question_list,service_phone_list,banner_list_app,activity_list_app,aliCard_popup_config"

        private const val KEY_LOGIN_CODE = "loginCode"
        private const val KEY_USER_ID = "userId"
        private const val KEY_ACCOUNT_ID = "accountId"
        private const val KEY_PROJECT_ID = "projectId"
        private const val KEY_TELEPHONE = "telephone"
        private const val KEY_NAME = "name"
        private const val KEY_LAST_MAC = "last_mac"
        private const val KEY_LAST_SN = "last_sn"
        private const val KEY_LAST_NAME = "last_name"
        private const val KEY_LAST_DEVICE_ID = "last_device_id"
        private const val KEY_LAST_BIG_TYPE = "last_big_type"
        private const val KEY_LAST_SMALL_TYPE = "last_small_type"
    }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.int(key: String): Int = str(key)?.toDoubleOrNull()?.toInt() ?: 0

private fun JsonObject.dbl(key: String): Double? = str(key)?.toDoubleOrNull()

private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
