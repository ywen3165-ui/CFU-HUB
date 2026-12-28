package com.campushub.service.chaoxing

import com.campushub.service.contract.CampusService
import com.campushub.service.contract.Capability
import com.campushub.service.contract.Readiness
import com.campushub.service.contract.ServiceDescriptor
import com.campushub.core.data.CredentialStore
import com.campushub.service.chaoxing.protocol.ChaoxingClient
import com.campushub.service.chaoxing.protocol.ChaoxingCookieJar
import com.campushub.service.chaoxing.protocol.ChaoxingSessionStore
import com.campushub.service.contract.SessionState
import org.koin.dsl.module

class ChaoxingService(private val client: ChaoxingClient) : CampusService {
    override val descriptor = ServiceDescriptor(
        id = "chaoxing",
        name = "学习通",
        glyph = "学",
        accentArgb = 0xFFE8633F,
        category = "学习",
        summary = "课表、课程、作业、考试、收件箱与签到统一管理",
        capabilities = listOf(
            Capability("timetable", "课表", "赤峰大学教务周课表：openRecentApp→xxtlogin→login2→getKbxx SSO、周次/节次、getXskb 合并连续节次，支持上一周/本周/下一周（真机已验证）", Readiness.REFERENCE_READY),
            Capability("courses", "我的课程", "课程列表、章节结构与课程资料", Readiness.REFERENCE_READY),
            Capability("assignments", "作业", "课程作业列表、多题作业详情（逐题分页：单选/多选/判断/填空/简答）；本人确认后逐题保存并交卷，简答支持文字、拍照/相册多图、文件附件与录音，待批阅作业支持「修改答案」重交；已用自建测试作业（AutoTestAll 4 题）真机提交与修改重交成功", Readiness.REFERENCE_READY),
            Capability("exams", "考试", "课程考试列表与状态；在线作答暂未实现", Readiness.PARTIAL),
            Capability("inbox", "收件箱", "近 30 天通知（pullNoticeData_v2）", Readiness.REFERENCE_READY),
            Capability("checkin", "签到", "普通 / 签到码 / 手势 / 位置 / 二维码等本人签到；普通与签到码已自建课程真机提交成功，其余类型同一链路未实测", Readiness.REFERENCE_READY),
            Capability("evening", "晚点名打卡", "智慧学工查寝定位打卡（22:30–23:30）：状态/时段/批次/查寝范围/拍照或人脸要求真机已验证；定位打卡提交按前端 JS 实现，待 22:30 时间窗内实测", Readiness.PARTIAL),
        ),
        sourceRefs = listOf(
            "DanMo661/xuexitong-cli",
            "flutter_chaoxing (pub.dev)",
            "huverse/SuperXD",
            "25lwww/HBPU-Hub",
        ),
        notes = "通用协议移植自 SuperXD / course_helper：登录、我的课程、课堂签到（普通 / 手势 / 签到码 / 位置 / 二维码预检）、学习通课表；签到仅在本人确认后提交，不做批量代签、后台自动签或模拟定位。拍照/人脸/滑块验证暂不支持，需在官方客户端完成。赤峰大学教务课表已真机验证（纯 HTTP 复现 WebView SSO）；普通签到与签到码签到已用自建测试课程真机提交成功；晚点名打卡（智慧学工查寝定位）查询已真机验证，提交需在 22:30–23:30 时间窗内且本人位于查寝范围内，待实测。作业全题型（单选/多选/判断/填空/简答）作答提交已用自建测试作业 AutoTestAll 真机验证通过（含相册图片、txt 文件附件、录音语音，待批阅状态可修改重交）；填空作业 AutoTestFill 由同协议脚本验证；连线/程序等特殊题型与教师自定义上传地址暂不支持，界面会提示去官方端完成。",
    )

    /** 只读本地加密存储（Cookie + 账号），不发起任何网络请求 */
    override suspend fun sessionState(): SessionState =
        runCatching { client.restoreSession() }
            .fold(
                onSuccess = { if (it != null) SessionState.ACTIVE else SessionState.LOGIN_REQUIRED },
                onFailure = { SessionState.LOGIN_REQUIRED },
            )

    override suspend fun logout() {
        runCatching { client.logout() }
    }
}

val chaoxingModule = module {
    single { ChaoxingService(get()) }
    single { ChaoxingCookieJar() }
    single { ChaoxingSessionStore(get<CredentialStore>()) }
    single { ChaoxingClient(cookieJar = get(), sessionStore = get()) }
}
