package com.omneverse.mfspaymentbridge.data.sync

import com.omneverse.mfspaymentbridge.data.api.ApiClient
import com.omneverse.mfspaymentbridge.data.api.TransactionSubmission
import com.omneverse.mfspaymentbridge.data.db.MatchingStatus
import com.omneverse.mfspaymentbridge.data.db.SyncStatus
import com.omneverse.mfspaymentbridge.data.db.TransactionDao
import com.omneverse.mfspaymentbridge.data.db.TransactionEntity
import com.omneverse.mfspaymentbridge.data.security.CredentialStore
import retrofit2.HttpException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

sealed interface SyncOutcome { object Ok : SyncOutcome; data class Failed(val error: String, val permanent: Boolean = false) : SyncOutcome }

/**
 * Submits pending local transactions to WordPress, idempotently.
 * Idempotency comes from the server's unique (provider, txn_id) constraint
 * plus the client fingerprint: a 409 Duplicate is treated as success
 * (already recorded server-side) and the row is marked SYNCED/DUPLICATE,
 * never retried. 401/403 (revoked / bad credential) is permanent — the
 * row is marked FAILED and sync stops until the device is re-paired.
 * 5xx / network errors are transient and retried with backoff by WorkManager.
 */
class SyncRepository(
    private val dao: TransactionDao,
    private val credentials: CredentialStore,
    private val siteUrlProvider: () -> String,
) {
    suspend fun syncPending(): SyncOutcome {
        val siteUrl = siteUrlProvider()
        val deviceId = credentials.deviceId
        if (siteUrl.isBlank() || deviceId.isNullOrBlank() || credentials.deviceSecret.isNullOrBlank()) {
            return SyncOutcome.Failed("Not paired — enter the site URL and pairing code in Settings.", permanent = true)
        }
        val api = ApiClient.create(siteUrl, { credentials.deviceId }, { credentials.deviceSecret })
        val pending = dao.pendingSync()
        var lastError: String? = null
        for (tx in pending) {
            if (tx.retryCount >= 5) {
                dao.update(tx.copy(syncStatus = SyncStatus.FAILED, lastError = "Retry limit reached"))
                continue
            }
            try {
                val resp = api.submitTransaction(tx.toSubmission(deviceId))
                val matching = when (resp.status.lowercase()) {
                    "matched" -> MatchingStatus.MATCHED
                    "duplicate" -> MatchingStatus.DUPLICATE
                    "needs_review", "unmatched" -> MatchingStatus.NEEDS_REVIEW
                    else -> MatchingStatus.UNKNOWN
                }
                dao.update(tx.copy(syncStatus = SyncStatus.SYNCED, matchingStatus = matching, lastError = null))
            } catch (e: HttpException) {
                when (e.code()) {
                    409 -> dao.update(tx.copy(syncStatus = SyncStatus.SYNCED, matchingStatus = MatchingStatus.DUPLICATE, lastError = "Duplicate on server"))
                    400, 422 -> dao.update(tx.copy(syncStatus = SyncStatus.FAILED, lastError = "Rejected by server (${e.code()}): ${e.message()}"))
                    401, 403 -> {
                        dao.update(tx.copy(syncStatus = SyncStatus.FAILED, lastError = "Unauthorised (${e.code()}) — device may be revoked. Re-pair in Settings."))
                        return SyncOutcome.Failed("Unauthorised (${e.code()}) — re-pair the device.", permanent = true)
                    }
                    else -> {
                        lastError = "Server error ${e.code()}"
                        dao.update(tx.copy(retryCount = tx.retryCount + 1, lastError = lastError))
                    }
                }
            } catch (e: Exception) {
                lastError = e.message ?: "Network error"
                dao.update(tx.copy(retryCount = tx.retryCount + 1, lastError = lastError))
            }
        }
        return if (lastError == null) SyncOutcome.Ok else SyncOutcome.Failed(lastError)
    }

    private fun TransactionEntity.toSubmission(deviceId: String) = TransactionSubmission(
        provider = provider,
        txnId = txnId,
        amountPoisha = amountPoisha,
        reference = reference,
        senderNumber = payerNumber,
        sender = sender,
        feePoisha = feePoisha,
        balancePoisha = balancePoisha,
        transactionTimestamp = DateTimeFormatter.ISO_INSTANT.format(
            Instant.ofEpochMilli(txnTimestampMillis).atOffset(ZoneOffset.UTC)
        ),
        parserVersion = parserVersion,
        fingerprint = fingerprint,
        deviceId = deviceId,
    )
}
