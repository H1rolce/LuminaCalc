package com.luminacalc.android.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.luminacalc.android.ui.i18n.AppLanguage
import com.luminacalc.android.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.luminaDataStore: DataStore<Preferences> by preferencesDataStore(name = "lumina_prefs")

enum class LuminaTab {
    NOTEBOOK,
    SCIENTIFIC,
    PLOTTER,
    PROGRAMMER,
}

@Immutable
data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val precision: Int = 8,
    val activeTab: LuminaTab = LuminaTab.NOTEBOOK,
)

@Immutable
data class SavedWorkspaceState(
    val notebookText: String? = null,
    val sciAngleUnitCode: Int = 0,
    val progRawBits: Long = 0xCAFE,
    val progWidthBits: Int = 64,
    val progSigned: Boolean = false,
    val plotSnapEnabled: Boolean = true,
)

class LuminaPreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.luminaDataStore

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val LANGUAGE = stringPreferencesKey("language")
        val PRECISION = intPreferencesKey("precision")
        val ACTIVE_TAB = stringPreferencesKey("active_tab")
        val NOTEBOOK_TEXT = stringPreferencesKey("notebook_text")
        val SCI_ANGLE_UNIT = intPreferencesKey("sci_angle_unit")
        val PROG_RAW_BITS = longPreferencesKey("prog_raw_bits")
        val PROG_WIDTH_BITS = intPreferencesKey("prog_width_bits")
        val PROG_SIGNED = booleanPreferencesKey("prog_signed")
        val PLOT_SNAP_ENABLED = booleanPreferencesKey("plot_snap_enabled")
    }

    val settingsFlow: Flow<UserSettings> = dataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            language = prefs[Keys.LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.SYSTEM,
            precision = (prefs[Keys.PRECISION] ?: 8).coerceIn(1, 15),
            activeTab = prefs[Keys.ACTIVE_TAB]?.let { runCatching { LuminaTab.valueOf(it) }.getOrNull() }
                ?: LuminaTab.NOTEBOOK,
        )
    }.distinctUntilChanged()

    val workspaceFlow: Flow<SavedWorkspaceState> = dataStore.data.map { prefs ->
        SavedWorkspaceState(
            notebookText = prefs[Keys.NOTEBOOK_TEXT],
            sciAngleUnitCode = prefs[Keys.SCI_ANGLE_UNIT] ?: 0,
            progRawBits = prefs[Keys.PROG_RAW_BITS] ?: 0xCAFE,
            progWidthBits = prefs[Keys.PROG_WIDTH_BITS] ?: 64,
            progSigned = prefs[Keys.PROG_SIGNED] ?: false,
            plotSnapEnabled = prefs[Keys.PLOT_SNAP_ENABLED] ?: true,
        )
    }.distinctUntilChanged()

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setPrecision(precision: Int) {
        dataStore.edit { it[Keys.PRECISION] = precision.coerceIn(1, 15) }
    }

    suspend fun setActiveTab(tab: LuminaTab) {
        dataStore.edit { it[Keys.ACTIVE_TAB] = tab.name }
    }

    suspend fun saveNotebookText(text: String) {
        dataStore.edit { it[Keys.NOTEBOOK_TEXT] = text }
    }

    suspend fun saveSciAngleUnit(code: Int) {
        dataStore.edit { it[Keys.SCI_ANGLE_UNIT] = code }
    }

    suspend fun saveProgrammerState(rawBits: Long, widthBits: Int, signed: Boolean) {
        dataStore.edit {
            it[Keys.PROG_RAW_BITS] = rawBits
            it[Keys.PROG_WIDTH_BITS] = widthBits
            it[Keys.PROG_SIGNED] = signed
        }
    }

    suspend fun savePlotSnapEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PLOT_SNAP_ENABLED] = enabled }
    }
}
