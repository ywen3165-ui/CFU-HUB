package com.campushub.service.shandong

import com.campushub.core.data.CredentialStore
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.Capability
import com.campushub.service.contract.Readiness
import com.campushub.service.contract.ServiceDescriptor
import com.campushub.service.contract.SessionState
import com.campushub.service.shandong.protocol.ShandongClient
import org.koin.dsl.module

class ShandongService(private val client: ShandongClient) : CampusService {
    override val descriptor = ServiceDescriptor(
        id = "shandong",
        name = "闪动校园",
        glyph = "闪",
        accentArgb = 0xFF3DA35D,
        category = "活动",
        summary = "阳光跑计划、校园围栏与跑步记录查询（只读）",
        capabilities = listOf(
            Capability("login", "登录", "手机号 + 滑块拼图 + 短信验证码（8.8.8 真机已验证；密码登录保留接口，账号密码不符时提示）", Readiness.REFERENCE_READY),
            Capability("profile", "个人信息", "姓名、手机号、性别、学校、学号（真机已验证，敏感字段本地解密展示）", Readiness.REFERENCE_READY),
            Capability("summary", "跑步统计", "打卡天数、里程/时长/消耗原值、最佳配速（真机已验证）", Readiness.REFERENCE_READY),
            Capability("records", "跑步记录", "阳光跑记录逐条：时间/距离/用时/配速/步数/有效状态（真机已验证；自由跑接口保留未接 UI）", Readiness.REFERENCE_READY),
            Capability("fence", "校园围栏", "围栏名称、校区、开放状态、打卡点要求、开放时间、中心坐标（真机已验证）", Readiness.REFERENCE_READY),
            Capability("normal_run", "跑步过程", "正常记录本人跑步（不模拟轨迹、不代跑）", Readiness.PARTIAL),
        ),
        sourceRefs = listOf(
            "v1vi4n/com.huachenjie.shandong_school-8.6.8（签名 / 登录 / 记录接口，8.6.8 Build 26082519）",
            "shixin1215/com.huachenjie.shandong_school",
            "Zolohacker/EasyRun（8.8.1 协议基线：密码/短信登录、滑块、记录接口）",
            "com.huachenjie.shandong_school 8.8.8 官方 APK 抓包（签名种子、H5 滑块页、getAuthCode/login_v3 字段）",
        ),
        notes = "只保留阳光跑只读接口与记录查询；不实现模拟轨迹、代跑、人脸绕过与模拟定位，不调用任何上传打卡接口。8.8.8 登录：auth/loginCheck → 滑块（captcha/get、captcha/check，固定密钥）→ account/getAuthCode（phone 密文）→ account/login_v3（phone 密文 + authCode + ticket）；密码登录接口保留但当前账号密码不匹配，以短信验证码登录为准。",
    )

    /** 只读本地加密存储的 token，不发起任何网络请求 */
    override suspend fun sessionState(): SessionState =
        runCatching { client.restore() }
            .fold(
                onSuccess = { if (it != null) SessionState.ACTIVE else SessionState.LOGIN_REQUIRED },
                onFailure = { SessionState.LOGIN_REQUIRED },
            )

    override suspend fun logout() {
        runCatching { client.logout() }
    }
}

val shandongModule = module {
    single { ShandongService(get()) }
    single { ShandongClient(get()) }
}
