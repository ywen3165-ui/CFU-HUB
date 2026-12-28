package com.campushub.service.tmall

import com.campushub.service.contract.CampusService
import com.campushub.service.contract.Capability
import com.campushub.service.contract.Readiness
import com.campushub.service.contract.ServiceDescriptor
import com.campushub.service.contract.SessionState
import com.campushub.service.tmall.protocol.TmallClient
import org.koin.dsl.module

class TmallService(private val client: TmallClient) : CampusService {
    override val descriptor = ServiceDescriptor(
        id = "tmall",
        name = "天猫校园",
        glyph = "猫",
        accentArgb = 0xFFFF6A3D,
        category = "生活",
        summary = "宿舍直饮水机：扫码导入设备、解锁接水、暂停/结束结单",
        capabilities = listOf(
            Capability("session", "登录态导入", "粘贴官方天猫校园 Cookie（.confong.cn 域 cookie2，约 24 天过期），Keystore 加密保存", Readiness.REFERENCE_READY),
            Capability("device_id", "扫码导入饮水机", "拍照/相册/手动输入二维码（tmxy…）或设备号 → general.device.info 查 resNo 并保存设备", Readiness.REFERENCE_READY),
            Capability("water_start", "解锁接水", "mtop device.water.start（deviceId=resNo，0 元自动结单）；解锁后到饮水机按「开始/出水」键", Readiness.REFERENCE_READY),
            Capability("water_stop", "暂停/结束接水", "mtop device.water.stop（暂停后不可 resume，再次使用重新解锁）", Readiness.PARTIAL),
            Capability("doorlock", "宿舍蓝牙门锁", "VOC BLE 门锁离线开锁（activationKey，本模块不涉及）", Readiness.PARTIAL),
        ),
        sourceRefs = listOf(
            "lmc2007/TMallKey（MIT，接水流程、mtop 签名与接口参数）",
            "3264452804/tmallkey-ios",
            "XxxGBRCxxX/haut-protocol",
        ),
        notes = "只支持直饮水机（接水免费，未在机器上按出水会超时 0 元自动结单），不涉及洗浴计费设备与宿舍蓝牙门锁。登录态无法纯协议生成（需天猫校园 appkey 与安全签名），由用户从官方 App/抓包导入 Cookie；解锁会真实下发开锁指令，必须本人点击确认，之后在饮水机上按「开始/出水」键。",
    )

    /** 只读本地加密存储的 Cookie，不发起任何网络请求 */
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

val tmallModule = module {
    single { TmallService(get()) }
    single { TmallClient(get()) }
}
