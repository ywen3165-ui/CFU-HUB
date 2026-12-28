package com.campushub.service.chaoxing.protocol

import com.campushub.core.data.CredentialStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 学习通 CookieJar：按 host 保存，支持序列化到 CredentialStore（Keystore 加密落盘）。
 */
class ChaoxingCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()
    private val json = Json { isLenient = true }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val list = store.getOrPut(url.host) { mutableListOf() }
        synchronized(list) {
            cookies.forEach { incoming ->
                list.removeAll { it.name == incoming.name && it.path == incoming.path }
                list.add(incoming)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val out = mutableListOf<Cookie>()
        store.forEach { (host, list) ->
            synchronized(list) {
                list.removeAll { it.expiresAt < now }
                out += list.filter { it.matches(url) }
            }
        }
        return out
    }

    fun clear() = store.clear()

    fun encode(): String {
        val array = buildJsonArray {
            store.values.forEach { list ->
                synchronized(list) {
                    list.forEach { cookie ->
                        add(
                            buildJsonObject {
                                put("name", cookie.name)
                                put("value", cookie.value)
                                put("domain", cookie.domain)
                                put("path", cookie.path)
                                put("expiresAt", cookie.expiresAt)
                                put("secure", cookie.secure)
                                put("httpOnly", cookie.httpOnly)
                            },
                        )
                    }
                }
            }
        }
        return array.toString()
    }

    fun decode(raw: String) {
        val array = try {
            json.parseToJsonElement(raw) as? JsonArray
        } catch (_: Exception) {
            null
        } ?: return
        array.forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val name = obj.str("name") ?: return@forEach
            val value = obj.str("value") ?: return@forEach
            val domain = obj.str("domain") ?: return@forEach
            val path = obj.str("path") ?: "/"
            val expiresAt = (obj["expiresAt"] as? JsonPrimitive)?.longOrNull ?: 0L
            val secure = (obj["secure"] as? JsonPrimitive)?.booleanOrNull ?: false
            val httpOnly = (obj["httpOnly"] as? JsonPrimitive)?.booleanOrNull ?: false
            val cookie = try {
                // OkHttp 的 Cookie.Builder.domain() 不接受前导点（.chaoxing.com 会抛异常），
                // 而 encode 保存的 domain 可能带前导点；这里统一去掉，否则整条 cookie 被静默丢弃。
                val builder = Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain(domain.removePrefix("."))
                    .path(path)
                    .expiresAt(expiresAt)
                if (secure) builder.secure()
                if (httpOnly) builder.httpOnly()
                builder.build()
            } catch (_: Exception) {
                null
            } ?: return@forEach
            val host = domain.removePrefix(".")
            val list = store.getOrPut(host) { mutableListOf() }
            synchronized(list) {
                list.removeAll { it.name == cookie.name && it.path == cookie.path }
                list.add(cookie)
            }
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

/**
 * 学习通会话持久化：Cookie + 账号信息 + 稳定的虚拟设备标识（避免每次启动 deviceCode 变化）。
 * 敏感数据由 [CredentialStore] 用 Android Keystore 加密，磁盘上只有密文。
 */
class ChaoxingSessionStore(private val credentials: CredentialStore) {
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    suspend fun save(cookies: String, account: ChaoxingAccount) {
        credentials.put(SERVICE, KEY_COOKIES, cookies)
        credentials.put(SERVICE, KEY_ACCOUNT, encodeAccount(account))
    }

    suspend fun loadCookies(): String? = credentials.get(SERVICE, KEY_COOKIES)

    suspend fun loadAccount(): ChaoxingAccount? {
        val raw = credentials.get(SERVICE, KEY_ACCOUNT) ?: return null
        return try {
            val obj = json.parseToJsonElement(raw) as? JsonObject ?: return null
            val uid = obj.str("uid") ?: return null
            val puid = obj.str("puid") ?: return null
            val name = obj.str("name") ?: "学习通用户"
            val fid = obj.str("fid").orEmpty()
            val school = obj.str("schoolName").orEmpty()
            val photo = obj.str("photoUrl").orEmpty()
            val units = (obj["units"] as? JsonArray)?.mapNotNull { element ->
                val unit = element as? JsonObject ?: return@mapNotNull null
                val unitFid = unit.str("fid") ?: return@mapNotNull null
                ChaoxingUnit(fid = unitFid, name = unit.str("name").orEmpty())
            }.orEmpty()
            ChaoxingAccount(uid, puid, name, fid, school, photo, units)
        } catch (_: Exception) {
            null
        }
    }

    /** 首次生成并持久化一个随机 OAID，用作约定设备码输入 */
    suspend fun getOrCreateOaid(): String {
        credentials.get(SERVICE, KEY_OAID)?.takeIf { it.isNotBlank() }?.let { return it }
        val oaid = UUID.randomUUID().toString().replace("-", "")
        credentials.put(SERVICE, KEY_OAID, oaid)
        return oaid
    }

    /** 智慧学工 H5 的 localStorage["DEVICE_UID"]：首次生成 16 字节随机数的 32 位 hex，随后保持不变 */
    suspend fun getOrCreateXgxtDeviceUid(): String {
        credentials.get(SERVICE, KEY_XGXT_DEVICE)?.takeIf { it.length == 32 }?.let { return it }
        val bytes = ByteArray(16)
        java.security.SecureRandom().nextBytes(bytes)
        val uid = bytes.joinToString("") { "%02x".format(it) }
        credentials.put(SERVICE, KEY_XGXT_DEVICE, uid)
        return uid
    }

    suspend fun clear() {
        credentials.remove(SERVICE, KEY_COOKIES)
        credentials.remove(SERVICE, KEY_ACCOUNT)
    }

    private fun encodeAccount(account: ChaoxingAccount): String = buildJsonObject {
        put("uid", account.uid)
        put("puid", account.puid)
        put("name", account.name)
        put("fid", account.fid)
        put("schoolName", account.schoolName)
        put("photoUrl", account.photoUrl)
        put(
            "units",
            buildJsonArray {
                account.units.forEach { unit ->
                    add(
                        buildJsonObject {
                            put("fid", unit.fid)
                            put("name", unit.name)
                        },
                    )
                }
            },
        )
    }.toString()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    companion object {
        const val SERVICE = "chaoxing"
        private const val KEY_COOKIES = "cookies"
        private const val KEY_ACCOUNT = "account"
        private const val KEY_OAID = "oaid"
        private const val KEY_XGXT_DEVICE = "xgxt_device_uid"
    }
}
