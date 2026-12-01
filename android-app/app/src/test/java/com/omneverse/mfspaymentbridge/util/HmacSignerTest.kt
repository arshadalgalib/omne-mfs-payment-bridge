package com.omneverse.mfspaymentbridge.util

import com.omneverse.mfspaymentbridge.data.security.HmacSigner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HmacSignerTest {
    @Test fun `signing is deterministic for same input`() {
        val canonical = HmacSigner.canonicalString(1700000000L, "nonce-1", "POST", "/wp-json/omne-mfs/v1/transactions", "{}")
        assertEquals(HmacSigner.sign("secret", canonical), HmacSigner.sign("secret", canonical))
    }

    @Test fun `different body changes signature`() {
        val a = HmacSigner.sign("secret", HmacSigner.canonicalString(1L, "n", "POST", "/p", "{}"))
        val b = HmacSigner.sign("secret", HmacSigner.canonicalString(1L, "n", "POST", "/p", "{\"x\":1}"))
        assertNotEquals(a, b)
    }

    @Test fun `different secret changes signature`() {
        val c = HmacSigner.canonicalString(1L, "n", "GET", "/p", "")
        assertNotEquals(HmacSigner.sign("secret-a", c), HmacSigner.sign("secret-b", c))
    }

    @Test fun `signature is lowercase hex sha256 length`() {
        val sig = HmacSigner.sign("secret", "test")
        assertEquals(64, sig.length)
        assertEquals(sig, sig.lowercase())
    }
}
