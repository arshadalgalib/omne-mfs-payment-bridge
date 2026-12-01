package com.omneverse.mfspaymentbridge.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.omneverse.mfspaymentbridge.OmneApp
import com.omneverse.mfspaymentbridge.data.db.DiagnosticEntity
import com.omneverse.mfspaymentbridge.data.db.SyncStatus
import com.omneverse.mfspaymentbridge.data.db.TransactionEntity
import com.omneverse.mfspaymentbridge.data.parser.ParseResult
import com.omneverse.mfspaymentbridge.data.parser.Provider
import com.omneverse.mfspaymentbridge.data.sync.SyncWorker
import com.omneverse.mfspaymentbridge.util.Fingerprint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Incoming-SMS listener (RECEIVE_SMS only).
 *
 * Flow per SMS:
 *  1. Reassemble multipart messages — Telephony.Sms.Intents returns the
 *     parts in order; their bodies are concatenated.
 *  2. Gate by configured sender + provider toggle; ignore everything else.
 *  3. Parse with the verified provider parser. Parsed -> Room (unique
 *     provider+txnId, so a re-delivered SMS is a no-op) -> enqueue sync.
 *     Unsupported -> local diagnostics row only (fingerprint + reason).
 *     Rejected (outgoing/OTP/promo/…) -> ignored, no row, no upload.
 *  4. The raw SMS body is never logged, never stored, never uploaded.
 *
 * Background / process-death notes (honest limits, see README):
 *  - This receiver is manifest-registered, so the system starts the app
 *    process to deliver SMS_RECEIVED even if the app was killed.
 *  - Delivery can still be delayed by Doze / battery optimisation and by
 *    OEM background restrictions; the user should exempt the app from
 *    battery optimisation on their own phone. WorkManager then drains
 *    the durable Room queue when connectivity returns.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { handle(context, intent) } catch (e: Exception) {
                Log.e(TAG, "SMS handling failed", e)
            } finally { pending.finish() }
        }
    }

    private suspend fun handle(context: Context, intent: Intent) {
        val app = context.applicationContext as OmneApp
        val container = app.container
        val settings = container.settingsStore.settings.first()
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isEmpty()) return
        // Multipart: parts arrive in order; the originating address is the same.
        val sender = messages.first().originatingAddress ?: return
        val body = messages.joinToString("") { it.messageBody ?: "" }
        if (body.isBlank()) return

        val registry = container.parserRegistry(settings.bkashSenders, settings.nagadSenders)
        when (val result = registry.parse(sender, body)) {
            is ParseResult.Parsed -> {
                val tx = result.transaction
                val enabled = when (tx.provider) {
                    Provider.BKASH -> settings.bkashEnabled
                    Provider.NAGAD -> settings.nagadEnabled
                }
                if (!enabled) return
                val dao = container.db.transactionDao()
                if (dao.byFingerprint(tx.fingerprint) != null) return // duplicate SMS
                val rowId = dao.insert(
                    TransactionEntity(
                        provider = tx.provider.name.lowercase(),
                        txnId = tx.txnId,
                        amountPoisha = tx.amountPoisha,
                        reference = tx.reference,
                        payerNumber = tx.payerNumber,
                        sender = tx.sender,
                        feePoisha = tx.feePoisha,
                        balancePoisha = tx.balancePoisha,
                        txnTimestampMillis = tx.txnTimestampMillis,
                        receivedMillis = System.currentTimeMillis(),
                        syncStatus = SyncStatus.PENDING,
                        parserVersion = tx.parserVersion,
                        fingerprint = tx.fingerprint,
                    )
                )
                if (rowId != -1L && settings.autoSync) SyncWorker.enqueueImmediate(context)
            }
            is ParseResult.Unsupported -> {
                // Diagnostics only, locally. No raw body stored or sent.
                container.db.diagnosticDao().insert(
                    DiagnosticEntity(
                        sender = sender,
                        reason = result.reason,
                        fingerprint = Fingerprint.ofSms(sender, body),
                        receivedMillis = System.currentTimeMillis(),
                    )
                )
            }
            is ParseResult.Rejected -> {
                // Outgoing / OTP / promo / etc. — silently ignore.
            }
        }
    }

    companion object { private const val TAG = "SmsReceiver" }
}
