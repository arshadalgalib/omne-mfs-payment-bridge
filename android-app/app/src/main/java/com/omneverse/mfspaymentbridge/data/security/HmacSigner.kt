package com.omneverse.mfspaymentbridge.data.security

import com.omneverse.mfspaymentbridge.util.Fingerprint
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * HMAC-SHA256 request signing — pure Kotlin, unit-testable.
 *
 * Canonical string (MUST match the WordPress plugin verifier exactly):
 *   timestamp + "\n" + nonce + "\n" + METHOD + "\n" + path + "\n" + sha256Hex(body)
 * where timestamp is Unix seconds, nonce is a fresh UUID per request,
 * METHOD is uppercase, path is the request path including "/wp-json/…",
 * and body is the exact request body bytes ("" for GET).
 *
 * Signature = lowercase hex HMAC-SHA256(canonical string, device secret).
 * Sent as header X-Omne-Signature, with X-Omne-Device-Id,
 * X-Omne-Timestamp and X-Omne-Nonce.
 *
 * HMAC proves the request came from a paired device and was not altered in
 * transit. It does NOT prove the original SMS came from bKash/Nagad —
 * SMS sender/content can be spoofed, which is why the server must still
 * apply its strict matching rules and keep auto-completion off by default.
 */
object HmacSigner {
    fun canonicalString(timestampSeconds: Long, nonce: String, method: String, path: String, body: String): String =
        listOf(timestampSeconds.toString(), nonce, method.uppercase(), path, Fingerprint.sha256Hex(body))
            .joinToString("\n")

    fun sign(secret: String, canonical: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
