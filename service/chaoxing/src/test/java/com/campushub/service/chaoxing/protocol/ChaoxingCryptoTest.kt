package com.campushub.service.chaoxing.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChaoxingCryptoTest {

    @Test
    fun aesCbcEncrypt_isDeterministicAndReversible() {
        val plain = "13800000000"
        val a = ChaoxingCrypto.aesCbcEncrypt(plain)
        val b = ChaoxingCrypto.aesCbcEncrypt(plain)
        assertEquals("固定 key/iv 下同一明文应得到同一密文", a, b)

        // 用同一 key/iv 手动解密验证可逆（AES/CBC/PKCS5，key == iv）
        val key = "u2oh6Vu^HWe4_AES".toByteArray(Charsets.UTF_8)
        val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(key, "AES"),
            javax.crypto.spec.IvParameterSpec(key),
        )
        val decoded = String(cipher.doFinal(java.util.Base64.getDecoder().decode(a)), Charsets.UTF_8)
        assertEquals(plain, decoded)
    }

    @Test
    fun encParams_addsSignedFieldsAndDeterministicHash() {
        val params = linkedMapOf("courseId" to "1", "classId" to "2", "name" to "a b*")
        val result = ChaoxingCrypto.encParams(params)
        assertTrue(result.containsKey("_c_0_"))
        assertEquals(ChaoxingCrypto.INF_ENC_TOKEN, result["token"])
        assertEquals(32, result["inf_enc"]?.length)
        assertEquals(32, result["_c_0_"]?.length)
        // 编码对齐 Dart Uri.encodeComponent：空格 %20，* 保留
        assertEquals("a%20b*", ChaoxingCrypto.encodeComponent("a b*"))
        // inf_enc 按插入顺序计算，可用相同规则复算
        val query = result.entries
            .filter { it.key != "inf_enc" }
            .joinToString("&") { "${ChaoxingCrypto.encodeComponent(it.key)}=${ChaoxingCrypto.encodeComponent(it.value)}" }
        assertEquals(ChaoxingCrypto.md5("$query&DESKey=Z(AfY@XS"), result["inf_enc"])
    }

    @Test
    fun randomId_is32HexAndChanges() {
        val a = ChaoxingCrypto.randomId()
        val b = ChaoxingCrypto.randomId()
        assertTrue(a.matches(Regex("[0-9a-f]{32}")))
        assertNotEquals(a, b)
    }

    @Test
    fun deviceCode_isStableForSameOaid() {
        assertEquals(
            ChaoxingCrypto.deviceCodeFromOaid("fixed-oaid"),
            ChaoxingCrypto.deviceCodeFromOaid("fixed-oaid"),
        )
    }

    @Test
    fun desEncryptHex_matchesXgxtVector() {
        // 智慧学工前端 CryptoJS.DES.encrypt(str, "QRCODENC", ECB/Pkcs7).ciphertext.toString() 的等价向量（cryptography 库独立算出）
        assertEquals("97bcc4b479d2c7c9", ChaoxingCrypto.desEncryptHex("{\"a\":1}", "QRCODENC"))
    }
}
