package com.campushub.service.daomeng

import com.campushub.core.data.CredentialStore
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.Capability
import com.campushub.service.contract.Readiness
import com.campushub.service.contract.ServiceDescriptor
import com.campushub.service.contract.SessionState
import com.campushub.service.daomeng.protocol.DaomengClient
import com.campushub.service.daomeng.protocol.DaomengWebClient
import org.koin.dsl.module

class DaomengService(private val webClient: DaomengWebClient) : CampusService {
    override val descriptor = ServiceDescriptor(
        id = "daomeng",
        name = "到梦空间",
        glyph = "梦",
        accentArgb = 0xFF6C5CE7,
        category = "活动",
        summary = "第二课堂活动报名、我的活动与积分查询",
        capabilities = listOf(
            Capability("login", "扫码登录", "官方 H5 扫码（到梦 App 扫一扫确认），无需密码/滑块", Readiness.REFERENCE_READY),
            Capability("activities", "活动列表", "活动列表与状态、学分/积分展示", Readiness.REFERENCE_READY),
            Capability("my_activities", "我的活动", "我报名的（myjoin）/ 我签到的（mycheckin）/ 我关注的（myfocuse）活动列表", Readiness.REFERENCE_READY),
            Capability("detail", "活动详情", "activityrepublish：时间/地点/主办与部落/名额/积分/内容/报名要求/报名状态（只读）", Readiness.REFERENCE_READY),
            Capability("points", "学分 / 成绩单", "证书列表（scorelist / recordlist）", Readiness.PARTIAL),
            Capability("signup", "报名 / 取消报名", "App 端接口信封 5.0.1 参数集未对齐，暂缓", Readiness.PARTIAL),
        ),
        sourceRefs = listOf(
            "dream-monitor（dmclient.py + dmcrypto.py，App 5.0.0 实测协议）",
            "daomengKJ（MIT，登录/活动/报名旧版实现）",
            "dream-hook、DaomengKongJian-Task-Tracker-For-AstrBot",
        ),
        notes = "登录与只读查询走官方 Web 协议（www.5idream.net 扫码登录、myjoin/mycheckin/myfocuse 列表、activityrepublish 活动详情、证书列表）；App 5.0.1 新信封（AES+RSA 随机密钥 + j0/i0）的登录参数集未对齐，报名/取消报名等写操作暂未开放（仍到官方 App 完成）。",
    )

    /**
     * 只读本地加密存储是否已有 token，不发起任何网络请求。
     * [DaomengWebClient.restore] 会打 checkToken，所以这里不用它。
     */
    override suspend fun sessionState(): SessionState =
        runCatching { webClient.hasSavedToken() }
            .fold(
                onSuccess = { if (it) SessionState.ACTIVE else SessionState.LOGIN_REQUIRED },
                onFailure = { SessionState.LOGIN_REQUIRED },
            )

    override suspend fun logout() {
        runCatching { webClient.logout() }
    }
}

val daomengModule = module {
    single { DaomengService(get()) }
    single { DaomengClient(get<CredentialStore>()) }
    single { DaomengWebClient(get<CredentialStore>()) }
}
