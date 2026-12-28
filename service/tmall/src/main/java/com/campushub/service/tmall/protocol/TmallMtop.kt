package com.campushub.service.tmall.protocol

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest

/**
 * 天猫校园接水用的 mtop 网关客户端（协议参考 lmc2007/TMallKey，MIT）。
 *
 * ```
 * GET https://h5api.m.taobao.com/h5/{api}/{ver}/
 *     ?jsv=2.7.2 & appKey=12574478 & t=<ms> & sign=<md5>
 *     & api= & v=1.0 & type=originaljson & dataType=json & data=<json>
 * sign = md5(token & t & appKey & data)      token = _m_h5_tk 的 "_" 前段
 * ```
 *
 * 首调没有 `_m_h5_tk` 时会返回 `FAIL_SYS_TOKEN_EMPTY`，响应同时 Set-Cookie 下发新 token，
 * 用新 token 重试即可；[TmallMtopClient.call] 内置这次握手。
 */
class TmallMtopException(
    val ret: List<String>,
    val payload: String = "",
) : Exception(ret.firstOrNull() ?: "UNKNOWN") {
    /** 冒号前的错误码，如 `FAIL_SYS_TOKEN_EMPTY` */
    val code: String = ret.firstOrNull()?.substringBefore("::") ?: "UNKNOWN"

    /** 冒号后的详情 */
    val detail: String = ret.firstOrNull()?.substringAfter("::", "") ?: ""

    /** 只有 token 类错误值得重试（服务端刚塞下来的新 token 还没用上） */
    val retryable: Boolean get() = code in TmallMtopClient.RETRY_CODES

    /** 登录态类错误统一给出可操作提示 */
    val loginExpired: Boolean
        get() = code in TmallMtopClient.LOGIN_CODES

    fun human(): String = when {
        loginExpired -> "登录态已失效或无效，请重新导入天猫校园 Cookie（有效期约 24 天）"
        code == "NETWORK_ERROR" -> "网络错误：${detail.ifBlank { "请稍后重试" }}"
        else -> TmallMtopClient.CODES[code] ?: detail.ifBlank { code }
    }
}

/** 紧凑 JSON 序列化 —— 签名与发送必须用同一份字符串（无空格、中文不转义） */
object TmallJson {
    fun stringify(value: Any?): String = StringBuilder().also { write(it, value) }.toString()

    private fun write(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> quote(sb, v)
            is Boolean -> sb.append(if (v) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(v.toString())
            is Double -> sb.append(if (v == Math.rint(v) && !v.isInfinite()) v.toLong().toString() else v.toString())
            is Float -> write(sb, v.toDouble())
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, item) in v) {
                    if (!first) sb.append(',')
                    first = false
                    quote(sb, k.toString())
                    sb.append(':')
                    write(sb, item)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in v) {
                    if (!first) sb.append(',')
                    first = false
                    write(sb, item)
                }
                sb.append(']')
            }
            is Array<*> -> write(sb, v.toList())
            else -> quote(sb, v.toString())
        }
    }

    private fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }
}

/** Cookie 规则（纯函数，便于单测） */
object TmallCookieRules {
    const val CONFONG_DOMAIN = "confong.cn"

    /**
     * 吸收响应里的 Set-Cookie。`cookie2` 是多域的（.taobao.com 与 .confong.cn 各一条），
     * 校园身份只认 confong 域那条；已有 cookie2 时只允许 confong 域覆盖它。
     */
    fun absorb(cookies: MutableMap<String, String>, setCookies: List<String>) {
        for (raw in setCookies) {
            val first = raw.substringBefore(';')
            if (!first.contains('=')) continue
            val name = first.substringBefore('=', "").trim()
            if (name.isEmpty()) continue
            if (name == "cookie2" && cookies.containsKey("cookie2") && !isConfongScoped(raw)) continue
            cookies[name] = first.substringAfter('=', "")
        }
    }

