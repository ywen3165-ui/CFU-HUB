package com.campushub.core.network

import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 网络底座：每个校园服务持有独立 [OkHttpClient]（独立 CookieJar / 超时 / UA），
 * 后续签名拦截器按服务在此基础客户端上叠加。
 */
object CampusHttp {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun createClient(
        serviceId: String,
        enableBodyLog: Boolean = false,
        cookieJar: CookieJar = InMemoryCookieJar(),
    ): OkHttpClient {
        val logging = HttpLoggingInterceptor { message -> ProtocolLog.record(serviceId, message) }.apply {
            level = if (enableBodyLog) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.BASIC
            }
        }
        return OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor(logging)
            .build()
    }
}

/**
 * M0 使用内存 CookieJar；凭证/登录态接入后由 core:data 持久化恢复。
 */
class InMemoryCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val key = url.host
        val list = store.getOrPut(key) { mutableListOf() }
        synchronized(list) {
            cookies.forEach { incoming ->
                list.removeAll { it.name == incoming.name && it.path == incoming.path }
                list.add(incoming)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val list = store[url.host] ?: return emptyList()
        val now = System.currentTimeMillis()
        synchronized(list) {
            list.removeAll { it.expiresAt < now }
            return list.filter { it.matches(url) }
        }
    }

    fun snapshot(): Map<String, List<Cookie>> = store.mapValues { it.value.toList() }

    fun clear() = store.clear()
}

/**
 * 协议调试日志出口。M0 仅保留最近日志用于排查；默认不落盘、不上传。
 */
object ProtocolLog {
    private const val MAX_LINES = 300
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun record(serviceId: String, message: String) {
        lines.addLast("[$serviceId] $message")
        while (lines.size > MAX_LINES) lines.removeFirst()
    }

    @Synchronized
    fun tail(count: Int = 80): List<String> = lines.takeLast(count)
}
