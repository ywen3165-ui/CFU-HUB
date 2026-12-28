package com.campushub.service.shandong.protocol

import kotlinx.serialization.Serializable

@Serializable
data class ShandongSession(
    val token: String,
    val satoken: String = "",
    val userId: String = "",
    val schoolCode: String = "",
    val userName: String = "",
    val phone: String = "",
)

data class ShandongCaptcha(
    val token: String,
    val bgUrl: String,
    val pieceUrl: String,
)

/** 通用只读数据行：把接口数据整理成「字段 -> 值」供界面展示 */
data class ShandongRows(
    val rows: List<Pair<String, String>>,
)

/** 一条阳光跑记录（已格式化为界面文案） */
data class ShandongRunRecord(
    val time: String,
    val distance: String,
    val duration: String,
    val pace: String,
    val steps: String,
    val status: String,
    val valid: Boolean,
)

/** 一个校园围栏（已格式化为界面文案） */
data class ShandongFence(
    val name: String,
    val campus: String,
    val open: Boolean,
    val requirement: String,
    val center: String,
    val hours: String,
)
