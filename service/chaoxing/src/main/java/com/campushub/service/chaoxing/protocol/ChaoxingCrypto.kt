package com.campushub.service.chaoxing.protocol

import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 学习通协议加密常量与实现，移植自公开参考项目：
 * - huverse/SuperXD `chaoxing_crypto.dart`
 * - AneryCoft/course_helper `lib/utils/encrypt.dart`
 *
 * 这些是对方客户端的协议事实，不是本项目的安全设计；账号密码本身另存 Android Keystore。
 */
object ChaoxingCrypto {
    /** 登录表单（手机号 / 密码）的固定 AES-128-CBC 密钥，IV 与密钥相同 */
    private const val TRANSFER_KEY = "u2oh6Vu^HWe4_AES"

    /** 公共查询参数里的固定 token 与 inf_enc 盐（参考 course_helper 的 Constant） */
    const val INF_ENC_TOKEN = "4faa8662c59590c6f43ae9fe5b002b42"
    private const val INF_ENC_KEY = "Z(AfY@XS"

    /** 设备码（OAID）AES-ECB 固定密钥 */
    private const val DEVICE_CODE_KEY = "QrCbNY@MuK1X8HGw"

    /** 登录表单用 AES/CBC/PKCS5Padding，IV = key */
    fun aesCbcEncrypt(plain: String, key: String = TRANSFER_KEY): String {
        val keyBytes = key.toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(keyBytes))
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }

    /** 设备码 / APP 登录用 AES/ECB/PKCS5Padding */
    fun aesEcbEncrypt(plain: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"))
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    fun md5(value: String): String = MessageDigest.getInstance("MD5")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    /** 与参考实现一致的随机 32 位 hex（用于 `_c_0_`） */
    fun randomId(): String = UUID.randomUUID().toString().replace("-", "")

    fun deviceCodeFromOaid(oaid: String): String = aesEcbEncrypt(oaid, DEVICE_CODE_KEY)

    /**
     * 生成带签名的公共参数：在业务参数后追加 `_c_0_` / `token` / `_time`，
     * 并对“按插入顺序编码后的 query + &DESKey=盐”取 MD5 作为 `inf_enc`。
     * 编码规则对齐 Dart 的 Uri.encodeComponent（空格 %20，不把 + 当空格）。
     */
    fun encParams(params: Map<String, String>): LinkedHashMap<String, String> {
        val full = LinkedHashMap(params)
        full["_c_0_"] = randomId()
        full["token"] = INF_ENC_TOKEN
        full["_time"] = System.currentTimeMillis().toString()
        val query = full.entries.joinToString("&") { (k, v) -> "${encodeComponent(k)}=${encodeComponent(v)}" }
        full["inf_enc"] = md5("$query&DESKey=$INF_ENC_KEY")
        return full
    }

    /** 对齐 Dart Uri.encodeComponent 的 UTF-8 百分号编码 */
    fun encodeComponent(value: String): String {
        val unreserved = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"
        val out = StringBuilder()
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val ch = (byte.toInt() and 0xFF).toChar()
            if (ch in unreserved) out.append(ch) else out.append('%').append("%02X".format(byte.toInt() and 0xFF))
        }
        return out.toString()
    }

    /**
     * 智慧学工（xgxt）前端 `XN(str, key)` 的等价实现：DES/ECB/PKCS5Padding → 小写十六进制。
     * 例：晚点名打卡把 JSON 用 key="QRCODENC" 加密后作为 jsonStr 提交。
     */
    fun desEncryptHex(plain: String, key: String): String {
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(Charsets.UTF_8), "DES"))
        return cipher.doFinal(plain.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
