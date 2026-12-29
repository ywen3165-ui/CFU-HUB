package com.campushub.service.wanxiao.protocol

import kotlinx.serialization.Serializable

/** 完美校园登录态；token 即握手 session（YKT 一卡通接口认这个） */
@Serializable
data class WanxiaoSession(
    val phone: String,
    val deviceId: String,
    val token: String,
    val userId: String = "",
    val name: String = "",
    val ecardCustomerId: String = "",
    val customerId: String = "",
    /** 虚拟卡指纹卡序列号（登录响应 bindEcardInfo.param.scardsnr），如 12345678 */
    val scardsnr: String = "",
    val asn: String = "",
)

/** 校园码（17 开头 26 位动态码）生成结果 */
data class WanxiaoCampusCode(
    /** 直接编码成二维码的 26 位码："17" + 19 位码 + 5 位 MAC */
    val code: String,
    /** 码的 3 分钟步长窗口起点（毫秒，服务器校准时间），便于界面倒计时 */
    val windowStartMillis: Long,
    val windowEndMillis: Long,
    val cardsnr: String,
)

data class WanxiaoCardInfo(
    val name: String = "",
    val studentNo: String = "",
    val cardNo: String = "",
    val balance: Double? = null,
    val rawHint: String = "",
)

data class WanxiaoTrade(
    val description: String,
    val amount: Double,
    val termName: String,
    val time: String,
)
