package com.campushub.feature.tmall

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.campushub.core.common.CampusResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 从已登录的官方天猫校园 App（com.tmall.campus.and）WebView Cookie 库读取登录态。
 *
 * 参考 lmc2007/TMallKey WaterSession：官方 App 的 WebView cookie 库是明文 SQLite
 * （`app_webview/Default/Cookies`），需要 root 读取一次；读完后由 [TmallClient] 用 Keystore
 * 加密保存，之后不再需要 root（直到约 24 天过期）。
 *
 * 只读：用 su cat 把库文件输出到本 App 缓存临时文件，打开只读解析后立即删除，不修改官方 App 数据。
 */
object TmallDeviceCookieReader {
    private const val PKG = "com.tmall.campus.and"
    private const val CONFONG_DOMAIN = "confong.cn"
    private const val CHROME_EPOCH_OFFSET_MS = 11_644_473_600_000L
    private const val SU_TIMEOUT_S = 45L

    private val COOKIE_PATHS = listOf(
        "/data/data/$PKG/app_webview/Default/Cookies",
        "/data/user/0/$PKG/app_webview/Default/Cookies",
        "/data/data/$PKG/app_webview/Cookies",
        "/data/user/0/$PKG/app_webview/Cookies",
        "/data/data/$PKG/app_webview/Default/Network/Cookies",
        "/data/user/0/$PKG/app_webview/Default/Network/Cookies",
    )

    private val DOMAINS = listOf("confong.cn", "taobao.com", "tmall.com", "tmallcampus.com", "taobao.net")

    /** su 常见位置（KernelSU / Magisk / 原生） */
    private val SU_BINS = listOf(
        "su", "/system/bin/su", "/system/xbin/su", "/debug_ramdisk/su", "/sbin/su",
        "/data/adb/ksu/bin/su", "/data/adb/magisk/su",
    )

    /** 普通 App 的 su 在自己的 mount namespace 里可能看不到别的应用数据，多试几种形式 */
    private val SU_FORMS = listOf(
        listOf("-c"),
        listOf("-M", "-c"),
        listOf("--mount-master", "-c"),
    )

    fun read(context: Context): CampusResult<Map<String, String>> {
        var lastError = "无法读取官方天猫校园数据（root 未授权或未安装官方 App）"
        for (path in COOKIE_PATHS) {
            val bytes = readWithSu("cat $path")
            if (bytes == null || bytes.isEmpty()) continue
            val jar = parseDb(context, bytes)
            if (jar != null && !jar["cookie2"].isNullOrBlank()) return CampusResult.Success(jar)
            if (jar != null) lastError = "已读到 Cookie 库，但没有 .confong.cn 域的 cookie2（官方天猫校园可能未登录或已过期）"
        }
        return CampusResult.Failure("读取官方天猫校园登录态失败：$lastError。首次读取需要在弹出的 root 授权框中点「允许」；也可改用粘贴 Cookie。")
    }

    private fun readWithSu(cmd: String): ByteArray? {
        for (bin in SU_BINS) {
            for (form in SU_FORMS) {
                val bytes = runSu(listOf(bin) + form + listOf(cmd))
                if (bytes != null && bytes.isNotEmpty()) return bytes
            }
        }
        return null
    }

    private fun runSu(argv: List<String>): ByteArray? = runCatching {
        val proc = ProcessBuilder(argv).redirectErrorStream(false).start()
        val out = ByteArrayOutputStream()
        val reader = Thread {
            runCatching { proc.inputStream.use { it.copyTo(out) } }
        }.apply { isDaemon = true; start() }
        val errReader = Thread {
            runCatching { proc.errorStream?.bufferedReader()?.use { r -> while (r.readLine() != null) Unit } }
        }.apply { isDaemon = true; start() }
        val finished = proc.waitFor(SU_TIMEOUT_S, TimeUnit.SECONDS)
        if (!finished) {
            runCatching { proc.destroy() }
            return null
        }
        reader.join(2000)
        errReader.join(500)
        if (proc.exitValue() != 0 || out.size() == 0) null else out.toByteArray()
    }.getOrNull()

    private fun parseDb(context: Context, bytes: ByteArray): Map<String, String>? {
        val tmp = File(context.cacheDir, "tmall_cookies_import.db")
        return try {
            tmp.writeBytes(bytes)
            val rows = ArrayList<Triple<String, String, String>>()
            val now = System.currentTimeMillis()
            SQLiteDatabase.openDatabase(tmp.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("select host_key,name,value,expires_utc from cookies", null).use { c ->
                    while (c.moveToNext()) {
                        val host = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val value = c.getString(2) ?: ""
                        if (value.isEmpty()) continue
                        if (DOMAINS.none { host.removePrefix(".").endsWith(it) }) continue
                        val expUtc = if (c.isNull(3)) 0L else c.getLong(3)
                        if (expUtc > 0) {
                            val expMs = expUtc / 1000L - CHROME_EPOCH_OFFSET_MS
                            if (expMs in 1 until now - 60_000L) continue
                        }
                        rows.add(Triple(host, name, value))
                    }
                }
            }
            if (rows.isEmpty()) null else mergeRows(rows)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { tmp.delete() }
        }
    }

    /** 多域 cookie 合并：`.confong.cn` 的 cookie2 必须最后写入，不能被 `.taobao.com` 的同名覆盖 */
    fun mergeRows(rows: List<Triple<String, String, String>>): Map<String, String> {
        val jar = LinkedHashMap<String, String>()
        var confongCookie2: String? = null
        for ((host, name, value) in rows) {
            if (value.isEmpty()) continue
            if (name == "cookie2" && host.removePrefix(".").endsWith(CONFONG_DOMAIN)) confongCookie2 = value
            jar[name] = value
        }
        confongCookie2?.let { jar["cookie2"] = it }
        return jar
    }
}
