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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Cookie
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 到梦空间 Web 端协议（扫码登录 + 只读查询）。
 *
 * 官方 App 5.0.1 的接口信封改成了 AES+RSA 随机密钥 + j0/i0 签名，参数集未完全对齐；
 * 这里改走官方 H5（www.5idream.net）的扫码登录链路（流程与 5idream-mcp 一致）：
 * 1. GET  /scan_login/getSecurityId  → {securityId, url, qrType}，二维码内容为 {"qrCode":"<url>?securityId=<id>","qrType":"4"}
 * 2. 用官方到梦 App 扫码并确认
 * 3. POST /scan_login/rollPoling?securityId=..&callback=cb（JSONP）→ result 为 dmkj_web_token
 * 4. GET  /token/checkToken?token=.. → 用户信息；之后请求带 Cookie: dmkj_web_token=<token>
 */
class DaomengWebClient(
    private val credentials: CredentialStore,
    private val http: OkHttpClient = CampusHttp.createClient("daomeng-web"),
    private val json: Json = CampusHttp.json,
) {
    @Volatile
    var session: DaomengSession? = null
        private set

    data class QrChallenge(val securityId: String, val qrText: String)

    suspend fun restore(): DaomengSession? {
        val token = credentials.get(SERVICE, KEY_TOKEN) ?: return null
        installTokenCookie(token)
        // 用 checkToken 重新填充 cookie（服务端还会下发会话 cookie），顺便校验是否过期
        val ok = withContext(Dispatchers.IO) { verifyToken(token) }
        if (ok !is CampusResult.Success) return null
        return session
    }

    /** 只读本地是否已保存 token，不发起任何网络请求（用于登录态上报） */
    suspend fun hasSavedToken(): Boolean = !credentials.get(SERVICE, KEY_TOKEN).isNullOrBlank()

    private fun installTokenCookie(token: String) {
        val cookie = Cookie.Builder()
            .name("dmkj_web_token")
            .value(token)
            .domain("www.5idream.net")
            .path("/")
            .build()
        http.cookieJar.saveFromResponse("https://www.5idream.net".toHttpUrl(), listOf(cookie))
    }

    suspend fun logout() {
        session = null
        credentials.remove(SERVICE, KEY_TOKEN)
        credentials.remove(SERVICE, KEY_UID)
        credentials.remove(SERVICE, KEY_NAME)
    }

    /** 申请扫码登录二维码 */
    suspend fun createQr(): CampusResult<QrChallenge> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE/scan_login/getSecurityId")
                .header("User-Agent", UA)
                .get()
                .build()
            val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
            val root = parseObject(raw) ?: return@withContext CampusResult.Failure("二维码接口响应异常：${raw.take(80)}")
            if (root.str("code") != "100") return@withContext CampusResult.Failure(root.str("msg") ?: "获取二维码失败")
            val res = root["result"] as? JsonObject ?: return@withContext CampusResult.Failure("二维码字段缺失")
            val secId = res.str("securityId") ?: return@withContext CampusResult.Failure("二维码缺少 securityId")
            val url = res.str("url")?.takeIf { it.startsWith("http") } ?: "https://www.5idream.net/scan_login"
            val qrType = res.str("qrType") ?: "4"
            val qrText = DaomengWebParsing.qrPayload("$url?securityId=$secId", qrType)
            CampusResult.Success(QrChallenge(securityId = secId, qrText = qrText))
        } catch (e: Exception) {
            CampusResult.Failure("获取二维码失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    /** 轮询一次扫码状态；扫码成功并经 checkToken 校验后保存会话 */
    suspend fun pollLogin(securityId: String): CampusResult<DaomengWebClient.PollState> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE/scan_login/rollPoling?securityId=$securityId&callback=cb")
                .header("User-Agent", UA)
                .post(FormBody.Builder().build())
                .build()
            val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
            val obj = DaomengWebParsing.parseJsonp(raw)
                ?: return@withContext CampusResult.Failure("轮询响应解析失败：${raw.take(80)}")
            val code = obj.str("code").orEmpty()
            val result = obj.str("result")
            if (result != null && result != "dummy" && code != "500" && code != "90000017" && result.length >= 8) {
                val token = result.trim()
                val verify = verifyToken(token)
                if (verify is CampusResult.Failure) return@withContext verify
                return@withContext CampusResult.Success(DaomengWebClient.PollState(loggedIn = true, message = "登录成功"))
            }
            val msg = when (code) {
                "90000017" -> "二维码已过期，请刷新"
                "500" -> "等待扫码确认…"
                else -> obj.str("msg") ?: "等待扫码确认…"
            }
            CampusResult.Success(DaomengWebClient.PollState(loggedIn = false, message = msg))
        } catch (e: Exception) {
            CampusResult.Failure("轮询失败：${e.message ?: e::class.java.simpleName}", e)
        }
    }

    private suspend fun verifyToken(token: String): CampusResult<Unit> {
        val request = Request.Builder()
            .url("$BASE/token/checkToken?token=$token")
            .header("User-Agent", UA)
            .header("Cookie", "dmkj_web_token=$token")
            .get()
            .build()
        val raw = http.newCall(request).execute().use { it.body?.string().orEmpty() }
        val root = parseObject(raw) ?: return CampusResult.Failure("登录校验失败：${raw.take(80)}")
        if (root.str("code") != "100") return CampusResult.Failure(root.str("msg") ?: "登录校验失败")
        val info = root["result"] as? JsonObject ?: return CampusResult.Failure("登录校验缺少用户信息")
        val uid = info.str("id") ?: return CampusResult.Failure("登录校验缺少用户 id")
        val saved = DaomengSession(uid = uid, token = token, name = info.str("name") ?: info.str("nickname").orEmpty())
        installTokenCookie(token)
        session = saved
        credentials.put(SERVICE, KEY_TOKEN, token)
        credentials.put(SERVICE, KEY_UID, uid)
        credentials.put(SERVICE, KEY_NAME, saved.name)
        return CampusResult.Success(Unit)
    }

    /** 我报名的活动：/activity/activity/myjoin */
    suspend fun myJoined(page: Int = 1, rows: Int = 30): CampusResult<List<DaomengActivity>> =
        myActivityList("/activity/activity/myjoin", page, rows)

    /** 我签到的活动：/activity/activity/mycheckin */
    suspend fun myCheckedIn(page: Int = 1, rows: Int = 30): CampusResult<List<DaomengActivity>> =
        myActivityList("/activity/activity/mycheckin", page, rows)

    /** 我关注的活动：/activity/activity/myfocuse */
    suspend fun myFocused(page: Int = 1, rows: Int = 30): CampusResult<List<DaomengActivity>> =
        myActivityList("/activity/activity/myfocuse", page, rows)

    /** 校内活动详情：POST /activity/activity/activityrepublish（userid + activityId） */
    suspend fun activityDetail(activityId: String): CampusResult<DaomengActivityDetail> {
        val current = session ?: return CampusResult.Failure("请先登录到梦空间")
        return withContext(Dispatchers.IO) {
            try {
                val raw = postForm("/activity/activity/activityrepublish", mapOf("userid" to current.uid, "activityId" to activityId.trim()))
                val root = parseObject(raw)
                    ?: return@withContext CampusResult.Failure("详情响应格式异常：${raw.take(80)}")
                val result = root["result"] as? JsonObject
                    ?: return@withContext CampusResult.Failure(root.str("msg")?.takeIf { it.isNotBlank() } ?: "未获取到活动详情")
                CampusResult.Success(DaomengWebParsing.parseActivityDetail(result))
            } catch (e: Exception) {
                CampusResult.Failure("获取活动详情失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }
    }

    private suspend fun myActivityList(path: String, page: Int, rows: Int): CampusResult<List<DaomengActivity>> {
        val current = session ?: return CampusResult.Failure("请先登录到梦空间")
        return withContext(Dispatchers.IO) {
            try {
                val raw = postForm(path, mapOf("userid" to current.uid, "page" to page.toString(), "rows" to rows.toString()))
                val obj = parseObject(raw) ?: return@withContext CampusResult.Failure("响应格式异常：${raw.take(80)}")
                val arr = obj["rows"] as? JsonArray
                    ?: return@withContext CampusResult.Success(emptyList())
                CampusResult.Success(DaomengWebParsing.parseMyActivities(arr))
            } catch (e: Exception) {
                CampusResult.Failure("获取活动失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }
    }

    /** 学分 / 成绩单（证书列表），返回压平后的字段-值行 */
    suspend fun creditRows(): CampusResult<List<Pair<String, String>>> {
        val current = session ?: return CampusResult.Failure("请先登录到梦空间")
        return withContext(Dispatchers.IO) {
            try {
                val out = mutableListOf<Pair<String, String>>()
                for ((label, path) in listOf(
                    "学分证书" to "/certificate/certificate/scorelist",
                    "成绩单" to "/certificate/certificate/recordlist",
                )) {
                    val raw = postForm(path, mapOf("userid" to current.uid, "page" to "1", "rows" to "20"))
                    val obj = parseObject(raw) ?: continue
                    val rows = obj["rows"] as? JsonArray ?: continue
                    rows.forEachIndexed { idx, el ->
                        val o = el as? JsonObject ?: return@forEachIndexed
                        val title = o.str("name") ?: o.str("title") ?: o.str("certificateName") ?: "$label #${idx + 1}"
                        val score = o.str("score") ?: o.str("credit") ?: o.str("num") ?: ""
                        val time = o.str("createTime") ?: o.str("createtime") ?: o.str("issueTime") ?: ""
                        out += "$label·$title" to listOf(score, time).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "已获得" }
                    }
                }
                CampusResult.Success(out)
            } catch (e: Exception) {
                CampusResult.Failure("获取学分失败：${e.message ?: e::class.java.simpleName}", e)
            }
        }
    }

    private fun postForm(path: String, params: Map<String, String>): String {
        val form = FormBody.Builder().apply { params.forEach { (k, v) -> add(k, v) } }.build()
        val builder = Request.Builder()
            .url("$BASE$path")
            .header("User-Agent", UA)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("Origin", BASE)
            .header("Referer", "$BASE/activity/myactivity.html")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
        return http.newCall(builder.build()).execute().use { it.body?.string().orEmpty() }
    }

    private fun parseObject(raw: String): JsonObject? =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()

    data class PollState(val loggedIn: Boolean, val message: String)

    companion object {
        private const val BASE = "https://www.5idream.net"
        private const val SERVICE = "daomeng"
        private const val KEY_TOKEN = "web_token"
        private const val KEY_UID = "web_uid"
        private const val KEY_NAME = "web_name"
        private const val UA = "Mozilla/5.0 (Linux; Android 15; 23127PN0CC) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}

/** 纯函数解析（可离线单测） */
object DaomengWebParsing {
    private val statusMap = mapOf(
        "1" to "审核流程中", "2" to "规划中", "3" to "报名中", "4" to "等待开始",
        "5" to "进行中", "6" to "已结束", "7" to "已取消",
    )
    private val reviewMap = mapOf("1" to "审核中", "2" to "审核成功", "3" to "审核驳回", "5" to "待部落审核", "6" to "待院级审核", "7" to "待校级审核")

    fun qrPayload(qrCodeUrl: String, qrType: String): String =
        "{\"qrCode\":\"${qrCodeUrl.replace("\"", "\\\"")}\",\"qrType\":\"$qrType\"}"

    fun parseJsonp(text: String): JsonObject? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { CampusHttp.json.parseToJsonElement(text.substring(start, end + 1)).jsonObject }.getOrNull()
    }

    fun parseMyActivities(arr: JsonArray): List<DaomengActivity> = arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val statusCode = o.str("status").orEmpty()
        val statusText = statusMap[statusCode] ?: o.str("statusText").orEmpty().ifBlank { "状态 $statusCode" }
        val review = reviewMap[o.str("reviewstatus").orEmpty()]
        DaomengActivity(
            aid = id,
            name = o.str("name") ?: o.str("activityName") ?: "未命名活动",
            statusText = if (statusCode == "1" && !review.isNullOrBlank()) review else statusText,
            credit = o.str("credit") ?: "",
            score = o.str("score") ?: "",
            organizer = o.str("tribename") ?: o.str("organizerName") ?: "",
            startTime = formatDate(o.str("startdate") ?: o.str("starttime")),
            endTime = formatDate(o.str("enddate") ?: o.str("endtime")),
            canJoin = false,
        )
    }

    private fun formatDate(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val num = raw.toLongOrNull() ?: return raw
        val ms = if (num < 10_000_000_000L) num * 1000 else num
        return SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ms))
    }


    fun parseActivityDetail(raw: JsonObject): DaomengActivityDetail {
        val name = raw.str("name") ?: "未命名活动"
        val statusCode = raw.str("status").orEmpty()
        val review = reviewMap[raw.str("reviewstatus").orEmpty()]
        val statusText = if (statusCode == "1" && !review.isNullOrBlank()) review else (statusMap[statusCode] ?: raw.str("statusText").orEmpty().ifBlank { if (statusCode.isBlank()) "" else "状态 $statusCode" })
        fun fmt(rawKey: String): String = formatDate(raw.str(rawKey))
        val maxRaw = raw.str("joinmaxnum") ?: ""
        val joinNum = raw.str("joinnum")?.toIntOrNull() ?: 0
        val quotaText = when {
            maxRaw == "-1" -> "不限人数（已报 $joinNum）"
            maxRaw.isNotBlank() -> {
                val team = raw.str("joinmethod") == "2"
                val max = maxRaw.toIntOrNull() ?: 0
                (if (team) "限 $max 个团队" else "限 $max 人") + "（已报 $joinNum）"
            }
            else -> ""
        }
        // listScore 可能把同一积分项拆成多条（如 学业促进 1.00/2.00/3.00/4.00 分），按名称合并展示更紧凑
        val creditItems = (raw["listScore"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.mapNotNull { s ->
                val amount = s.str("unitcount")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val unit = s.str("unit")?.takeIf { it.isNotBlank() }
                    ?: s.str("account_name")?.takeIf { it.isNotBlank() }
                    ?: "积分"
                val name = s.str("name").orEmpty()
                Triple(name, amount, unit)
            }
            .orEmpty()
        val credits = creditItems.groupBy({ it.first }, { it.second to it.third }).entries.joinToString("、") { (name, list) ->
            val amounts = list.map { it.first }.distinct()
            val unit = list.firstOrNull()?.second.orEmpty()
            val amountText = if (amounts.size == 1) amounts.first() else amounts.joinToString("/")
            if (name.isBlank()) "$amountText $unit" else "$name $amountText $unit"
        }
        val labels = (raw["activityLabelList"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.str("labelname")?.takeIf { n -> n.isNotBlank() } }
            ?.joinToString("、")
            .orEmpty()
        val signUpId = raw.str("signUpId") ?: raw.str("signupid") ?: ""
        val signedUp: Boolean? = when {
            signUpId.isNotBlank() -> true
            else -> when (raw.str("injoin")) {
                "1" -> true
                "0" -> false
                else -> null
            }
        }
        return DaomengActivityDetail(
            aid = raw.str("id") ?: "",
            name = name,
            statusText = statusText,
            startTime = fmt("startdate"),
            endTime = fmt("enddate"),
            joinStartTime = fmt("joinstartdate"),
            joinEndTime = fmt("joinenddate"),
            address = raw.str("address")?.takeIf { it.isNotBlank() } ?: "暂无",
            organizer = raw.str("tribename")?.takeIf { it.isNotBlank() } ?: raw.str("organizerName").orEmpty(),
            school = raw.str("schoolname").orEmpty(),
            college = raw.str("collegename").orEmpty(),
            category = listOfNotNull(
                raw.str("catalog1name")?.takeIf { it.isNotBlank() },
                raw.str("catalog2name")?.takeIf { it.isNotBlank() },
            ).joinToString(" / "),
            labels = labels,
            quotaText = quotaText,
            creditText = credits,
            content = cleanHtml(raw.str("content").orEmpty()).take(4000),
            joinTip = cleanHtml(raw.str("jointip").orEmpty()).take(800),
            signedUp = if (signedUp == null && signUpId.isNotBlank()) true else signedUp,
            signUpId = signUpId,
        )
    }

    private fun cleanHtml(input: String): String {
        if (input.isBlank()) return ""
        var t = input
        t = Regex("(?i)<br\\s*/?>").replace(t, "\n")
        t = Regex("(?i)</p\\s*>").replace(t, "\n")
        t = Regex("(?i)<script[\\s\\S]*?</script>|<style[\\s\\S]*?</style>").replace(t, "")
        t = Regex("<[^>]+>").replace(t, "")
        t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        t = t.replace("\u00A0", " ").replace("\u3000", " ")
        return t.lines().map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")
    }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
