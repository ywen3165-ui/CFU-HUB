package com.campushub.service.pangguai

import com.campushub.service.contract.CampusService
import com.campushub.service.contract.Capability
import com.campushub.service.contract.Readiness
import com.campushub.service.contract.ServiceDescriptor
import org.koin.dsl.module

class PangguaiService : CampusService {
    override val descriptor = ServiceDescriptor(
        id = "pangguai",
        name = "胖乖生活",
        glyph = "乖",
        accentArgb = 0xFFF2A93B,
        category = "生活",
        summary = "吹风机设备查询、开锁与支付",
        capabilities = listOf(
            Capability("device_list", "设备查询", "门店与吹风机设备列表（machineTypeId = 03）", Readiness.REFERENCE_READY),
            Capability("hairdryer_unlock", "吹风机开锁", "开锁指令与计时", Readiness.CAPTURE_REQUIRED),
            Capability("pay", "支付结算", "下单、支付与扣费回调", Readiness.CAPTURE_REQUIRED),
        ),
        sourceRefs = listOf(
            "XxxGBRCxxX/haut-protocol 05",
            "huverse/SuperXD",
            "Inonvation/JUWPHub",
            "xingchentye/PangGuaiReCore",
        ),
        notes = "协议文档明确标注“下单支付未抓全”，开锁仅实测饮水和淋浴；sign 为 SHA-256 形态尚未公开。接口与 UI 已预留，等抓包补齐。",
    )
}

val pangguaiModule = module {
    single { PangguaiService() }
}
