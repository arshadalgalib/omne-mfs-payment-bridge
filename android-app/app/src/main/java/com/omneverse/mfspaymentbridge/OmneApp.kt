package com.omneverse.mfspaymentbridge

import android.app.Application
import com.omneverse.mfspaymentbridge.data.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class OmneApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CoroutineScope(Dispatchers.IO).launch {
            container.loadSiteUrl()
            // Keep the periodic sync alive across updates / restarts.
            SyncWorker.enqueuePeriodic(this@OmneApp)
        }
    }
}
