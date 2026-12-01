package com.omneverse.mfspaymentbridge.parser

import com.omneverse.mfspaymentbridge.data.parser.ParseResult
import com.omneverse.mfspaymentbridge.data.parser.Provider
import com.omneverse.mfspaymentbridge.data.parser.SmsParserRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Registry: sender allow-list gating + dispatch to the right parser. */
class SmsParserRegistryTest {
    private val registry = SmsParserRegistry()
    private val zone = ZoneId.of("Asia/Dhaka")

    private val bkash =
        "You have received Tk 400.00 from 01700000000. Fee Tk 0.00. " +
        "Balance Tk 18,171.06. TrxID DHA3B6TKY3 at 10/08/2026 13:44"
    private val nagad = "Money Received.\nAmount: Tk 510.00\nSender: 01600000000\n" +
        "Ref: Demo\nTxnID: 743QEM4B\nBalance: Tk 510.47\n30/06/2025 21:34"

    @Test fun `bkash sender routes to bkash parser`() {
        val r = registry.parse("bKash", bkash, zone) as ParseResult.Parsed
        assertEquals(Provider.BKASH, r.transaction.provider)
    }

    @Test fun `nagad sender routes to nagad parser`() {
        val r = registry.parse("Nagad", nagad, zone) as ParseResult.Parsed
        assertEquals(Provider.NAGAD, r.transaction.provider)
    }

    @Test fun `unknown sender is unsupported and never parsed`() {
        val r = registry.parse("UnknownSender", bkash, zone)
        assertTrue(r is ParseResult.Unsupported)
    }

    @Test fun `promo from a known sender is rejected`() {
        val r = registry.parse("bKash", "bKash promo offer! Recharge and win.", zone)
        assertTrue(r is ParseResult.Rejected || r is ParseResult.Unsupported)
    }
}
