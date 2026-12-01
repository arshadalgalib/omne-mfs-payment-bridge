package com.omneverse.mfspaymentbridge.parser

import com.omneverse.mfspaymentbridge.data.parser.BkashSmsParser
import com.omneverse.mfspaymentbridge.data.parser.ParseResult
import com.omneverse.mfspaymentbridge.data.parser.Provider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * bKash parser tests against the VERIFIED fixture supplied by the user
 * (2026-12-01). No other bKash format is asserted here — adding one
 * requires a new verified sample and a parser-version bump.
 */
class BkashSmsParserTest {
    private val parser = BkashSmsParser()
    private val zone = ZoneId.of("Asia/Dhaka")

    // Exact user-supplied fixture.
    private val fixture =
        "You have received Tk 400.00 from 01700000000. Fee Tk 0.00. " +
        "Balance Tk 18,171.06. TrxID DHA3B6TKY3 at 10/08/2026 13:44"

    @Test fun `verified fixture parses exactly`() {
        val result = parser.parse("bKash", fixture, zone)
        assertTrue(result is ParseResult.Parsed)
        val tx = (result as ParseResult.Parsed).transaction
        assertEquals(Provider.BKASH, tx.provider)
        assertEquals(40_000L, tx.amountPoisha)
        assertEquals("01700000000", tx.payerNumber)
        assertEquals(0L, tx.feePoisha)
        assertEquals(1_817_106L, tx.balancePoisha)
        assertEquals("DHA3B6TKY3", tx.txnId)
        assertEquals(null, tx.reference) // bKash Send Money has no reference field
        assertEquals(1, tx.parserVersion)
        val expected = LocalDateTime.of(2026, 8, 10, 13, 44)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, tx.txnTimestampMillis)
        assertEquals(64, tx.fingerprint.length) // SHA-256 hex
    }

    @Test fun `outgoing send money is rejected not parsed`() {
        val sms = "You have sent Tk 500.00 to 01800000000. Fee Tk 5.00. " +
            "Balance Tk 1,000.00. TrxID ABC123XYZ9 at 10/08/2026 13:44"
        assertTrue(parser.parse("bKash", sms, zone) is ParseResult.Rejected)
    }

    @Test fun `cash out is rejected`() {
        val sms = "Cash Out Tk 1,000.00 from 01700000000. Fee Tk 18.50. " +
            "Balance Tk 500.00. TrxID ABC123XYZ9 at 10/08/2026 13:44"
        assertTrue(parser.parse("bKash", sms, zone) is ParseResult.Rejected)
    }

    @Test fun `otp is rejected`() {
        val sms = "Your bKash OTP is 123456. Do not share it with anyone."
        assertTrue(parser.parse("bKash", sms, zone) is ParseResult.Rejected)
    }

    @Test fun `unknown format is unsupported not parsed`() {
        val sms = "You have received Tk 400.00 from someone. Thanks!"
        assertTrue(parser.parse("bKash", sms, zone) is ParseResult.Unsupported)
    }

    @Test fun `zero amount is rejected`() {
        val sms = "You have received Tk 0.00 from 01700000000. Fee Tk 0.00. " +
            "Balance Tk 18,171.06. TrxID DHA3B6TKY3 at 10/08/2026 13:44"
        assertTrue(parser.parse("bKash", sms, zone) is ParseResult.Rejected)
    }

    @Test fun `same message gives same fingerprint`() {
        val a = parser.parse("bKash", fixture, zone) as ParseResult.Parsed
        val b = parser.parse("bKash", fixture, zone) as ParseResult.Parsed
        assertEquals(a.transaction.fingerprint, b.transaction.fingerprint)
    }
}
