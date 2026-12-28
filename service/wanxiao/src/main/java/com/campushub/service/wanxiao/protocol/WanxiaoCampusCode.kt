package com.campushub.service.wanxiao.protocol

import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 完美校园「校园码」（17 开头动态码）生成算法。
 *
 * 算法来自官方 App 5.8.37 `libCapecHceCore.so` 内存反汇编还原，
 * 并用官方 App `LOG_HCE` 日志输出的 9 组完整中间值逐项对拍通过：
 *  - 步长 t3 分钟（默认 3）：minutesTime = second / (t3*60)，cTime = 8 字节大端
 *  - HMAC-SHA1(dKey, cTime)，HOTP 动态截断取 6 位 d1
 *  - BCD(d1) 与 cardsnr 4 字节做 XNOR 得 Cardsnr1
 *  - Cardsnr1 各字节 XOR secoffset 得 Cardsnr1_，转十进制 k
 *  - cNumber19 = "%d%02d%010d%06d"(minoffset, secoffset, k, d1)
 *  - 固定 19 位置换得到 cNumber19Sort，前缀 0 得 cQr
 *  - cNumber20Sort(20 位)按 BCD 转 10 字节，做零售 MAC（DES-CBC K1，D_K2，E_K1），
 *    取前 4 字节折叠成 2 字节十六进制 cMac，十进制为 iMac
 *  - 返回 "17" + cNumber19Sort + %05d(iMac)
 *
 * 仅用于展示本人账号的校园码，不代刷、不缓存二维码图片。
 */
object WanxiaoCampusCodeGen {
    private val PERM = intArrayOf(5, 2, 4, 8, 1, 3, 9, 7, 6, 10, 16, 18, 0, 15, 11, 13, 12, 17, 14)

    data class KeyBean(
        val d: String,
        val e: String,
        val t2: Int = 1,
        val t3: Float = 3f,
        val time: String = "",
        val version: String = "",
    )

    data class KeyResult(
        val cardsnr: String,
        val newUid: String,
        val wanxiao: KeyBean? = null,
        val newcapec: KeyBean? = null,
    )

    /**
     * 还原 `CapecHceCoreUtil.generateTOTP(d, e, timeMillis, str, factor, digits)`。
     *
     * @param dHex  dKey 十六进制（32 hex）
     * @param eHex  eKey 十六进制（32 hex）
     * @param timeMillis 传入 `System.currentTimeMillis() - timeDiff`
     * @param strHex 4 字节十六进制串：newcapec 用 cardsnr（如 A1B2C3D4），wanxiao 用 newUid
     * @param factor 分钟步长（keyBean.t3，默认 3 分钟）
     * @return 26 位码："17" + 19 位重排码 + 5 位 MAC
     */
    fun generateTOTP(
        dHex: String,
        eHex: String,
        timeMillis: Long,
        strHex: String,
        factor: Float = 3f,
        digits: Int = 6,
    ): String {
        require(digits in 6..8 && digits % 2 == 0) { "仅支持 6/8 位" }
        val dKey = hexToBytes(dHex)
        val eKey = hexToBytes(eHex)
        val input = hexToBytes(strHex)
        require(input.size >= 4) { "cardsnr 至少 4 字节" }

        val second = timeMillis / 1000L
        val step = (factor * 60f).toInt().coerceAtLeast(1)
        val minutes = second / step
        val totalsec = (second % step).toInt()
        val minoffset = totalsec / 60
        val secoffset = totalsec % 60

        val cTime = ByteArray(8)
        var mv = minutes
        for (i in 7 downTo 0) {
            cTime[i] = (mv and 0xff).toByte()
            mv = mv ushr 8
        }
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(dKey, "HmacSHA1"))
        val hmac = mac.doFinal(cTime)
        val off = hmac[hmac.size - 1].toInt() and 0x0f
        var bin = ((hmac[off].toInt() and 0x7f) shl 24) or
            ((hmac[off + 1].toInt() and 0xff) shl 16) or
            ((hmac[off + 2].toInt() and 0xff) shl 8) or
            (hmac[off + 3].toInt() and 0xff)
        val modulus = pow10(digits)
        val d1 = bin % modulus
        val d1Str = d1.toString().padStart(digits, '0')

