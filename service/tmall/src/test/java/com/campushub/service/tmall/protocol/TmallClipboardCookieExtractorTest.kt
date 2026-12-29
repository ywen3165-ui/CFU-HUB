package com.campushub.service.tmall.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmallClipboardCookieExtractorTest {

    @Test
    fun cookieHeader_extractsAllCommonCookies() {
        val raw = "Cookie: cookie2=abc123; _m_h5_tk=tok_999_1760000000000; _m_h5_tk_enc=enc456; _tb_token_=xyz789"
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertEquals("abc123", map["cookie2"])
        assertEquals("tok_999_1760000000000", map["_m_h5_tk"])
        assertEquals("enc456", map["_m_h5_tk_enc"])
        assertEquals("xyz789", map["_tb_token_"])
        assertTrue(TmallClipboardCookieExtractor.hasCookie2(raw))
        assertEquals(
            "cookie2=abc123; _m_h5_tk=tok_999_1760000000000; _m_h5_tk_enc=enc456; _tb_token_=xyz789",
            TmallClipboardCookieExtractor.toHeader(map),
        )
    }

    @Test
    fun header_roundTripsThroughTmallCookieImport() {
        val raw = "cookie2=cm-secret; _m_h5_tk=tk_1; _tb_token_=tb"
        val extracted = TmallClipboardCookieExtractor.extract(raw)
        val header = TmallClipboardCookieExtractor.toHeader(extracted)
        val reparsed = TmallCookieImport.parse(header)
        assertEquals(extracted, reparsed)
        assertEquals("cm-secret", reparsed["cookie2"])
    }

    @Test
    fun cookieHeader_withSpacesAroundEquals() {
        val map = TmallClipboardCookieExtractor.extract("cookie2 = abc123 ; _m_h5_tk = tk_1 ")
        assertEquals("abc123", map["cookie2"])
        assertEquals("tk_1", map["_m_h5_tk"])
    }

    @Test
    fun setCookieLines_picksConfongCookie2OverTaobao() {
        // taobao 域在前、confong 域在后
        val raw = """
            Set-Cookie: cookie2=taobao_value; Domain=.taobao.com; Path=/; Secure; HttpOnly
            Set-Cookie: cookie2=confong_value; Domain=.confong.cn; Path=/; Secure
            Set-Cookie: _m_h5_tk=tk_abc_1760000000000; Domain=.taobao.com; Path=/
        """.trimIndent()
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertEquals("confong_value", map["cookie2"])
        assertEquals("tk_abc_1760000000000", map["_m_h5_tk"])
        assertFalse(map.containsKey("Domain"))
        assertFalse(map.containsKey("Path"))
        assertFalse(map.containsKey("Secure"))
        assertFalse(map.containsKey("HttpOnly"))

        // 顺序反过来同样取 confong 域
        val reversed = """
            Set-Cookie: cookie2=confong_value; Domain=.confong.cn; Path=/
            Set-Cookie: cookie2=taobao_value; Domain=.taobao.com; Path=/
        """.trimIndent()
        assertEquals("confong_value", TmallClipboardCookieExtractor.extract(reversed)["cookie2"])
    }

    @Test
    fun multiLinePlainHeader_extractsCookies() {
        val raw = "cookie2=abc123;\n_m_h5_tk=tk_1;\n_tb_token_=tb_2;\n"
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertEquals("abc123", map["cookie2"])
        assertEquals("tk_1", map["_m_h5_tk"])
        assertEquals("tb_2", map["_tb_token_"])
    }

    @Test
    fun jsonFlatObject() {
        val raw = """{"cookie2":"c2_json","_m_h5_tk":"t_2","_tb_token_":"tb_json"}"""
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertEquals("c2_json", map["cookie2"])
        assertEquals("t_2", map["_m_h5_tk"])
        assertEquals("tb_json", map["_tb_token_"])
    }

    @Test
    fun jsonCapture_headersArrayWithCookieString() {
        val raw = """
            {"request":{"method":"GET","url":"https://share.confong.cn/xh?id=1",
              "headers":[{"name":"Cookie","value":"cookie2=cap_c2; _m_h5_tk=cap_tk_1; _tb_token_=cap_tb"}]}}
        """.trimIndent()
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertEquals("cap_c2", map["cookie2"])
        assertEquals("cap_tk_1", map["_m_h5_tk"])
        assertEquals("cap_tb", map["_tb_token_"])
    }

    @Test
    fun jsonCapture_cookieObjectsWithDomainPrefersConfong() {
        val raw = """
            {"cookies":[
              {"name":"cookie2","value":"tb_val","domain":".taobao.com"},
              {"name":"cookie2","value":"cf_val","domain":".confong.cn"},
              {"name":"_m_h5_tk","value":"tk_9_1760000000000","domain":".taobao.com"}
            ]}
        """.trimIndent()
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertEquals("cf_val", map["cookie2"])
        assertEquals("tk_9_1760000000000", map["_m_h5_tk"])
    }

    @Test
    fun rawHttpCapture_twoRequestsPrefersConfongRequestCookie2() {
        val raw = """
            GET https://h5api.m.taobao.com/h5/mtop.x/1.0/?jsv=2.7.2 HTTP/1.1
            Host: h5api.m.taobao.com
            Cookie: cookie2=TAOBAO_DOMAIN_VALUE; _m_h5_tk=tk_a_1760000000000; _tb_token_=tb_a

            GET https://share.confong.cn/xh?id=tmxy869451084947543 HTTP/1.1
            Host: share.confong.cn
            Cookie: cookie2=CONFONG_DOMAIN_VALUE; _m_h5_tk=tk_a_1760000000000; _tb_token_=tb_a
        """.trimIndent()
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertEquals("CONFONG_DOMAIN_VALUE", map["cookie2"])
        assertEquals("tk_a_1760000000000", map["_m_h5_tk"])
        assertEquals("tb_a", map["_tb_token_"])
    }

    @Test
    fun arbitraryTextWithCookie2_stillExtracts() {
        val raw = "帮我导入一下 cookie2=inline_c2 谢谢"
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertEquals("inline_c2", map["cookie2"])
        assertTrue(TmallClipboardCookieExtractor.hasCookie2(raw))
    }

    @Test
    fun trailingPunctuationIsTrimmed() {
        val map = TmallClipboardCookieExtractor.extract("cookie2=abc123。；")
        assertEquals("abc123", map["cookie2"])
        val json = TmallClipboardCookieExtractor.extract("""{"cookie2":"abc123","_m_h5_tk":"tk_1"}""")
        assertEquals("abc123", json["cookie2"])
    }

    @Test
    fun blankOrUnrelatedText_returnsEmptyAndNoCookie2() {
        assertTrue(TmallClipboardCookieExtractor.extract("").isEmpty())
        assertTrue(TmallClipboardCookieExtractor.extract("   \n  ").isEmpty())
        val urlOnly = "https://share.confong.cn/xh?id=tmxy869451084947543"
        val map = TmallClipboardCookieExtractor.extract(urlOnly)
        assertNull(map["cookie2"])
        assertFalse(TmallClipboardCookieExtractor.hasCookie2(urlOnly))

        val noCookie2 = "_m_h5_tk=tk_only; other=value"
        val noCookie2Map = TmallClipboardCookieExtractor.extract(noCookie2)
        assertEquals("tk_only", noCookie2Map["_m_h5_tk"])
        assertFalse(TmallClipboardCookieExtractor.hasCookie2(noCookie2))
    }

    @Test
    fun unrelatedJson_doesNotTreatMetadataAsCookies() {
        val raw = """{"url":"https://share.confong.cn/xh","method":"GET","code":200}"""
        val map = TmallClipboardCookieExtractor.extract(raw)
        assertNull(map["cookie2"])
        assertFalse(map.containsKey("url"))
        assertFalse(map.containsKey("method"))
    }
}
