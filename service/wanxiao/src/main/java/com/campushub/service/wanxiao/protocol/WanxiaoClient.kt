package com.campushub.service.wanxiao.protocol

import com.campushub.core.common.CampusResult
import com.campushub.core.data.CredentialStore
import com.campushub.core.network.CampusHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * 完美校园（新开普）协议客户端。
 *
 * 登录参考 campus-electricity-monitor/wanxiao_login.py（实测流程）：
 * - 密码登录 / 短信登录都走 cam_iface46 信封接口
 * - 未绑定设备会用 code_=5 要求短信验证，验证码发到 gainMatrixCaptcha543.action（注意 543 后缀），
 *   提交到 registerUsersByTelAndLoginNew.action 后该 deviceId 即成为受信设备
 * - 短信发送与提交必须复用同一个握手 session/appKey
 *
 * 一卡通余额/流水：POST server.17wanxiao.com/YKT_Interface/xyk（表单 token/method/param），
 * 只做只读查询，不做充值/挂失/改密。
 */
class WanxiaoClient(
    private val credentials: CredentialStore,
    private val http: OkHttpClient = CampusHttp.createClient("wanxiao"),
    private val json: Json = CampusHttp.json,
) {
    @Volatile
    var session: WanxiaoSession? = null
        private set

    private data class Pending(val sessionId: String, val appKey: String, val privateKey: String, val phone: String, val at: Long)

    @Volatile
    private var pending: Pending? = null

    suspend fun restore(): WanxiaoSession? {
        val token = credentials.get(SERVICE, KEY_TOKEN) ?: return null
        val saved = WanxiaoSession(
            phone = credentials.get(SERVICE, KEY_PHONE).orEmpty(),
            deviceId = credentials.get(SERVICE, KEY_DEVICE).orEmpty(),
            token = token,
            userId = credentials.get(SERVICE, KEY_USER_ID).orEmpty(),
            name = credentials.get(SERVICE, KEY_NAME).orEmpty(),
            ecardCustomerId = credentials.get(SERVICE, KEY_ECARD_ID).orEmpty(),
            customerId = credentials.get(SERVICE, KEY_CUSTOM_ID).orEmpty(),
            scardsnr = credentials.get(SERVICE, KEY_SCARDSNR).orEmpty(),
            asn = credentials.get(SERVICE, KEY_ASN).orEmpty(),
        )
        session = saved
        return saved
    }

    suspend fun logout() {
        session = null
        pending = null
        cachedCapecKey = null
        credentials.clear(SERVICE)
    }

    private suspend fun deviceId(): String {
        credentials.get(SERVICE, KEY_DEVICE)?.takeIf { it.isNotBlank() }?.let { return it }
        val generated = UUID.randomUUID().toString()
        credentials.put(SERVICE, KEY_DEVICE, generated)
        return generated
    }

    suspend fun loginWithPassword(phone: String, password: String): CampusResult<WanxiaoSession> {
        val mobile = phone.trim()
        if (mobile.length < 7) return CampusResult.Failure("请输入 11 位手机号")
        return runCatching {
            withContext(Dispatchers.IO) {
                val p = handshake()
                val args = baseArgs(
                    requestMethod = "cam_iface46/loginnew.action",
                    deviceId = deviceId(),
                    extra = buildJsonObject {
                        putJsonArray("password") { WanxiaoCrypto.passwordField(password, p.appKey).forEach { add(it) } }
                        put("type", "1")
                        put("userName", mobile)
                        put("wanxiaoVersion", VERSION)
                    },
                )
                val env = envelope("/cam_iface46/loginnew.action", args, p)
                finishLogin(env, mobile, p)
            }
        }.getOrElse { CampusResult.Failure("登录失败：${it.message ?: it::class.java.simpleName}", it) }
    }

    suspend fun sendSmsCode(phone: String): CampusResult<Unit> {
        val mobile = phone.trim()
        if (mobile.length < 7) return CampusResult.Failure("请输入 11 位手机号")
        return runCatching {
            withContext(Dispatchers.IO) {
                val p = handshake()
                val dev = deviceId()
                // 是否注册探测（失败不一定阻断，仅用于把服务端提示带回来）
                val checkArgs = baseArgs(
                    requestMethod = "cam_iface46/gainMatrixCaptcha.action",
                    deviceId = dev,
                    extra = buildJsonObject {
                        put("action", "registAndLogin")
                        put("confirm", false)
                        put("mobile", mobile)
                        put("type", "sms")
                    },
                )
                envelope("/cam_iface46/checkBeforeSendRegisterCode.action", checkArgs, p)

                val smsArgs = baseArgs(
                    requestMethod = "cam_iface46/gainMatrixCaptcha543.action",
                    deviceId = dev,
                    extra = buildJsonObject {
                        put("action", "registAndLogin")
                        put("confirm", false)
                        put("mobile", mobile)
                        put("type", "sms")
                    },
                )
                val env = envelope("/cam_iface46/gainMatrixCaptcha543.action", smsArgs, p)
                if (env.bool("result_")) {
                    pending = p.copy(phone = mobile)
                    CampusResult.Success(Unit)
                } else {
                    CampusResult.Failure((env["message_"] ?: "验证码发送失败").toString())
                }
            }
        }.getOrElse { CampusResult.Failure("发送验证码失败：${it.message ?: it::class.java.simpleName}", it) }
    }

    suspend fun loginWithSms(phone: String, code: String): CampusResult<WanxiaoSession> {
        val mobile = phone.trim()
        val sms = code.trim()
        if (sms.isEmpty()) return CampusResult.Failure("请输入短信验证码")
        return runCatching {
            withContext(Dispatchers.IO) {
                val cached = pending
                val p = if (cached != null && cached.phone == mobile && System.currentTimeMillis() - cached.at < 10 * 60 * 1000) {
                    cached
                } else {
                    handshake()
                }
                val args = baseArgs(
                    requestMethod = "cam_iface46/registerUsersByTelAndLoginNew.action",
                    deviceId = deviceId(),
                    extra = buildJsonObject {
                        put("mobile", mobile)
                        put("sms", sms)
                        put("type", "2")
                        put("wanxiaoVersion", VERSION)
                    },
                )
                val env = envelope("/cam_iface46/registerUsersByTelAndLoginNew.action", args, p)
                finishLogin(env, mobile, p)
            }
        }.getOrElse { CampusResult.Failure("登录失败：${it.message ?: it::class.java.simpleName}", it) }
    }

    /** 校园卡资料与余额：WX_BASE_INFO（姓名/学号/学校） + XYK_BASE_INFO（mainFare 余额等） */
    suspend fun cardInfo(): CampusResult<WanxiaoCardInfo> = authed { current ->
        val profileBody = ykt(current.token, "WX_BASE_INFO", "{}")
        val cardBody = ykt(current.token, "XYK_BASE_INFO", "{}")
        val profile = profileBody?.let { flatten(it) }.orEmpty()
        val card = cardBody?.let { flatten(it) }.orEmpty()
        val merged = profile + card
        val text = (cardBody ?: profileBody)?.toString().orEmpty()
        val name = pickText(merged, "name", "username", "custname", "userName", "realName")
        val studentNo = pickText(merged, "stuNo", "authStuNo", "outid", "studentno", "studentNo", "account", "userNo", "custCode")
        val cardNo = pickText(merged, "cardNo", "cardno", "ecardNo", "cardNum", "ecardno", "cardCode", "custCardNo", "customerid", "cardId")
        val balance = pickNumber(
            merged,
            listOf("mainFare", "balance", "cardbalance", "card_balance", "ye", "money", "remainmoney", "accountmoney", "surplus", "fare"),
        ) ?: findBalanceInRaw(text)
        if (balance == null && name.isBlank() && studentNo.isBlank() && cardNo.isBlank()) {
            return@authed CampusResult.Failure("校园卡信息解析失败：${text.take(120)}")
        }
        CampusResult.Success(WanxiaoCardInfo(name = name, studentNo = studentNo, cardNo = cardNo, balance = balance))
    }

    /** 消费流水：YKT XYK_TRADE_DETAIL（实测 count 传 50 可用，过大返回“无效的参数”） */
    suspend fun trades(beginDate: String, endDate: String): CampusResult<List<WanxiaoTrade>> = authed { current ->
        val param = """{"beginDate":"$beginDate","endDate":"$endDate","beginIndex":0,"count":50}"""
        val body = ykt(current.token, "XYK_TRADE_DETAIL", param)
            ?: return@authed CampusResult.Failure("流水请求失败：接口返回异常")
        val arr: List<JsonElement> = when (val d = body["data"]) {
            is kotlinx.serialization.json.JsonArray -> d
            is JsonObject -> (d["data"] as? kotlinx.serialization.json.JsonArray)?.toList()
                ?: (d["list"] as? kotlinx.serialization.json.JsonArray)?.toList()
                ?: emptyList()
            else -> emptyList()
        }
        val trades = arr.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val desc = o.str("description") ?: o.str("tradename") ?: o.str("tradeName") ?: o.str("desc") ?: "交易"
            val amount = (o["opfare"] ?: o["amount"] ?: o["money"] ?: o["tradeMoney"] ?: o["fare"]).doubleOrZero()
            val term = o.str("termName") ?: o.str("termname") ?: o.str("place") ?: ""
            val time = o.str("opdt") ?: o.str("opdtm") ?: o.str("occurTime") ?: o.str("tradeTime") ?: o.str("opTime")
                ?: o.str("transDate") ?: o.str("time") ?: o.str("datetime") ?: ""
            WanxiaoTrade(description = desc, amount = amount, termName = term, time = time)
        }
        CampusResult.Success(trades)
    }

    /**
     * 本人校园码（17 开头 26 位动态码）。
     *
     * 流程（官方 5.8.37 实测对齐）：
     * 1. 用登录态 sessionId 向 TSM 明文接口 getNewCapecKey 换取 d/e 密钥（每小时更新，接口同时返回服务器时间）；
     * 2. 以服务器时间校准本机时钟；
     * 3. 本地用 WanxiaoCampusCodeGen.generateTOTP(d,e,校准时间,cardsnr,t3) 生成 26 位码，直接作为二维码内容。
     *
     * 仅展示本人校园码，不代刷、不缓存二维码图片。
     */
    suspend fun campusCode(forceRefreshKey: Boolean = false): CampusResult<WanxiaoCampusCode> = authed { current ->
        val cardsnr = current.scardsnr.ifBlank { credentials.get(SERVICE, KEY_SCARDSNR).orEmpty() }
        if (cardsnr.isBlank()) {
            return@authed CampusResult.Failure("缺少校园卡参数（scardsnr）：请退出后重新登录一次完美校园以同步虚拟卡信息")
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val key = capecKey(current, cardsnr, forceRefreshKey)
                val adjustedNow = System.currentTimeMillis() - key.timeDiffMillis
                val code = WanxiaoCampusCodeGen.generateTOTP(key.d, key.e, adjustedNow, cardsnr, key.t3, 6)
                val stepMs = (key.t3 * 60_000f).toLong().coerceAtLeast(60_000L)
                val windowStart = adjustedNow - Math.floorMod(adjustedNow, stepMs)
                WanxiaoCampusCode(code = code, windowStartMillis = windowStart, windowEndMillis = windowStart + stepMs, cardsnr = cardsnr)
            }.fold(
                onSuccess = { CampusResult.Success(it) },
                onFailure = { CampusResult.Failure("校园码生成失败：${it.message ?: it::class.java.simpleName}", it) },
            )
        }
    }

    private data class CapecKey(
        val d: String,
        val e: String,
        val t2: Int,
        val t3: Float,
        val timeDiffMillis: Long,
        val expiresAtLocal: Long,
    )

    @Volatile
    private var cachedCapecKey: CapecKey? = null

    private fun capecKey(current: WanxiaoSession, cardsnr: String, force: Boolean): CapecKey {
        val now = System.currentTimeMillis()
        val cached = cachedCapecKey
        if (!force && cached != null && now < cached.expiresAtLocal) return cached
        val body = buildJsonObject {
            put("appVersion", VERSION)
            put("cardsnr", cardsnr)
            put("command", "getNewCapecKey")
            put("customerCode", current.customerId.ifBlank { "804" })
            put("imei", current.deviceId)
            put("mobileModel", MODEL)
            put("msisdn", current.phone)
            put("os", "android ${android.os.Build.VERSION.RELEASE}")
            put("partner", 1)
            put("sessionId", current.token)
        }
        val request = Request.Builder()
            .url(TSM_URL)
            .header("User-Agent", UA)
            .header("Content-Type", "application/json;charset=UTF-8")
            .post(body.toString().toRequestBody(MEDIA_JSON))
            .build()
        val fetchedAt = System.currentTimeMillis()
        val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
        val resp = json.parseToJsonElement(raw).jsonObject
        val code = resp.str("resultCode") ?: ""
        if (code != "0") {
            error("拉取密钥失败(${code})：${resp.str("resultMessage").orEmpty()}")
        }
        val d = resp.str("d") ?: error("密钥响应缺少 d")
        val e = resp.str("e") ?: error("密钥响应缺少 e")
        val t2 = resp.str("t2")?.toIntOrNull() ?: 1
        val t3 = resp.str("t3")?.toFloatOrNull() ?: 3f
        val serverMs = parseServerTime(resp.str("time").orEmpty()) ?: fetchedAt
        // 密钥按整点轮换（t2 小时有效）：缓存到下一个整点前 1 分钟，避免跨整点继续用旧密钥
        val untilNextHour = 3_600_000L - Math.floorMod(serverMs, 3_600_000L)
        val ttl = minOf(untilNextHour - 60_000L, t2 * 3_600_000L).coerceAtLeast(60_000L)
        val key = CapecKey(
            d = d,
            e = e,
            t2 = t2,
            t3 = t3,
            timeDiffMillis = serverMs - fetchedAt,
            expiresAtLocal = fetchedAt + ttl,
        )
        cachedCapecKey = key
        return key
    }

    /** 解析服务器时间 "yyyyMMddHHmmss[SS]"（东八区） */
    private fun parseServerTime(time: String): Long? {
        if (time.length < 14) return null
        return runCatching {
            SimpleDateFormat("yyyyMMddHHmmss", Locale.CHINA).apply {
                timeZone = TimeZone.getTimeZone("GMT+8")
            }.parse(time.substring(0, 14))?.time
        }.getOrNull()
    }

    // ---------------------------------------------------------------------

    private suspend fun <T> authed(block: suspend (WanxiaoSession) -> CampusResult<T>): CampusResult<T> {
        val current = session ?: return CampusResult.Failure("请先登录完美校园")
        return try {
            block(current)
        } catch (e: Exception) {
            CampusResult.Failure("请求失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    private suspend fun handshake(): Pending {
        val keys = WanxiaoCrypto.generateRsaKeys()
        val payload = buildJsonObject { put("key", keys.publicSpkiB64) }.toString()
        val request = Request.Builder()
            .url(BASE + "/cam_iface46/exchangeSecretkey.action")
            .header("User-Agent", UA)
            .header("Content-Type", "application/text;charset=UTF-8")
            .post(payload.toRequestBody(MEDIA_TEXT))
            .build()
        val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
        val plain = WanxiaoCrypto.rsaDecrypt(raw, keys.privatePkcs8B64)
        val info = json.parseToJsonElement(plain).jsonObject
        val sessionId = info.str("session") ?: error("握手响应缺少 session")
        val key = info.str("key") ?: error("握手响应缺少 key")
        val p = Pending(sessionId = sessionId, appKey = key.take(24), privateKey = keys.privatePkcs8B64, phone = "", at = System.currentTimeMillis())
        pending = p
        return p
    }

    private fun baseArgs(requestMethod: String, deviceId: String, extra: JsonObject): JsonObject = buildJsonObject {
        put("appCode", "M002")
        put("deviceId", deviceId)
        put("netWork", "wifi")
        put("qudao", "guanwang")
        put("requestMethod", requestMethod)
        put("shebeixinghao", MODEL)
        put("systemType", "android")
        put("telephoneInfo", "12")
        put("telephoneModel", MODEL)
        extra.forEach { (k, v) -> put(k, v) }
    }

    private suspend fun envelope(path: String, args: JsonObject, p: Pending): JsonObject {
        val (body, sign) = WanxiaoCrypto.envelope(p.sessionId, args.toString(), p.appKey)
        val request = Request.Builder()
            .url(BASE + path)
            .header("User-Agent", UA)
            .header("Content-Type", "application/text;charset=UTF-8")
            .header("campusSign", sign)
            .post(body.toRequestBody(MEDIA_TEXT))
            .build()
        val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
        val resp = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrElse {
            error("响应非 JSON：${raw.take(120)}")
        }
        val data = resp.str("data")
        if (data != null && data.isNotBlank()) {
            val decrypted = runCatching { WanxiaoCrypto.des3Decrypt(data, p.appKey) }.getOrNull()
            if (decrypted != null) {
                val plain = runCatching { json.parseToJsonElement(decrypted.replace("\r", "")).jsonObject }.getOrNull()
                if (plain != null) {
                    return buildJsonObject {
                        resp.forEach { (k, v) -> put(k, v) }
                        put("_plain", plain)
                    }
                }
            }
        }
        return resp
    }

    private suspend fun finishLogin(resp: JsonObject, phone: String, p: Pending): CampusResult<WanxiaoSession> {
        val ok = resp.bool("result_")
        if (!ok) {
            val msg = resp.str("message_").orEmpty()
            val code = resp.str("code_").orEmpty()
            if (msg.contains("新设备") || code == "5") {
                return CampusResult.Failure("新设备登录需要短信验证：请切换到“验证码登录”，发送验证码并提交一次（提交成功后本机即为受信设备）")
            }
            return CampusResult.Failure(msg.ifBlank { "登录失败（code=$code）" })
        }
        val user = (resp["_plain"] as? JsonObject)?.get("user") as? JsonObject
            ?: return CampusResult.Failure("登录响应缺少 user 字段")
        val cardParam = runCatching {
            (user["bindEcardInfo"] as? kotlinx.serialization.json.JsonArray)
                ?.firstOrNull()?.jsonObject
                ?.get("param")?.jsonObject
        }.getOrNull()
        val saved = WanxiaoSession(
            phone = phone,
            deviceId = deviceId(),
            token = p.sessionId,
            userId = user.str("id").orEmpty(),
            name = (user.str("name") ?: user.str("realName") ?: user.str("custName")).orEmpty(),
            ecardCustomerId = user.str("ecardCustomerid").orEmpty(),
            customerId = user.str("customId").orEmpty(),
            scardsnr = cardParam?.str("scardsnr").orEmpty(),
            asn = cardParam?.str("asn").orEmpty(),
        )
        session = saved
        pending = null
        credentials.put(SERVICE, KEY_TOKEN, saved.token)
        credentials.put(SERVICE, KEY_PHONE, saved.phone)
        credentials.put(SERVICE, KEY_USER_ID, saved.userId)
        credentials.put(SERVICE, KEY_NAME, saved.name)
        credentials.put(SERVICE, KEY_ECARD_ID, saved.ecardCustomerId)
        credentials.put(SERVICE, KEY_CUSTOM_ID, saved.customerId)
        credentials.put(SERVICE, KEY_SCARDSNR, saved.scardsnr)
        credentials.put(SERVICE, KEY_ASN, saved.asn)
        cachedCapecKey = null
        return CampusResult.Success(saved)
    }

    /** YKT_Interface/xyk 表单接口：token / method / param */
    private suspend fun ykt(token: String, method: String, param: String): JsonObject? = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("token", token)
            .add("method", method)
            .add("param", param)
            .build()
        val request = Request.Builder()
            .url(YKT_URL)
            .header("User-Agent", UA)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .post(form)
            .build()
        val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return@withContext null
        if (!root.bool("result_")) return@withContext null
        val bodyRaw = root.str("body") ?: return@withContext root
        val decoded = runCatching { URLDecoder.decode(bodyRaw, "UTF-8") }.getOrDefault(bodyRaw)
        val parsed = runCatching { json.parseToJsonElement(decoded) }.getOrNull() ?: return@withContext root
        val obj = parsed as? JsonObject ?: return@withContext root
        buildJsonObject {
            root.forEach { (k, v) -> if (k != "body") put(k, v) }
            obj.forEach { (k, v) -> put(k, v) }
        }
    }

    private fun flatten(obj: JsonObject): Map<String, String> {
        val out = mutableMapOf<String, String>()
        fun walk(o: JsonObject, depth: Int) {
            if (depth > 2) return
            o.forEach { (k, v) ->
                when (v) {
                    is JsonObject -> walk(v, depth + 1)
                    is JsonPrimitive -> out[k] = v.content
                    else -> Unit
                }
            }
        }
        walk(obj, 0)
        return out
    }

    private fun pickText(map: Map<String, String>, vararg keys: String): String {
        for (k in keys) {
            map.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    private fun pickNumber(map: Map<String, String>, keys: List<String>): Double? {
        for (k in keys) {
            val hit = map.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value ?: continue
            hit.toDoubleOrNull()?.let { return it }
        }
        return null
    }

    private fun findBalanceInRaw(text: String): Double? {
        val m = Regex("\"(?:balance|cardBalance|remainMoney|accountMoney)\"\\s*:\\s*\"?([0-9]+(?:\\.[0-9]+)?)").find(text)
        return m?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }

    private fun JsonObject.bool(key: String): Boolean = when (val v = this[key]) {
        is JsonPrimitive -> v.contentOrNull == "true"
        else -> false
    }

    private fun JsonObject.str(key: String): String? = when (val v = this[key]) {
        is JsonPrimitive -> v.contentOrNull
        else -> null
    }

    private fun JsonElement?.doubleOrZero(): Double = when (this) {
        is JsonPrimitive -> this.doubleOrNull ?: this.contentOrNull?.toDoubleOrNull() ?: 0.0
        else -> 0.0
    }

    companion object {
        private const val SERVICE = "wanxiao"
        private const val KEY_TOKEN = "token"
        private const val KEY_PHONE = "phone"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_NAME = "name"
        private const val KEY_ECARD_ID = "ecard_id"
        private const val KEY_CUSTOM_ID = "custom_id"
        private const val KEY_DEVICE = "device_id"
        private const val KEY_SCARDSNR = "scardsnr"
        private const val KEY_ASN = "asn"

        private const val BASE = "https://app.17wanxiao.com/campus"
        private const val YKT_URL = "https://server.17wanxiao.com/YKT_Interface/xyk"
        private const val TSM_URL = "https://vmcard.59wanmei.com/tsm_iface/app_service.action"
        private const val VERSION = 10589101
        private const val MODEL = "24031PN0DC"
        private const val UA = "Dalvik/2.1.0 (Linux; U; Android 12; 24031PN0DC Build/ccbda31.0)"
        private val MEDIA_TEXT = "application/text; charset=utf-8".toMediaType()
        private val MEDIA_JSON = "application/json; charset=utf-8".toMediaType()
    }
}
