package com.campushub.feature.tmall

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.campushub.core.common.CampusResult
import com.campushub.service.tmall.protocol.TmallClipboardCookieExtractor
import com.campushub.service.tmall.protocol.TmallClient
import com.campushub.service.tmall.protocol.TmallSavedDevice
import com.campushub.service.tmall.protocol.TmallStartResult
import com.campushub.service.tmall.protocol.TmallWaterDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TmallStage { BOOT, HOME }

/** 本机记录的一次解锁（仅内存提示；机器端结单以服务端为准） */
data class TmallUnlockOrder(
    val resNo: String,
    val deviceName: String,
    val isvOrderId: String,
    val serviceInfoId: String,
    val unlockedAt: Long,
)

class TmallController(
    private val client: TmallClient,
    private val scope: CoroutineScope,
) {
    var stage by mutableStateOf(TmallStage.BOOT)
        private set
    var loggedIn by mutableStateOf(false)
        private set
    var cookieCount by mutableStateOf(0)
        private set
    var devices by mutableStateOf<List<TmallSavedDevice>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var busyDeviceResNo by mutableStateOf<String?>(null)
        private set
    var lastQueried by mutableStateOf<TmallWaterDevice?>(null)
        private set
    var currentOrder by mutableStateOf<TmallUnlockOrder?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var noticeIsError by mutableStateOf(false)
        private set
    var loginExpired by mutableStateOf(false)
        private set

    init {
        scope.launch {
            val session = withContext(Dispatchers.IO) { runCatching { client.restore() }.getOrNull() }
            loggedIn = session != null
            cookieCount = session?.size ?: 0
            devices = withContext(Dispatchers.IO) { runCatching { client.devices() }.getOrDefault(emptyList()) }
            stage = TmallStage.HOME
        }
    }

    fun setNotice(message: String?, isError: Boolean = false, expired: Boolean = false) {
        notice = message
        noticeIsError = isError
        if (expired) loginExpired = true
    }

    private fun handleFailure(message: String) {
        val expired = message.contains("登录态") || message.contains("Cookie") || message.contains("人机验证") || message.contains("校园身份")
        if (expired) loginExpired = true
        notice = message
        noticeIsError = true
    }

    /** 从已登录的官方天猫校园 App 读取登录态（需 root 授权，只读其 WebView cookie 库） */
    fun importFromDevice(context: android.content.Context) {
        if (busy) return
        busy = true
        notice = "正在从官方天猫校园读取登录态（如弹出 root 授权框请点「允许」）…"
        noticeIsError = false
        scope.launch {
            val appContext = context.applicationContext
            val read = withContext(Dispatchers.IO) { TmallDeviceCookieReader.read(appContext) }
            when (read) {
                is CampusResult.Failure -> handleFailure(read.message)
                is CampusResult.Success -> {
                    val raw = read.data.entries.joinToString("; ") { "${it.key}=${it.value}" }
                    when (val imported = client.importCookies(raw)) {
                        is CampusResult.Success -> {
                            loggedIn = true
                            cookieCount = imported.data.size
                            loginExpired = false
                            notice = "已从官方天猫校园导入登录态（${imported.data.size} 个 Cookie）"
                            noticeIsError = false
                        }
                        is CampusResult.Failure -> handleFailure(imported.message)
                    }
                }
            }
            busy = false
        }
    }

    /** 导入登录态 Cookie：需包含 .confong.cn 域的 cookie2 */
    fun importCookies(raw: String) {
        if (busy) return
        startImport(raw) { count -> "登录态已导入（$count 个 Cookie），可以扫码导入饮水机了" }
    }

    /**
     * 从剪贴板文本导入登录态：不要求整段文本是标准 Cookie 头，
     * 由 [TmallClipboardCookieExtractor] 从 Cookie 头 / Set-Cookie / JSON / 抓包原文中提取。
     * 不打印 Cookie 内容。
     */
    fun importFromClipboard(raw: String) {
        if (busy) return
        busy = true
        scope.launch {
            // 抓包原文可能较长：提取放后台线程，避免主线程掉帧
            val extracted = withContext(Dispatchers.Default) { TmallClipboardCookieExtractor.extract(raw) }
            if (extracted["cookie2"].isNullOrBlank()) {
                notice = if (raw.isBlank()) {
                    "剪贴板是空的：请先在官方天猫校园 App 登录，复制含 cookie2 的请求 Cookie 再试"
                } else {
                    "剪贴板里没有找到天猫校园登录态（缺少 cookie2）。点「如何获取登录态？」看获取步骤"
                }
                noticeIsError = true
                busy = false
                return@launch
            }
            val header = TmallClipboardCookieExtractor.toHeader(extracted)
            startImport(header) { count -> "已从剪贴板导入登录态（$count 个 Cookie）" }
        }
    }

    private fun startImport(rawOrHeader: String, successMessage: (Int) -> String) {
        busy = true
        notice = null
        noticeIsError = false
        scope.launch {
            when (val result = client.importCookies(rawOrHeader)) {
                is CampusResult.Success -> {
                    loggedIn = true
                    cookieCount = result.data.size
                    loginExpired = false
                    notice = successMessage(result.data.size)
                    noticeIsError = false
                }
                is CampusResult.Failure -> handleFailure(result.message)
            }
            busy = false
        }
    }

    fun clearSession() {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { client.logout() }
            loggedIn = false
            cookieCount = 0
            loginExpired = false
            currentOrder = null
            notice = "已清除天猫校园登录态"
            noticeIsError = false
            busy = false
        }
    }

    /**
     * 扫码/输入设备号后的统一入口：解析二维码 → 查设备详情（general.device.info）→ 保存到本机设备。
     * 扫码识别出的文本直接传入即可。
     */
    fun importDevice(input: String) {
        val text = input.trim()
        if (text.isEmpty() || busy) return
        if (!loggedIn) {
            notice = "请先导入天猫校园登录态（Cookie）再查询设备"
            noticeIsError = true
            return
        }
        busy = true
        notice = "正在查询饮水机信息…"
        noticeIsError = false
        busyDeviceResNo = null
        scope.launch {
            when (val result = client.queryDevice(text)) {
                is CampusResult.Success -> {
                    val device = result.data
                    lastQueried = device
                    when (val saved = client.rememberDevice(device)) {
                        is CampusResult.Success -> devices = saved.data
                        is CampusResult.Failure -> {
                            notice = saved.message
                            noticeIsError = true
                            busy = false
                            return@launch
                        }
                    }
                    val status = when {
                        device.unlockable -> "已导入：${device.name}"
                        !device.online -> "已导入：${device.name}（设备离线）"
                        !device.inBusinessTime -> "已导入：${device.name}（当前不在营业时间）"
                        !device.canUse -> "已导入：${device.name}（当前不可用）"
                        device.faultText.isNotBlank() -> "已导入：${device.name}（故障：${device.faultText}）"
                        else -> "已导入：${device.name}"
                    }
                    notice = status
                    noticeIsError = false
                }
                is CampusResult.Failure -> handleFailure(result.message)
            }
            busy = false
        }
    }

    /** 解锁接水（会真实下发开锁指令，仅本人点击时调用） */
    fun unlock(device: TmallSavedDevice) {
        if (busy) return
        if (!loggedIn) {
            notice = "请先导入天猫校园登录态（Cookie）再解锁"
            noticeIsError = true
            return
        }
        currentOrder?.let {
            notice = "当前已有解锁订单（${it.deviceName}），请先暂停/结束或等机器超时结单"
            noticeIsError = true
            return
        }
        busy = true
        busyDeviceResNo = device.resNo
        notice = "正在解锁 ${device.name}…"
        noticeIsError = false
        scope.launch {
            when (val result = client.unlock(device)) {
                is CampusResult.Success -> {
                    val data: TmallStartResult = result.data
                    currentOrder = TmallUnlockOrder(
                        resNo = device.resNo,
                        deviceName = device.name,
                        isvOrderId = data.isvOrderId,
                        serviceInfoId = data.serviceInfoId,
                        unlockedAt = System.currentTimeMillis(),
                    )
                    devices = runCatching { client.touchDevice(device.resNo) }.getOrDefault(devices)
                    notice = "已解锁：请在饮水机上按「开始/出水」键接水；接完按「暂停/结束」。"
                    noticeIsError = false
                }
                is CampusResult.Failure -> handleFailure(result.message)
            }
            busy = false
            busyDeviceResNo = null
        }
    }

    /** 暂停/结束接水（water.stop） */
    fun stopWater() {
        val order = currentOrder ?: return
        if (busy) return
        if (!loggedIn) {
            notice = "请先导入天猫校园登录态（Cookie）"
            noticeIsError = true
            return
        }
        busy = true
        busyDeviceResNo = order.resNo
        notice = "正在发送暂停/结束指令…"
        noticeIsError = false
        scope.launch {
            when (val result = client.stop(order.resNo, order.isvOrderId)) {
                is CampusResult.Success -> {
                    currentOrder = null
                    notice = "已发送暂停/结束指令，服务端会按 0 元结单（接水免费）"
                    noticeIsError = false
                }
                is CampusResult.Failure -> handleFailure(result.message)
            }
            busy = false
            busyDeviceResNo = null
        }
    }

    /** 清除本地订单提示（机器已自行结束/超时） */
    fun dismissOrder() {
        if (busy) return
        currentOrder = null
        notice = "已清除本地订单提示（若服务端仍在使用，以饮水机/服务端状态为准）"
        noticeIsError = false
    }

    fun removeDevice(resNo: String) {
        if (busy) return
        scope.launch {
            devices = runCatching { client.removeDevice(resNo) }.getOrDefault(devices)
            if (currentOrder?.resNo == resNo) currentOrder = null
        }
    }
}
