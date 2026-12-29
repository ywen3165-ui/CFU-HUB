package com.campushub.service.tmall.protocol

import com.campushub.core.common.CampusResult
import com.campushub.core.data.CredentialStore
import com.campushub.core.network.CampusHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

/**
 * 天猫校园客户端（直饮水接水）。
 *
 * 登录态 = 官方天猫校园 App 的 WebView Cookie（关键：`.confong.cn` 域的 `cookie2`，约 24 天过期）。
 * 参考项目（TMallKey）证实没有可纯协议实现的登录：产生会话的路径都要天猫校园 appkey/appid +
 * SecurityGuard 签名。因此本客户端采用**导入 Cookie** 的方式：
 *  - UI 里粘贴包含 `cookie2` 的 Cookie 字符串（来自抓包/官方 App 导出的 Cookie 头）
 *  - 经 Android Keystore 加密保存在本机；首次 mtop 调用会自动完成 `_m_h5_tk` 握手并刷新保存。
 *
 * 饮水设备（扫码导入）、当前解锁订单只在内存/本机保存；解锁操作需本人点击确认。
 */
class TmallClient(
    private val credentials: CredentialStore,
    private val http: OkHttpClient = CampusHttp.createClient("tmall"),
) {
    @Volatile
    var session: Map<String, String>? = null
        private set

    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    /** 恢复本机保存的登录态 Cookie；没有返回 null */
    suspend fun restore(): Map<String, String>? {
        val raw = credentials.get(SERVICE, KEY_COOKIES) ?: return null
        val map = decodeCookies(raw) ?: return null
        if (map.isEmpty()) return null
        session = map
        return map
    }

    /** 导入 Cookie（支持 Cookie 头/多行 Set-Cookie/JSON）；至少需要 cookie2 */
    suspend fun importCookies(raw: String): CampusResult<Map<String, String>> {
        val parsed = TmallCookieImport.parse(raw)
        if (parsed.isEmpty()) {
            return CampusResult.Failure("没有解析到 Cookie，请粘贴包含 cookie2=... 的 Cookie 字符串")
        }
        if (parsed["cookie2"].isNullOrBlank()) {
            return CampusResult.Failure("缺少 cookie2：请复制已登录天猫校园请求头里的完整 Cookie（需含 .confong.cn 域的 cookie2）")
        }
        credentials.put(SERVICE, KEY_COOKIES, encodeCookies(parsed))
        session = parsed
        return CampusResult.Success(parsed)
    }

    /**
     * 网页登录实验用：导入前先用一次真实 mtop 调用校验会话有效性，
     * 避免把匿名 cookie2（未登录访问也会下发）保存成“已登录”。
     * 校验通过后才落盘并更新 [session]。
     */
    suspend fun importCookiesVerified(raw: String): CampusResult<Map<String, String>> {
        val parsed = TmallCookieImport.parse(raw)
        if (parsed.isEmpty()) {
            return CampusResult.Failure("没有解析到 Cookie，请粘贴包含 cookie2=... 的 Cookie 字符串")
        }
        if (parsed["cookie2"].isNullOrBlank()) {
            return CampusResult.Failure("缺少 cookie2：请复制已登录天猫校园请求头里的完整 Cookie（需含 .confong.cn 域的 cookie2）")
        }
        val jar = LinkedHashMap(parsed)
        val mtop = TmallMtopClient(jar, http)
        try {
            // 用一个必然不存在的设备号探测：只要能通过登录态校验（业务错误如 UNKNOWN_DEVICE 也算通过）即有效
            val inner = TmallJson.stringify(
                linkedMapOf(
                    "isv" to TmallWaterApi.ISV,
                    "businessType" to TmallWaterApi.BUSINESS_TYPE,
                    "resNo" to "000000000",
                    "paymentChannel" to TmallWaterApi.PAYMENT_CHANNEL,
                ),
            )
            mtop.call(
                TmallWaterApi.API_DEVICE_INFO,
                linkedMapOf("requestType" to "DEVICE_INFO_GET", "requestJson" to inner),
            )
        } catch (e: TmallMtopException) {
            if (e.code == "NETWORK_ERROR") {
                return CampusResult.Failure("校验登录态失败：${e.detail.ifBlank { "请检查网络后重试" }}", e)
            }
            if (e.loginExpired) {
                return CampusResult.Failure(
                    "未获取到有效的天猫校园登录态（网页登录可能只拿到了匿名 cookie2），请改用「导入登录态（Cookie）」",
                    e,
                )
            }
            // 其他业务错误（如未知设备/参数提示）说明登录态本身已被服务端接受，继续保存
        } catch (e: Exception) {
            return CampusResult.Failure("校验登录态失败：${e.message ?: e::class.java.simpleName}", e)
        }
        credentials.put(SERVICE, KEY_COOKIES, encodeCookies(jar))
        session = LinkedHashMap(jar)
        return CampusResult.Success(jar)
    }

    /** 只清除登录态，保留已导入的饮水机列表 */
    suspend fun logout() {
        session = null
        credentials.remove(SERVICE, KEY_COOKIES)
    }

    private suspend fun <T> withApi(block: suspend (TmallWaterApi) -> T): CampusResult<T> {
        val current = session ?: restore()
            ?: return CampusResult.Failure("请先导入天猫校园登录态（Cookie）")
        val jar = LinkedHashMap(current)
        val mtop = TmallMtopClient(jar, http)
        val api = TmallWaterApi(mtop)
        try {
            val result = block(api)
            persistCookiesIfChanged(current, jar)
            return CampusResult.Success(result)
        } catch (e: TmallMtopException) {
            persistCookiesIfChanged(current, jar)
            return CampusResult.Failure(e.human(), e)
        } catch (e: Exception) {
            persistCookiesIfChanged(current, jar)
            return CampusResult.Failure(e.message ?: e::class.java.simpleName, e)
        }
    }

    private suspend fun persistCookiesIfChanged(old: Map<String, String>, now: Map<String, String>) {
        if (now == old) return
        runCatching {
            credentials.put(SERVICE, KEY_COOKIES, encodeCookies(now))
            session = LinkedHashMap(now)
        }
    }

    /** 解析二维码/设备号并查询设备详情（不自动保存；保存见 [rememberDevice]） */
    suspend fun queryDevice(input: String): CampusResult<TmallWaterDevice> {
        val scanned = TmallParsing.parseQr(input)
            ?: return CampusResult.Failure("无法识别设备二维码或编号（应为 tmxy… 或 9-20 位数字设备号）")
        return withApi { api -> api.deviceInfo(scanned.code) }
    }

    /** 解锁接水（服务端建单 + 开锁）；之后需人在饮水机上按「开始/出水」键 */
    suspend fun unlock(device: TmallSavedDevice, source: String = "FAST_START"): CampusResult<TmallStartResult> =
        withApi { api -> api.start(device.resNo, source) }

    /** 暂停/结束接水（water.stop） */
    suspend fun stop(resNo: String, isvOrderId: String): CampusResult<Unit> =
        withApi { api -> api.stop(resNo, isvOrderId) }

    // ---- 本机设备列表 ----

    suspend fun devices(): List<TmallSavedDevice> {
        val raw = credentials.get(SERVICE, KEY_DEVICES) ?: return emptyList()
        val arr = runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val resNo = o.str("resNo")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            TmallSavedDevice(
                resNo = resNo,
                deviceId = o.str("deviceId").orEmpty(),
                name = o.str("name").orEmpty().ifBlank { "饮水机" },
                location = o.str("location").orEmpty(),
                lastUsedAt = o.str("lastUsedAt")?.toLongOrNull() ?: 0L,
            )
        }.distinctBy { it.resNo }.sortedByDescending { it.lastUsedAt }
    }

    /** 保存/更新设备（最多 30 台；已有设备保留上次使用时间） */
    suspend fun rememberDevice(device: TmallWaterDevice): CampusResult<List<TmallSavedDevice>> {
        val list = devices().toMutableList()
        val idx = list.indexOfFirst { it.resNo == device.resNo }
        if (idx < 0 && list.size >= MAX_DEVICES) {
            return CampusResult.Failure("已保存 $MAX_DEVICES 台饮水机，请先移除一台再导入")
        }
        val old = list.getOrNull(idx)
        val entry = TmallSavedDevice(
            resNo = device.resNo,
            deviceId = device.deviceId.ifBlank { old?.deviceId.orEmpty() },
            name = device.name.ifBlank { old?.name ?: "饮水机" },
            location = device.location.ifBlank { old?.location.orEmpty() },
            lastUsedAt = old?.lastUsedAt ?: 0L,
        )
        if (idx >= 0) list[idx] = entry else list.add(entry)
        val saved = list.sortedByDescending { it.lastUsedAt }
        saveDevices(saved)
        return CampusResult.Success(saved)
    }

    suspend fun touchDevice(resNo: String): List<TmallSavedDevice> {
        val list = devices().map { if (it.resNo == resNo) it.copy(lastUsedAt = System.currentTimeMillis()) else it }
            .sortedByDescending { it.lastUsedAt }
        saveDevices(list)
        return list
    }

    suspend fun removeDevice(resNo: String): List<TmallSavedDevice> {
        val list = devices().filter { it.resNo != resNo }
        saveDevices(list)
        return list
    }

    private suspend fun saveDevices(list: List<TmallSavedDevice>) {
        val arr = buildJsonArray {
            list.forEach { d ->
                add(
                    buildJsonObject {
                        put("resNo", d.resNo)
                        put("deviceId", d.deviceId)
                        put("name", d.name)
                        put("location", d.location)
                        put("lastUsedAt", d.lastUsedAt)
                    },
                )
            }
        }
        credentials.put(SERVICE, KEY_DEVICES, arr.toString())
    }

    private fun encodeCookies(map: Map<String, String>): String =
        buildJsonObject { map.forEach { (k, v) -> put(k, v) } }.toString()

    private fun decodeCookies(raw: String): Map<String, String>? = runCatching {
        val obj = json.parseToJsonElement(raw) as? JsonObject ?: return null
        obj.entries.associate { (k, v) -> k to ((v as? JsonPrimitive)?.contentOrNull.orEmpty()) }
    }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    companion object {
        private const val SERVICE = "tmall"
        private const val KEY_COOKIES = "water_cookies"
        private const val KEY_DEVICES = "water_devices"
        const val MAX_DEVICES = 30
    }
}
