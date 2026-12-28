package com.campushub.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campushub.core.data.AppSettings
import com.campushub.core.data.DarkMode
import com.campushub.core.data.SettingsStore
import com.campushub.core.designsystem.CampusHubTheme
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
            CampusHubTheme(seedColor = Color(settings.themeColorArgb), darkTheme = dark) {
                CampusHubRoot()
            }
        }
    }
}
