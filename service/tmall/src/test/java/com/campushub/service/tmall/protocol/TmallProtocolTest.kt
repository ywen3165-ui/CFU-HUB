package com.campushub.service.tmall.protocol

import com.campushub.core.common.CampusResult
import com.campushub.core.data.CredentialStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmallProtocolTest {

    // ---- TmallJson ----

    @Test
    fun json_matchesPythonCompactFormat() {
        val inner = TmallJson.stringify(
            linkedMapOf(
                "isv" to "CAMPUS",
                "businessType" to "WASH_AND_CARE",
                "resNo" to "tmxy869451084947543",
                "paymentChannel" to "TMXY_APP",
            ),
        )
        assertEquals(
            """{"isv":"CAMPUS","businessType":"WASH_AND_CARE","resNo":"tmxy869451084947543","paymentChannel":"TMXY_APP"}""",
            inner,
        )
        val outer = TmallJson.stringify(
            linkedMapOf("requestType" to "DEVICE_INFO_GET", "requestJson" to inner),
        )
        assertEquals(
            """{"requestType":"DEVICE_INFO_GET","requestJson":"{\"isv\":\"CAMPUS\",\"businessType\":\"WASH_AND_CARE\",\"resNo\":\"tmxy869451084947543\",\"paymentChannel\":\"TMXY_APP\"}"}""",
            outer,
        )
    }

    @Test
    fun json_mixedTypes_chineseNotEscaped() {
        val s = TmallJson.stringify(
            linkedMapOf("campuses" to listOf("北京", "A"), "n" to 500960, "ok" to true, "nil" to null),
        )
        assertEquals("""{"campuses":["北京","A"],"n":500960,"ok":true,"nil":null}""", s)
    }

    // ---- 签名 / token ----

    @Test
    fun sign_goldenVectors() {
        val data =
            """{"requestType":"DEVICE_INFO_GET","requestJson":"{\"isv\":\"CAMPUS\",\"businessType\":\"WASH_AND_CARE\",\"resNo\":\"tmxy869451084947543\",\"paymentChannel\":\"TMXY_APP\"}"}"""
        assertEquals(
            "0d62dcbbe00e06239d258b72cd10158a",
            TmallMtopClient.sign("8e1c9b7a5d2f4a6b", "1760000000000", "12574478", data),
        )
        val data2 = """{"campuses":["北京","A"],"n":500960,"ok":true,"nil":null}"""
        assertEquals(
            "822ea462ce875e002b0c1f512b68b7f9",
            TmallMtopClient.sign("8e1c9b7a5d2f4a6b", "1760000000000", "12574478", data2),
        )
    }

    @Test
    fun parseToken_stripsTimestampAndToleratesMissingUnderscore() {
        assertEquals("abc123", TmallMtopClient.parseToken("abc123_1760000000000"))
        assertEquals("", TmallMtopClient.parseToken(null))
        assertEquals("", TmallMtopClient.parseToken(""))
        assertEquals("abc123", TmallMtopClient.parseToken("abc123"))
    }

    // ---- 错误 ----

    @Test
    fun mtopError_mapsCodesAndRetryable() {
        val expired = TmallMtopException(listOf("FAIL_SYS_SESSION_EXPIRED::登录态过期"))
        assertEquals("FAIL_SYS_SESSION_EXPIRED", expired.code)
        assertTrue(expired.retryable)
        assertTrue(expired.loginExpired)
        assertTrue(expired.human().contains("重新导入"))

        // 淘宝把 EXPIRED 拼成 EXOIRED，别「修正」它
        assertTrue(TmallMtopException(listOf("FAIL_SYS_TOKEN_EXOIRED::x")).retryable)
        val unauth = TmallMtopException(listOf("FAIL_SYS_UNAUTHORIZED_ENTRANCE::x"))
        assertFalse(unauth.retryable)
        assertEquals("接口未授权", unauth.human())
        // 业务错误码在 ret 的详细文案里（参考项目 CODES 映射）
        val biz = TmallMtopException(listOf("FAIL_SYS_BIZPARAM_MISSED::缺参数"))
        assertFalse(biz.retryable)
        assertTrue(biz.human().contains("参数"))
    }

    // ---- 二维码解析 ----

    @Test
    fun parseQr_urlAndRawForms() {
        val cases = mapOf(
            "https://share.confong.cn/xh?id=tmxy869451084947543" to "tmxy869451084947543",
            "tmxy869451084947543" to "tmxy869451084947543",
            "630102040" to "630102040",
            "  https://share.confong.cn/xh?id=tmxy869451084947543&x=1  " to "tmxy869451084947543",
            "https://share.confong.cn/xh?deviceCode=tmxy869451084947543" to "tmxy869451084947543",
        )
        for ((raw, expect) in cases) {
            val d = TmallParsing.parseQr(raw)
            assertNotNull("解析 $raw", d)
            assertEquals("解析 $raw", expect, d!!.code)
            assertEquals("解析 $raw raw", raw.trim(), d.raw)
        }
        assertNull(TmallParsing.parseQr("https://example.com/hello"))
        assertNull(TmallParsing.parseQr(""))
        assertNull(TmallParsing.parseQr("12345"))
        assertNull(TmallParsing.parseQr("tmxy123"))
    }

    @Test
    fun scannedCode_deviceIdStripsTmxyPrefix() {
        assertEquals("869451084947543", TmallParsing.parseQr("https://share.confong.cn/xh?id=tmxy869451084947543")!!.deviceId)
        assertNull(TmallParsing.parseQr("630102040")!!.deviceId)
    }

    // ---- 设备信息解析 ----

    private val deviceInfoBody = """
        {"api":"mtop.tmall.campus.share.applet.general.device.info","data":{"data":{
          "deviceResponse":{
            "deviceCode":"630102040","deviceId":"869451084947543","deviceName":"仰山A-2层直饮水机",
            "address":"2层东侧","buildingName":"仰山公寓A","campusAreaName":"赤峰大学",
            "onlineStatus":"ONLINE","deviceCanUse":true,"runningStatus":"IDLE",
            "faultStatus":"WELL_FUNCTIONING","faultInfo":""
          },
          "bizTimeConfig":{"isInBusinessTime":true}
        }},"ret":["SUCCESS::调用成功"],"v":"1.0"}
    """.trimIndent()

    @Test
    fun parseDeviceInfo_extractsDeviceFields() {
        val d = TmallParsing.parseDeviceInfo(deviceInfoBody, "tmxy869451084947543")
        assertNotNull(d)
        assertEquals("630102040", d!!.resNo)
        assertEquals("869451084947543", d.deviceId)
        assertEquals("仰山A-2层直饮水机", d.name)
        assertEquals("仰山公寓A · 2层东侧", d.location)
        assertEquals("赤峰大学", d.campus)
        assertTrue(d.online)
        assertTrue(d.canUse)
        assertTrue(d.inBusinessTime)
        assertEquals("", d.faultText)
        assertTrue(d.unlockable)
    }

    @Test
    fun parseDeviceInfo_offlineOrFaultIsNotUnlockable() {
        val body = deviceInfoBody
            .replace("\"onlineStatus\":\"ONLINE\"", "\"onlineStatus\":\"OFFLINE\"")
            .replace("\"isInBusinessTime\":true", "\"isInBusinessTime\":false")
        val d = TmallParsing.parseDeviceInfo(body, "630102040")!!
        assertFalse(d.online)
        assertFalse(d.inBusinessTime)
        assertFalse(d.unlockable)

        val fault = deviceInfoBody.replace("\"faultInfo\":\"\"", "\"faultInfo\":\"滤芯到期\"")
        assertEquals("滤芯到期", TmallParsing.parseDeviceInfo(fault, "630102040")!!.faultText)
        assertFalse(TmallParsing.parseDeviceInfo(fault, "630102040")!!.unlockable)
    }

    @Test
    fun parseDeviceInfo_rejectsUnexpectedStructure() {
        assertNull(TmallParsing.parseDeviceInfo("{}", "630102040"))
        assertNull(TmallParsing.parseDeviceInfo("""{"data":{"data":{}}}""", "630102040"))
        assertNull(TmallParsing.parseDeviceInfo("not json", "630102040"))
    }

    @Test
    fun parseStartResult_readsOrderIds() {
        val body = """{"data":{"isvOrderId":"360584003","shareServiceInfoId":"353064725"},"ret":["SUCCESS::调用成功"]}"""
        val r = TmallParsing.parseStartResult(body)
        assertEquals("360584003", r.isvOrderId)
        assertEquals("353064725", r.serviceInfoId)
        assertEquals(body, r.raw)

        val empty = TmallParsing.parseStartResult("""{"data":null}""")
        assertEquals("", empty.isvOrderId)
        assertEquals("", empty.serviceInfoId)
    }

    // ---- Cookie 解析 / 吸收 ----

    @Test
    fun cookieImport_parsesCookieHeaderLines() {
        val map = TmallCookieImport.parse("Cookie: cookie2=abc123; _m_h5_tk=tok_999; _tb_token_=xyz")
        assertEquals("abc123", map["cookie2"])
        assertEquals("tok_999", map["_m_h5_tk"])
        assertEquals("xyz", map["_tb_token_"])

        val multi = TmallCookieImport.parse(
            "cookie2=one; Domain=.confong.cn; Path=/\n_m_h5_tk=tk_1; Path=/\nsecure=1; HttpOnly",
        )
        assertEquals("one", multi["cookie2"])
        assertEquals("tk_1", multi["_m_h5_tk"])
        assertFalse(multi.containsKey("Domain"))
        assertFalse(multi.containsKey("secure"))
        assertFalse(multi.containsKey("HttpOnly"))
    }

    @Test
    fun cookieImport_parsesJsonObject() {
        val map = TmallCookieImport.parse("""{"cookie2":"c2","_m_h5_tk":"t_2"}""")
        assertEquals("c2", map["cookie2"])
        assertEquals("t_2", map["_m_h5_tk"])
    }

    @Test
    fun cookieAbsorb_cookie2OnlyAcceptsConfongDomain() {
        val jar = linkedMapOf("cookie2" to "old-confong", "x" to "1")
        TmallCookieRules.absorb(
            jar,
            listOf(
                "cookie2=taobao-one; Domain=.taobao.com; Path=/",
                "cookie2=confong-new; Domain=.confong.cn; Path=/",
                "cookie2=taobao-two; Domain=.taobao.com; Path=/",
            ),
        )
        assertEquals("confong-new", jar["cookie2"])
        assertEquals("1", jar["x"])

        // 没有 cookie2 时允许先收下（应用内首次导入）
        val fresh = linkedMapOf<String, String>()
        TmallCookieRules.absorb(fresh, listOf("cookie2=seed; Domain=.taobao.com; Path=/"))
        assertEquals("seed", fresh["cookie2"])
        assertTrue(TmallCookieRules.isConfongScoped("cookie2=x; Domain=.confong.cn; Path=/"))
        assertFalse(TmallCookieRules.isConfongScoped("cookie2=x; Domain=.taobao.com; Path=/"))
    }

    // ---- TmallClient（内存 CredentialStore，无网络） ----

    private class MemoryStore : CredentialStore {
        val map = mutableMapOf<String, String>()
        override suspend fun put(serviceId: String, key: String, value: String) {
            map["$serviceId/$key"] = value
        }
        override suspend fun get(serviceId: String, key: String): String? = map["$serviceId/$key"]
        override suspend fun remove(serviceId: String, key: String) {
            map.remove("$serviceId/$key")
        }
        override suspend fun clear(serviceId: String) {
            map.keys.removeAll { it.startsWith("$serviceId/") }
        }
    }

    @Test
    fun client_importCookies_requiresCookie2_andPersists() = runBlocking {
        val store = MemoryStore()
        val client = TmallClient(store)

        val missing = client.importCookies("_m_h5_tk=tk_1; foo=bar")
        assertTrue(missing is CampusResult.Failure)

        val ok = client.importCookies("cookie2=cm-secret; _m_h5_tk=tk_1; _tb_token_=tb")
        assertTrue(ok is CampusResult.Success)
        assertEquals("cm-secret", client.session?.get("cookie2"))

        val restored = TmallClient(store).restore()
        assertEquals("cm-secret", restored?.get("cookie2"))
        assertEquals("tk_1", restored?.get("_m_h5_tk"))
    }

    @Test
    fun client_devices_addUpdateRemoveAndCap() = runBlocking {
        val client = TmallClient(MemoryStore())
        val d1 = TmallWaterDevice(
            query = "tmxy869451084947543", resNo = "630102040", deviceId = "869451084947543",
            name = "仰山A-2层直饮水机", address = "2层东侧", building = "仰山公寓A", campus = "赤峰大学",
            online = true, canUse = true, inBusinessTime = true, runningStatus = "IDLE", faultText = "",
        )
        assertTrue(client.rememberDevice(d1) is CampusResult.Success)
        assertEquals(1, client.devices().size)

        // 同一 resNo 再导入只更新信息，不重复、不覆盖上次使用时间
        val touched = client.touchDevice("630102040")
        assertEquals(1, touched.size)
        assertTrue(touched.first().lastUsedAt > 0)
        val oldAt = client.devices().first().lastUsedAt
        client.rememberDevice(d1.copy(name = "新名字"))
        val after = client.devices().first()
        assertEquals("新名字", after.name)
        assertEquals(oldAt, after.lastUsedAt)

        // 上限 30 台
        repeat(29) { i ->
            val r = client.rememberDevice(d1.copy(resNo = "6301020${10 + i}", deviceId = "dev$i"))
            assertTrue(r is CampusResult.Success)
        }
        assertEquals(30, client.devices().size)
        val overflow = client.rememberDevice(d1.copy(resNo = "999999999"))
        assertTrue(overflow is CampusResult.Failure)

        val left = client.removeDevice("630102040")
        assertEquals(29, left.size)
        assertFalse(left.any { it.resNo == "630102040" })
    }

    @Test
    fun client_unlockAndQuery_withoutSessionFailsGracefully() = runBlocking {
        val client = TmallClient(MemoryStore())
        val q = client.queryDevice("not-a-qr")
        assertTrue(q is CampusResult.Failure)

        val validQr = client.queryDevice("tmxy869451084947543")
        assertTrue(validQr is CampusResult.Failure)
        assertTrue((validQr as CampusResult.Failure).message.contains("请先导入"))

        val unlock = client.unlock(TmallSavedDevice("630102040", "", "饮水机", "", 0))
        assertTrue(unlock is CampusResult.Failure)
        assertTrue((unlock as CampusResult.Failure).message.contains("请先导入"))

        val stop = client.stop("630102040", "360584003")
        assertTrue(stop is CampusResult.Failure)
    }

    // ---- 应用内网页登录 Cookie 合并（纯逻辑） ----

    @Test
    fun webCookies_confongCookie2WinsOverTaobaoAndOtherCookiesMerge() {
        val r = TmallWebCookies.extract(
            listOf(
                "https://login.m.taobao.com" to "cookie2=tb-anon; _tb_token_=tb1; _m_h5_tk=tk_1",
                "https://www.confong.cn" to "cookie2=cf-real; _tb_token_=cf1; foo=bar",
                "https://h5api.m.taobao.com" to "x5sec=ok",
            ),
        )
        assertTrue(r.hasConfongCookie2)
        assertTrue(r.canImport)
        assertEquals("cf-real", r.cookies["cookie2"])
        assertEquals("cf1", r.cookies["_tb_token_"])
        assertEquals("tk_1", r.cookies["_m_h5_tk"])
        assertEquals("ok", r.cookies["x5sec"])
        assertEquals("bar", r.cookies["foo"])
        val raw = r.rawCookieHeader()
        assertTrue(raw.contains("cookie2=cf-real"))
        assertFalse(raw.contains("tb-anon"))
    }

    @Test
    fun webCookies_taobaoOnlyIsNotImportable() {
        val r = TmallWebCookies.extract(
            listOf(
                "https://login.m.taobao.com" to "cookie2=tb-anon; _tb_token_=tb1",
                "https://share.confong.cn" to null,
                "https://www.confong.cn" to "",
            ),
        )
        assertFalse(r.hasConfongCookie2)
        assertFalse(r.canImport)
        assertTrue(r.hasTaobaoCookie2)
        assertFalse(r.cookies.containsKey("cookie2"))
        assertFalse(r.taobaoLoginHint)
    }

    @Test
    fun webCookies_taobaoLoginHintRequiresRealLoginCookie() {
        // 仅匿名 cookie2/_tb_token_：只是打开过登录页
        val anon = TmallWebCookies.extract(listOf("https://login.m.taobao.com" to "cookie2=anon; _tb_token_=t"))
        assertFalse(anon.taobaoLoginHint)

        // 登录后才有的 sgcookie/unb：判定为已登录淘宝但没有 confong cookie2
        val logged = TmallWebCookies.extract(
            listOf("https://www.taobao.com" to "cookie2=real; _tb_token_=t; sgcookie=abc; unb=22001"),
        )
        assertTrue(logged.hasTaobaoCookie2)
        assertTrue(logged.taobaoLoginHint)
        assertFalse(logged.hasConfongCookie2)
        assertFalse(logged.canImport)
    }

    @Test
    fun webCookies_originMatching() {
        assertTrue(TmallWebCookies.isConfongOrigin("https://share.confong.cn"))
        assertTrue(TmallWebCookies.isConfongOrigin("https://confong.cn"))
        assertFalse(TmallWebCookies.isConfongOrigin("https://evilconfong.cn"))
        assertTrue(TmallWebCookies.isTaobaoOrigin("https://h5api.m.taobao.com"))
        assertFalse(TmallWebCookies.isTaobaoOrigin("https://www.confong.cn"))
    }

    @Test
    fun webCookies_confongOverridesTaobaoAndUnknownOriginDropped() {
        val r = TmallWebCookies.extract(
            listOf(
                "https://www.confong.cn" to "cookie2=cf-real; _m_h5_tk=cf-token; _tb_token_=cf-tb; only_cf=1",
                "https://www.taobao.com" to "cookie2=tb-anon; _m_h5_tk=tb-token; _tb_token_=tb-tb; sgcookie=abc; unb=22001",
                "https://evil.example.com" to "cookie2=evil; leak=should-not-pass",
            ),
        )
        assertEquals("cf-real", r.cookies["cookie2"])
        assertEquals("cf-token", r.cookies["_m_h5_tk"])
        assertEquals("cf-tb", r.cookies["_tb_token_"])
        assertEquals("1", r.cookies["only_cf"])
        assertTrue(r.taobaoLoginHint)
        assertFalse(r.cookies.containsKey("leak"))
        assertFalse(r.rawCookieHeader().contains("tb-anon"))
        assertFalse(r.rawCookieHeader().contains("should-not-pass"))
    }

    @Test
    fun webCookies_shouldAutoImportRejectsAnonymousCookie2() {
        // 匿名访问 confong 下发 cookie2、淘宝页没有任何登录 Cookie：不能自动保存
        val anon = TmallWebCookies.extract(
            listOf("https://www.confong.cn" to "cookie2=anon-cf34; _tb_token_=t"),
        )
        assertTrue(anon.canImport)
        assertFalse(TmallWebCookies.shouldAutoImport(null, anon))

        // 已登录淘宝 + confong cookie2 与基线不同：允许自动保存
        val logged = TmallWebCookies.extract(
            listOf(
                "https://www.confong.cn" to "cookie2=real-cf; _m_h5_tk=cf-token",
                "https://www.taobao.com" to "cookie2=tb; sgcookie=abc; unb=22001",
            ),
        )
        assertTrue(TmallWebCookies.shouldAutoImport("anon-cf", logged))

        // 与基线相同（未刷新登录态）：即使有登录提示也不自动保存
        assertFalse(TmallWebCookies.shouldAutoImport("real-cf", logged))
        // 基线为空但仍是匿名 cookie2（没有淘宝登录提示）：不保存
        assertFalse(TmallWebCookies.shouldAutoImport(null, anon))
    }

    @Test
    fun client_logoutClearsCookiesButKeepsDevices() = runBlocking {
        val store = MemoryStore()
        val client = TmallClient(store)
        client.importCookies("cookie2=cm-secret")
        client.rememberDevice(
            TmallWaterDevice(
                "630102040", "630102040", "869451084947543", "饮水机", "", "", "",
                true, true, true, "IDLE", "",
            ),
        )
        client.logout()
        assertNull(client.session)
        assertNull(TmallClient(store).restore())
        assertEquals(1, client.devices().size)
    }
}
