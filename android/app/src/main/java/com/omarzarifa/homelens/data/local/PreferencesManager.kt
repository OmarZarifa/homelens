package com.omarzarifa.homelens.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "homelens_prefs")

data class UserSession(
    val serverUrl: String = "",
    val authToken: String = "",
    val username: String = "",
    val displayName: String = "",
    val isAdmin: Boolean = false,
) {
    val isLoggedIn: Boolean get() = serverUrl.isNotBlank() && authToken.isNotBlank()
}

data class AppPreferences(
    val selectedCategory: String = "عام",
    val wifiOnly: Boolean = false,
    val useSystemCamera: Boolean = false,
    val maximizeQuality: Boolean = true,
    val pixelAutoSyncEnabled: Boolean = false,
    val lastSyncedCameraTimestampSec: Long = 0L,
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val AUTH_TOKEN = stringPreferencesKey("auth_token")
        val USERNAME = stringPreferencesKey("username")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val IS_ADMIN = booleanPreferencesKey("is_admin")
        val SELECTED_CATEGORY = stringPreferencesKey("selected_category")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val USE_SYSTEM_CAMERA = booleanPreferencesKey("use_system_camera")
        val MAXIMIZE_QUALITY = booleanPreferencesKey("maximize_quality")
        val PIXEL_AUTO_SYNC_ENABLED = booleanPreferencesKey("pixel_auto_sync_enabled")
        val LAST_SYNCED_CAMERA_TS = longPreferencesKey("last_synced_camera_ts")
    }

    val sessionFlow: Flow<UserSession> = context.dataStore.data.map { prefs ->
        UserSession(
            serverUrl = prefs[Keys.SERVER_URL].orEmpty(),
            authToken = prefs[Keys.AUTH_TOKEN].orEmpty(),
            username = prefs[Keys.USERNAME].orEmpty(),
            displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
            isAdmin = prefs[Keys.IS_ADMIN] ?: false,
        )
    }

    val appPreferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        AppPreferences(
            selectedCategory = prefs[Keys.SELECTED_CATEGORY] ?: "عام",
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            useSystemCamera = prefs[Keys.USE_SYSTEM_CAMERA] ?: false,
            maximizeQuality = prefs[Keys.MAXIMIZE_QUALITY] ?: true,
            pixelAutoSyncEnabled = prefs[Keys.PIXEL_AUTO_SYNC_ENABLED] ?: false,
            lastSyncedCameraTimestampSec = prefs[Keys.LAST_SYNCED_CAMERA_TS] ?: 0L,
        )
    }

    suspend fun getSession(): UserSession = sessionFlow.first()

    suspend fun getAppPreferences(): AppPreferences = appPreferencesFlow.first()

    suspend fun saveSession(session: UserSession) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = normalizeBaseUrl(session.serverUrl)
            prefs[Keys.AUTH_TOKEN] = session.authToken
            prefs[Keys.USERNAME] = session.username
            prefs[Keys.DISPLAY_NAME] = session.displayName
            prefs[Keys.IS_ADMIN] = session.isAdmin
        }
    }

    suspend fun clearSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.AUTH_TOKEN)
            prefs.remove(Keys.USERNAME)
            prefs.remove(Keys.DISPLAY_NAME)
            prefs.remove(Keys.IS_ADMIN)
        }
    }

    suspend fun setSelectedCategory(category: String) {
        context.dataStore.edit { it[Keys.SELECTED_CATEGORY] = category }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setUseSystemCamera(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_SYSTEM_CAMERA] = enabled }
    }

    suspend fun setMaximizeQuality(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MAXIMIZE_QUALITY] = enabled }
    }

    suspend fun setPixelAutoSyncEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PIXEL_AUTO_SYNC_ENABLED] = enabled
            if (enabled && (prefs[Keys.LAST_SYNCED_CAMERA_TS] ?: 0L) == 0L) {
                prefs[Keys.LAST_SYNCED_CAMERA_TS] = System.currentTimeMillis() / 1000L
            }
        }
    }

    suspend fun setLastSyncedCameraTimestampSec(timestampSec: Long) {
        context.dataStore.edit { it[Keys.LAST_SYNCED_CAMERA_TS] = timestampSec }
    }

    companion object {
        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
            return "$withScheme/"
        }
    }
}
