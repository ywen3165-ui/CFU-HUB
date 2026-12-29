package com.campushub.service.tmall.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.abs

/**
 * 从剪贴板任意文本中提取天猫校园登录态 Cookie（纯函数，便于单测）。
 *
 * 支持的剪贴板内容形态：
 *  - 标准 Cookie 请求头：`cookie2=...; _m_h5_tk=...; _tb_token_=...`（可带 `Cookie:` 前缀）
 *  - 多行 Set-Cookie / 带属性的响应头
 *  - JSON：`{"cookie2":"...","_m_h5_tk":"..."}`，或抓包工具导出的 headers 数组 / 键值对象
 *  - 整段抓包文本（请求行 + Host + Cookie 头）或夹带 `cookie2=...` 的任意文字
 *
 * `cookie2` 是多域同名 Cookie（`.taobao.com` 与 `.confong.cn` 各一条），
 * 这里优先取靠近 `confong.cn` 上下文（Host / URL / Domain）的那一条，避免拿到淘宝域的值。
 * 不打印、不落盘任何 Cookie 内容。
 */
object TmallClipboardCookieExtractor {
    private const val CONFONG = "confong.cn"

    /** 天猫校园链路关键 Cookie：即使文本不是标准 Cookie 头，也会在任意位置扫描这些名字 */
    private val KNOWN_NAMES = listOf(
        "cookie2", "_m_h5_tk", "_m_h5_tk_enc", "_tb_token_", "x5sec",
        "_samesite_flag_", "cookie17", "unb", "sg", "csg", "skt",
        "uc1", "uc3", "uc4", "tracknick", "lgc", "dnk", "_nk_", "_l_g_",
        "isg", "tfstk", "cna", "existShop",
    )
    private val KNOWN_SET = KNOWN_NAMES.toSet()

    private val ATTR_NAMES = setOf(
        "domain", "path", "expires", "max-age", "secure", "httponly", "samesite", "priority", "partitioned",
    )
    private val HEADER_KEYS = setOf("cookie", "set-cookie", "cookieheader", "cookie_header")
    private val META_KEYS = setOf(
        "domain", "path", "expires", "httponly", "secure", "samesite", "host", "hostonly", "session",
    )

    private val COOKIE_NAME_RE = Regex("""^[A-Za-z_][A-Za-z0-9_.\-]*$""")

    /** `name=value`：name 前不能是名字字符；value 遇到分隔符停止（排除 `;`、空白、引号、逗号、`&` 等） */
    private val PAIR_RE = Regex("""(?<![A-Za-z0-9_.\-])([A-Za-z_][A-Za-z0-9_.\-]{0,40})\s*=\s*([^;\s"'<>,}\]&)]+)""")

    /** 关键 Cookie：支持 `name=value`、`"name":"value"`、`name: value` 三种常见写法 */
    private val CRITICAL_RES: Map<String, Regex> = KNOWN_NAMES.associateWith { key ->
        Regex("""(?<![A-Za-z0-9_])${Regex.escape(key)}\s*[=:]\s*["']?([^"'\s;,&}\])<>\\]+)""")
    }

    private val TRAILING_PUNCT = Regex("""[.,;。，；、]+$""")

    /**
     * 提取 Cookie 键值（保持出现顺序）。没有识别到任何 Cookie 时返回空 Map；
     * 是否构成有效天猫校园登录态以 [hasCookie2] 为准。
     */
    fun extract(raw: String): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        val text = raw.trim()
        if (text.isEmpty()) return out

        val cookie2Candidates = ArrayList<Pair<String, Int>>() // 值 to 在文本中的位置
        val confongCookie2 = ArrayList<String>()

        // 1) JSON 结构化解析（抓包导出 / headers 数组 / 直接 Cookie 对象）
        if (text.startsWith("{") || text.startsWith("[")) {
            val root = runCatching { Json.parseToJsonElement(text) }.getOrNull()
            if (root != null) {
                val embedded = ArrayList<String>()
                walkJson(root, out, confongCookie2, embedded, inConfong = false, depth = 0)
                for (s in embedded) scanText(s, out, cookie2Candidates)
            }
        }

        // 2) 文本扫描（Cookie 头 / Set-Cookie / 抓包原文 / 任意夹带 cookie2 的文字）
        scanText(text, out, cookie2Candidates)

        // 3) cookie2 去歧义：confong 域优先
        val chosen = when {
            confongCookie2.isNotEmpty() -> confongCookie2.last()
            cookie2Candidates.isNotEmpty() -> pickCookie2(text, cookie2Candidates)
            else -> null
        }
        if (!chosen.isNullOrBlank()) out["cookie2"] = chosen

