package com.telefam.forrum.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.telefam.forrum.data.chat.ChatPrivacySettings
import com.telefam.forrum.data.chat.ChatPrivacyToggle
import com.telefam.forrum.data.chat.WhoCanMessageOption
import com.telefam.forrum.data.push.NotificationPreferences
import com.telefam.forrum.ui.theme.ChatThemeId
import com.telefam.forrum.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.telefamPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "telefam_ui_prefs"
)

/**
 * Stores strictly non-sensitive UI preferences (onboarding completion, theme selection,
 * and account-scoped notification preferences). Sensitive tokens stay in SecureSessionStore.
 */
class AppPreferences(private val context: Context) {
    private val keyOnboardingDone = booleanPreferencesKey("onboarding_done")
    private val keyThemeMode = stringPreferencesKey("theme_mode")
    private val keyChatTheme = stringPreferencesKey("chat_theme_id")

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

    val chatTheme: Flow<ChatThemeId> =
        context.applicationContext.telefamPrefsDataStore.data.map { prefs ->
            ChatThemeId.fromStorageKey(prefs[keyChatTheme])
        }

    fun getNotificationPreferences(userId: String): Flow<NotificationPreferences> =
        context.applicationContext.telefamPrefsDataStore.data.map { prefs ->
            NotificationPreferences(
                muted = prefs[booleanPreferencesKey("notif_muted_$userId")] ?: false,
                showPreview = prefs[booleanPreferencesKey("notif_preview_$userId")] ?: true,
                soundEnabled = prefs[booleanPreferencesKey("notif_sound_$userId")] ?: true,
                vibrateEnabled = prefs[booleanPreferencesKey("notif_vibrate_$userId")] ?: true
            )
        }

    suspend fun saveNotificationPreferences(userId: String, value: NotificationPreferences) {
        context.applicationContext.telefamPrefsDataStore.edit { prefs ->
            prefs[booleanPreferencesKey("notif_muted_$userId")] = value.muted
            prefs[booleanPreferencesKey("notif_preview_$userId")] = value.showPreview
            prefs[booleanPreferencesKey("notif_sound_$userId")] = value.soundEnabled
            prefs[booleanPreferencesKey("notif_vibrate_$userId")] = value.vibrateEnabled
        }
    }

    fun getChatPrivacySettings(userId: String): Flow<ChatPrivacySettings> =
        context.applicationContext.telefamPrefsDataStore.data.map { prefs ->
            ChatPrivacySettings(
                readReceipts = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_read_$userId")]),
                deliveryStatus = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_deliv_$userId")]),
                typingIndicators = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_typing_$userId")]),
                whoCanScreenshot = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_shot_$userId")]),
                whoCanShareChats = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_share_$userId")]),
                whoCanSaveMedia = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_save_$userId")]),
                whoCanCopyMessage = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_copy_$userId")]),
                onlineIndicators = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_online_$userId")]),
                lastSeen = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_lastseen_$userId")]),
                whoCanMessage = WhoCanMessageOption.fromWire(prefs[stringPreferencesKey("priv_msg_$userId")]),
                whoCanForward = ChatPrivacyToggle.fromWire(prefs[stringPreferencesKey("priv_forward_$userId")])
            )
        }

    suspend fun saveChatPrivacySettings(userId: String, value: ChatPrivacySettings) {
        context.applicationContext.telefamPrefsDataStore.edit { prefs ->
            prefs[stringPreferencesKey("priv_read_$userId")] = value.readReceipts.wireValue
            prefs[stringPreferencesKey("priv_deliv_$userId")] = value.deliveryStatus.wireValue
            prefs[stringPreferencesKey("priv_typing_$userId")] = value.typingIndicators.wireValue
            prefs[stringPreferencesKey("priv_shot_$userId")] = value.whoCanScreenshot.wireValue
            prefs[stringPreferencesKey("priv_share_$userId")] = value.whoCanShareChats.wireValue
            prefs[stringPreferencesKey("priv_save_$userId")] = value.whoCanSaveMedia.wireValue
            prefs[stringPreferencesKey("priv_copy_$userId")] = value.whoCanCopyMessage.wireValue
            prefs[stringPreferencesKey("priv_online_$userId")] = value.onlineIndicators.wireValue
            prefs[stringPreferencesKey("priv_lastseen_$userId")] = value.lastSeen.wireValue
            prefs[stringPreferencesKey("priv_msg_$userId")] = value.whoCanMessage.wireValue
            prefs[stringPreferencesKey("priv_forward_$userId")] = value.whoCanForward.wireValue
        }
    }

    suspend fun clearNotificationPreferences(userId: String) {
        context.applicationContext.telefamPrefsDataStore.edit { prefs ->
            prefs.remove(booleanPreferencesKey("notif_muted_$userId"))
            prefs.remove(booleanPreferencesKey("notif_preview_$userId"))
            prefs.remove(booleanPreferencesKey("notif_sound_$userId"))
            prefs.remove(booleanPreferencesKey("notif_vibrate_$userId"))
            prefs.remove(booleanPreferencesKey("notif_prompted_$userId"))
            prefs.remove(stringPreferencesKey("priv_read_$userId"))
            prefs.remove(stringPreferencesKey("priv_deliv_$userId"))
            prefs.remove(stringPreferencesKey("priv_typing_$userId"))
            prefs.remove(stringPreferencesKey("priv_shot_$userId"))
            prefs.remove(stringPreferencesKey("priv_share_$userId"))
            prefs.remove(stringPreferencesKey("priv_save_$userId"))
            prefs.remove(stringPreferencesKey("priv_copy_$userId"))
            prefs.remove(stringPreferencesKey("priv_online_$userId"))
            prefs.remove(stringPreferencesKey("priv_lastseen_$userId"))
            prefs.remove(stringPreferencesKey("priv_msg_$userId"))
            prefs.remove(stringPreferencesKey("priv_forward_$userId"))
        }
    }

    fun hasPromptedNotificationPermission(userId: String): Flow<Boolean> =
        context.applicationContext.telefamPrefsDataStore.data.map { prefs ->
            prefs[booleanPreferencesKey("notif_prompted_$userId")] ?: false
        }

    suspend fun markNotificationPermissionPrompted(userId: String) {
        context.applicationContext.telefamPrefsDataStore.edit { prefs ->
            prefs[booleanPreferencesKey("notif_prompted_$userId")] = true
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

    suspend fun setChatTheme(theme: ChatThemeId) {
        context.applicationContext.telefamPrefsDataStore.edit { prefs ->
            prefs[keyChatTheme] = theme.storageKey
        }
    }
}
