package com.campushub.feature.today

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.campushub.core.common.CampusResult
import com.campushub.core.data.AppSettings
import com.campushub.core.data.SettingsStore
import com.campushub.service.quzhi.protocol.QzxyClient
import com.campushub.service.quzhi.protocol.QzxyUseCode
import com.campushub.service.tmall.protocol.TmallClient
import com.campushub.service.wanxiao.protocol.WanxiaoClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 「今日」页的服务侧状态：只读登录态、余额、使用码开关与已存设备数。
 *
 * 所有网络/磁盘调用都在 [scope] 里跑，失败只写进对应 error 字段，不抛给 UI。
 */
class TodayPresenter(
    private val wanxiao: WanxiaoClient,
    private val quzhi: QzxyClient,
    private val tmall: TmallClient,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    var wanxiaoLoggedIn by mutableStateOf(false)
        private set
    var quzhiLoggedIn by mutableStateOf(false)
        private set
    var tmallLoggedIn by mutableStateOf(false)
        private set

    /** 洗澡使用码（只读状态，不改码） */
    var useCode by mutableStateOf<QzxyUseCode?>(null)
        private set

    /** 完美校园校园卡余额（元） */
    var wanxiaoBalance by mutableStateOf<Double?>(null)
        private set

    /** 趣智钱包余额（服务端给的字符串，单位元） */
    var quzhiBalance by mutableStateOf<String?>(null)
        private set

    /** 本机已保存的饮水机台数 */
    var devicesCount by mutableStateOf(0)
        private set

    /** 首页常用服务（按顺序） */
    var favoriteServices by mutableStateOf(AppSettings.DEFAULT_FAVORITES)
        private set

    var loading by mutableStateOf(false)
        private set

    /** 汇总错误（任一服务失败时给出最需要提示的一条） */
    var error by mutableStateOf<String?>(null)
        private set

    var wanxiaoError by mutableStateOf<String?>(null)
        private set
    var quzhiError by mutableStateOf<String?>(null)
        private set
    var tmallError by mutableStateOf<String?>(null)
        private set

    fun refresh() {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            try {
                loadFavorites()
                loadWanxiao()
                loadQuzhi()
                loadTmall()
            } catch (e: Exception) {
                error = "刷新失败：${e.message ?: e::class.java.simpleName}"
            } finally {
                loading = false
            }
        }
    }

    fun saveFavorites(ids: List<String>) {
        val safe = ids.ifEmpty { favoriteServices }
        favoriteServices = safe
        scope.launch {
            runCatching { settings.setFavoriteServices(safe) }
                .onFailure { error = "常用服务保存失败：${it.message ?: it::class.java.simpleName}" }
        }
    }

    private suspend fun loadFavorites() {
        runCatching { settings.settings.first() }
            .onSuccess { favoriteServices = it.favoriteServices }
            .onFailure { error = "读取本机设置失败：${it.message ?: it::class.java.simpleName}" }
    }

    private suspend fun loadWanxiao() {
        wanxiaoError = null
        val session = runCatching { wanxiao.restore() }.getOrNull()
        wanxiaoLoggedIn = session != null
        if (session == null) {
            wanxiaoBalance = null
            return
        }
        when (val result = wanxiao.cardInfo()) {
            is CampusResult.Success -> wanxiaoBalance = result.data.balance
            is CampusResult.Failure -> {
                wanxiaoBalance = null
                wanxiaoError = result.message
                if (error == null) error = result.message
            }
        }
    }

    private suspend fun loadQuzhi() {
        quzhiError = null
        val session = runCatching { quzhi.restore() }.getOrNull()
        quzhiLoggedIn = session != null
        if (session == null) {
            useCode = null
            quzhiBalance = null
            return
        }
        when (val result = quzhi.useCode()) {
            is CampusResult.Success -> useCode = result.data
            is CampusResult.Failure -> {
                useCode = null
                quzhiError = result.message
                if (error == null) error = result.message
            }
        }
        when (val result = quzhi.wallet()) {
            is CampusResult.Success -> quzhiBalance = result.data.money
            is CampusResult.Failure -> {
                quzhiBalance = null
                if (quzhiError == null) {
                    quzhiError = result.message
                    if (error == null) error = result.message
                }
            }
        }
    }

    private suspend fun loadTmall() {
        tmallError = null
        val session = runCatching { tmall.restore() }.getOrNull()
        tmallLoggedIn = session != null
        runCatching { tmall.devices() }
            .onSuccess { devicesCount = it.size }
            .onFailure {
                devicesCount = 0
                tmallError = it.message ?: it::class.java.simpleName
                if (error == null) error = tmallError
            }
    }
}
