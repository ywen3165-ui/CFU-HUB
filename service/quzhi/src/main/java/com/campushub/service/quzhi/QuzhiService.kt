package com.campushub.service.quzhi

import com.campushub.core.data.CredentialStore
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.Capability
import com.campushub.service.contract.Readiness
import com.campushub.service.contract.ServiceDescriptor
import com.campushub.service.contract.SessionState
import com.campushub.service.quzhi.protocol.QzxyClient
import org.koin.dsl.module

class QuzhiService(private val client: QzxyClient) : CampusService {
    override val descriptor = ServiceDescriptor(
        id = "quzhi",
        name = "趣智校园",
        glyph = "趣",
        accentArgb = 0xFF18A999,
        category = "生活",
        summary = "洗澡使用码、宿舍热水器、联网吹风机与账单",
        capabilities = listOf(
            Capability("login", "登录", "手机号 + 密码 / 短信验证码", Readiness.REFERENCE_READY),
            Capability("use_code", "洗澡使用码", "查看当前使用码与开关状态、开启/关闭、修改领取（换一个 + 确定领取，后三位为手机号后三位）", Readiness.REFERENCE_READY),
            Capability("wallet", "余额", "钱包余额、赠送金额", Readiness.REFERENCE_READY),
            Capability("shower_switch", "热水开阀 / 关阀", "联网水表：rateOrder → 确认 → closeOrder → 结算复核", Readiness.REFERENCE_READY),
            Capability("dryer", "联网吹风机", "套餐列表（mode/list）+ modeOrder 启动 + 关停结算", Readiness.REFERENCE_READY),
            Capability("bill", "账单", "按月查询消费账单", Readiness.REFERENCE_READY),
            Capability("ble", "蓝牙水控", "KLCXKJ 蓝牙直连（需机型/固件适配，暂未接）", Readiness.PARTIAL),
        ),
        sourceRefs = listOf(
            "yehu-imei/linyu（MIT，API-qzxy.md 完整协议文档）",
            "Solbrilo/quzhi-campus-third-party",
            "yue4569/klcxkj-protocol",
            "25lwww/HBPU-Hub",
        ),
        notes = "协议按 linyu 公开文档实现：洗澡使用码（/account/useCode/new 查看，generate 换候选码，set 确定领取，status/update 开关）、联网水表与联网吹风机走云端接口；蓝牙直连、MQTT 实时推送、一卡通等暂未实现。使用码开关与修改领取、下单/开阀均会先经本人确认，金额以服务端结算为准。",
    )

    /** 只读本地加密存储的 loginCode，不发起任何网络请求 */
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

val quzhiModule = module {
    single { QuzhiService(get()) }
    single { QzxyClient(get<CredentialStore>()) }
}
