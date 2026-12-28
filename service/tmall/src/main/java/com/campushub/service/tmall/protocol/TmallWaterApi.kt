package com.campushub.service.tmall.protocol

/**
 * 天猫校园直饮水业务接口（全部走 mtop）。
 *
 * 命名陷阱（实测）：二维码 `tmxy869451084947543` → 去前缀是设备 ID `869451084947543`；
 * 但 `device.water.start` 的 `deviceId` 要的是**资源号 resNo**（如 630102040），
 * 两者无算术关系，必须先用 `general.device.info` 查到 `deviceCode`（= resNo）。
 */
class TmallWaterApi(private val client: TmallMtopClient) {

    /** 设备详情（二维码编号 `tmxy...` 或资源号均可作为 query） */
    suspend fun deviceInfo(query: String): TmallWaterDevice {
        val inner = TmallJson.stringify(
            linkedMapOf(
                "isv" to ISV,
                "businessType" to BUSINESS_TYPE,
                "resNo" to query,
                "paymentChannel" to PAYMENT_CHANNEL,
            ),
        )
        // 包装式：requestType + requestJson（扁平会返回 999）
        val body = client.call(
            API_DEVICE_INFO,
            linkedMapOf("requestType" to "DEVICE_INFO_GET", "requestJson" to inner),
        )
        return TmallParsing.parseDeviceInfo(body, query)
            ?: throw IllegalStateException("设备信息解析失败（响应结构可能变化）")
    }

    /**
     * 解锁接水（服务端建单并让设备开锁）。
     * 参数为扁平的 `{deviceId: resNo, paymentChannel: TMXY_APP, deviceConsumeSourceStr: FAST_START}`。
     * 解锁后还需人到饮水机按「开始/出水」键才会出水；不按则超时按 0 元自动结单。
     */
    suspend fun start(resNo: String, source: String = "FAST_START"): TmallStartResult {
        val body = client.call(
            API_WATER_START,
            linkedMapOf(
                "deviceId" to resNo,
                "paymentChannel" to PAYMENT_CHANNEL,
                "deviceConsumeSourceStr" to source,
            ),
        )
        return TmallParsing.parseStartResult(body)
    }

    /**
     * 暂停/结束接水并结单。
     * 参考项目标注该接口未真机验证（字段按同族扁平风格），成功与否以服务端响应为准；
     * 暂停后 `device.water.resume` 不可用（appKey 无此入口），再次使用需重新 start。
     */
    suspend fun stop(resNo: String, isvOrderId: String = "") {
        val fields = linkedMapOf<String, Any?>(
            "deviceId" to resNo,
            "paymentChannel" to PAYMENT_CHANNEL,
        )
        if (isvOrderId.isNotBlank()) fields["isvOrderId"] = isvOrderId
        client.call(API_WATER_STOP, fields)
    }

    companion object {
        const val ISV = "CAMPUS"
        const val BUSINESS_TYPE = "WASH_AND_CARE"
        const val PAYMENT_CHANNEL = "TMXY_APP"
        const val DEVICE_DRINKING = "DRINKING_MACHINE"

        const val API_DEVICE_INFO = "mtop.tmall.campus.share.applet.general.device.info"
        const val API_WATER_START = "mtop.tmall.campus.share.applet.device.water.start"
        const val API_WATER_STOP = "mtop.tmall.campus.share.applet.device.water.stop"
    }
}
