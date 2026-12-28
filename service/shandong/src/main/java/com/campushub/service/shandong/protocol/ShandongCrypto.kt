package com.campushub.service.shandong.protocol

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 闪动校园 8.8.x 签名与字段加密（参考 Inverx/com.huachenjie.shandong_school 8.7.7 与
 * Zolohacker/EasyRun 8.8.1 的 Go 实现，并用 8.8.8 官方抓包逐字节比对确认）：
 *
 * - `sign` 头：sha256(请求体原文).hex 首尾 8 位互换 → AES-256-CBC/PKCS7（种子 "Z3MDTC9JATA1SSYB" 补 0 到 32 字节，IV "01234ABCDEF56789"）→ base64
 *   （8.7.x 及以前签名种子是 RHXL092CDOYTQJVP，8.8.x 已更换；字段密钥未变）
 * - 敏感字段（password）用 F44B0282BEA83557 + 同一 IV 的 AES 加密
 * - 滑块坐标：x_send = int(rawX - 6.5) + 16.5，{"x":x_send,"y":15} 经 AES-128-ECB（Ukp3hmSe7BmMcgbE）
 */
object ShandongCrypto {
    const val FIELD_KEY = "F44B0282BEA83557"
    const val SIGN_SEED_PROD = "Z3MDTC9JATA1SSYB"
    const val IV = "01234ABCDEF56789"
    const val CAPTCHA_KEY = "Ukp3hmSe7BmMcgbE"
    const val APP_VERSION = "8.8.8"
    const val BUILD_VERSION = "26122510"
    const val APP_CODE = "SD001"

    private fun paddedKey(seed: String): ByteArray {
        val raw = seed.toByteArray(Charsets.UTF_8)
        return raw.copyOf(32)
    }

    fun reorderHash(json: String): String {
        if (json.isEmpty()) return ""
        val h = MessageDigest.getInstance("SHA-256").digest(json.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        if (h.length < 16) return h
        return h.substring(h.length - 8) + h.substring(8, h.length - 8) + h.substring(0, 8)
    }

    fun encryptField(plain: String, seed: String = FIELD_KEY): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(paddedKey(seed), "AES"),
            IvParameterSpec(IV.toByteArray(Charsets.UTF_8)),
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    fun decryptField(cipherB64: String, seed: String = FIELD_KEY): String = runCatching {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(paddedKey(seed), "AES"),
            IvParameterSpec(IV.toByteArray(Charsets.UTF_8)),
        )
        String(cipher.doFinal(Base64.getDecoder().decode(cipherB64.trim())), Charsets.UTF_8)
    }.getOrDefault(cipherB64)

    /** 请求头 sign（8.8.x 生产环境种子） */
    fun sign(json: String, seed: String = SIGN_SEED_PROD): String = encryptField(reorderHash(json), seed)

    // ---- 8.8.1 原生滑块的旧坐标/密钥（保留作参考与对照） ----

    fun sliderPointJson(x: Double, y: Int = 15): String {
        val xSend = (Math.floor(x - 6.5) + 16.5)
        val xText = if (xSend == Math.floor(xSend)) String.format(java.util.Locale.US, "%.1f", xSend) else xSend.toString()
        return """{"x":$xText,"y":$y}"""
    }

    fun encryptSliderPoint(x: Double, y: Int = 15, key: String = CAPTCHA_KEY): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"))
        return Base64.getEncoder().encodeToString(cipher.doFinal(sliderPointJson(x, y).toByteArray(Charsets.UTF_8)))
    }

    // ---- 8.8.8 滑块校验的 pointJson（已用真机回包逐项对照实测） ----
    // captcha/check 固定用 CAPTCHA_KEY（AES-128-ECB/PKCS7）加密，明文 {"x": 拼图块左边缘像素 + 10, "y": 15}：
    // H5 滑块页的 secretKey 来自 native 桥接 getSecretKey（返回的就是这把固定密钥），
    // captcha/get 响应里的 secretKey 字段实测不参与校验。

    fun plainPointJson(x: Double, y: Int = 15): String = """{"x":${jsNumber(x)},"y":$y}"""

    /** 生成 captcha/check 的 pointJson 明文：x = 拼图块左边缘像素 + 10 */
    fun h5PointJson(pieceLeft: Double, y: Int = 15): String = plainPointJson(pieceLeft + 10.0, y)

    /** 等价于 H5 的 fe(json, key)：AES-128-ECB/PKCS7 → base64 */
    fun encryptWithSecret(plain: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"))
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    /** captcha/check 的 pointJson：固定密钥加密 {"x": 块左 + 10, "y": 15} */
    fun checkPointJson(pieceLeft: Double, y: Int = 15): String =
        encryptWithSecret(h5PointJson(pieceLeft, y), CAPTCHA_KEY)

    /** 模拟 JS JSON.stringify 的数字输出：整数值不带 ".0" */
    private fun jsNumber(v: Double): String {
        val r = Math.round(v * 100.0) / 100.0
        return if (r == Math.floor(r) && !r.isInfinite()) r.toLong().toString() else r.toString()
    }
}
