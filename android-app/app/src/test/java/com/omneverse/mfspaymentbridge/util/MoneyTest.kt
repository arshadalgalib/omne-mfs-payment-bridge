package com.omneverse.mfspaymentbridge.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Integer-poisha money parsing — no floating point anywhere. */
class MoneyTest {
    @Test fun `parses plain amounts`() {
        assertEquals(40_000L, Money.parseTkToPoisha("400.00"))
        assertEquals(51_000L, Money.parseTkToPoisha("510.00"))
        assertEquals(0L, Money.parseTkToPoisha("0.00"))
    }

    @Test fun `parses thousands separators`() {
        assertEquals(1_817_106L, Money.parseTkToPoisha("18,171.06"))
        assertEquals(100_000L, Money.parseTkToPoisha("1,000.00"))
    }

    @Test fun `single decimal digit is tenths`() {
        assertEquals(40_050L, Money.parseTkToPoisha("400.5"))
    }

    @Test fun `invalid amounts return null`() {
        assertNull(Money.parseTkToPoisha(null))
        assertNull(Money.parseTkToPoisha(""))
        assertNull(Money.parseTkToPoisha("five hundred"))
        assertNull(Money.parseTkToPoisha("-400.00"))
        assertNull(Money.parseTkToPoisha("400.000"))
        assertNull(Money.parseTkToPoisha("400..00"))
    }

    @Test fun `format is display only`() {
        assertEquals("Tk 400.00", Money.formatPoisha(40_000L))
        assertEquals("Tk 18,171.06", Money.formatPoisha(1_817_106L))
    }
}
