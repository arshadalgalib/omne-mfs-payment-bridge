package com.omneverse.mfspaymentbridge.data.parser

import com.omneverse.mfspaymentbridge.util.Money
import java.time.ZoneId

/**
 * Nagad incoming-credit parser — parser version 1.
 *
 * VERIFIED FIXTURE (user-supplied sample, 2026-12-01). This is the ONLY
 * Nagad format this parser accepts; do not add formats without a new
 * verified sample:
 *
 *   "Money Received.
 *    Amount: Tk 510.00
 *    Sender: 01600000000
 *    Ref: Demo
 *    TxnID: 743QEM4B
 *    Balance: Tk 510.47
 *    30/06/2025 21:34"
 *
 * Expected: amount=51000 poisha, sender/payer=01600000000, ref=Demo,
 * txnId=743QEM4B, balance=51047 poisha, timestamp 2025-06-30 21:34
 * (dd/MM/yyyy HH:mm).
 */
class NagadSmsParser : SmsParser {
    override val provider = Provider.NAGAD
    override val parserVersion = 1

    // Groups: 1=amount 2=sender number 3=ref 4=TxnID 5=balance 6=date-time
    private val pattern = Regex(
        """Money Received\.\s*""" +
        """Amount:\s*Tk\s+([\d,]+(?:\.\d{1,2})?)\s*""" +
        """Sender:\s*(\d{11})\s*""" +
        """Ref:\s*([^\r\n]+?)\s*""" +
        """TxnID:\s*([A-Z0-9]+)\s*""" +
        """Balance:\s*Tk\s+([\d,]+(?:\.\d{1,2})?)\s*""" +
        """(\d{2}/\d{2}/\d{4}\s+\d{2}:\d{2})"""
    )

    override fun parse(sender: String, body: String, zone: ZoneId): ParseResult {
        val lower = body.lowercase()
        ParserUtil.looksNonCredit(lower)?.let {
            return ParseResult.Rejected("Nagad: non-credit marker '$it'")
        }
        if (!body.contains("Money Received.")) {
            return ParseResult.Unsupported("Nagad: no 'Money Received.' marker")
        }
        val m = pattern.find(body)
            ?: return ParseResult.Unsupported("Nagad: format does not match verified v1 template")
        val amount = Money.parseTkToPoisha(m.groupValues[1])
            ?: return ParseResult.Unsupported("Nagad: unparsable amount '${m.groupValues[1]}'")
        if (amount <= 0) return ParseResult.Rejected("Nagad: amount must be > 0")
        val balance = Money.parseTkToPoisha(m.groupValues[5])
        val timestamp = ParserUtil.parseSmsDateTime(m.groupValues[6], zone)
            ?: return ParseResult.Unsupported("Nagad: unparsable timestamp '${m.groupValues[6]}'")
        return ParseResult.Parsed(
            ParsedTransaction(
                provider = provider,
                sender = sender,
                payerNumber = m.groupValues[2],
                amountPoisha = amount,
                feePoisha = null, // Nagad fixture carries no fee field
                balancePoisha = balance,
                txnId = m.groupValues[4].trim().uppercase(),
                reference = m.groupValues[3].trim().takeIf { it.isNotEmpty() },
                txnTimestampMillis = timestamp,
                parserVersion = parserVersion,
                fingerprint = ParserUtil.fingerprint(sender, body),
            )
        )
    }
}
