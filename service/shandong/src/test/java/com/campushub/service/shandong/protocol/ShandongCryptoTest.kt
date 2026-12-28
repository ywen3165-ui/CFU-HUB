package com.campushub.service.shandong.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class ShandongCryptoTest {

    private val payload = """{"deviceId":"1fa9eb7c6d7f8b0a","loginName":"13800000000","appVersion":"8.8.8","buildVersion":"26122510"}"""

    @Test
    fun reorderHash_swapsFirstAndLast8() {
        assertEquals("f20015ad8f01cfea414140de5dae2223b00361a396177a9cb410ff61ba7816bf", ShandongCrypto.reorderHash("abc"))
    }

    @Test
    fun sign_usesNewProdSeed_matchesVector() {
        assertEquals(
            "RJ//T//T125z3zlLmSI2bNKrdaobW6BRxD6QQEUi3gflMAsZWM5rqXXoqlresxHD+dXzkB3ZEj+VVDU8Pkafv89RkKgu06+Ndzr0bAduKD4=",
            ShandongCrypto.sign(payload),
        )
    }

    @Test
    fun sign_oldSeedVectorStillComputed() {
        // 8.6.8 使用 F44B0282BEA83557 作为签名种子；保留函数参数以兼容旧版校验
        assertEquals(
            "qzY6Li6j06k+YCfmnylBY4R8SBqY2D9TxNMXRHhSxw7Z69Bo1+vhiY9tHMsl+ndRs75/Cnjkumg2KnBmzgoNPfWi/H0jIMe0i8c+HkNyE3E=",
            ShandongCrypto.sign("""{"modelName":"SM|SM-A5460","appVersion":"8.6.8","buildVersion":"26082519","channel":"other","appCode":"SD001","deviceId":"abc","systemVersion":"15","platform":"2","timestamp":"1700000000000"}""", "F44B0282BEA83557"),
        )
    }

    @Test
    fun encryptField_matchesOpenSslVector_andRoundTrips() {
        assertEquals("TestPass#2026", ShandongCrypto.decryptField(ShandongCrypto.encryptField("TestPass#2026")))
        assertEquals("KOljrp1AELCfdcJayVsJwA==", ShandongCrypto.encryptField("pwd123"))
    }

    @Test
    fun sliderPoint_usesNewOffsetFormula() {
        assertEquals("""{"x":129.5,"y":15}""", ShandongCrypto.sliderPointJson(120.0))
        assertEquals("6bI6iCg0FbYU4I6HI907Al3BwWDiAbKcV3m56iRGEN0=", ShandongCrypto.encryptSliderPoint(120.0))
    }

    @Test
    fun h5PointJson_matchesCaptchaVerifyPageFormula() {
        // 8.8.8 H5 滑块页：I = 拼图块左边缘像素 + 10，y = 15
        assertEquals("""{"x":256,"y":15}""", ShandongCrypto.h5PointJson(246.0))
        assertEquals("""{"x":256.4,"y":15}""", ShandongCrypto.h5PointJson(246.4))
    }

    @Test
    fun checkPointJson_usesFixedCaptchaKey() {
        // 探针对照实测：固定密钥 Ukp3hmSe7BmMcgbE + {"x":块左+10,"y":15} 才会返回 result:true
        // 向量由 openssl aes-128-ecb 独立算出
        assertEquals(
            "qKXi4CBV3hdlCwy4L8ljL7NASZ0IAAflsPN5CechVHk=",
            ShandongCrypto.checkPointJson(246.0),
        )
        assertEquals(
            "JrjD/6L8/Y2+nYxoJnyfKF3BwWDiAbKcV3m56iRGEN0=",
            ShandongCrypto.checkPointJson(156.7),
        )
    }
}
