package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppPreferences
import com.example.domain.model.AppThemeMode
import com.example.domain.model.RegulatoryDomain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.spectrumDataStore: DataStore<Preferences> by preferencesDataStore(name = "spectrum_monitor_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REGULATORY_DOMAIN = stringPreferencesKey("regulatory_domain")
    }

    val preferences: Flow<AppPreferences> = context.spectrumDataStore.data.map { prefs ->
        val lang = prefs[Keys.LANGUAGE]?.let { code ->
            AppLanguage.entries.firstOrNull { it.code == code }
        } ?: AppLanguage.PT_BR

        val theme = prefs[Keys.THEME_MODE]?.let { name ->
            AppThemeMode.entries.firstOrNull { it.name == name }
        } ?: AppThemeMode.SYSTEM

        val domain = prefs[Keys.REGULATORY_DOMAIN]?.let { code ->
            RegulatoryDomain.entries.firstOrNull { it.code == code }
        } ?: RegulatoryDomain.BR

        AppPreferences(
            language = lang,
            themeMode = theme,
            regulatoryDomain = domain
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.spectrumDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(themeMode: AppThemeMode) {
        context.spectrumDataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setRegulatoryDomain(domain: RegulatoryDomain) {
        context.spectrumDataStore.edit { it[Keys.REGULATORY_DOMAIN] = domain.code }
    }
}
