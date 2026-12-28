package com.campushub.feature.daomeng

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.campushub.core.common.CampusResult
import com.campushub.service.daomeng.protocol.DaomengActivity
import com.campushub.service.daomeng.protocol.DaomengActivityDetail
import com.campushub.service.daomeng.protocol.DaomengSession
import com.campushub.service.daomeng.protocol.DaomengWebClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DaomengStage { BOOT, LOGIN, HOME }

enum class DaomengTab { JOINED, CHECKED_IN, FOCUSED }

class DaomengController(
    private val client: DaomengWebClient,
    private val scope: CoroutineScope,
) {
    var stage by mutableStateOf(DaomengStage.BOOT)
        private set
    var session by mutableStateOf<DaomengSession?>(null)
        private set

    var qr by mutableStateOf<DaomengWebClient.QrChallenge?>(null)
        private set
    var qrLoading by mutableStateOf(false)
        private set
    var qrError by mutableStateOf<String?>(null)
        private set
    var pollMessage by mutableStateOf<String?>(null)
        private set
    private var pollJob: Job? = null

    var tab by mutableStateOf(DaomengTab.JOINED)
    var joined by mutableStateOf<List<DaomengActivity>>(emptyList())
        private set
    var checkedIn by mutableStateOf<List<DaomengActivity>>(emptyList())
        private set
    var focused by mutableStateOf<List<DaomengActivity>>(emptyList())
        private set

    // 活动详情（只读）
    var detailTarget by mutableStateOf<DaomengActivity?>(null)
        private set
    var detail by mutableStateOf<DaomengActivityDetail?>(null)
        private set
    var detailLoading by mutableStateOf(false)
        private set
    var detailError by mutableStateOf<String?>(null)
        private set
    private var detailSignedUpHint: Boolean? = null
    var listLoading by mutableStateOf(false)
        private set
    var listError by mutableStateOf<String?>(null)
        private set
    var creditRows by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set
    var creditError by mutableStateOf<String?>(null)
        private set
    var creditLoading by mutableStateOf(false)
        private set

    init {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { client.restore() }.getOrNull() }
            if (saved != null) {
                session = saved
                stage = DaomengStage.HOME
                refresh()
            } else {
                stage = DaomengStage.LOGIN
            }
        }
    }

    /** 申请二维码并开始轮询扫码状态 */
    fun requestQr() {
        if (qrLoading) return
        pollJob?.cancel()
        qrLoading = true
        qrError = null
        pollMessage = null
        qr = null
        scope.launch {
            when (val r = client.createQr()) {
                is CampusResult.Success -> {
                    qr = r.data
                    pollMessage = "请用「到梦空间」App 扫一扫，并在手机上确认登录"
                    startPolling(r.data.securityId)
                }
                is CampusResult.Failure -> qrError = r.message
            }
            qrLoading = false
        }
    }

    private fun startPolling(securityId: String) {
        pollJob?.cancel()
        pollJob = scope.launch {
            repeat(90) {
                delay(2000)
                when (val r = client.pollLogin(securityId)) {
                    is CampusResult.Success -> {
                        if (r.data.loggedIn) {
                            val s = client.session
                            if (s != null) {
                                session = s
                                stage = DaomengStage.HOME
                                qr = null
                                pollMessage = null
                                refresh()
                            }
                            return@launch
                        }
                        pollMessage = r.data.message
                    }
                    is CampusResult.Failure -> pollMessage = r.message
                }
            }
            if (stage == DaomengStage.LOGIN) pollMessage = "二维码已过期，请点“刷新二维码”"
        }
    }

    fun cancelQr() {
        pollJob?.cancel()
        qr = null
        pollMessage = null
    }

    fun refresh() {
        loadLists()
        loadCredits()
    }

    fun loadLists() {
        if (listLoading) return
        listLoading = true
        listError = null
        scope.launch {
            val joinedResult = client.myJoined(1, 30)
            val checkedResult = client.myCheckedIn(1, 30)
            val focusedResult = client.myFocused(1, 30)
            when (joinedResult) {
                is CampusResult.Success -> joined = joinedResult.data
                is CampusResult.Failure -> listError = joinedResult.message
            }
            when (checkedResult) {
                is CampusResult.Success -> checkedIn = checkedResult.data
                is CampusResult.Failure -> if (listError == null) listError = checkedResult.message
            }
            when (focusedResult) {
                is CampusResult.Success -> focused = focusedResult.data
                is CampusResult.Failure -> if (listError == null) listError = focusedResult.message
            }
            listLoading = false
        }
    }

    /** 打开活动详情（只读查询 /activityrepublish） */
    fun openDetail(activity: DaomengActivity) {
        detailTarget = activity
        detail = null
        detailError = null
        // 从「我的报名 / 已签到」进入的活动必然已报名；接口没返回报名状态时用它兜底
        detailSignedUpHint = when (tab) {
            DaomengTab.JOINED, DaomengTab.CHECKED_IN -> true
            DaomengTab.FOCUSED -> null
        }
        loadDetail()
    }

    fun closeDetail() {
        detailTarget = null
        detail = null
        detailError = null
        detailSignedUpHint = null
    }

    fun loadDetail() {
        val target = detailTarget ?: return
        if (detailLoading) return
        detailLoading = true
        detailError = null
        scope.launch {
            when (val r = client.activityDetail(target.aid)) {
                is CampusResult.Success -> {
                    val hint = detailSignedUpHint
                    detail = if (r.data.signedUp == null && hint == true) r.data.copy(signedUp = true) else r.data
                }
                is CampusResult.Failure -> detailError = r.message
            }
            detailLoading = false
        }
    }

    fun loadCredits() {
        if (creditLoading) return
        creditLoading = true
        creditError = null
        scope.launch {
            when (val r = client.creditRows()) {
                is CampusResult.Success -> creditRows = r.data
                is CampusResult.Failure -> creditError = r.message
            }
            creditLoading = false
        }
    }

    fun logout() {
        pollJob?.cancel()
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { client.logout() } }
            session = null
            qr = null
            qrError = null
            pollMessage = null
            joined = emptyList()
            checkedIn = emptyList()
            focused = emptyList()
            detailTarget = null
            detail = null
            detailError = null
            listError = null
            creditRows = emptyList()
            creditError = null
            stage = DaomengStage.LOGIN
        }
    }
}
