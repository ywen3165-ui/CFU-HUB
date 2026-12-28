package com.campushub.feature.wanxiao

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.campushub.core.common.CampusResult
import com.campushub.service.wanxiao.protocol.WanxiaoCampusCode
import com.campushub.service.wanxiao.protocol.WanxiaoCardInfo
import com.campushub.service.wanxiao.protocol.WanxiaoClient
import com.campushub.service.wanxiao.protocol.WanxiaoSession
import com.campushub.service.wanxiao.protocol.WanxiaoTrade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class WanxiaoStage { BOOT, LOGIN, HOME }

enum class WanxiaoLoginMode { PASSWORD, SMS }

class WanxiaoController(
    private val client: WanxiaoClient,
    private val scope: CoroutineScope,
) {
    var stage by mutableStateOf(WanxiaoStage.BOOT)
        private set
    var loginMode by mutableStateOf(WanxiaoLoginMode.SMS)
        private set
    var loginBusy by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
    var loginNotice by mutableStateOf<String?>(null)
    var session by mutableStateOf<WanxiaoSession?>(null)
        private set

    var card by mutableStateOf<WanxiaoCardInfo?>(null)
        private set
    var cardLoading by mutableStateOf(false)
        private set
    var cardError by mutableStateOf<String?>(null)
        private set

    var trades by mutableStateOf<List<WanxiaoTrade>?>(null)
        private set
    var tradesLoading by mutableStateOf(false)
        private set
    var tradesError by mutableStateOf<String?>(null)
        private set

    var campusCode by mutableStateOf<WanxiaoCampusCode?>(null)
        private set
    var campusCodeLoading by mutableStateOf(false)
        private set
    var campusCodeError by mutableStateOf<String?>(null)
        private set
    private var campusCodeJob: Job? = null

    init {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { client.restore() }.getOrNull() }
            if (saved != null) {
                session = saved
                stage = WanxiaoStage.HOME
                refreshAll()
                startCampusCodeTicker()
            } else {
                stage = WanxiaoStage.LOGIN
            }
        }
    }

    fun switchLoginMode(mode: WanxiaoLoginMode) {
        loginMode = mode
        loginError = null
        loginNotice = null
    }

    fun loginWithPassword(phone: String, password: String) {
        if (loginBusy) return
        loginBusy = true
        loginError = null
        scope.launch {
            when (val r = client.loginWithPassword(phone, password)) {
                is CampusResult.Success -> onLoggedIn(r.data)
                is CampusResult.Failure -> loginError = r.message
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
            when (val r = client.sendSmsCode(phone)) {
                is CampusResult.Success -> loginNotice = "验证码已发送，请查看短信（提交时需与发送时同一次会话，请勿重启 App）"
                is CampusResult.Failure -> loginError = r.message
            }
            loginBusy = false
        }
    }

    fun loginWithSms(phone: String, code: String) {
        if (loginBusy) return
        loginBusy = true
        loginError = null
        scope.launch {
            when (val r = client.loginWithSms(phone, code)) {
                is CampusResult.Success -> onLoggedIn(r.data)
                is CampusResult.Failure -> loginError = r.message
            }
            loginBusy = false
        }
    }

    private fun onLoggedIn(s: WanxiaoSession) {
        session = s
        loginError = null
        loginNotice = null
        stage = WanxiaoStage.HOME
        refreshAll()
        startCampusCodeTicker()
    }

    private fun startCampusCodeTicker() {
        campusCodeJob?.cancel()
        campusCodeJob = scope.launch {
            while (isActive) {
                loadCampusCode()
                delay(60_000L)
            }
        }
    }

    fun loadCampusCode(forceRefreshKey: Boolean = false) {
        if (campusCodeLoading) return
        campusCodeLoading = true
        campusCodeError = null
        scope.launch {
            when (val r = client.campusCode(forceRefreshKey)) {
                is CampusResult.Success -> {
                    campusCode = r.data
                    campusCodeError = null
                }
                is CampusResult.Failure -> campusCodeError = r.message
            }
            campusCodeLoading = false
        }
    }

    fun refreshAll() {
        refreshCard()
        loadTrades()
    }

    fun refreshCard() {
        if (cardLoading) return
        cardLoading = true
        cardError = null
        scope.launch {
            when (val r = client.cardInfo()) {
                is CampusResult.Success -> card = r.data
                is CampusResult.Failure -> cardError = r.message
            }
            cardLoading = false
        }
    }

    fun loadTrades() {
        if (tradesLoading) return
        tradesLoading = true
        tradesError = null
        scope.launch {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
            val end = Calendar.getInstance()
            val start = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -60) }
            when (val r = client.trades(fmt.format(start.time), fmt.format(end.time))) {
                is CampusResult.Success -> trades = r.data
                is CampusResult.Failure -> tradesError = r.message
            }
            tradesLoading = false
        }
    }

    fun logout() {
        campusCodeJob?.cancel()
        campusCodeJob = null
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { client.logout() } }
            session = null
            card = null
            trades = null
            campusCode = null
            campusCodeError = null
            cardError = null
            tradesError = null
            loginError = null
            loginNotice = null
            stage = WanxiaoStage.LOGIN
        }
    }
}
