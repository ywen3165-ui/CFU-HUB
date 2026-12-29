package com.campushub.service.wanxiao.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class WanxiaoCampusCodeTest {
    // 合成测试向量（非真实账号密钥/卡序列号），用于验证算法可复现性
    private val oldD = "00112233445566778899AABBCCDDEEFF"
    private val oldE = "FFEEDDCCBBAA99887766554433221100"
    private val newD = "0123456789ABCDEF0123456789ABCDEF"
    private val newE = "FEDCBA9876543210FEDCBA9876543210"
    private val cardsnr = "12345678"

    @Test
    fun generateTOTP_matchesSyntheticVector_1() {
        assertEquals(
            "17366252402823112421921482",
            WanxiaoCampusCodeGen.generateTOTP(oldD, oldE, 1798297856459L, cardsnr),
        )
    }

    @Test
    fun generateTOTP_matchesSyntheticVector_2() {
        assertEquals(
            "17366252402823212421952001",
            WanxiaoCampusCodeGen.generateTOTP(oldD, oldE, 1798297916497L, cardsnr),
        )
    }

    @Test
    fun generateTOTP_matchesSyntheticVector_3() {
        assertEquals(
            "17501522198416270724903081",
            WanxiaoCampusCodeGen.generateTOTP(newD, newE, 1798302020437L, cardsnr),
        )
    }

    @Test
    fun generateTOTP_matchesSyntheticVector_4() {
        assertEquals(
            "17107342504475020636464365",
            WanxiaoCampusCodeGen.generateTOTP(newD, newE, 1798304260602L, cardsnr),
        )
    }
}
