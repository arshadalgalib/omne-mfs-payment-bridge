package com.omneverse.mfspaymentbridge.data.api

import com.google.gson.annotations.SerializedName

/**
 * Wire contract for /wp-json/omne-mfs/v1/ — MUST match the WordPress plugin.
 * Field names are snake_case on the wire; amounts are integer poisha.
 * No raw SMS body is ever sent — only parsed fields + fingerprint.
 */
data class PairRequest(
    @SerializedName("pairing_code") val pairingCode: String,
    @SerializedName("device_name") val deviceName: String,
    @SerializedName("device_model") val deviceModel: String,
    @SerializedName("app_version") val appVersion: String,
)

data class PairResponse(
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("device_secret") val deviceSecret: String,
    @SerializedName("paired_at") val pairedAt: String? = null,
)

data class HeartbeatRequest(
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("app_version") val appVersion: String,
    @SerializedName("pending_count") val pendingCount: Int = 0,
)

data class DeviceConfigResponse(
    @SerializedName("bkash_enabled") val bkashEnabled: Boolean = true,
    @SerializedName("nagad_enabled") val nagadEnabled: Boolean = true,
    @SerializedName("bkash_senders") val bkashSenders: List<String> = listOf("bKash"),
    @SerializedName("nagad_senders") val nagadSenders: List<String> = listOf("Nagad"),
    @SerializedName("matching_window_minutes") val matchingWindowMinutes: Int = 1440,
    @SerializedName("server_time") val serverTime: String? = null,
)

data class TransactionSubmission(
    @SerializedName("provider") val provider: String,           // "bkash" | "nagad"
    @SerializedName("txn_id") val txnId: String,
    @SerializedName("amount_poisha") val amountPoisha: Long,
    @SerializedName("reference") val reference: String?,
    @SerializedName("sender_number") val senderNumber: String?,
    @SerializedName("sender") val sender: String,
    @SerializedName("fee_poisha") val feePoisha: Long?,
    @SerializedName("balance_poisha") val balancePoisha: Long?,
    @SerializedName("transaction_timestamp") val transactionTimestamp: String, // ISO-8601 UTC
    @SerializedName("parser_version") val parserVersion: Int,
    @SerializedName("fingerprint") val fingerprint: String,
    @SerializedName("device_id") val deviceId: String,
)

data class TransactionResponse(
    @SerializedName("status") val status: String,               // received|matched|needs_review|duplicate|rejected
    @SerializedName("order_id") val orderId: Long? = null,
    @SerializedName("message") val message: String? = null,
)

data class ApiError(
    @SerializedName("code") val code: String?,
    @SerializedName("message") val message: String?,
)
