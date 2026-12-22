package com.telefam.forrum.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.telefam.forrum.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.telefamPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "telefam_ui_prefs"
)

/**
 * Stores strictly non-sensitive UI preferences (onboarding completion & theme selection).
 * Sensitive tokens are stored exclusively in SecureSessionStore.
 */
class AppPreferences(private val context: Context) {
    private val keyOnboardingDone = booleanPreferencesKey("onboarding_done")
    private val keyThemeMode = stringPreferencesKey("theme_mode")

    val onboardingCompleted: Flow<Boolean> =
        context.applicationContext.telefamPrefsDataStore.data.map { prefs ->
            prefs[keyOnboardingDone] ?: false
        }

    val themeMode: Flow<ThemeMode> =
        context.applicationContext.telefamPrefsDataStore.data.map { prefs ->
            when (prefs[keyThemeMode]) {
                ThemeMode.LIGHT.name -> ThemeMode.LIGHT
                ThemeMode.DARK.name -> ThemeMode.DARK
                else -> ThemeMode.SYSTEM
            }
        }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.applicationContext.telefamPrefsDataStore.edit { prefs ->
            prefs[keyOnboardingDone] = completed
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.applicationContext.telefamPrefsDataStore.edit { prefs ->
            prefs[keyThemeMode] = mode.name
        }
    }
}
