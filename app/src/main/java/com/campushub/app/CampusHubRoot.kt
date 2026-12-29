package com.campushub.app

import android.net.Uri
import com.campushub.feature.services.ExpressScreen
import com.campushub.core.designsystem.LocalDockInsets
import com.campushub.core.designsystem.DockInsets
import com.campushub.core.designsystem.CampusAppBackground
import com.campushub.core.designsystem.CampusVisualStyle
import com.campushub.core.designsystem.LocalCampusStyle
import com.campushub.core.designsystem.DockContentFrame
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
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

    CampusAppBackground(modifier = Modifier.fillMaxSize()) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wideLayout = maxWidth >= 600.dp
        val density = LocalDensity.current
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val dockBottomInset = with(density) { (DOCK_HEIGHT + 8.dp + 8.dp + 12.dp).toPx().toDp() } + navBarBottom
        val dockInsets = if (showBottomBar) {
            DockInsets(
                bottom = if (wideLayout) 0.dp else dockBottomInset,
                start = if (wideLayout) RAIL_START_INSET else 0.dp,
            )
        } else {
            DockInsets()
        }
        Scaffold(
            containerColor = Color.Transparent,
        ) { innerPadding ->
            CompositionLocalProvider(LocalDockInsets provides dockInsets) {
                Box(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = "today",
                        modifier = if (showBottomBar) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier.fillMaxSize().padding(innerPadding)
                        },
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
                DockContentFrame {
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
            composable("express") {
                ExpressScreen(onBack = { navController.popBackStack() })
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
                    onUiStyle = { style -> timetableScope.launch { settingsStore.setUiStyle(style) } },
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
                    if (showBottomBar) {
                        if (wideLayout) {
                            RailDock(
                                currentRoute = currentRoute,
                                onSelect = openTab,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                        } else {
                            BottomDock(
                                currentRoute = currentRoute,
                                onSelect = openTab,
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

private val DOCK_HEIGHT = 68.dp
private val RAIL_START_INSET = 108.dp

/** 手机底部浮动半透明 dock：圆角 32dp、最大 420dp，列表内容从下方滚过可透出 */
@Composable
private fun BottomDock(
    currentRoute: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(32.dp)
    val tokens = LocalCampusStyle.current
    val glass = tokens.style == CampusVisualStyle.GLASS
    val dark = tokens.dark
    val container = MaterialTheme.colorScheme.surface.copy(
        alpha = if (glass) (if (dark) 0.92f else 0.94f) else (if (dark) 0.96f else 0.95f),
    )
    val borderColor = if (glass) {
        Color.White.copy(alpha = if (dark) 0.22f else 0.80f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (dark) 0.36f else 0.55f)
    }
    // 磨砂玻璃风格下底部区域全透明：只保留 dock 胶囊本身的背景
    val scrim = if (glass) {
        Modifier
    } else {
        Modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                    MaterialTheme.colorScheme.background.copy(alpha = 0.95f),
                ),
            ),
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(scrim)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = 16.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.20f),
                )
                .clip(shape)
                .background(container)
                .border(1.dp, borderColor, shape)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            topLevelDestinations.forEach { destination ->
                DockItem(
                    destination = destination,
                    selected = currentRoute == destination.route,
                    onClick = { if (currentRoute != destination.route) onSelect(destination.route) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 平板/横屏左侧浮动半透明导航栏（≥600dp 宽时替代底部 dock） */
@Composable
private fun RailDock(
    currentRoute: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(30.dp)
    val tokens = LocalCampusStyle.current
    val glass = tokens.style == CampusVisualStyle.GLASS
    val dark = tokens.dark
    val container = MaterialTheme.colorScheme.surface.copy(
        alpha = if (glass) (if (dark) 0.92f else 0.94f) else (if (dark) 0.96f else 0.95f),
    )
    val borderColor = if (glass) {
        Color.White.copy(alpha = if (dark) 0.22f else 0.80f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (dark) 0.36f else 0.55f)
    }
    Box(
        modifier = modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(
            modifier = Modifier
                .width(84.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.20f),
                )
                .clip(shape)
                .background(container)
                .border(1.dp, borderColor, shape)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "赤",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            topLevelDestinations.forEach { destination ->
                DockItem(
                    destination = destination,
                    selected = currentRoute == destination.route,
                    onClick = { if (currentRoute != destination.route) onSelect(destination.route) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun DockItem(
    destination: TopLevelDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalCampusStyle.current.style == CampusVisualStyle.GLASS
    val iconColor = if (selected) {
        if (glass) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val labelColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    when {
                        !selected -> Color.Transparent
                        glass -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = destination.icon,
                contentDescription = destination.label,
                tint = iconColor,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = destination.label,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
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
