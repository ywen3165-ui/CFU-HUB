package com.campushub.service.wanxiao.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WanxiaoCryptoTest {

    private val key = "0123456789abcdef01234567"

    @Test
    fun des3_encrypt_matchesOpenSslVector() {
        // openssl enc -des-ede3-cbc -K <key hex> -iv 3636363636363636 -base64
        assertEquals("2XPzFPvHk2E=", WanxiaoCrypto.des3Encrypt("hello", key))
        assertEquals("l9IjcuosR1o=", WanxiaoCrypto.des3Encrypt("A", key))
    }

    @Test
    fun des3_roundtrip() {
        val plain = """{"a":1,"中文":"测试"}"""
        assertEquals(plain, WanxiaoCrypto.des3Decrypt(WanxiaoCrypto.des3Encrypt(plain, key), key))
    }

    @Test
    fun sha256_matchesStandardVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", WanxiaoCrypto.sha256Hex("abc"))
    }

    @Test
    fun envelope_signIsSha256OfBody_andDataDecrypts() {
        val (body, sign) = WanxiaoCrypto.envelope("session-1", """{"type":"1"}""", key)
        assertEquals(WanxiaoCrypto.sha256Hex(body), sign)
        assertTrue(body.startsWith("""{"session":"session-1","data":""""))
        val data = body.substringAfter("\"data\":\"").substringBefore("\"")
        assertEquals("""{"type":"1"}""", WanxiaoCrypto.des3Decrypt(data, key))
    }

    @Test
    fun passwordField_encryptsEachCharSeparately() {
        val fields = WanxiaoCrypto.passwordField("Ab", key)
        assertEquals(2, fields.size)
        assertEquals("A", WanxiaoCrypto.des3Decrypt(fields[0], key))
        assertEquals("b", WanxiaoCrypto.des3Decrypt(fields[1], key))
    }
}
