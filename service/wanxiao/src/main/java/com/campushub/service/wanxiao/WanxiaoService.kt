package com.campushub.service.wanxiao

import com.campushub.core.data.CredentialStore
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.Capability
import com.campushub.service.contract.Readiness
import com.campushub.service.contract.ServiceDescriptor
import com.campushub.service.contract.SessionState
import com.campushub.service.wanxiao.protocol.WanxiaoClient
import org.koin.dsl.module

class WanxiaoService(private val client: WanxiaoClient) : CampusService {
    override val descriptor = ServiceDescriptor(
        id = "wanxiao",
        name = "完美校园",
        glyph = "完",
        accentArgb = 0xFF2F7FD8,
        category = "生活",
        summary = "校园卡余额、消费流水查询与本人校园码（17 开头动态码）",
        capabilities = listOf(
            Capability("login", "登录", "手机号 + 密码；新设备/日常用短信验证码（绑定本机 deviceId）", Readiness.REFERENCE_READY),
            Capability("wallet", "余额与流水", "校园卡信息/余额与消费流水（只读）", Readiness.REFERENCE_READY),
            Capability("campus_code", "校园码", "本人 17 开头 26 位动态码（每分钟刷新，二维码仅本机展示）", Readiness.REFERENCE_READY),
            Capability("nfc_card", "NFC 碰一碰", "手机贴近 POS 刷校园卡（HCE / 系统钱包）", Readiness.CAPTURE_REQUIRED),
        ),
        sourceRefs = listOf(
            "campus-electricity-monitor（wanxiao_login.py：RSA+3DES 登录、新设备短信绑定、543 验证码变体实测）",
            "KeJunMao/wan-xiao-ykt（XYK_TRADE_DETAIL 流水接口）",
            "fuqiuluo/wanxiao-campus（keychain / 校门门禁）",
            "XxxGBRCxxX/haut-protocol 04",
        ),
        notes = "只做查询与本人校园码展示：余额、消费流水、校园码。不实现充值、挂失、改密、代刷；不缓存/上传二维码；NFC 虚拟卡第三方 App 无法自行模拟，保留为待抓包项。",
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

val wanxiaoModule = module {
    single { WanxiaoService(get()) }
    single { WanxiaoClient(get()) }
}
