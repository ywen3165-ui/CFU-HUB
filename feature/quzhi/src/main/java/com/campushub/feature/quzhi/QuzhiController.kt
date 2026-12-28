package com.campushub.feature.quzhi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.campushub.core.common.CampusResult
import com.campushub.service.quzhi.protocol.QzxyActiveOrder
import com.campushub.service.quzhi.protocol.QzxyBill
import com.campushub.service.quzhi.protocol.QzxyClient
import com.campushub.service.quzhi.protocol.QzxyConsumeResult
import com.campushub.service.quzhi.protocol.QzxyDeviceInfo
import com.campushub.service.quzhi.protocol.QzxyMode
import com.campushub.service.quzhi.protocol.QzxySession
import com.campushub.service.quzhi.protocol.QzxyUseCode
import com.campushub.service.quzhi.protocol.QzxyWallet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class QuzhiStage { BOOT, LOGIN, HOME }

enum class LoginMode { PASSWORD, SMS }

class QuzhiController(
    private val client: QzxyClient,
    private val scope: CoroutineScope,
) {
    var stage by mutableStateOf(QuzhiStage.BOOT)
        private set
    var loginMode by mutableStateOf(LoginMode.PASSWORD)
    var loginBusy by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
    var loginNotice by mutableStateOf<String?>(null)
    var session by mutableStateOf<QzxySession?>(null)
        private set

    var wallet by mutableStateOf<QzxyWallet?>(null)
        private set
    var walletLoading by mutableStateOf(false)
        private set

    // ---- 洗澡使用码（核心：查看 / 开启关闭 / 修改领取） ----
    var useCode by mutableStateOf<QzxyUseCode?>(null)
        private set
    var useCodeLoading by mutableStateOf(false)
        private set
    var useCodeError by mutableStateOf<String?>(null)
        private set
    var useCodeBusy by mutableStateOf(false)
        private set
    var useCodeNotice by mutableStateOf<String?>(null)
        private set
    var useCodeNoticeIsError by mutableStateOf(false)
        private set
    var redeemVisible by mutableStateOf(false)
        private set
    var redeemCandidate by mutableStateOf<String?>(null)
        private set
    var redeemRemainTimes by mutableStateOf<Int?>(null)
        private set
    var redeemExpireAt by mutableStateOf(0L)
        private set
    var redeemError by mutableStateOf<String?>(null)
        private set
    var redeemBusy by mutableStateOf(false)
        private set

    var deviceInput by mutableStateOf("")
    var device by mutableStateOf<QzxyDeviceInfo?>(null)
        private set
    var deviceBusy by mutableStateOf(false)
        private set
    var deviceError by mutableStateOf<String?>(null)
        private set

    var modes by mutableStateOf<List<QzxyMode>>(emptyList())
        private set
    var modeError by mutableStateOf<String?>(null)
        private set
    var selectedModeId by mutableStateOf<String?>(null)

    var order by mutableStateOf<QzxyActiveOrder?>(null)
        private set
    var operating by mutableStateOf(false)
        private set
    var opMessage by mutableStateOf<String?>(null)
        private set
    var settlement by mutableStateOf<QzxyConsumeResult?>(null)
        private set

    var bills by mutableStateOf<List<QzxyBill>?>(null)
        private set
    var billsLoading by mutableStateOf(false)
        private set
    var billsError by mutableStateOf<String?>(null)
        private set

    init {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { client.restore() }.getOrNull() }
            if (saved != null) {
                session = saved
                stage = QuzhiStage.HOME
                loadLastDevice()
                refreshWallet()
                loadUseCode()
                loadBills()
            } else {
                stage = QuzhiStage.LOGIN
            }
        }
    }

    fun switchLoginMode(mode: LoginMode) {
        loginMode = mode
        loginError = null
        loginNotice = null
    }

    fun loginWithPassword(phone: String, password: String) {
        if (loginBusy) return
        loginBusy = true
        loginError = null
        scope.launch {
            when (val result = client.login(phone, password)) {
                is CampusResult.Success -> onLoggedIn(result.data)
                is CampusResult.Failure -> loginError = result.message
            }
            loginBusy = false
        }
    }

    fun sendSmsCode(phone: String) {
        if (loginBusy) return
        loginBusy = true
        loginError = null
        loginNotice = null
        scope.launch {
            when (val result = client.sendSmsCode(phone)) {
                is CampusResult.Success -> loginNotice = "验证码已发送，请查看短信（几分钟内有效）"
                is CampusResult.Failure -> loginError = result.message
            }
            loginBusy = false
        }
    }

    fun loginWithSms(phone: String, code: String) {
        if (loginBusy) return
        loginBusy = true
        loginError = null
        scope.launch {
            when (val result = client.loginBySms(phone, code)) {
                is CampusResult.Success -> onLoggedIn(result.data)
                is CampusResult.Failure -> loginError = result.message
            }
            loginBusy = false
        }
    }

    private fun onLoggedIn(newSession: QzxySession) {
        session = newSession
        stage = QuzhiStage.HOME
        device = null
        modes = emptyList()
        order = null
        settlement = null
        bills = null
        opMessage = null
        loadLastDevice()
        refreshWallet()
        loadUseCode()
        loadBills()
    }

    fun logout() {
        scope.launch {
            runCatching { client.logout() }
            session = null
            wallet = null
            useCode = null
            useCodeError = null
            useCodeBusy = false
            useCodeLoading = false
            useCodeNotice = null
            useCodeNoticeIsError = false
            redeemVisible = false
            redeemCandidate = null
            redeemRemainTimes = null
            redeemExpireAt = 0L
            redeemError = null
            redeemBusy = false
            device = null
            modes = emptyList()
            order = null
            settlement = null
            bills = null
            opMessage = null
            stage = QuzhiStage.LOGIN
        }
    }

    fun refreshWallet() {
        if (walletLoading) return
        walletLoading = true
        scope.launch {
            when (val result = client.wallet()) {
                is CampusResult.Success -> wallet = result.data
                is CampusResult.Failure -> if (result.message.contains("登录已失效")) logout()
            }
            walletLoading = false
        }
    }

    // ---- 洗澡使用码 ----

    /** 查看当前使用码（只读，不改码）；页面进入与刷新时调用 */
    fun loadUseCode() {
        if (useCodeLoading) return
        useCodeLoading = true
        useCodeError = null
        scope.launch {
            when (val result = client.useCode()) {
                is CampusResult.Success -> {
                    useCode = result.data
                    useCodeError = null
                }
                is CampusResult.Failure -> {
                    if (result.message.contains("登录已失效") || result.message.contains("请先登录")) {
                        logout()
                    } else {
                        useCodeError = result.message
                    }
                }
            }
            useCodeLoading = false
        }
    }

    /** 开启 / 关闭使用码（本人点击开关时调用） */
    fun setUseCodeEnabled(enabled: Boolean) {
        if (useCodeBusy) return
        useCodeBusy = true
        useCodeNotice = null
        useCodeNoticeIsError = false
        scope.launch {
            when (val result = client.setUseCodeEnabled(enabled)) {
                is CampusResult.Success -> {
                    useCodeNotice = if (enabled) "使用码已开启" else "使用码已关闭"
                    useCodeNoticeIsError = false
                }
                is CampusResult.Failure -> {
                    useCodeNotice = result.message
                    useCodeNoticeIsError = true
                }
            }
            useCodeBusy = false
            loadUseCode()
        }
    }

    /** 打开「修改使用码」：先检查今日是否还能领取，再自动换一个候选码（不生效） */
    fun openRedeemUseCode() {
        val current = useCode ?: return
        if (useCodeBusy || redeemVisible) return
        if (!current.canResetToday) {
            useCodeNotice = current.resetUnavailableMark.ifBlank { "每天只能领取一次使用码" }
            useCodeNoticeIsError = true
            return
        }
        redeemVisible = true
        redeemCandidate = null
        redeemRemainTimes = null
        redeemExpireAt = 0L
        redeemError = null
        useCodeNotice = null
        useCodeNoticeIsError = false
        generateUseCodeCandidate()
    }

    /** 「换一个」：只更换候选码、不动当前生效的码（每日 20 次额度） */
    fun generateUseCodeCandidate() {
        if (redeemBusy) return
        val remain = redeemRemainTimes
        if (remain != null && remain <= 0) {
            redeemError = "今日换码次数已用完，请明天再来"
            return
        }
        redeemBusy = true
        redeemError = null
        scope.launch {
            when (val result = client.generateUseCode()) {
                is CampusResult.Success -> {
                    redeemCandidate = result.data.code
                    redeemRemainTimes = result.data.remainTimes
                    redeemExpireAt = System.currentTimeMillis() + 180_000L
                }
                is CampusResult.Failure -> redeemError = result.message
            }
            redeemBusy = false
        }
    }

    /** 「确定领取」：把候选码设为当前生效码（每天仅一次，成功后刷新当前码与生效时间） */
    fun claimRedeemUseCode() {
        val candidate = redeemCandidate ?: return
        if (redeemBusy) return
        if (redeemExpireAt in 1 until System.currentTimeMillis()) {
            redeemError = "候选码已过期，请重新换一个"
            return
        }
        redeemBusy = true
        redeemError = null
        scope.launch {
            when (val result = client.setUseCode(candidate)) {
                is CampusResult.Success -> {
                    redeemVisible = false
                    redeemCandidate = null
                    redeemRemainTimes = null
                    redeemExpireAt = 0L
                    useCodeNotice = "使用码已更新"
                    useCodeNoticeIsError = false
                }
                is CampusResult.Failure -> redeemError = result.message
            }
            redeemBusy = false
            loadUseCode()
        }
    }

    /** 取消修改：零成本，当前生效码不受影响 */
    fun closeRedeemUseCode() {
        if (redeemBusy) return
        redeemVisible = false
        redeemCandidate = null
        redeemRemainTimes = null
        redeemExpireAt = 0L
        redeemError = null
    }

    private fun loadLastDevice() {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { client.lastDevice() }.getOrNull() }
            if (saved != null && device?.snCode != saved.snCode) {
                device = saved
                deviceInput = saved.macAddress.ifBlank { saved.snCode }
                if (saved.isDryer) loadModes(saved)
            }
        }
    }

    fun lookupDevice() {
        val input = deviceInput.trim()
        if (input.isEmpty() || deviceBusy) return
        deviceBusy = true
        deviceError = null
        modes = emptyList()
        selectedModeId = null
        scope.launch {
            if (isMac(input)) {
                when (val result = client.deviceByMac(input)) {
                    is CampusResult.Success -> {
                        device = result.data
                        if (result.data.isDryer) loadModes(result.data)
                        refreshWallet()
                    }
                    is CampusResult.Failure -> {
                        device = null
                        deviceError = result.message
                    }
                }
            } else {
                // 直接按序列号使用（跳过 MAC 查询，设备名未知）
                device = QzxyDeviceInfo(
                    deviceId = "",
                    deviceName = "序列号 $input",
                    snCode = input,
                    macAddress = "",
                    withholdMoney = 0.0,
                    onlineStatusId = 0,
                    projectId = "",
                    bigTypeId = 0,
                    smallTypeId = 0,
                    communicationTypeId = 0,
                    isBle = false,
                )
                deviceError = null
            }
            deviceBusy = false
        }
    }

    private fun loadModes(target: QzxyDeviceInfo) {
        modeError = null
        scope.launch {
            when (val result = client.modes(target)) {
                is CampusResult.Success -> {
                    modes = result.data
                    if (result.data.isNotEmpty()) selectedModeId = result.data.first().modeId
                }
                is CampusResult.Failure -> modeError = result.message
            }
        }
    }

    /** 联网热水器开阀：rateOrder → 轮询 downRateResult 直到拿到 orderNo */
    fun startShower() {
        val target = device ?: return
        if (operating) return
        operating = true
        opMessage = "正在开阀…"
        settlement = null
        scope.launch {
            when (val start = client.startShower(target.snCode)) {
                is CampusResult.Failure -> {
                    opMessage = start.message
                    operating = false
                }
                is CampusResult.Success -> confirmOpenLoop(target.snCode, "开阀")
            }
        }
    }

    /** 联网吹风机按套餐启动：modeOrder → 轮询 downRateResult */
    fun startDryer() {
        val target = device ?: return
        val modeId = selectedModeId ?: return
        if (operating) return
        operating = true
        opMessage = "正在启动吹风机…"
        settlement = null
        scope.launch {
            when (val start = client.startDryer(target.snCode, modeId)) {
                is CampusResult.Failure -> {
                    opMessage = start.message
                    operating = false
                }
                is CampusResult.Success -> confirmOpenLoop(target.snCode, "吹风机")
            }
        }
    }

    private suspend fun confirmOpenLoop(snCode: String, label: String) {
        var opened: String? = null
        repeat(10) { index ->
            if (opened != null) return@repeat
            when (val result = client.confirmOpen(snCode)) {
                is CampusResult.Success -> {
                    val value = result.data
                    if (value?.orderNo != null) {
                        opened = value.orderNo
                        order = QzxyActiveOrder(
                            orderNo = value.orderNo,
                            state = value.state,
                            snCode = snCode,
                            isOwner = true,
                        )
                        opMessage = "$label 已启动，订单号 ${value.orderNo}"
                    }
                }
                is CampusResult.Failure -> {
                    opMessage = result.message
                    operating = false
                    return
                }
            }
            if (opened == null && index < 9) delay(1000)
        }
        if (opened == null) opMessage = "设备响应较慢，未确认到启动结果；可稍后重试或到官方 App 查看"
        operating = false
    }

    /** 关阀/停止：closeOrder → 轮询 queryUsing 复核 → 查询结算金额 */
    fun stopOrder() {
        val target = device ?: return
        val current = order ?: return
        val orderNo = current.orderNo ?: run {
            opMessage = "还没有确认到订单号，暂时无法停止"
            return
        }
        if (operating) return
        operating = true
        opMessage = "正在发送停止指令…"
        scope.launch {
            when (val result = client.closeOrder(target.snCode, orderNo)) {
                is CampusResult.Failure -> {
                    opMessage = result.message
                    operating = false
                }
                is CampusResult.Success -> {
                    opMessage = "已发送停止指令，正在确认设备状态…"
                    var idle = false
                    repeat(9) { index ->
                        if (idle) return@repeat
                        when (val using = client.queryUsing(target.snCode)) {
                            is CampusResult.Success -> {
                                val active = using.data
                                if (active.orderNo == null || !active.isOwner || active.orderNo != orderNo) {
                                    idle = true
                                }
                            }
                            is CampusResult.Failure -> Unit
                        }
                        if (!idle && index < 8) delay(1000)
                    }
                    order = null
                    if (idle) {
                        querySettlement(target.snCode, orderNo)
                        refreshWallet()
                        loadBills()
                    } else {
                        opMessage = "停止指令已发送，但设备状态尚未确认，请稍后再试或到官方 App 查看"
                    }
                    operating = false
                }
            }
        }
    }

    private suspend fun querySettlement(snCode: String, orderNo: String) {
        repeat(3) { index ->
            when (val result = client.consumeResult(snCode, orderNo)) {
                is CampusResult.Success -> {
                    settlement = result.data
                    opMessage = "使用结束，本次消费 ¥%.2f".format(Locale.CHINA, result.data.consumeYuan)
                    return
                }
                is CampusResult.Failure -> {
                    if (index < 2) delay(1000)
                }
            }
        }
        opMessage = "使用结束，结算金额暂未生成，可稍后在账单中查看"
    }

    fun refreshActiveOrder() {
        val target = device ?: return
        if (operating) return
        val current = order ?: return
        operating = true
        scope.launch {
            when (val result = client.queryUsing(target.snCode)) {
                is CampusResult.Success -> {
                    val active = result.data
                    if (active.orderNo != null && active.isOwner) {
                        order = active
                        opMessage = "设备正在使用中，订单号 ${active.orderNo}"
                    } else {
                        current.orderNo?.let { querySettlement(target.snCode, it) }
                        order = null
                        refreshWallet()
                        loadBills()
                    }
                }
                is CampusResult.Failure -> opMessage = result.message
            }
            operating = false
        }
    }

    fun loadBills() {
        if (billsLoading) return
        billsLoading = true
        billsError = null
        val month = SimpleDateFormat("yyyy-MM", Locale.CHINA).format(Date())
        scope.launch {
            when (val result = client.billList(month)) {
                is CampusResult.Success -> bills = result.data
                is CampusResult.Failure -> billsError = result.message
            }
            billsLoading = false
        }
    }

    private fun isMac(input: String): Boolean =
        Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$").matches(input) ||
            Regex("^[0-9A-Fa-f]{12}$").matches(input)
}
