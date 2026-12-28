package com.campushub.service.contract

/**
 * 协议就绪度，而不是“功能是否已写完”：
 * - REFERENCE_READY：公开协议/参考实现齐全，可直接接入
 * - PARTIAL：有公开参考但需要按学校/机型补参数或实测
 * - CAPTURE_REQUIRED：公开资料不足，需要连手机抓包确认
 */
enum class Readiness(val label: String) {
    REFERENCE_READY("参考就绪"),
    PARTIAL("部分就绪"),
    CAPTURE_REQUIRED("需抓包"),
}

data class Capability(
    val id: String,
    val title: String,
    val detail: String,
    val readiness: Readiness,
)
