package com.campushub.service.quzhi.protocol

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 洗澡使用码响应解析（字段口径见 docs/protocol/quzhi.md「洗澡使用码」） */
object QzxyUseCodeParsing {
    fun parseUseCode(obj: JsonObject): QzxyUseCode {
        fun str(key: String): String? = (obj[key] as? JsonPrimitive)?.contentOrNull
        return QzxyUseCode(
            // 没领过使用码时服务端返回 null（不是空串）
            code = str("useCode")?.takeIf { it.isNotBlank() },
            enabled = str("useCodeStatus")?.toDoubleOrNull()?.toInt() == 1,
            randomSuffix = str("useCodeRandom").orEmpty(),
            startTime = str("useCodeStartTime").orEmpty(),
            // resetAvailability：1=今天还能领取，0=不能；字段缺失按可领取处理，让请求自己报错
            canResetToday = str("resetAvailability")?.let { it != "0" } ?: true,
            resetUnavailableMark = str("resetAvailabilityWarMark").orEmpty(),
        )
    }

    fun parseCandidate(obj: JsonObject?): QzxyUseCodeCandidate? {
        if (obj == null) return null
        fun str(key: String): String? = (obj[key] as? JsonPrimitive)?.contentOrNull
        val code = str("useCode")?.takeIf { it.isNotBlank() } ?: return null
        return QzxyUseCodeCandidate(
            code = code,
            remainTimes = str("remainTimes")?.toDoubleOrNull()?.toInt() ?: 0,
        )
    }
}
