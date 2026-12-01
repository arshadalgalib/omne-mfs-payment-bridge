<?php
/**
 * HMAC request signing, timestamp and canonical-string helpers.
 *
 * SECURITY MODEL (read this before changing anything):
 * - The Android device holds a secret issued ONCE at pairing.
 * - WordPress stores ONLY hash('sha256', secret) — never the secret itself.
 * - The HMAC signing key is that stored hash (hex string). The device
 *   derives the same key locally as hash('sha256', secret) and signs
 *   with it. The server verifies with the stored hash as the key.
 *   An attacker who dumps the database gets hashes, not secrets, and
 *   cannot recover the secret from the hash; they also cannot forge a
 *   signature without the signing key, and the stored hash IS the key,
 *   so a DB leak must still be treated as a compromise — revoke devices
 *   after any suspected DB breach. This is documented in README.md.
 * - HMAC proves the request came from a paired device and was not
 *   tampered with in transit. It does NOT prove the original SMS came
 *   from bKash/Nagad — SMS sender/content can be spoofed. Never claim
 *   otherwise.
 *
 * No WordPress dependencies; testable in plain PHP.
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) && PHP_SAPI !== 'cli' ) {
	exit;
}

class Omne_MFS_Security {

	/** Allowed clock skew for request timestamps, in seconds. */
	const TIMESTAMP_WINDOW = 300; // 5 minutes.

	/** Pairing code lifetime, in seconds. */
	const PAIRING_CODE_TTL = 600; // 10 minutes.

	/**
	 * Build the canonical string that is signed.
	 * Order is fixed: device_id, timestamp, nonce, raw body.
	 */
	public static function canonical_string( $device_id, $timestamp, $nonce, $raw_body ) {
		return (string) $device_id . "\n" . (string) $timestamp . "\n" . (string) $nonce . "\n" . (string) $raw_body;
	}

	/**
	 * Sign a request. $signing_key is hash('sha256', secret) (hex).
	 *
	 * @return string Hex HMAC-SHA256.
	 */
	public static function sign( $signing_key, $device_id, $timestamp, $nonce, $raw_body ) {
		return hash_hmac( 'sha256', self::canonical_string( $device_id, $timestamp, $nonce, $raw_body ), (string) $signing_key );
	}

	/** Constant-time signature verification. */
	public static function verify_signature( $signing_key, $device_id, $timestamp, $nonce, $raw_body, $signature ) {
		if ( ! is_string( $signature ) || '' === $signature ) {
			return false;
		}
		$expected = self::sign( $signing_key, $device_id, $timestamp, $nonce, $raw_body );
		return hash_equals( $expected, strtolower( trim( $signature ) ) );
	}

	/** Is the request timestamp within the allowed window of $now? */
	public static function timestamp_is_valid( $timestamp, $now = null ) {
		if ( ! is_numeric( $timestamp ) ) {
			return false;
		}
		$now = null === $now ? time() : (int) $now;
		$ts  = (int) $timestamp;
		return abs( $now - $ts ) <= self::TIMESTAMP_WINDOW;
	}

	/** Normalise a transaction ID: trim + uppercase. */
	public static function normalise_trxid( $trxid ) {
		return strtoupper( trim( (string) $trxid ) );
	}

	/** Is a transaction ID plausibly shaped? (alphanumeric, 4-32 chars) */
	public static function trxid_is_valid( $trxid ) {
		$trxid = self::normalise_trxid( $trxid );
		return (bool) preg_match( '/^[A-Z0-9]{4,32}$/', $trxid );
	}

	/** Is a provider slug one we support? */
	public static function provider_is_valid( $provider ) {
		return in_array( $provider, array( 'bkash', 'nagad' ), true );
	}

	/** Generate a random device secret (returned to the device ONCE). */
	public static function generate_secret() {
		return bin2hex( random_bytes( 32 ) ); // 64 hex chars.
	}

	/** Derive the stored / signing key from a secret. */
	public static function secret_to_key( $secret ) {
		return hash( 'sha256', (string) $secret );
	}

	/** Generate a one-time pairing code (shown to the admin ONCE). */
	public static function generate_pairing_code() {
		// 8 digits, grouped for readability, e.g. 1234-5678.
		$code = str_pad( (string) random_int( 0, 99999999 ), 8, '0', STR_PAD_LEFT );
		return substr( $code, 0, 4 ) . '-' . substr( $code, 4, 4 );
	}

	/** Hash a pairing code for storage/transient comparison. */
	public static function hash_pairing_code( $code ) {
		$code = str_replace( '-', '', trim( (string) $code ) );
		return hash( 'sha256', $code );
	}
}
