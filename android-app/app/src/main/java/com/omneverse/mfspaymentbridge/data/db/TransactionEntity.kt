package com.omneverse.mfspaymentbridge.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

enum class SyncStatus { PENDING, SYNCED, FAILED }
enum class MatchingStatus { UNKNOWN, MATCHED, UNMATCHED, NEEDS_REVIEW, DUPLICATE }

/**
 * One parsed incoming payment transaction, stored locally first.
 *
 * The UNIQUE index on (provider, txnId) is the local duplicate guard:
 * a re-delivered SMS with the same TrxID is ignored on insert.
 * Raw SMS bodies are NOT stored — only the fingerprint and the parsed
 * fields that the server needs. Unsupported messages are logged separately
 * in [DiagnosticEntity] (fingerprint + reason only).
 */
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["provider", "txnId"], unique = true),
        Index(value = ["txnTimestampMillis"]),
        Index(value = ["syncStatus"]),
    ],
)
data class TransactionEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val provider: String,          // "bkash" | "nagad"
    val txnId: String,             // normalised, uppercase
    val amountPoisha: Long,        // integer poisha, never float
    val reference: String?,
    val payerNumber: String?,
    val sender: String,
    val feePoisha: Long?,
    val balancePoisha: Long?,
    val txnTimestampMillis: Long,  // timestamp printed in the SMS
    val receivedMillis: Long,      // when this phone received the SMS
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val matchingStatus: MatchingStatus = MatchingStatus.UNKNOWN,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val parserVersion: Int = 1,
    val fingerprint: String,
)

/** Local-only diagnostics for unsupported / rejected SMS (never uploaded). */
@Entity(tableName = "diagnostics")
data class DiagnosticEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val reason: String,
    val fingerprint: String,
    val receivedMillis: Long,
)

@Dao
interface TransactionDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tx: TransactionEntity): Long  // -1 = duplicate, ignored

    @Update
    suspend fun update(tx: TransactionEntity)

    @Query("SELECT * FROM transactions ORDER BY txnTimestampMillis DESC")
    fun all(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE syncStatus IN ('PENDING','FAILED') ORDER BY txnTimestampMillis ASC")
    suspend fun pendingSync(): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE txnTimestampMillis >= :fromMillis")
    fun countSince(fromMillis: Long): Flow<Int>

    @Query("SELECT COALESCE(SUM(amountPoisha),0) FROM transactions WHERE txnTimestampMillis >= :fromMillis")
    fun sumSince(fromMillis: Long): Flow<Long>

    @Query("SELECT COUNT(*) FROM transactions WHERE syncStatus = 'PENDING'")
    fun pendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM transactions WHERE syncStatus = 'FAILED'")
    fun failedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM transactions WHERE matchingStatus = 'MATCHED'")
    fun matchedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM transactions WHERE matchingStatus IN ('UNMATCHED','NEEDS_REVIEW')")
    fun unmatchedCount(): Flow<Int>

    @Query("SELECT * FROM transactions WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun byFingerprint(fingerprint: String): TransactionEntity?

    @Query("DELETE FROM transactions WHERE txnTimestampMillis < :beforeMillis")
    suspend fun deleteOlderThan(beforeMillis: Long): Int
}

@Dao
interface DiagnosticDao {
    @Insert
    suspend fun insert(d: DiagnosticEntity)

    @Query("SELECT * FROM diagnostics ORDER BY receivedMillis DESC LIMIT 100")
    fun recent(): Flow<List<DiagnosticEntity>>

    @Query("DELETE FROM diagnostics WHERE receivedMillis < :beforeMillis")
    suspend fun deleteOlderThan(beforeMillis: Long): Int
}
