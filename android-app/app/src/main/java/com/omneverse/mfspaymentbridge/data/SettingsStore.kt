package com.omneverse.mfspaymentbridge.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "omne_settings")

/** Non-secret app settings. Secrets live in [com.omneverse.mfspaymentbridge.data.security.CredentialStore]. */
data class AppSettings(
    val siteUrl: String = "",
    val bkashEnabled: Boolean = true,
    val nagadEnabled: Boolean = true,
    val bkashSenders: String = "bKash",
    val nagadSenders: String = "Nagad",
    val autoSync: Boolean = true,
    val lastSyncMillis: Long = 0L,
    val lastHeartbeatMillis: Long = 0L,
    val deviceName: String = android.os.Build.MODEL ?: "Android device",
)

class SettingsStore(private val context: Context) {
    private object K {
        val SITE_URL = stringPreferencesKey("site_url")
        val BKASH_ENABLED = booleanPreferencesKey("bkash_enabled")
        val NAGAD_ENABLED = booleanPreferencesKey("nagad_enabled")
        val BKASH_SENDERS = stringPreferencesKey("bkash_senders")
        val NAGAD_SENDERS = stringPreferencesKey("nagad_senders")
        val AUTO_SYNC = booleanPreferencesKey("auto_sync")
        val LAST_SYNC = longPreferencesKey("last_sync_millis")
        val LAST_HEARTBEAT = longPreferencesKey("last_heartbeat_millis")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { p ->
        AppSettings(
            siteUrl = p[K.SITE_URL] ?: "",
            bkashEnabled = p[K.BKASH_ENABLED] ?: true,
            nagadEnabled = p[K.NAGAD_ENABLED] ?: true,
            bkashSenders = p[K.BKASH_SENDERS] ?: "bKash",
            nagadSenders = p[K.NAGAD_SENDERS] ?: "Nagad",
            autoSync = p[K.AUTO_SYNC] ?: true,
            lastSyncMillis = p[K.LAST_SYNC] ?: 0L,
            lastHeartbeatMillis = p[K.LAST_HEARTBEAT] ?: 0L,
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings, current: AppSettings) {
        val next = transform(current)
        context.settingsDataStore.edit { p ->
            p[K.SITE_URL] = next.siteUrl
            p[K.BKASH_ENABLED] = next.bkashEnabled
            p[K.NAGAD_ENABLED] = next.nagadEnabled
            p[K.BKASH_SENDERS] = next.bkashSenders
            p[K.NAGAD_SENDERS] = next.nagadSenders
            p[K.AUTO_SYNC] = next.autoSync
            p[K.LAST_SYNC] = next.lastSyncMillis
            p[K.LAST_HEARTBEAT] = next.lastHeartbeatMillis
        }
    }

    suspend fun setLastSync(millis: Long) =
        context.settingsDataStore.edit { it[K.LAST_SYNC] = millis }

    suspend fun setLastHeartbeat(millis: Long) =
        context.settingsDataStore.edit { it[K.LAST_HEARTBEAT] = millis }
}
