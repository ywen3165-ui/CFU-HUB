package com.campushub.app

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campushub.core.data.AppSettings
import com.campushub.core.data.DarkMode
import com.campushub.core.data.SettingsStore
import com.campushub.core.data.UiStyle
import com.campushub.core.designsystem.CampusHubTheme
import com.campushub.core.designsystem.CampusVisualStyle
import org.koin.core.context.GlobalContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settingsStore = remember { GlobalContext.get().get<SettingsStore>() }
            val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val dark = when (settings.darkMode) {
                DarkMode.SYSTEM -> isSystemInDarkTheme()
                DarkMode.LIGHT -> false
                DarkMode.DARK -> true
            }
            // 深色模式下把状态栏/导航栏图标切为浅色，否则在深色背景上看不清
            val view = LocalView.current
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
            val visualStyle = when (settings.uiStyle) {
                UiStyle.GLASS -> CampusVisualStyle.GLASS
                UiStyle.CLASSIC -> CampusVisualStyle.CLASSIC
            }
            CampusHubTheme(seedColor = Color(settings.themeColorArgb), darkTheme = dark, style = visualStyle) {
                CampusHubRoot()
            }
        }
    }
}
