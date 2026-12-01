package com.omneverse.mfspaymentbridge.data.parser

import java.time.ZoneId

/**
 * Dispatches an incoming SMS to the right provider parser, gated by the
 * configured sender allow-list.
 *
 * Sender allow-list (defaults — MUST be confirmed on the real device, as
 * sender IDs / short codes can vary by operator and over time; they are
 * editable in Settings and fetched from the server via GET /device/config):
 *   bKash -> "bKash", Nagad -> "Nagad"
 * Matching is case-insensitive and also accepts the numeric short codes
 * if the owner adds them in Settings. A message from an unlisted sender is
 * Unsupported and is never parsed or uploaded — this is the main defence
 * against spoofed / look-alike sender IDs reaching the server.
 *
 * The registry tries the provider parsers in order; a message that matches
 * neither verified template is Unsupported (kept locally for diagnostics
 * only, raw body never sent to the server).
 */
class SmsParserRegistry(
    private val bkashSenders: Set<String> = setOf("bKash"),
    private val nagadSenders: Set<String> = setOf("Nagad"),
    private val bkashParser: SmsParser = BkashSmsParser(),
    private val nagadParser: SmsParser = NagadSmsParser(),
) {
    fun parse(
        sender: String?,
        body: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): ParseResult {
        val from = sender?.trim().orEmpty()
        if (from.isEmpty() || body.isBlank()) {
            return ParseResult.Unsupported("Empty sender or body")
        }
        val lower = from.lowercase()
        val isBkash = bkashSenders.any { it.lowercase() == lower }
        val isNagad = nagadSenders.any { it.lowercase() == lower }
        if (!isBkash && !isNagad) {
            return ParseResult.Unsupported("Sender '$from' is not a configured bKash/Nagad sender")
        }
        // Try the matching provider first, then the other (a sender ID can be
        // misconfigured; the content template is the authoritative check).
        val ordered = if (isBkash) listOf(bkashParser, nagadParser)
                      else listOf(nagadParser, bkashParser)
        var firstUnsupported: ParseResult.Unsupported? = null
        for (parser in ordered) {
            when (val r = parser.parse(from, body, zone)) {
                is ParseResult.Parsed -> return r
                is ParseResult.Rejected -> return r
                is ParseResult.Unsupported -> if (firstUnsupported == null) firstUnsupported = r
            }
        }
        return firstUnsupported ?: ParseResult.Unsupported("No verified parser matched")
    }
}
