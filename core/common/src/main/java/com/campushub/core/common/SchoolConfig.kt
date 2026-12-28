package com.campushub.core.common

/**
 * 当前适配的学校。学校相关的接口、打卡规则、设备归属都以这里为入口，
 * 值来自 2026-12-26 学习通抓包（docs/protocol/chaoxing-2026-12-26.md）。
 */
object SchoolConfig {
    const val SCHOOL_NAME = "赤峰大学"
    const val CAMPUS = "本部"

    /** 学习通机构号（fid） */
    const val CHAOXING_FID = "345978"

    /** 学习通首页「学生课表」入口的学校 incode */
    const val CHAOXING_INCODE = "cfxyxs"

    /** 学校教务系统（强智 admin 接口） */
    const val JW_HOST = "cxjw.cfu.edu.cn"
    const val JW_SSO_APP_ID = "20850530"
}
