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

/** 界面风格：经典实色卡片 / 清透玻璃 */
enum class UiStyle { CLASSIC, GLASS }

/** 外观与首页偏好（不含任何账号/凭证） */
data class AppSettings(
    val themeColorArgb: Long = DEFAULT_THEME_COLOR_ARGB,
    val darkMode: DarkMode = DarkMode.SYSTEM,
    val uiStyle: UiStyle = UiStyle.CLASSIC,
    val favoriteServices: List<String> = DEFAULT_FAVORITES,
    val servicesGridView: Boolean = true,
    val courseBackgroundPath: String? = null,
    val courseShowWeekend: Boolean = false,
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
            uiStyle = prefs[KEY_UI_STYLE]?.let { name ->
                runCatching { UiStyle.valueOf(name) }.getOrNull()
            } ?: UiStyle.CLASSIC,
            favoriteServices = prefs[KEY_FAVORITES]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: AppSettings.DEFAULT_FAVORITES,
            servicesGridView = prefs[KEY_SERVICES_GRID_VIEW] ?: true,
            courseBackgroundPath = prefs[KEY_COURSE_BG],
            courseShowWeekend = prefs[KEY_COURSE_WEEKEND] ?: false,
        )
    }

    suspend fun setThemeColor(argb: Long) {
        context.settingsDataStore.edit { it[KEY_THEME_COLOR] = argb }
    }

    suspend fun setDarkMode(mode: DarkMode) {
        context.settingsDataStore.edit { it[KEY_DARK_MODE] = mode.name }
    }

    suspend fun setUiStyle(style: UiStyle) {
        context.settingsDataStore.edit { it[KEY_UI_STYLE] = style.name }
    }

    suspend fun setFavoriteServices(ids: List<String>) {
        context.settingsDataStore.edit { it[KEY_FAVORITES] = ids.joinToString(",") }
    }

    suspend fun setServicesGridView(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_SERVICES_GRID_VIEW] = enabled }
    }

    suspend fun setCourseBackgroundPath(path: String?) {
        context.settingsDataStore.edit { prefs ->
            if (path == null) prefs.remove(KEY_COURSE_BG) else prefs[KEY_COURSE_BG] = path
        }
    }

    suspend fun setCourseShowWeekend(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_COURSE_WEEKEND] = enabled }
    }

    private companion object {
        val KEY_THEME_COLOR = longPreferencesKey("theme_color_argb")
        val KEY_DARK_MODE = stringPreferencesKey("dark_mode")
        val KEY_UI_STYLE = stringPreferencesKey("ui_style")
        val KEY_FAVORITES = stringPreferencesKey("favorite_services")
        val KEY_SERVICES_GRID_VIEW = booleanPreferencesKey("services_grid_view")
        val KEY_COURSE_BG = stringPreferencesKey("course_background_path")
        val KEY_COURSE_WEEKEND = booleanPreferencesKey("course_show_weekend")
    }
}
