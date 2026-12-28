package com.campushub.service.daomeng.protocol

data class DaomengSession(
    val uid: String,
    val token: String,
    val name: String,
)

data class DaomengActivity(
    val aid: String,
    val name: String,
    val statusText: String,
    val credit: String,
    val score: String,
    val organizer: String,
    val startTime: String,
    val endTime: String,
    val canJoin: Boolean,
)

data class DaomengPoints(
    val text: String,
    val label: String,
    val cardName: String,
    val schoolRank: String,
    val practiceNumber: String,
)

/** 校内活动详情（Web 端 /activity/activity/activityrepublish） */
data class DaomengActivityDetail(
    val aid: String,
    val name: String,
    val statusText: String,
    val startTime: String,
    val endTime: String,
    val joinStartTime: String,
    val joinEndTime: String,
    val address: String,
    val organizer: String,
    val school: String,
    val college: String,
    val category: String,
    val labels: String,
    val quotaText: String,
    val creditText: String,
    val content: String,
    val joinTip: String,
    /** 当前账号报名状态：true 已报名 / false 未报名 / null 接口未返回 */
    val signedUp: Boolean? = null,
    val signUpId: String = "",
)
