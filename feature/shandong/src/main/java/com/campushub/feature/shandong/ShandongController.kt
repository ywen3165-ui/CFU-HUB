package com.campushub.feature.shandong

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.campushub.core.common.CampusResult
import com.campushub.service.shandong.protocol.ShandongCaptcha
import com.campushub.service.shandong.protocol.ShandongFence
import com.campushub.service.shandong.protocol.ShandongClient
import com.campushub.service.shandong.protocol.ShandongRows
import com.campushub.service.shandong.protocol.ShandongRunRecord
import com.campushub.service.shandong.protocol.ShandongSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ShandongStage { BOOT, LOGIN, HOME }

enum class ShandongLoginMode { SMS, PASSWORD }

class ShandongController(
    private val client: ShandongClient,
    private val scope: CoroutineScope,
) {
    var stage by mutableStateOf(ShandongStage.BOOT)
        private set
    var loginMode by mutableStateOf(ShandongLoginMode.SMS)
        private set
    var loginBusy by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
    var loginNotice by mutableStateOf<String?>(null)
    var session by mutableStateOf<ShandongSession?>(null)
        private set

    var captcha by mutableStateOf<ShandongCaptcha?>(null)
        private set
    var captchaLoading by mutableStateOf(false)
        private set
    var captchaError by mutableStateOf<String?>(null)
        private set
    var smsSent by mutableStateOf(false)
        private set
    private var smsTicket: String? = null

    var profile by mutableStateOf<ShandongRows?>(null)
        private set
    var summary by mutableStateOf<ShandongRows?>(null)
        private set
    var sunRecords by mutableStateOf<List<ShandongRunRecord>?>(null)
        private set
    var fences by mutableStateOf<List<ShandongFence>?>(null)
        private set
    var loadingSection by mutableStateOf<String?>(null)
        private set
    var sectionErrors by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    init {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { client.restore() }.getOrNull() }
            if (saved != null) {
                session = saved
                stage = ShandongStage.HOME
                refreshAll()
            } else {
                stage = ShandongStage.LOGIN
            }
        }
    }

    fun switchMode(mode: ShandongLoginMode) {
        if (loginBusy) return
        loginMode = mode
        captcha = null
        captchaError = null
        loginError = null
        loginNotice = null
        smsSent = false
    }

    /** 获取滑块题目（短信登录：获取验证码前；密码登录：登录前） */
    fun requestCaptcha() {
        if (captchaLoading || loginBusy) return
        captchaLoading = true
        captchaError = null
        loginError = null
        smsSent = false
        smsTicket = null
        scope.launch {
            when (val r = client.fetchCaptcha()) {
                is CampusResult.Success -> captcha = r.data
                is CampusResult.Failure -> captchaError = r.message
            }
            captchaLoading = false
        }
    }

    /** 校验滑块 → 发送短信验证码（拿 ticket）；[pieceLeft] 为拼图块左边缘在 310px 原图中的像素 x */
    fun submitSms(phone: String, pieceLeft: Double) {
        if (loginBusy) return
        val challenge = captcha ?: run {
            loginError = "请先获取滑块验证"
            return
        }
        if (phone.trim().length < 11) {
            loginError = "请输入 11 位手机号"
            return
        }
        loginBusy = true
        loginError = null
        loginNotice = "正在校验滑块并发送验证码…"
        scope.launch {
            val verify = client.verifyCaptcha(challenge.token, pieceLeft)
            if (verify is CampusResult.Failure) {
                loginError = verify.message
                loginNotice = null
                loginBusy = false
                captcha = null
                return@launch
            }
            val pointJson = (verify as CampusResult.Success).data
            when (val r = client.sendSmsCode(phone.trim(), pointJson)) {
                is CampusResult.Success -> {
                    smsTicket = r.data
                    smsSent = true
                    captcha = null
                    loginNotice = "验证码已发送，请查看手机短信（可长按输入框点“粘贴”填入）"
                }
                is CampusResult.Failure -> {
                    loginError = r.message
                    loginNotice = null
                    captcha = null
                }
            }
            loginBusy = false
        }
    }

    /** 短信验证码登录 */
    fun loginWithSms(phone: String, code: String) {
        if (loginBusy) return
        val ticket = smsTicket
        if (ticket.isNullOrBlank()) {
            loginError = "请先点“获取验证码”完成滑块验证"
            return
        }
        loginBusy = true
        loginError = null
        scope.launch {
            when (val r = client.loginBySms(phone.trim(), code.trim(), ticket)) {
                is CampusResult.Success -> onLoggedIn(r.data)
                is CampusResult.Failure -> loginError = r.message
            }
            loginBusy = false
        }
    }

    /** 密码登录（需先完成滑块校验） */
    fun loginWithPassword(phone: String, password: String, pieceLeft: Double) {
        if (loginBusy) return
        val challenge = captcha ?: run {
            loginError = "请先获取滑块验证"
            return
        }
        loginBusy = true
        loginError = null
        loginNotice = "正在校验滑块并登录…"
        scope.launch {
            val verify = client.verifyCaptcha(challenge.token, pieceLeft)
            if (verify is CampusResult.Failure) {
                loginError = verify.message
                loginNotice = null
                loginBusy = false
                captcha = null
                return@launch
            }
            val pointJson = (verify as CampusResult.Success).data
            when (val r = client.login(phone.trim(), password, pointJson)) {
                is CampusResult.Success -> onLoggedIn(r.data)
                is CampusResult.Failure -> {
                    loginError = r.message
                    loginNotice = null
                    captcha = null
                }
            }
            loginBusy = false
        }
    }

    private fun onLoggedIn(s: ShandongSession) {
        session = s
        captcha = null
        captchaError = null
        loginError = null
        loginNotice = null
        smsSent = false
        smsTicket = null
        stage = ShandongStage.HOME
        refreshAll()
    }

    fun refreshAll() {
        loadProfile()
        loadSummary()
        loadSunRecords()
        loadFences()
    }

    fun loadProfile() = loadSection("profile", { client.userInfo() }) { profile = it }

    fun loadSummary() = loadSection("summary", { client.runSummary() }) { summary = it }

    fun loadSunRecords() = loadSection("records", { client.sunRunRecords(1) }) { sunRecords = it }

    fun loadFences() = loadSection("fences", { client.fences() }) { fences = it }

    private fun <T> loadSection(
        key: String,
        fetch: suspend () -> CampusResult<T>,
        apply: (T?) -> Unit,
    ) {
        loadingSection = key
        scope.launch {
            val result = try {
                fetch()
            } catch (e: Exception) {
                CampusResult.Failure("请求失败：${e.message ?: e::class.java.simpleName}", e)
            }
            when (result) {
                is CampusResult.Success -> {
                    apply(result.data)
                    sectionErrors = sectionErrors - key
                }
                is CampusResult.Failure -> {
                    apply(null)
                    sectionErrors = sectionErrors + (key to result.message)
                }
            }
            if (loadingSection == key) loadingSection = null
        }
    }

    fun logout() {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { client.logout() } }
            session = null
            profile = null
            summary = null
            sunRecords = null
            fences = null
            sectionErrors = emptyMap()
            captcha = null
            captchaError = null
            loginError = null
            loginNotice = null
            smsSent = false
            smsTicket = null
            stage = ShandongStage.LOGIN
        }
    }
}
