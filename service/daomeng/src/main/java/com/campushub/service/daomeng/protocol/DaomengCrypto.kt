package com.campushub.service.daomeng.protocol

import java.math.BigInteger
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 到梦空间 5.0.1 请求加密与签名。
 *
 * 协议来源：`dream-space-login-v2`（对官方 5.0.x 的 Frida Hook 分析 + Python 复现）：
 * - 参数先加 `j0`（毫秒时间戳），再加 `i0` = MD5( SHA512(键排序紧凑JSON)[奇数位→再取偶数位] ).upper()
 * - 随机 16 位字母数字 sessionKey；AES-CBC/PKCS5（key=sessionKey, IV=1628092121312213）加密键排序 JSON → base64（段0）
 * - sessionKey 用 RSA/1024 PKCS#1 v1.5（公钥模数来自 NativeUtil，指数 65537）加密 → base64（段1）
 * - 最终 `d = base64( 段0 + " " + 段1 )`，表单提交 `d=<d>`
 */
object DaomengCrypto {
    // NativeUtil.getNetSignModuleKey（十进制大整数）
    private const val RSA_N_DEC =
        "111602863222991102481735326647200948288032311528593963811533577327514848303466538610406051306025406098243393089983444437312893044780161636403121177652897602041270225936895701680484846699693780085858497152782257277015987809618250549268987149708345380138314168803776313533258899701102342689157482524625283184299"
    private val RSA_N = BigInteger(RSA_N_DEC)
    private val RSA_E = BigInteger("65537")
    private val RSA_BYTES = (RSA_N.bitLength() + 7) / 8

    val AES_IV: String = "1628092121312213"
    private const val ALPHANUM = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

    /** 对齐 fastjson：键排序、无空格、所有值转字符串、非 ASCII 原样 */
    fun fastJson(params: Map<String, String>): String =
        params.toSortedMap().entries.joinToString(",", "{", "}") { (k, v) ->
            "\"${escape(k)}\":\"${escape(v)}\""
        }

    /** i0 签名：SHA512(键排序紧凑JSON) → 取奇数位 → 再取偶数位 → MD5 大写 */
    fun signToken(params: Map<String, String>): String {
        val h = sha512Hex(fastJson(params))
        val odd = buildString { for (i in 1 until h.length step 2) append(h[i]) }
        val even = buildString { for (i in 0 until odd.length step 2) append(odd[i]) }
        return md5Hex(even).uppercase()
    }

    /** 给参数补 j0 + i0，返回完整参数表 */
    fun withSign(params: Map<String, String>, timestamp: Long = System.currentTimeMillis()): Map<String, String> {
        val withTs = LinkedHashMap<String, String>()
        withTs.putAll(params)
        withTs["j0"] = timestamp.toString()
        withTs["i0"] = signToken(withTs)
        return withTs
    }

    /** 生成最终表单参数 d；可用 sessionKey 参数固定随机密钥以便单测。 */
    fun makeD(params: Map<String, String>, sessionKey: String = randomSessionKey()): String {
        val key = sessionKey.toByteArray(Charsets.UTF_8)
        val plain = fastJson(params).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(AES_IV.toByteArray(Charsets.UTF_8)))
        val seg0 = Base64.getEncoder().encodeToString(cipher.doFinal(plain))
        val seg1 = Base64.getEncoder().encodeToString(rsaPkcs1Encrypt(key))
        val finalText = "$seg0 $seg1"
        return Base64.getEncoder().encodeToString(finalText.toByteArray(Charsets.UTF_8))
    }

    private fun rsaPkcs1Encrypt(msg: ByteArray): ByteArray {
        val psLen = RSA_BYTES - msg.size - 3
        require(psLen >= 8) { "RSA key too small" }
        val em = ByteArray(RSA_BYTES)
        em[0] = 0x00
        em[1] = 0x02
        val rnd = java.security.SecureRandom()
        for (i in 0 until psLen) {
            var b = 0
            while (b == 0) b = rnd.nextInt(256)
            em[2 + i] = b.toByte()
        }
        em[2 + psLen] = 0x00
        System.arraycopy(msg, 0, em, 3 + psLen, msg.size)
        val c = BigInteger(1, em).modPow(RSA_E, RSA_N).toByteArray()
        val out = ByteArray(RSA_BYTES)
        val src = if (c.size > RSA_BYTES) c.copyOfRange(c.size - RSA_BYTES, c.size) else c
        System.arraycopy(src, 0, out, RSA_BYTES - src.size, src.size)
        return out
    }

    fun randomSessionKey(): String = buildString {
        val rnd = java.security.SecureRandom()
        repeat(16) { append(ALPHANUM[rnd.nextInt(ALPHANUM.length)]) }
    }

    /** 单测用：RSA 段长度（字节） */
    fun rsaBlockSize(): Int = RSA_BYTES

    private fun md5Hex(text: String): String = MessageDigest.getInstance("MD5")
        .digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private fun sha512Hex(text: String): String = MessageDigest.getInstance("SHA-512")
        .digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private fun escape(s: String): String = buildString {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }
}
