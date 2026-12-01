package com.omneverse.mfspaymentbridge.ui.viewmodel

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omneverse.mfspaymentbridge.BuildConfig
import com.omneverse.mfspaymentbridge.OmneApp
import com.omneverse.mfspaymentbridge.data.AppSettings
import com.omneverse.mfspaymentbridge.data.api.ApiClient
import com.omneverse.mfspaymentbridge.data.api.HeartbeatRequest
import com.omneverse.mfspaymentbridge.data.api.PairRequest
import com.omneverse.mfspaymentbridge.data.db.TransactionEntity
import com.omneverse.mfspaymentbridge.data.sync.SyncWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class DashboardState(
    val isPaired: Boolean = false,
    val siteUrl: String = "",
    val bkashEnabled: Boolean = true,
    val nagadEnabled: Boolean = true,
    val todayCount: Int = 0,
    val todayAmountPoisha: Long = 0L,
    val matchedCount: Int = 0,
    val unmatchedCount: Int = 0,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val lastSyncMillis: Long = 0L,
    val lastHeartbeatMillis: Long = 0L,
)

/** One-shot UI messages (pairing result, errors). Cleared after display. */
data class UiMessage(val text: String, val isError: Boolean = false)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OmneApp).container
    private val dao = container.db.transactionDao()

    val settings: StateFlow<AppSettings> = container.settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val pairedState = MutableStateFlow(container.credentialStore.isPaired)
    val paired: StateFlow<Boolean> = pairedState

    private val startOfToday = LocalDate.now().atStartOfDay(ZoneId.systemDefault())
        .toInstant().toEpochMilli()

    val dashboard: StateFlow<DashboardState> = combine(
        settings, dao.countSince(startOfToday), dao.sumSince(startOfToday),
        dao.matchedCount(), dao.unmatchedCount(), dao.pendingCount(), dao.failedCount(),
        pairedState,
    ) { s, todayCount, todaySum, matched, unmatched, pending, failed, pairedNow ->
        DashboardState(
            isPaired = pairedNow,
            siteUrl = s.siteUrl,
            bkashEnabled = s.bkashEnabled,
            nagadEnabled = s.nagadEnabled,
            todayCount = todayCount,
            todayAmountPoisha = todaySum,
            matchedCount = matched,
            unmatchedCount = unmatched,
            pendingCount = pending,
            failedCount = failed,
            lastSyncMillis = s.lastSyncMillis,
            lastHeartbeatMillis = s.lastHeartbeatMillis,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    val transactions: StateFlow<List<TransactionEntity>> = dao.all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val diagnostics = container.db.diagnosticDao().recent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message
    fun clearMessage() { _message.value = null }

    private fun normaliseSiteUrl(raw: String): String? {
        val url = raw.trim().trimEnd('/')
        if (url.isBlank()) return null
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        return url
    }

    /** Pair with WordPress: POST /device/pair with the one-time code from WP admin. */
    fun pair(siteUrlRaw: String, pairingCode: String) {
        val siteUrl = normaliseSiteUrl(siteUrlRaw)
        if (siteUrl == null) { _message.value = UiMessage("Enter a valid site URL starting with https://", true); return }
        if (siteUrl.startsWith("http://")) {
            _message.value = UiMessage("Warning: plain http — use https:// in production.", true)
        }
        if (pairingCode.isBlank()) { _message.value = UiMessage("Enter the pairing code from WordPress admin.", true); return }
        viewModelScope.launch {
            try {
                val api = ApiClient.create(siteUrl, { null }, { null })
                val resp = api.pair(
                    PairRequest(
                        pairingCode = pairingCode.trim(),
                        deviceName = settings.value.deviceName,
                        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                        appVersion = BuildConfig.VERSION_NAME,
                    )
                )
                container.credentialStore.deviceId = resp.deviceId
                container.credentialStore.deviceSecret = resp.deviceSecret
                container.siteUrl = siteUrl
                container.settingsStore.update({ it.copy(siteUrl = siteUrl) }, settings.value)
                pairedState.value = true
                // Pull server config (enabled providers, sender IDs).
                applyConfig(siteUrl)
                SyncWorker.enqueuePeriodic(getApplication())
                _message.value = UiMessage("Paired successfully. Device ID: ${resp.deviceId}")
            } catch (e: Exception) {
                _message.value = UiMessage("Pairing failed: ${e.message ?: "network error"}", true)
            }
        }
    }

    /** GET config / heartbeat — verifies the pairing is still valid. */
    fun testConnection() {
        viewModelScope.launch {
            val siteUrl = settings.value.siteUrl
            if (siteUrl.isBlank() || !pairedState.value) {
                _message.value = UiMessage("Not paired yet.", true); return@launch
            }
            try {
                val api = ApiClient.create(siteUrl, { container.credentialStore.deviceId }, { container.credentialStore.deviceSecret })
                val cfg = api.heartbeat(
                    HeartbeatRequest(
                        deviceId = container.credentialStore.deviceId!!,
                        appVersion = BuildConfig.VERSION_NAME,
                        pendingCount = dashboard.value.pendingCount,
                    )
                )
                container.settingsStore.setLastHeartbeat(System.currentTimeMillis())
                applyConfigValues(cfg.bkashEnabled, cfg.nagadEnabled, cfg.bkashSenders, cfg.nagadSenders)
                _message.value = UiMessage("Connected — server responded to heartbeat.")
            } catch (e: Exception) {
                _message.value = UiMessage("Connection failed: ${e.message ?: "network error"}", true)
            }
        }
    }

    private suspend fun applyConfig(siteUrl: String) {
        try {
            val api = ApiClient.create(siteUrl, { container.credentialStore.deviceId }, { container.credentialStore.deviceSecret })
            val cfg = api.config()
            applyConfigValues(cfg.bkashEnabled, cfg.nagadEnabled, cfg.bkashSenders, cfg.nagadSenders)
        } catch (_: Exception) { /* config fetch is best-effort; pairing already succeeded */ }
    }

    private suspend fun applyConfigValues(bkash: Boolean, nagad: Boolean, bkashSenders: List<String>, nagadSenders: List<String>) {
        val cur = settings.value
        container.settingsStore.update({
            it.copy(
                bkashEnabled = bkash, nagadEnabled = nagad,
                bkashSenders = bkashSenders.joinToString(","),
                nagadSenders = nagadSenders.joinToString(","),
            )
        }, cur)
    }

    fun saveSettings(update: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val next = update(settings.value)
            container.siteUrl = next.siteUrl
            container.settingsStore.update({ next }, settings.value)
        }
    }

    fun syncNow() {
        if (!pairedState.value) { _message.value = UiMessage("Pair the device first.", true); return }
        SyncWorker.enqueueImmediate(getApplication())
        _message.value = UiMessage("Sync requested — pending transactions will upload when online.")
    }

    /** Revoke on the server (best effort), then wipe the local credential. */
    fun revokeAndUnlink() {
        viewModelScope.launch {
            try {
                val siteUrl = settings.value.siteUrl
                val deviceId = container.credentialStore.deviceId
                if (siteUrl.isNotBlank() && deviceId != null) {
                    val api = ApiClient.create(siteUrl, { deviceId }, { container.credentialStore.deviceSecret })
                    api.revoke(mapOf("device_id" to deviceId))
                }
            } catch (_: Exception) { /* local wipe happens regardless */ }
            container.credentialStore.clear()
            pairedState.value = false
            _message.value = UiMessage("Device unlinked. Pair again to resume sync.")
        }
    }

    /** Retry a failed sync from the dashboard (re-enqueues WorkManager). */
    fun retrySync() = syncNow()
}
