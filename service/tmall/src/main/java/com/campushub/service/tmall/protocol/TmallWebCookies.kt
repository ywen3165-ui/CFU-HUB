package com.campushub.service.tmall.protocol

/**
 * 应用内网页登录（方案 A）从 WebView CookieManager 读取各域 Cookie 后的纯逻辑合并与判定。
 *
 * 关键规则：校园身份只认 `.confong.cn` 域的 `cookie2`。淘宝/天猫域（`.taobao.com` 等）
 * 也会下发同名 `cookie2`（匿名访问就有），绝不能拿来顶替 confong 的那条，也不写入结果。
 */
data class TmallWebCookieResult(
    /** 合并后的 Cookie（`cookie2` 仅来自 confong 域） */
    val cookies: LinkedHashMap<String, String>,
    /** 是否拿到 `.confong.cn` 域的 cookie2（校园登录态） */
    val hasConfongCookie2: Boolean,
    /** 是否在淘宝/天猫域见到过 cookie2（匿名访问也会有，仅作诊断） */
    val hasTaobaoCookie2: Boolean,
    /** 是否出现淘宝真正登录后才有的 Cookie（用于区分「已登录淘宝」与「只是打开过登录页」） */
    val taobaoLoginHint: Boolean,
) {
    val canImport: Boolean get() = hasConfongCookie2 && !cookies["cookie2"].isNullOrBlank()

    /** 可直接交给 [TmallCookieImport] / [TmallClient.importCookies] 的 Cookie 头 */
    fun rawCookieHeader(): String = TmallCookieRules.header(cookies)
}

object TmallWebCookies {
    /** 需要读取 Cookie 的固定域（另加当前页面 origin）。不读 passport.confong.cn：它匿名访问也会下发 cookie2 */
    val DEFAULT_ORIGINS = listOf(
        "https://share.confong.cn",
        "https://confong.cn",
        "https://www.confong.cn",
        "https://biz.confong.cn",
        "https://h5api.m.taobao.com",
    )

    /** 淘宝登录成功后才会出现的 Cookie 名（匿名登录页只有 cookie2/_tb_token_/t 等） */
    private val TAOBAO_LOGIN_COOKIE_NAMES = setOf(
        "sgcookie", "unb", "cookie17", "_l_g_", "lgc", "tracknick", "_nk_", "uc1", "dnk",
    )

    /**
     * @param sources (origin, CookieManager.getCookie(origin) 返回值) 列表
     */
    fun extract(sources: List<Pair<String, String?>>): TmallWebCookieResult {
        val jar = LinkedHashMap<String, String>()
        var confongCookie2: String? = null
        var taobaoCookie2 = false
        var taobaoLoginHint = false

        val parsedSources = sources.mapNotNull { (origin, header) ->
            if (header.isNullOrBlank()) return@mapNotNull null
            val parsed = TmallCookieImport.parse(header)
            if (parsed.isEmpty()) return@mapNotNull null
            val confong = isConfongOrigin(origin)
            val taobao = !confong && isTaobaoOrigin(origin)
            if (!confong && !taobao) return@mapNotNull null // 非 confong / taobao 来源一律丢弃
            Triple(origin, confong, parsed)
        }

        // 第一遍：淘宝域（仅作兜底通用 Cookie，且记录登录提示 / cookie2 诊断）
        for ((_, confong, parsed) in parsedSources) {
            if (confong) continue
            for ((name, value) in parsed) {
                if (value.isBlank()) continue
                if (name == "cookie2") {
                    taobaoCookie2 = true
                    continue // 非 confong 域的 cookie2 一律不写入结果
                }
                if (name in TAOBAO_LOGIN_COOKIE_NAMES) taobaoLoginHint = true
                jar.putIfAbsent(name, value)
            }
        }

        // 第二遍：confong 域优先覆盖同名 Cookie（如 _m_h5_tk / _tb_token_）
        for ((_, confong, parsed) in parsedSources) {
            if (!confong) continue
            for ((name, value) in parsed) {
                if (value.isBlank()) continue
                if (name == "cookie2") {
                    confongCookie2 = value
                    continue
                }
                jar[name] = value
            }
        }
        if (!confongCookie2.isNullOrBlank()) jar["cookie2"] = confongCookie2
        return TmallWebCookieResult(
            cookies = jar,
            hasConfongCookie2 = !confongCookie2.isNullOrBlank(),
            hasTaobaoCookie2 = taobaoCookie2,
            taobaoLoginHint = taobaoLoginHint,
        )
    }

    /**
     * 自动保存判定：避免把匿名 `.confong.cn` cookie2（未登录访问也会下发）误当登录态。
     * 需同时满足：拿到 confong cookie2、与进入页面时的基线值不同、且淘宝页出现真正登录后才有的 Cookie。
     */
    fun shouldAutoImport(baselineCookie2: String?, result: TmallWebCookieResult): Boolean =
        result.canImport && result.cookies["cookie2"] != baselineCookie2 && result.taobaoLoginHint

    fun isConfongOrigin(origin: String): Boolean {
        val host = hostOf(origin) ?: return false
        return host == TmallCookieRules.CONFONG_DOMAIN || host.endsWith(".${TmallCookieRules.CONFONG_DOMAIN}")
    }

    fun isTaobaoOrigin(origin: String): Boolean {
        val host = hostOf(origin) ?: return false
        return TAOBAO_DOMAINS.any { host == it || host.endsWith(".$it") }
    }

    private val TAOBAO_DOMAINS = listOf("taobao.com", "tmall.com", "taobao.net")

    private fun hostOf(origin: String): String? {
        val host = origin.substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
            .lowercase()
        return host.ifBlank { null }
    }
}
