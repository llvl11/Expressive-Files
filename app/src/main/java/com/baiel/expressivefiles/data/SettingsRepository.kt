package com.baiel.expressivefiles.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.baiel.expressivefiles.model.AppColorPalette
import com.baiel.expressivefiles.model.AppLanguage
import com.baiel.expressivefiles.model.AppSettings
import com.baiel.expressivefiles.model.AppThemeMode
import com.baiel.expressivefiles.model.ArchiveType
import com.baiel.expressivefiles.model.SortMode
import com.baiel.expressivefiles.model.SortOrder
import com.baiel.expressivefiles.model.ViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private inline fun <reified T : Enum<T>> readEnum(key: String, default: T): T =
        runCatching { enumValueOf<T>(prefs.getString(key, default.name) ?: default.name) }.getOrDefault(default)

    private inline fun update(
        persist: SharedPreferences.Editor.() -> Unit,
        transform: AppSettings.() -> AppSettings
    ) {
        prefs.edit(action = persist)
        _settings.value = _settings.value.transform()
    }

    private fun loadSettings() = AppSettings(
        themeMode = readEnum("theme_mode", AppThemeMode.SYSTEM),
        colorPalette = readEnum("color_palette", AppColorPalette.DYNAMIC),
        pitchBlack = prefs.getBoolean("pitch_black", false),
        showHiddenFiles = prefs.getBoolean("show_hidden_files", false),
        showStorageOverview = prefs.getBoolean("show_storage_overview", true),
        storageOverviewCollapsed = prefs.getBoolean("storage_overview_collapsed", false),
        sortMode = readEnum("sort_mode", SortMode.DEFAULT),
        sortOrder = readEnum("sort_order", SortOrder.ASCENDING),
        viewMode = readEnum("view_mode", ViewMode.LIST),
        defaultArchiveType = readEnum("default_archive_type", ArchiveType.ZIP),
        autoCreateExtractFolder = prefs.getBoolean("auto_create_extract_folder", true),
        appLanguage = AppLanguage.fromTag(loadLanguageTag())
    )

    fun loadLanguageTag(): String =
        prefs.getString(KEY_LANGUAGE_TAG, null)?.takeIf { it.isNotBlank() } ?: AppLanguage.RUSSIAN.tag

    fun saveLanguageTag(tag: String) =
        update({ putString(KEY_LANGUAGE_TAG, tag) }) { copy(appLanguage = AppLanguage.fromTag(tag)) }

    fun updateThemeMode(mode: AppThemeMode) =
        update({ putString("theme_mode", mode.name) }) { copy(themeMode = mode) }

    fun updateColorPalette(palette: AppColorPalette) =
        update({ putString("color_palette", palette.name) }) { copy(colorPalette = palette) }

    fun updatePitchBlack(enabled: Boolean) =
        update({ putBoolean("pitch_black", enabled) }) { copy(pitchBlack = enabled) }

    fun toggleShowHiddenFiles() =
        (!_settings.value.showHiddenFiles).let { v -> update({ putBoolean("show_hidden_files", v) }) { copy(showHiddenFiles = v) } }

    fun toggleShowStorageOverview() =
        (!_settings.value.showStorageOverview).let { v -> update({ putBoolean("show_storage_overview", v) }) { copy(showStorageOverview = v) } }

    fun toggleStorageOverviewCollapsed() =
        (!_settings.value.storageOverviewCollapsed).let { v -> update({ putBoolean("storage_overview_collapsed", v) }) { copy(storageOverviewCollapsed = v) } }

    fun updateSortMode(mode: SortMode) =
        update({ putString("sort_mode", mode.name) }) { copy(sortMode = mode) }

    fun updateSortOrder(order: SortOrder) =
        update({ putString("sort_order", order.name) }) { copy(sortOrder = order) }

    fun updateViewMode(mode: ViewMode) =
        update({ putString("view_mode", mode.name) }) { copy(viewMode = mode) }

    fun updateDefaultArchiveType(type: ArchiveType) =
        update({ putString("default_archive_type", type.name) }) { copy(defaultArchiveType = type) }

    fun updateAutoCreateExtractFolder(auto: Boolean) =
        update({ putBoolean("auto_create_extract_folder", auto) }) { copy(autoCreateExtractFolder = auto) }

    fun getCategorySorts(): Map<String, Pair<SortMode, SortOrder>> =
        prefs.getString("category_sorts", null)
            ?.split('&')
            ?.mapNotNull { entry ->
                val eq = entry.indexOf('=')
                val colon = entry.indexOf(':')
                if (eq !in 1 until colon) return@mapNotNull null
                val mode = runCatching { SortMode.valueOf(entry.substring(eq + 1, colon)) }.getOrNull()
                val order = runCatching { SortOrder.valueOf(entry.substring(colon + 1)) }.getOrNull()
                if (mode != null && order != null) entry.substring(0, eq) to (mode to order) else null
            }?.toMap() ?: emptyMap()

    fun saveCategorySorts(sorts: Map<String, Pair<SortMode, SortOrder>>) {
        val encoded = sorts.entries.joinToString("&") { "${it.key}=${it.value.first.name}:${it.value.second.name}" }
        prefs.edit { putString("category_sorts", encoded) }
    }

    private companion object {
        const val PREFS_FILE = "expressive_files_prefs"
        const val KEY_LANGUAGE_TAG = "app_language_tag"
    }
}
