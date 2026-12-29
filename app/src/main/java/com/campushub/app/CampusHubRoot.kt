package com.campushub.app

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.campushub.feature.chaoxing.ChaoxingFlow
import com.campushub.feature.chaoxing.ChaoxingTimetablePresenter
import com.campushub.feature.chaoxing.ChaoxingTimetableTab
import com.campushub.feature.today.TodayScreen
import com.campushub.feature.daomeng.DaomengFlow
import com.campushub.feature.me.AboutLegalScreen
import com.campushub.feature.me.AboutScreen
import com.campushub.feature.me.AppearanceScreen
import com.campushub.feature.me.MePlaceholderScreen
import com.campushub.feature.me.MeScreen
import com.campushub.feature.quzhi.QuzhiFlow
import com.campushub.feature.quzhi.QuzhiUseCodeFullScreen
import com.campushub.feature.tmall.TmallFlow
import com.campushub.feature.services.CampusCalendarScreen
import com.campushub.feature.services.ServiceDetailScreen
import com.campushub.feature.services.ServiceTarget
import com.campushub.feature.services.WebViewScreen
import com.campushub.feature.shandong.ShandongFlow
import com.campushub.feature.wanxiao.WanxiaoCodeFullScreen
import com.campushub.feature.wanxiao.WanxiaoFlow
import com.campushub.feature.services.ServicesScreen
import com.campushub.core.data.AppSettings
import com.campushub.core.data.DarkMode
import com.campushub.core.data.SettingsStore
import com.campushub.service.chaoxing.protocol.ChaoxingClient
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.SessionState
import com.campushub.service.quzhi.protocol.QzxyClient
import com.campushub.service.tmall.protocol.TmallClient
import com.campushub.service.wanxiao.protocol.WanxiaoClient
import com.campushub.service.shandong.protocol.ShandongClient
import com.campushub.service.daomeng.protocol.DaomengWebClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

/** 已接入、可直接进入流程页的服务 id；其余（如胖乖）进入说明页 */
private val openableServiceIds = setOf("chaoxing", "quzhi", "tmall", "daomeng", "wanxiao", "shandong")

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

/** 2×2 四宫格图标，替代语义不符的汉堡 Menu 图标 */
private val ServicesGridIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ServicesGrid",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 3f); horizontalLineTo(10.5f); verticalLineTo(10.5f); horizontalLineTo(3f); close()
            moveTo(13.5f, 3f); horizontalLineTo(21f); verticalLineTo(10.5f); horizontalLineTo(13.5f); close()
            moveTo(3f, 13.5f); horizontalLineTo(10.5f); verticalLineTo(21f); horizontalLineTo(3f); close()
            moveTo(13.5f, 13.5f); horizontalLineTo(21f); verticalLineTo(21f); horizontalLineTo(13.5f); close()
        }
    }.build()
}

private val topLevelDestinations = listOf(
    TopLevelDestination("today", "今日", Icons.Filled.Home),
    TopLevelDestination("timetable", "课表", Icons.Filled.DateRange),
    TopLevelDestination("services", "服务", ServicesGridIcon),
    TopLevelDestination("me", "我的", Icons.Filled.Person),
)