        // BCD(d1)：6 位 -> 3 字节
        val bcd = ByteArray(digits / 2)
        var tmp = d1
        for (i in bcd.indices.reversed()) {
            val pair = tmp % 100
            tmp /= 100
            bcd[i] = (((pair / 10) shl 4) or (pair % 10)).toByte()
        }

        // Cardsnr1 = XNOR(input, bcd)，第 4 字节沿用 bcd[0]（原实现如此）
        val cardsnr1 = ByteArray(4)
        for (i in 0 until 4) {
            val b = if (i < 3) bcd[i] else bcd[0]
            cardsnr1[i] = ((input[i].toInt() xor b.toInt()) xor 0xff).toByte()
        }
        // Cardsnr1_ = Cardsnr1 XOR (secoffset * 0x01010101)
        val cardsnr1x = ByteArray(4) { i -> (cardsnr1[i].toInt() xor (secoffset and 0xff)).toByte() }
        val k = ((cardsnr1x[0].toLong() and 0xff) shl 24) or
            ((cardsnr1x[1].toLong() and 0xff) shl 16) or
            ((cardsnr1x[2].toLong() and 0xff) shl 8) or
            (cardsnr1x[3].toLong() and 0xff)

        val num19 = String.format("%d%02d%010d%06d", minoffset, secoffset, k, d1)
        require(num19.length == 19) { "cNumber19 长度异常: $num19" }
        val sort = buildString(19) { PERM.forEach { append(num19[it]) } }
        val num20 = "0$sort"

        // 零售 MAC：DES-CBC(K1, IV=eKey[0:8]) → D_K2 → E_K1
        val k1 = eKey.copyOfRange(8, 16)
        val k2 = ByteArray(8) { i -> (k1[i].toInt().inv()).toByte() }
        val iv = eKey.copyOfRange(0, 8)
        val data = hexToBytes(num20) // 10 字节
        val padded = ByteArray(16)
        System.arraycopy(data, 0, padded, 0, data.size)
        padded[data.size] = 0x80.toByte()

        val desEnc = Cipher.getInstance("DES/ECB/NoPadding")
        val desDec = Cipher.getInstance("DES/ECB/NoPadding")
        desEnc.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k1, "DES"))
        desDec.init(Cipher.DECRYPT_MODE, SecretKeySpec(k2, "DES"))
        var chain = iv.copyOf()
        for (b in 0 until 2) {
            val block = ByteArray(8) { i -> (padded[b * 8 + i].toInt() xor chain[i].toInt()).toByte() }
            chain = desEnc.doFinal(block)
        }
        chain = desDec.doFinal(chain)
        chain = desEnc.doFinal(chain)
        val macTmp = chain.copyOfRange(0, 4)
        val macBytes = byteArrayOf((macTmp[0].toInt() xor macTmp[2].toInt()).toByte(), (macTmp[1].toInt() xor macTmp[3].toInt()).toByte())
        val iMac = ((macBytes[0].toInt() and 0xff) shl 8) or (macBytes[1].toInt() and 0xff)
        return "17$sort" + iMac.toString().padStart(5, '0')
    }

    /** 与官方 CampusCodeGenUtils.gen17Code 一致：用 keyBean 生成 26 位码 */
    fun gen17Code(key: KeyBean, strHex: String, timeDiffMillis: Long, nowMillis: Long = System.currentTimeMillis()): String =
        generateTOTP(key.d, key.e, nowMillis - timeDiffMillis, strHex, key.t3, 6)

    fun hexToBytes(hex: String): ByteArray {
        val s = hex.trim()
        require(s.length % 2 == 0) { "hex 长度必须为偶数" }
        return ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    private fun pow10(n: Int): Int {
        var r = 1
        repeat(n) { r *= 10 }
        return r
    }
}
