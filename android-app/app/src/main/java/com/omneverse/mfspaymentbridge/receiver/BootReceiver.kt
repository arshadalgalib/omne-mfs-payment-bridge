package com.omneverse.mfspaymentbridge.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.omneverse.mfspaymentbridge.data.sync.SyncWorker

/** After reboot / app update, re-enqueue periodic sync so queued rows drain. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            SyncWorker.enqueuePeriodic(context)
            SyncWorker.enqueueImmediate(context)
        }
    }
}
