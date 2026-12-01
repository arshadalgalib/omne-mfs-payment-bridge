package com.omneverse.mfspaymentbridge.data.parser

import com.omneverse.mfspaymentbridge.util.Money
import java.time.ZoneId

/**
 * bKash incoming-credit parser — parser version 1.
 *
 * VERIFIED FIXTURE (user-supplied sample, 2026-12-01). This is the ONLY
 * bKash format this parser accepts; do not add formats without a new
 * verified sample:
 *
 *   "You have received Tk 400.00 from 01700000000. Fee Tk 0.00.
 *    Balance Tk 18,171.06. TrxID DHA3B6TKY3 at 10/08/2026 13:44"
 *
 * Expected: amount=40000 poisha, sender/payer=01700000000, fee=0,
 * balance=1817106 poisha, txnId=DHA3B6TKY3, timestamp 2026-08-10 13:44
 * (dd/MM/yyyy HH:mm).
 *
 * bKash "Send Money" has no customer-reference field, so [ParsedTransaction.reference]
 * is always null for bKash — matching must use the customer-submitted TrxID
 * plus the exact amount, never amount alone.
 */
class BkashSmsParser : SmsParser {
    override val provider = Provider.BKASH
    override val parserVersion = 1

    // Groups: 1=amount 2=payer 3=fee 4=balance 5=TrxID 6=date-time
    private val pattern = Regex(
        """You have received Tk\s+([\d,]+(?:\.\d{1,2})?)\s+from\s+(\d{11})\.?\s*""" +
        """Fee Tk\s+([\d,]+(?:\.\d{1,2})?)\.?\s*""" +
        """Balance Tk\s+([\d,]+(?:\.\d{1,2})?)\.?\s*""" +
        """TrxID\s+([A-Z0-9]+)\s+at\s+(\d{2}/\d{2}/\d{4}\s+\d{2}:\d{2})"""
    )

    override fun parse(sender: String, body: String, zone: ZoneId): ParseResult {
        val lower = body.lowercase()
        ParserUtil.looksNonCredit(lower)?.let {
            return ParseResult.Rejected("bKash: non-credit marker '$it'")
        }
        // "You have received" is the defining marker of an incoming credit.
        if (!lower.contains("you have received")) {
            return ParseResult.Unsupported("bKash: no 'You have received' marker")
        }
        val m = pattern.find(body)
            ?: return ParseResult.Unsupported("bKash: format does not match verified v1 template")
        val amount = Money.parseTkToPoisha(m.groupValues[1])
            ?: return ParseResult.Unsupported("bKash: unparsable amount '${m.groupValues[1]}'")
        if (amount <= 0) return ParseResult.Rejected("bKash: amount must be > 0")
        val fee = Money.parseTkToPoisha(m.groupValues[3])
        val balance = Money.parseTkToPoisha(m.groupValues[4])
        val timestamp = ParserUtil.parseSmsDateTime(m.groupValues[6], zone)
            ?: return ParseResult.Unsupported("bKash: unparsable timestamp '${m.groupValues[6]}'")
        return ParseResult.Parsed(
            ParsedTransaction(
                provider = provider,
                sender = sender,
                payerNumber = m.groupValues[2],
                amountPoisha = amount,
                feePoisha = fee,
                balancePoisha = balance,
                txnId = m.groupValues[5].trim().uppercase(),
                reference = null, // bKash Send Money carries no reference field
                txnTimestampMillis = timestamp,
                parserVersion = parserVersion,
                fingerprint = ParserUtil.fingerprint(sender, body),
            )
        )
    }
}