    fun isConfongScoped(setCookie: String): Boolean {
        val low = setCookie.lowercase()
        val idx = low.indexOf("domain=")
        if (idx < 0) return false
        val rest = low.substring(idx + "domain=".length).substringBefore(';').trim()
        return rest.trimStart('.') == CONFONG_DOMAIN
    }

    fun header(cookies: Map<String, String>): String =
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

/** 用户粘贴的 Cookie 解析（支持 Cookie 头、多行 Set-Cookie、JSON 对象） */
object TmallCookieImport {
    private val ATTR_NAMES = setOf(
        "domain", "path", "expires", "max-age", "secure", "httponly", "samesite", "priority", "partitioned",
    )
    private val NAME_RE = Regex("""^[A-Za-z0-9_\-.]+$""")

    fun parse(raw: String): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        val text = raw.trim()
        if (text.isEmpty()) return out

        // 1) JSON 对象 { "cookie2": "...", "_m_h5_tk": "..." }
        if (text.startsWith("{")) {
            val obj = runCatching {
                Json.parseToJsonElement(text) as? JsonObject
            }.getOrNull()
            if (obj != null) {
                obj.forEach { (k, v) ->
                    val value = (v as? JsonPrimitive)?.contentOrNull
                    if (NAME_RE.matches(k) && value != null) out[k] = value
                }
                if (out.isNotEmpty()) return out
            }
        }

        // 2) Cookie 头 / Set-Cookie 行：先去掉 "Cookie:" 前缀，再按 ; 与换行切分
        val cleaned = text.replace(Regex("(?im)^\\s*cookie\\s*:\\s*"), "")
        val parts = cleaned.split(';', '\n', '\r')
        for (part in parts) {
            val seg = part.trim()
            if (seg.isEmpty() || !seg.contains('=')) continue
            val name = seg.substringBefore('=').trim()
            val value = seg.substringAfter('=').trim()
            if (name.isEmpty() || name.lowercase() in ATTR_NAMES) continue
            if (!NAME_RE.matches(name)) continue
            out[name] = value
        }
        return out
    }
}

