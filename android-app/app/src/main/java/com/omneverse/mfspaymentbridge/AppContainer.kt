package com.omneverse.mfspaymentbridge

import android.content.Context
import com.omneverse.mfspaymentbridge.data.SettingsStore
import com.omneverse.mfspaymentbridge.data.db.AppDatabase
import com.omneverse.mfspaymentbridge.data.parser.SmsParserRegistry
import com.omneverse.mfspaymentbridge.data.security.CredentialStore
import com.omneverse.mfspaymentbridge.data.sync.SyncRepository
import kotlinx.coroutines.flow.first

/** Manual dependency container (no DI framework — keeps the build small). */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val db: AppDatabase = AppDatabase.get(appContext)
    val settingsStore = SettingsStore(appContext)
    val credentialStore = CredentialStore(appContext)

    /** Kept in sync with SettingsStore.siteUrl by OmneApp / MainViewModel. */
    @Volatile var siteUrl: String = ""

    val syncRepository = SyncRepository(db.transactionDao(), credentialStore) { siteUrl }

    suspend fun loadSiteUrl() {
        siteUrl = settingsStore.settings.first().siteUrl
    }

    fun parserRegistry(bkashSenders: String, nagadSenders: String): SmsParserRegistry =
        SmsParserRegistry(
            bkashSenders = bkashSenders.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            nagadSenders = nagadSenders.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
        )
}
