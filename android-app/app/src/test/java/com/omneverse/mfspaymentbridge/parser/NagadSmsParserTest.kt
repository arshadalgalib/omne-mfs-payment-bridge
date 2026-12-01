package com.omneverse.mfspaymentbridge.parser

import com.omneverse.mfspaymentbridge.data.parser.NagadSmsParser
import com.omneverse.mfspaymentbridge.data.parser.ParseResult
import com.omneverse.mfspaymentbridge.data.parser.Provider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Nagad parser tests against the VERIFIED fixture supplied by the user
 * (2026-12-01). No other Nagad format is asserted here.
 */
class NagadSmsParserTest {
    private val parser = NagadSmsParser()
    private val zone = ZoneId.of("Asia/Dhaka")

    // Exact user-supplied fixture.
    private val fixture = "Money Received.\n" +
        "Amount: Tk 510.00\n" +
        "Sender: 01600000000\n" +
        "Ref: Demo\n" +
        "TxnID: 743QEM4B\n" +
        "Balance: Tk 510.47\n" +
        "30/06/2025 21:34"

    @Test fun `verified fixture parses exactly`() {
        val result = parser.parse("Nagad", fixture, zone)
        assertTrue(result is ParseResult.Parsed)
        val tx = (result as ParseResult.Parsed).transaction
        assertEquals(Provider.NAGAD, tx.provider)
        assertEquals(51_000L, tx.amountPoisha)
        assertEquals("01600000000", tx.payerNumber)
        assertEquals("Demo", tx.reference)
        assertEquals("743QEM4B", tx.txnId)
        assertEquals(51_047L, tx.balancePoisha)
        assertEquals(null, tx.feePoisha) // Nagad fixture carries no fee field
        assertEquals(1, tx.parserVersion)
        val expected = LocalDateTime.of(2025, 6, 30, 21, 34)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, tx.txnTimestampMillis)
        assertEquals(64, tx.fingerprint.length)
    }

    @Test fun `outgoing money sent is rejected`() {
        val sms = "Money Sent.\nAmount: Tk 510.00\nReceiver: 01600000000\nTxnID: 743QEM4B\n30/06/2025 21:34"
        assertTrue(parser.parse("Nagad", sms, zone) is ParseResult.Rejected)
    }

    @Test fun `otp is rejected`() {
        val sms = "Your Nagad OTP is 123456. Never share it."
        assertTrue(parser.parse("Nagad", sms, zone) is ParseResult.Rejected)
    }

    @Test fun `unknown format is unsupported`() {
        val sms = "Money Received. Thanks for using Nagad!"
        assertTrue(parser.parse("Nagad", sms, zone) is ParseResult.Unsupported)
    }

    @Test fun `wrong amount format is unsupported`() {
        val sms = fixture.replace("Tk 510.00", "Tk five hundred")
        assertTrue(parser.parse("Nagad", sms, zone) is ParseResult.Unsupported)
    }
}