class TmallMtopClient(
    val cookies: MutableMap<String, String> = LinkedHashMap(),
    private val http: OkHttpClient,
    private val appKey: String = APP_KEY,
) {
    fun token(): String = parseToken(cookies[TOKEN_COOKIE])

    fun export(): Map<String, String> = LinkedHashMap(cookies)

    fun merge(extra: Map<String, String>) {
        extra.forEach { (k, v) -> cookies[k] = v }
    }

    fun absorb(setCookies: List<String>) = TmallCookieRules.absorb(cookies, setCookies)

    /** 调一个 mtop 接口，成功返回完整响应 JSON 文本；失败抛 [TmallMtopException] */
    suspend fun call(
        api: String,
        data: Map<String, Any?> = emptyMap(),
        version: String = "1.0",
        maxRetry: Int = 2,
    ): String = withContext(Dispatchers.IO) {
        var last: TmallMtopException? = null
        for (attempt in 0..maxRetry) {
            val payload = TmallJson.stringify(data)
            val t = System.currentTimeMillis().toString()
            val url = buildUrl(api, version, t, payload)
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://share.confong.cn/")
                .header("Accept", "application/json")
                .get()
            if (cookies.isNotEmpty()) builder.header("Cookie", TmallCookieRules.header(cookies))
            val (body, setCookies) = try {
                http.newCall(builder.build()).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    val headers = resp.headers.values("Set-Cookie")
                    if (text.isBlank()) throw TmallMtopException(listOf("NETWORK_ERROR::HTTP ${resp.code} 空响应"))
                    text to headers
                }
            } catch (e: TmallMtopException) {
                throw e
            } catch (e: Exception) {
                throw TmallMtopException(listOf("NETWORK_ERROR::${e.message ?: e::class.java.simpleName}"))
            }
            absorb(setCookies)

            val ret = parseRet(body)
            if (ret.isNotEmpty() && ret[0].startsWith("SUCCESS")) {
                // 加强校验：ret[0] 形如 OK::success 或 SUCCESS::调用成功
                return@withContext body
            }
            val err = TmallMtopException(ret, body)
            android.util.Log.w("TMALLMTOP", "call $api attempt=$attempt ret=$ret cookies=${cookies.keys} body=${body.take(180)}")
            last = err
            if (attempt < maxRetry && err.retryable) continue
            throw err
        }
        throw last ?: TmallMtopException(listOf("FAIL_SYS_UNKNOWN::未知失败"))
    }

    private fun parseRet(body: String): List<String> = runCatching {
        val root = Json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        val arr = root["ret"] as? JsonArray ?: return emptyList()
        arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }.getOrDefault(emptyList())

    private fun buildUrl(api: String, version: String, t: String, payload: String): String {
        val base = "$GATEWAY_PREFIX$api/$version/".toHttpUrl().newBuilder()
            .addQueryParameter("jsv", "2.7.2")
            .addQueryParameter("appKey", appKey)
            .addQueryParameter("t", t)
            .addQueryParameter("sign", sign(token(), t, appKey, payload))
            .addQueryParameter("api", api)
            .addQueryParameter("v", version)
            .addQueryParameter("type", "originaljson")
            .addQueryParameter("dataType", "json")
            .addQueryParameter("data", payload)
            .build()
        return base.toString()
    }

    companion object {
        const val APP_KEY = "12574478"
        private const val GATEWAY_PREFIX = "https://h5api.m.taobao.com/h5/"
        private const val TOKEN_COOKIE = "_m_h5_tk"
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/120.0 Mobile Safari/537.36"

        /** 需要重新握手的错误（token 空 / 过期 / 被踢） */
        val RETRY_CODES = setOf(
            "FAIL_SYS_TOKEN_EMPTY",
            "FAIL_SYS_TOKEN_EXOIRED", // 淘宝拼写就是 EXOIRED，别「修正」它
            "FAIL_SYS_TOKEN_EXPIRED",
            "FAIL_SYS_SESSION_EXPIRED",
            "FAIL_SYS_ILLEGAL_ACCESS",
        )

        /** 视作「登录态失效」的错误 */
        val LOGIN_CODES = setOf(
            "FAIL_SYS_SESSION_EXPIRED",
            "FAIL_SYS_TOKEN_EMPTY",
            "FAIL_SYS_TOKEN_EXPIRED",
            "FAIL_SYS_TOKEN_EXOIRED",
            "FAIL_SYS_ILLEGAL_ACCESS",
            "FAIL_SYS_USER_VALIDATE",
            "GET_CAMPUS_USER_ERROR",
        )

        /** 业务码 → 人话（来自参考项目抓包/探针） */
        val CODES: Map<String, String> = mapOf(
            "UNKNOWN_DEVICE" to "未知的设备（该编号不在本校区）",
            "FAIL_SYS_API_NOT_FOUNDED" to "接口不存在",
            "FAIL_SYS_UNAUTHORIZED_ENTRANCE" to "接口未授权",
            "FAIL_SYS_BIZPARAM_MISSED" to "参数不完整（参数风格可能不对）",
            "FAIL_SYS_USER_VALIDATE" to "触发人机验证，请重新导入登录态",
            "GET_CAMPUS_USER_ERROR" to "这个淘宝账号没有天猫校园身份，请确认登录的是平时用天猫校园的账号",
            "999" to "服务开小差了（风控或参数缺失）",
            "1018" to "业务类型不合法",
            "1077" to "ISV 不合法",
            "1106" to "缺少 resNo（二维码没解析出设备号）",
            "1048" to "订单未找到（还没下单，正常）",
        )

        fun sign(token: String, t: String, appKey: String, data: String): String {
            val raw = "$token&$t&$appKey&$data"
            val md = MessageDigest.getInstance("MD5")
            val bytes = md.digest(raw.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) sb.append(String.format("%02x", b))
            return sb.toString()
        }

        /** `_m_h5_tk` 形如 `<token>_<毫秒>`，签名只用前半段；没有下划线时返回整串 */
        fun parseToken(cookieValue: String?): String =
            cookieValue?.substringBefore('_')?.trim() ?: ""
    }
}
