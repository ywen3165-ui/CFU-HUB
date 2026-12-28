package com.campushub.service.tmall.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** 饮水机二维码解析与 mtop 业务响应解析（纯函数，便于单测） */
object TmallParsing {
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }
    private val RE_TMXY = Regex("""tmxy(\d{10,20})""")
    private val RE_BARE = Regex("""^\s*(\d{9,20})\s*$""")

    /**
     * 解析饮水机二维码/编号。实测二维码原文形如
     * `https://share.confong.cn/xh?id=tmxy869451084947543`；也接受裸 `tmxy...` 与纯数字资源号。
     */
    fun parseQr(text: String): TmallScannedCode? {
        val raw = text.trim()
        if (raw.isEmpty()) return null
        val fromQuery = if ('?' in raw) {
            raw.substringAfter('?').substringBefore('#').split('&').firstNotNullOfOrNull { pair ->
                val key = pair.substringBefore('=')
                if (key == "id" || key == "deviceCode") pair.substringAfter('=', "") else null
            }?.trim().orEmpty()
        } else {
            ""
        }
        val code = when {
            fromQuery.isNotBlank() -> fromQuery
            RE_TMXY.containsMatchIn(raw) -> "tmxy" + RE_TMXY.find(raw)!!.groupValues[1]
            RE_BARE.matches(raw) -> RE_BARE.find(raw)!!.groupValues[1]
            else -> return null
        }
        // 从 URL 参数里拿到的也可能只是数字或者带 tmxy；若是纯数字也算资源号
        if (code.startsWith("tmxy") && !Regex("""tmxy\d{10,20}""").matches(code)) return null
        if (!code.startsWith("tmxy") && !Regex("""\d{9,20}""").matches(code)) return null
        return TmallScannedCode(raw = raw, code = code)
    }

    /**
     * `general.device.info` 响应：`{ "data": { "data": { "deviceResponse": {...}, "bizTimeConfig": {...} } } }`
     */
    fun parseDeviceInfo(body: String, query: String): TmallWaterDevice? {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val inner = (root["data"] as? JsonObject)?.get("data") as? JsonObject ?: return null
        val d = inner["deviceResponse"] as? JsonObject ?: return null
        val biz = inner["bizTimeConfig"] as? JsonObject
        fun s(o: JsonObject?, key: String): String = (o?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
        fun b(o: JsonObject?, key: String, def: Boolean): Boolean {
            val p = o?.get(key) as? JsonPrimitive ?: return def
            return p.booleanOrNull ?: p.contentOrNull?.let { it.equals("true", ignoreCase = true) } ?: def
        }
        return TmallWaterDevice(
            query = query,
            resNo = s(d, "deviceCode").ifBlank { query },
            deviceId = s(d, "deviceId"),
            name = s(d, "deviceName").ifBlank { "饮水机" },
            address = s(d, "address"),
            building = s(d, "buildingName"),
            campus = s(d, "campusAreaName"),
            online = !s(d, "onlineStatus").equals("OFFLINE", ignoreCase = true),
            canUse = b(d, "deviceCanUse", true),
            inBusinessTime = b(biz, "isInBusinessTime", true),
            runningStatus = s(d, "runningStatus"),
            faultText = s(d, "faultInfo").ifBlank {
                if (s(d, "faultStatus") == "WELL_FUNCTIONING") "" else s(d, "errorMsg")
            },
        )
    }

    /** `device.water.start` 响应：`data.isvOrderId` / `data.shareServiceInfoId` */
    fun parseStartResult(body: String): TmallStartResult {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        val data = root?.get("data") as? JsonObject
        fun s(key: String): String = (data?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
        return TmallStartResult(
            isvOrderId = s("isvOrderId"),
            serviceInfoId = s("shareServiceInfoId"),
            raw = body,
        )
    }
}
