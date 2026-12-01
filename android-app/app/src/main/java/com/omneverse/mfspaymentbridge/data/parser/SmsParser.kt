package com.omneverse.mfspaymentbridge.data.parser

import com.omneverse.mfspaymentbridge.util.Fingerprint
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Common contract for provider SMS parsers.
 *
 * Design rules (from the project spec):
 *  - Parsers are pure Kotlin — no Android APIs — so they are unit-testable
 *    on the JVM against verified fixtures.
 *  - A parser only recognises ONE verified incoming-credit format per
 *    provider. Anything else is [ParseResult.Unsupported], never guessed.
 *  - Outgoing / debit / cash-out / recharge / OTP / promotional messages
 *    are [ParseResult.Rejected] with a reason, never parsed as a payment.
 *  - Money is integer poisha; timestamps are epoch millis.
 *  - The raw SMS body is NOT included in the result (only its fingerprint),
 *    so callers cannot accidentally upload it.
 */
enum class Provider { BKASH, NAGAD }

data class ParsedTransaction(
    val provider: Provider,
    /** Alphanumeric sender ID / short code as received, e.g. "bKash". */
    val sender: String,
    /** Payer's mobile number as shown in the SMS, when present. */
    val payerNumber: String?,
    val amountPoisha: Long,
    val feePoisha: Long?,
    val balancePoisha: Long?,
    val txnId: String,
    /** Customer order reference, when the provider SMS carries one (Nagad Ref). */
    val reference: String?,
    /** Epoch millis of the transaction timestamp printed in the SMS. */
    val txnTimestampMillis: Long,
    /** Parser version that produced this result — bump on format changes. */
    val parserVersion: Int,
    /** SHA-256 fingerprint of sender + normalised body (for de-duplication). */
    val fingerprint: String,
)

sealed interface ParseResult {
    data class Parsed(val transaction: ParsedTransaction) : ParseResult
    /** Message is not a supported incoming-credit SMS (unknown format). */
    data class Unsupported(val reason: String) : ParseResult
    /** Message is recognisably NOT a payment (outgoing, OTP, promo, …). */
    data class Rejected(val reason: String) : ParseResult
}

interface SmsParser {
    val provider: Provider
    val parserVersion: Int
    /** Parse one SMS body. [sender] is the originating address as received. */
    fun parse(sender: String, body: String, zone: ZoneId = ZoneId.systemDefault()): ParseResult
}

/** Shared helpers for the concrete parsers. */
internal object ParserUtil {
    /** Parse "dd/MM/yyyy HH:mm" as printed in both providers' SMS. */
    fun parseSmsDateTime(raw: String, zone: ZoneId): Long? = try {
        val parts = raw.trim().split(Regex("\\s+"))
        val date = parts[0].split("/")
        val time = parts[1].split(":")
        val dt = LocalDateTime.of(
            date[2].toInt(), date[1].toInt(), date[0].toInt(),
            time[0].toInt(), time[1].toInt()
        )
        dt.atZone(zone).toInstant().toEpochMilli()
    } catch (e: Exception) {
        null
    }

    fun fingerprint(sender: String, body: String) = Fingerprint.ofSms(sender, body)

    /** Keywords that prove a message is NOT an incoming credit, in either provider. */
    val NON_CREDIT_MARKERS = listOf(
        "you have sent", "money sent", "send money", "cash out", "cash-out",
        "payment to", "you have paid", "recharge", "otp", "verification code",
        "one-time", "promo", "offer", "congratulations you have won",
        "dial ", "balance low"
    )

    fun looksNonCredit(bodyLower: String): String? =
        NON_CREDIT_MARKERS.firstOrNull { bodyLower.contains(it) }
}
