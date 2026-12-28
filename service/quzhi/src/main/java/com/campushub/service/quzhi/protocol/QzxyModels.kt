package com.campushub.service.quzhi.protocol

import kotlinx.serialization.Serializable
import java.security.MessageDigest

/** 趣智校园登录会话（对应官方 `loginCode` 等认证字段） */
@Serializable
data class QzxySession(
    val loginCode: String,
    val userId: String,
    val accountId: String,
    val projectId: String,
    val telephone: String,
    val name: String = "",
)

data class QzxyWallet(
    val money: String,
    val realMoney: String,
    val givenMoney: String,
)

/** 洗澡使用码：热水器物理键盘上输入的 8 位码（后三位固定为手机号后三位） */
data class QzxyUseCode(
    /** 没领过使用码时为 null（不是空串） */
    val code: String?,
    val enabled: Boolean,
    val randomSuffix: String,
    val startTime: String,
    /** 今天是否还能领取/重新领取（resetAvailability：1=能，0=不能） */
    val canResetToday: Boolean,
    val resetUnavailableMark: String,
)

/** 「换一个」返回的候选码（未生效，需再确认领取） */
data class QzxyUseCodeCandidate(
    val code: String,
    /** 今日剩余可换次数（每天 20 次） */
    val remainTimes: Int,
)

data class QzxyDeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val snCode: String,
    val macAddress: String,
    val withholdMoney: Double,
    val onlineStatusId: Int,
    val projectId: String,
    val bigTypeId: Int,
    val smallTypeId: Int,
    val communicationTypeId: Int,
    val isBle: Boolean,
) {
    /** 实测联网吹风机 bigTypeId=7、communicationTypeId=5；以设备详情为准 */
    val isDryer: Boolean get() = bigTypeId == 7
}

/** downRateResult 的确认结果 */
data class QzxyOpenResult(
    val orderNo: String?,
    val state: Int,
    val result: Int,
    val preDeductMoney: Double,
    val consumeDate: String,
    val autoDisConTime: Int?,
)

data class QzxyActiveOrder(
    val orderNo: String?,
    val state: Int,
    val snCode: String,
    val isOwner: Boolean,
    val errorCode: Int = 0,
)

data class QzxyConsumeResult(
    val orderNo: String,
    val consumeMoneyLi: Double,
    val consumeTime: String,
) {
    /** consumeMoney 单位是厘（1 元 = 1000 厘） */
    val consumeYuan: Double get() = consumeMoneyLi / 1000.0
}

data class QzxyBill(
    val orderId: String,
    val consumeDate: String,
    val consumeMoney: String,
    val description: String,
)

data class QzxyMode(
    val modeId: String,
    val modeName: String,
    val modeMoneyYuan: Double,
    val modeTimeQuantity: Int,
    val modeTimeMinute: String,
)

data class QzxyProject(
    val projectId: String,
    val projectName: String,
    val accountId: String,
)

object QzxyCrypto {
    /** 密码：MD5 后取后 10 位并大写 */
    fun encryptPassword(password: String): String {
        val md5 = md5Hex(password)
        return if (md5.length >= 10) md5.substring(md5.length - 10).uppercase() else md5.uppercase()
    }

    /** 短信验证码签名：MD5(手机号前 3 位 + 后 4 位 + "klcx") */
    fun smsSecret(telephone: String): String {
        val phone = telephone.trim()
        val head = phone.take(3)
        val tail = phone.takeLast(4)
        return md5Hex(head + tail + "klcx")
    }

    fun md5Hex(value: String): String = MessageDigest.getInstance("MD5")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    const val PHONE_SYSTEM = "android"
    const val VERSION = "6.5.28"

    /** 认证参数：telephone 与 telPhone 必须同时传（值相同），GET/POST 都要带 */
    fun authParams(session: QzxySession): LinkedHashMap<String, String> = linkedMapOf(
        "loginCode" to session.loginCode,
        "userId" to session.userId,
        "accountId" to session.accountId,
        "projectId" to session.projectId,
        "telephone" to session.telephone,
        "telPhone" to session.telephone,
        "phoneSystem" to PHONE_SYSTEM,
        "version" to VERSION,
    )
}
