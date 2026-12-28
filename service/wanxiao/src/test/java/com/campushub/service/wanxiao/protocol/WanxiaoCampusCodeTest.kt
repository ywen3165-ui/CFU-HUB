package com.campushub.service.wanxiao.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class WanxiaoCampusCodeTest {
    private val oldD = "00000000000000000000000000000003"
    private val oldE = "00000000000000000000000000000004"
    private val newD = "00000000000000000000000000000001"
    private val newE = "00000000000000000000000000000002"
    private val cardsnr = "A1B2C3D4"

    @Test
    fun trace_20261226_231054_oldKey() {
        assertEquals(
            "00000000000000000000000000",
            WanxiaoCampusCodeGen.generateTOTP(oldD, oldE, 1798297856459L, cardsnr),
        )
    }

    @Test
    fun trace_20261226_231154_oldKey_sameWindow() {
        assertEquals(
            "00000000000000000000000000",
            WanxiaoCampusCodeGen.generateTOTP(oldD, oldE, 1798297916497L, cardsnr),
        )
    }

    @Test
    fun trace_20261227_002018_newKey() {
        assertEquals(
            "00000000000000000000000000",
            WanxiaoCampusCodeGen.generateTOTP(newD, newE, 1798302020437L, cardsnr),
        )
    }

    @Test
    fun trace_20261227_005738_newKey() {
        assertEquals(
            "00000000000000000000000000",
            WanxiaoCampusCodeGen.generateTOTP(newD, newE, 1798304260602L, cardsnr),
        )
    }
}
