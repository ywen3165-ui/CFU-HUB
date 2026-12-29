package com.campushub.service.daomeng.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class DaomengCryptoTest {

    @Test
    fun fastJson_sortsKeysAndStringifies() {
        val json = DaomengCrypto.fastJson(mapOf("version" to "5.0.1", "account" to "13800000000", "pwd" to "ABCDEF0123456789"))
        assertEquals("""{"account":"13800000000","pwd":"ABCDEF0123456789","version":"5.0.1"}""", json)
    }

    @Test
    fun signToken_matchesOldAlgorithmVector() {
        val params = mapOf("account" to "13800000000", "pwd" to "ABCDEF0123456789", "version" to "5.0.0")
        assertEquals("C03B332301647A80E2FA17B9CA2AA14F", DaomengCrypto.signToken(params))
    }

    @Test
    fun withSign_matchesReferenceVector() {
        val signed = DaomengCrypto.withSign(
            mapOf("phone" to "13800000000", "password" to "ABCDEF0123456789"),
            timestamp = 1700000000000L,
        )
        assertEquals("1700000000000", signed["j0"])
        assertEquals("80179F5AC762056A83CDA83C86D69983", signed["i0"])
    }

    @Test
    fun makeD_wrapsAesAndRsaSegments() {
        val params = mapOf("phone" to "13800000000", "password" to "ABCDEF0123456789", "j0" to "1700000000000")
        val key = "AbCdEfGh12345678"
        val d = DaomengCrypto.makeD(params, key)
        val inner = String(java.util.Base64.getDecoder().decode(d))
        val seg0 = inner.substringBefore(" ")
        val seg1 = inner.substringAfter(" ")
        // 段0 可用 sessionKey 解回原 JSON
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.toByteArray(), "AES"), IvParameterSpec(DaomengCrypto.AES_IV.toByteArray()))
        assertEquals(DaomengCrypto.fastJson(params), String(cipher.doFinal(java.util.Base64.getDecoder().decode(seg0))))
        // 段1 是 RSA-1024 的 PKCS#1 v1.5 密文（128 字节）
        assertEquals(128, DaomengCrypto.rsaBlockSize())
        assertEquals(128, java.util.Base64.getDecoder().decode(seg1).size)
        // 不含旧协议的 "==" 分隔
        assertTrue(!inner.contains("=="))
    }
}