        out.keys.removeAll { it.lowercase() in ATTR_NAMES }
        return out
    }

    /** 拼成标准 Cookie 请求头（`k=v; k2=v2`），可直接交给 TmallClient.importCookies */
    fun toHeader(cookies: Map<String, String>): String =
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    /** 文本中是否含可用的天猫校园登录态（至少能提取到非空 cookie2） */
    fun hasCookie2(raw: String): Boolean = !extract(raw)["cookie2"].isNullOrBlank()

    // ---- JSON 遍历 ----

    private fun walkJson(
        el: JsonElement,
        out: MutableMap<String, String>,
        confongCookie2: MutableList<String>,
        embedded: MutableList<String>,
        inConfong: Boolean,
        depth: Int,
    ) {
        when (el) {
            is JsonArray -> el.forEach { walkJson(it, out, confongCookie2, embedded, inConfong, depth + 1) }
            is JsonObject -> {
                val stringValues = el.values.filterIsInstance<JsonPrimitive>()
                    .filter { it.isString }
                    .map { it.content }
                val hereConfong = inConfong || stringValues.any { it.contains(CONFONG, ignoreCase = true) }

                // 抓包 headers / cookies 数组里的 { "name": "Cookie", "value": "cookie2=..." } 或
                // { "name": "cookie2", "value": "...", "domain": ".confong.cn" }
                val name = primitiveString(el["name"]) ?: primitiveString(el["Name"])
                val value = primitiveString(el["value"]) ?: primitiveString(el["Value"])
                if (name != null && value != null) {
                    val lower = name.lowercase()
                    when {
                        lower in HEADER_KEYS -> embedded.add(value)
                        COOKIE_NAME_RE.matches(name) && lower !in ATTR_NAMES && lower !in META_KEYS && value.isNotEmpty() -> {
                            if (name == "cookie2") {
                                if (hereConfong) confongCookie2.add(value)
                                if (!out.containsKey(name)) out[name] = value
                            } else {
                                out[name] = value
                            }
                        }
                    }
                }

                // 直接 Cookie 对象（如 {"cookie2":"...","_m_h5_tk":"..."}）：只在最外层且无明显 URL 值时全部接受
                val topLevelCookieMap = depth == 0 &&
                    (el.containsKey("cookie2") || el.keys.any { it in KNOWN_SET }) &&
                    stringValues.none { it.startsWith("http://", true) || it.startsWith("https://", true) }

                el.forEach { (key, child) ->
                    val lower = key.lowercase()
                    if (child is JsonPrimitive && child.isString) {
                        val v = child.content
                        when {
                            lower in HEADER_KEYS -> embedded.add(v)
                            key in KNOWN_SET || (key.startsWith("_") && COOKIE_NAME_RE.matches(key)) -> {
                                if (key == "cookie2") {
                                    if (hereConfong) confongCookie2.add(v) else if (!out.containsKey("cookie2")) out[key] = v
                                } else {
                                    out[key] = v
                                }
                            }
                            topLevelCookieMap && COOKIE_NAME_RE.matches(key) &&
                                lower !in ATTR_NAMES && lower !in META_KEYS && v.isNotEmpty() -> out[key] = v
                            v.contains("cookie2=") || v.contains("_m_h5_tk=") -> embedded.add(v)
                        }
                    } else if (child is JsonObject || child is JsonArray) {
                        walkJson(child, out, confongCookie2, embedded, hereConfong, depth + 1)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun primitiveString(el: JsonElement?): String? =
        (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    // ---- 文本扫描 ----

    private fun scanText(
        text: String,
        out: MutableMap<String, String>,
        cookie2Candidates: MutableList<Pair<String, Int>>,
    ) {
        var offset = 0
        val lines = text.split('\n')
        for (line in lines) {
            val lower = line.lowercase()
            val hasCookieHint = lower.contains("cookie") || lower.contains("domain=") || lower.contains("path=/")
            val pairs = PAIR_RE.findAll(line).toList()
            val cookieLikeLine = hasCookieHint || pairs.size >= 2

            // 1) 整行像 Cookie（Cookie 头 / Set-Cookie / JSON 片段）→ 解析全部 name=value
            if (cookieLikeLine) {
                for (m in pairs) {
                    val name = m.groupValues[1]
                    val value = cleanValue(m.groupValues[2])
                    if (name.isEmpty() || value.isEmpty()) continue
                    if (name.lowercase() in ATTR_NAMES) continue
                    if (!COOKIE_NAME_RE.matches(name)) continue
                    if (name == "cookie2") {
                        cookie2Candidates.add(value to (offset + m.range.first))
                        if (!out.containsKey("cookie2")) out["cookie2"] = value
                    } else {
                        out[name] = value
                    }
                }
            }

            // 2) 关键 Cookie 任意位置扫描（补足单行 name=value、JSON "k":"v"、夹带在文字里的情况）
            for ((key, regex) in CRITICAL_RES) {
                for (m in regex.findAll(line)) {
                    val value = cleanValue(m.groupValues[1])
                    if (value.isEmpty()) continue
                    val pos = offset + m.range.first
                    if (key == "cookie2") {
                        if (cookie2Candidates.none { it.second == pos }) cookie2Candidates.add(value to pos)
                        if (!out.containsKey("cookie2")) out["cookie2"] = value
                    } else if (!out.containsKey(key) || cookieLikeLine) {
                        out[key] = value
                    }
                }
            }
            offset += line.length + 1
        }
    }

    private fun cleanValue(v: String): String = v.trim().replace(TRAILING_PUNCT, "")

    /**
     * 多个 cookie2 候选时选靠近 `confong.cn` 的那条；文本里没有 confong 线索时取第一条。
     */
    private fun pickCookie2(text: String, candidates: List<Pair<String, Int>>): String {
        val distinct = candidates.map { it.first }.distinct()
        if (distinct.size == 1) return distinct.first()
        val lower = text.lowercase()
        val confongPositions = ArrayList<Int>()
        var idx = lower.indexOf(CONFONG)
        while (idx >= 0) {
            confongPositions.add(idx)
            idx = lower.indexOf(CONFONG, idx + 1)
        }
        if (confongPositions.isEmpty()) return candidates.first().first
        return candidates.minByOrNull { (_, pos) -> confongPositions.minOf { abs(it - pos) } }?.first
            ?: candidates.first().first
    }
}
