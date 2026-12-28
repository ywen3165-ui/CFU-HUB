package com.campushub.service.tmall.protocol

/** 饮水机二维码/设备号的解析结果 */
data class TmallScannedCode(
    val raw: String,
    /** 二维码里的编号：`tmxy...`（十多位）或纯数字资源号（如 630102040） */
    val code: String,
) {
    /** 去掉 tmxy 前缀后的设备 ID（纯数字资源号时为 null） */
    val deviceId: String?
        get() = if (code.startsWith("tmxy")) code.removePrefix("tmxy").takeIf { it.isNotBlank() } else null
}

/** 饮水机详情（`general.device.info`） */
data class TmallWaterDevice(
    val query: String,
    /** 资源号（水机编号）——`device.water.start` 的 deviceId 就是它 */
    val resNo: String,
    /** 真设备 ID（与 resNo 无算术关系） */
    val deviceId: String,
    val name: String,
    val address: String,
    val building: String,
    val campus: String,
    val online: Boolean,
    val canUse: Boolean,
    val inBusinessTime: Boolean,
    val runningStatus: String,
    val faultText: String,
) {
    val unlockable: Boolean
        get() = canUse && online && inBusinessTime && faultText.isBlank()

    val location: String
        get() = listOf(building, address).filter { it.isNotBlank() }.distinct().joinToString(" · ")
}

/** 解锁/开阀结果（`device.water.start`） */
data class TmallStartResult(
    val isvOrderId: String,
    val serviceInfoId: String,
    val raw: String,
)

/** 已保存到本机的饮水机（只存公开设备信息，不存凭据） */
data class TmallSavedDevice(
    val resNo: String,
    val deviceId: String,
    val name: String,
    val location: String,
    val lastUsedAt: Long,
)