@Composable
fun CampusHubRoot() {
    val application = LocalContext.current.applicationContext as CampusHubApplication
    val services by application.registry.services.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute == null || topLevelDestinations.any { it.route == currentRoute }
    val chaoxingClient = remember { GlobalContext.get().get<ChaoxingClient>() }
    val timetableScope = rememberCoroutineScope()
    val timetablePresenter = remember { ChaoxingTimetablePresenter(chaoxingClient, timetableScope) }
    val settingsStore = remember { GlobalContext.get().get<SettingsStore>() }
    val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    var sessionStates by remember { mutableStateOf<Map<String, SessionState>>(emptyMap()) }
    val reloadSessions: () -> Unit = {
        timetableScope.launch { sessionStates = loadSessionStates(services) }
    }
    LaunchedEffect(services, currentRoute) { reloadSessions() }
    val openService: (String) -> Unit = { id ->
        if (id in openableServiceIds) {
            navController.navigate(id) { launchSingleTop = true }
        } else {
            navController.navigate("service/$id") { launchSingleTop = true }
        }
    }
    val openTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo("today") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                ) {
                    topLevelDestinations.forEach { destination ->
                        val selected = currentRoute == destination.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) openTab(destination.route)
                            },
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = destination.label,
                                )
                            },
                            label = {
                                Text(
                                    text = destination.label,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "today",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable("today") {
                TodayScreen(
                    timetablePresenter = timetablePresenter,
                    services = services,
                    onOpenService = openService,
                    onOpenCode = { id -> navController.navigate("code/$id") { launchSingleTop = true } },
                    onOpenTimetable = {
                        navController.navigate("timetable") {
                            popUpTo("today") { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenChaoxing = { navController.navigate("chaoxing") { launchSingleTop = true } },
                )
            }
            composable("timetable") {
                ChaoxingTimetableTab(
                    presenter = timetablePresenter,
                    backgroundImagePath = settings.courseBackgroundPath,
                    showWeekend = settings.courseShowWeekend,
                    onBackgroundImagePathChange = { path ->
                        timetableScope.launch { settingsStore.setCourseBackgroundPath(path) }
                    },
                    onShowWeekendChange = { enabled ->
                        timetableScope.launch { settingsStore.setCourseShowWeekend(enabled) }
                    },
                    onOpenChaoxing = { navController.navigate("chaoxing") },
                )
            }
            composable("services") {
                ServicesScreen(
                    sessionStates = sessionStates,
                    gridView = settings.servicesGridView,
                    onToggleGridView = {
                        timetableScope.launch { settingsStore.setServicesGridView(!settings.servicesGridView) }
                    },
                    onNavigate = { target ->
                        when (target) {
                            is ServiceTarget.App -> openService(target.id)
                            is ServiceTarget.Route -> {
                                if (target.route == "timetable") {
                                    openTab("timetable")
                                } else {
                                    navController.navigate(target.route) { launchSingleTop = true }
                                }
                            }
                            is ServiceTarget.Web -> navController.navigate(
                                "web?url=${Uri.encode(target.url)}&title=${Uri.encode(target.title)}",
                            )
                            is ServiceTarget.Map -> Unit
                        }
                    },
                )
            }
            composable("calendar") {
                CampusCalendarScreen(
                    presenter = timetablePresenter,
                    onBack = { navController.popBackStack() },
                    onOpenChaoxing = { navController.navigate("chaoxing") { launchSingleTop = true } },
                )
            }
            composable(
                route = "web?url={url}&title={title}",
                arguments = listOf(
                    navArgument("url") { type = NavType.StringType; defaultValue = "" },
                    navArgument("title") { type = NavType.StringType; defaultValue = "网页" },
                ),
            ) { entry ->
                val url = entry.arguments?.getString("url").orEmpty()
                val title = entry.arguments?.getString("title").orEmpty().ifBlank { "网页" }
                if (url.isNotBlank()) {
                    WebViewScreen(
                        url = Uri.decode(url),
                        title = Uri.decode(title),
                        onBack = { navController.popBackStack() },
                    )
                } else {
                    MissingService(onBack = { navController.popBackStack() })
                }
            }
            composable("me") {
                MeScreen(
                    services = services,
                    sessionStates = sessionStates,
                    chaoxingName = timetablePresenter.account?.name,
                    onOpenService = openService,
                    onLogout = { id ->
                        timetableScope.launch {
                            application.registry.find(id)?.let { runCatching { it.logout() } }
                            sessionStates = loadSessionStates(services)
                        }
                    },
                    onOpenAppearance = { navController.navigate("me/appearance") },
                    onOpenWidgets = { navController.navigate("me/widgets") },
                    onOpenBackup = { navController.navigate("me/backup") },
                    onOpenAbout = { navController.navigate("me/about") },
                )
            }
            composable("me/appearance") {
                AppearanceScreen(
                    settings = settings,
                    onBack = { navController.popBackStack() },
                    onThemeColor = { argb -> timetableScope.launch { settingsStore.setThemeColor(argb) } },
                    onDarkMode = { mode: DarkMode -> timetableScope.launch { settingsStore.setDarkMode(mode) } },
                )
            }
            composable("me/widgets") {
                MePlaceholderScreen(
                    title = "桌面小组件",
                    message = "桌面小组件（下一节 2×2 / 今明课表 4×2）计划在后续版本（P4）提供，敬请期待。",
                    onBack = { navController.popBackStack() },
                )
            }
            composable("me/backup") {
                MePlaceholderScreen(
                    title = "备份与恢复",
                    message = "课表与设置的本机备份 / 恢复计划在后续版本（P4）提供，敬请期待。",
                    onBack = { navController.popBackStack() },
                )
            }
            composable("me/about") {
                AboutScreen(
                    onBack = { navController.popBackStack() },
                    onOpenUrl = { url, title ->
                        navController.navigate("web?url=${Uri.encode(url)}&title=${Uri.encode(title)}")
                    },
                    onOpenLegal = { navController.navigate("me/legal") },
                )
            }
            composable("me/legal") {
                AboutLegalScreen(onBack = { navController.popBackStack() })
            }
            composable("chaoxing") {
                ChaoxingFlow(
                    client = chaoxingClient,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("daomeng") {
                val client = remember {
                    GlobalContext.get().get<DaomengWebClient>()
                }
                DaomengFlow(
                    client = client,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("quzhi") {
                val client = remember {
                    GlobalContext.get().get<QzxyClient>()
                }
                QuzhiFlow(
                    client = client,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("tmall") {
                val client = remember {
                    GlobalContext.get().get<TmallClient>()
                }
                TmallFlow(
                    client = client,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("wanxiao") {
                val client = remember {
                    GlobalContext.get().get<WanxiaoClient>()
                }
                WanxiaoFlow(
                    client = client,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("shandong") {
                val client = remember {
                    GlobalContext.get().get<ShandongClient>()
                }
                ShandongFlow(
                    client = client,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = "code/{serviceId}",
                arguments = listOf(navArgument("serviceId") { type = NavType.StringType }),
            ) { entry ->
                CodeScreen(serviceId = entry.arguments?.getString("serviceId"), onBack = { navController.popBackStack() })
            }
            composable(
                route = "service/{serviceId}",
                arguments = listOf(navArgument("serviceId") { type = NavType.StringType }),
            ) { entry ->
                val id = entry.arguments?.getString("serviceId")
                val descriptor = services.firstOrNull { it.descriptor.id == id }?.descriptor
                if (descriptor != null) {
                    ServiceDetailScreen(
                        descriptor = descriptor,
                        onBack = { navController.popBackStack() },
                        onOpen = null,
                    )
                } else {
                    MissingService(onBack = { navController.popBackStack() })
                }
            }
        }
    }
}

@Composable
private fun CodeScreen(serviceId: String?, onBack: () -> Unit) {
    when (serviceId) {
        "wanxiao" -> WanxiaoCodeFullScreen(
            client = GlobalContext.get().get<WanxiaoClient>(),
            onBack = onBack,
        )
        "quzhi" -> QuzhiUseCodeFullScreen(
            client = GlobalContext.get().get<QzxyClient>(),
            onBack = onBack,
        )
        else -> MissingService(onBack = onBack)
    }
}

private suspend fun loadSessionStates(services: List<CampusService>): Map<String, SessionState> = coroutineScope {
    val deferred = services.map { service ->
        async { runCatching { service.sessionState() }.getOrDefault(SessionState.NOT_CONFIGURED) }
    }
    services.map { it.descriptor.id }.zip(deferred.awaitAll()).toMap()
}

@Composable
private fun MissingService(onBack: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "未找到该服务",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "它可能尚未注册到应用模块。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onBack) {
                Text("返回")
            }
        }
    }
}
