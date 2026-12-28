package com.campushub.service.contract

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SessionState(val label: String) {
    NOT_CONFIGURED("未接入"),
    LOGIN_REQUIRED("待登录"),
    ACTIVE("已登录"),
    EXPIRED("登录态过期"),
}

interface CampusService {
    val descriptor: ServiceDescriptor

    /**
     * 当前真实登录态。M0 阶段全部返回 [SessionState.NOT_CONFIGURED]；
     * 协议接入后由各服务模块覆盖。
     */
    suspend fun sessionState(): SessionState = SessionState.NOT_CONFIGURED

    suspend fun logout() = Unit
}

interface ServiceRegistry {
    val services: StateFlow<List<CampusService>>

    fun find(id: String): CampusService?
}

class DefaultServiceRegistry(
    services: List<CampusService>,
) : ServiceRegistry {
    private val ordered = services.sortedBy { SERVICE_ORDER.indexOf(it.descriptor.id) }
    private val state = MutableStateFlow(ordered)

    override val services: StateFlow<List<CampusService>> = state.asStateFlow()

    override fun find(id: String): CampusService? = state.value.firstOrNull { it.descriptor.id == id }

    private companion object {
        val SERVICE_ORDER = listOf(
            "chaoxing",
            "quzhi",
            "tmall",
            "pangguai",
            "daomeng",
            "shandong",
            "wanxiao",
        )
    }
}
