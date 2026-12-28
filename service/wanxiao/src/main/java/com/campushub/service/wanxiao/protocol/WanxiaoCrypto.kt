package com.campushub.service.wanxiao.protocol

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 完美校园加解密（协议来自 campus-electricity-monitor/wanxiao_login.py、wan-xiao-ykt/campus.mjs、
 * fuqiuluo/wanxiao-campus，独立写成 Kotlin）。
 *
 * - 握手：本地生成 RSA-1024，POST 公钥(SPKI DER base64) 到 exchangeSecretkey.action，
 *   用私钥 PKCS#1 v1.5 解密响应得到 { session, key }，appKey = key 前 24 个字符。
 * - 信封：{"session": sid, "data": base64(3DES-CBC(PKCS5, appKey, IV="66666666"))}，
 *   请求头 campusSign = sha256(请求体原文) 十六进制小写。
 * - 密码：逐字符 3DES 加密后 base64 的数组。
 */
object WanxiaoCrypto {
    const val IV = "66666666"

    data class RsaKeys(val publicSpkiB64: String, val privatePkcs8B64: String)

    fun generateRsaKeys(): RsaKeys {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(1024)
        val pair = generator.generateKeyPair()
        val pub = Base64.getEncoder().encodeToString(pair.public.encoded)
        val wrapped = pub.chunked(64).joinToString("\n") + "\n"
        val pri = Base64.getEncoder().encodeToString(pair.private.encoded)
        return RsaKeys(wrapped, pri)
    }

    /** RSA/ECB/PKCS1Padding 解密服务端握手响应（入参为 base64 密文） */
    fun rsaDecrypt(cipherB64: String, privatePkcs8B64: String): String {
        val privateKey: PrivateKey = KeyFactory.getInstance("RSA")
            .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(privatePkcs8B64)))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.DECRYPT_MODE, privateKey)
        val plain = cipher.doFinal(Base64.getDecoder().decode(cipherB64.trim()))
        return String(plain, Charsets.UTF_8)
    }

    fun des3Encrypt(plain: String, appKey: String): String {
        val cipher = Cipher.getInstance("DESede/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(appKey.take(24).toByteArray(Charsets.UTF_8), "DESede"),
            IvParameterSpec(IV.toByteArray(Charsets.UTF_8)),
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    fun des3Decrypt(cipherB64: String, appKey: String): String {
        val cipher = Cipher.getInstance("DESede/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(appKey.take(24).toByteArray(Charsets.UTF_8), "DESede"),
            IvParameterSpec(IV.toByteArray(Charsets.UTF_8)),
        )
        val plain = cipher.doFinal(Base64.getDecoder().decode(cipherB64.trim()))
        return String(plain, Charsets.UTF_8)
    }

    fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** 密码 -> 逐字符 3DES 加密后的 base64 数组 */
    fun passwordField(password: String, appKey: String): List<String> =
        password.map { des3Encrypt(it.toString(), appKey) }

    /** 组装信封与 campusSign（按 session、data 顺序序列化，签名以该原文为准） */
    fun envelope(sessionId: String, argsJson: String, appKey: String): Pair<String, String> {
        val data = des3Encrypt(argsJson, appKey)
        val body = "{\"session\":\"$sessionId\",\"data\":\"$data\"}"
        return body to sha256Hex(body)
    }
}
