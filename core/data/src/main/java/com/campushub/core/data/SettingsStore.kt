package com.campushub.core.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class DarkMode { SYSTEM, LIGHT, DARK }

/** 外观与首页偏好（不含任何账号/凭证） */
data class AppSettings(
    val themeColorArgb: Long = DEFAULT_THEME_COLOR_ARGB,
    val darkMode: DarkMode = DarkMode.SYSTEM,
    val favoriteServices: List<String> = DEFAULT_FAVORITES,
    val servicesGridView: Boolean = true,
) {
    companion object {
        const val DEFAULT_THEME_COLOR_ARGB = 0xFF66CCFFL
        val DEFAULT_FAVORITES = listOf("chaoxing", "wanxiao", "quzhi", "tmall")
    }
}

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            themeColorArgb = prefs[KEY_THEME_COLOR] ?: AppSettings.DEFAULT_THEME_COLOR_ARGB,
            darkMode = prefs[KEY_DARK_MODE]?.let { name ->
                runCatching { DarkMode.valueOf(name) }.getOrNull()
            } ?: DarkMode.SYSTEM,
            favoriteServices = prefs[KEY_FAVORITES]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: AppSettings.DEFAULT_FAVORITES,
            servicesGridView = prefs[KEY_SERVICES_GRID_VIEW] ?: true,
        )
    }

    suspend fun setThemeColor(argb: Long) {
        context.settingsDataStore.edit { it[KEY_THEME_COLOR] = argb }
    }

    suspend fun setDarkMode(mode: DarkMode) {
        context.settingsDataStore.edit { it[KEY_DARK_MODE] = mode.name }
    }

    suspend fun setFavoriteServices(ids: List<String>) {
        context.settingsDataStore.edit { it[KEY_FAVORITES] = ids.joinToString(",") }
    }

    suspend fun setServicesGridView(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_SERVICES_GRID_VIEW] = enabled }
    }

    private companion object {
        val KEY_THEME_COLOR = longPreferencesKey("theme_color_argb")
        val KEY_DARK_MODE = stringPreferencesKey("dark_mode")
        val KEY_FAVORITES = stringPreferencesKey("favorite_services")
        val KEY_SERVICES_GRID_VIEW = booleanPreferencesKey("services_grid_view")
    }
}
