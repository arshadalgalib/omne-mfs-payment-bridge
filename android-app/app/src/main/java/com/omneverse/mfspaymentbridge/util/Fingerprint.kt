package com.omneverse.mfspaymentbridge.util

import java.security.MessageDigest

/**
 * Stable SHA-256 fingerprint of a message, used for de-duplication.
 * The fingerprint is computed over the sender + normalised body (whitespace
 * collapsed, trimmed). It is safe to send to the server and to store; the
 * raw SMS body is never sent or stored by default.
 */
object Fingerprint {
    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun ofSms(sender: String, body: String): String {
        val normalised = body.trim().replace(Regex("\\s+"), " ")
        return sha256Hex("$sender\n$normalised")
    }
}
