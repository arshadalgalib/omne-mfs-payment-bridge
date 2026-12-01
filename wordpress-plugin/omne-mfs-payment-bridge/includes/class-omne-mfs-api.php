<?php
/**
 * Secure REST API — namespace /wp-json/omne-mfs/v1/
 *
 * Endpoints:
 *  POST /device/pair        One-time pairing code -> device credential.
 *  POST /device/heartbeat    Authenticated liveness / last_seen update.
 *  POST /transactions        Idempotent, HMAC-signed transaction ingest.
 *  GET  /device/config       Authenticated config for the Android app.
 *  POST /device/revoke       Authenticated self-revocation.
 *
 * Authentication (all except /device/pair):
 *  Headers: X-OMNE-Device-Id, X-OMNE-Timestamp, X-OMNE-Nonce,
 *           X-OMNE-Signature (HMAC-SHA256, see Omne_MFS_Security).
 *  - HTTPS is required when the site is configured to require it
 *    (default on); plain HTTP requests are rejected.
 *  - Timestamp must be within 300s, nonce must be unused, signature
 *    must verify in constant time, device must be active.
 *  - Rate limiting: 60 requests/minute per device (configurable).
 *  - Every auth failure is logged to the events table (no secrets).
 *
 * A paired device is trusted only as a *transport* for SMS data.
 * Transaction details are never trusted on that basis alone — the
 * matching engine re-checks sender, parser, amount, order and period.
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) ) {
	exit;
}

class Omne_MFS_API {

	public static function register_routes() {
		register_rest_route(
			'omne-mfs/v1',
			'/device/pair',
			array(
				'methods'             => 'POST',
				'callback'            => array( __CLASS__, 'pair_device' ),
				'permission_callback' => '__return_true',
			)
		);
		register_rest_route(
			'omne-mfs/v1',
			'/device/heartbeat',
			array(
				'methods'             => 'POST',
				'callback'            => array( __CLASS__, 'heartbeat' ),
				'permission_callback' => '__return_true',
			)
		);
		register_rest_route(
			'omne-mfs/v1',
			'/transactions',
			array(
				'methods'             => 'POST',
				'callback'            => array( __CLASS__, 'submit_transaction' ),
				'permission_callback' => '__return_true',
			)
		);
		register_rest_route(
			'omne-mfs/v1',
			'/device/config',
			array(
				'methods'             => 'GET',
				'callback'            => array( __CLASS__, 'get_config' ),
				'permission_callback' => '__return_true',
			)
		);
		register_rest_route(
			'omne-mfs/v1',
			'/device/revoke',
			array(
				'methods'             => 'POST',
				'callback'            => array( __CLASS__, 'revoke_device' ),
				'permission_callback' => '__return_true',
			)
		);
	}

	// -- Helpers -------------------------------------------------------

	private static function error( $code, $message, $status ) {
		return new WP_Error( $code, $message, array( 'status' => $status ) );
	}

	private static function require_https( WP_REST_Request $request ) {
		if ( Omne_MFS_Settings::get( 'require_https', true ) && ! is_ssl() ) {
			return self::error( 'omne_https_required', 'HTTPS is required.', 403 );
		}
		return null;
	}

	private static function rate_limit_exceeded( $key ) {
		$limit  = (int) Omne_MFS_Settings::get( 'rate_limit_per_min', 60 );
		$trans  = 'omne_mfs_rl_' . md5( $key );
		$count  = (int) get_transient( $trans );
		if ( $count >= $limit ) {
			return true;
		}
		set_transient( $trans, $count + 1, MINUTE_IN_SECONDS );
		return false;
	}

	/**
	 * Authenticate an HMAC-signed request.
	 * @return array|WP_Error  Device row on success, WP_Error on failure.
	 */
	private static function authenticate( WP_REST_Request $request ) {
		$https_err = self::require_https( $request );
		if ( $https_err ) {
			return $https_err;
		}
		$device_uuid = $request->get_header( 'X-OMNE-Device-Id' );
		$timestamp   = $request->get_header( 'X-OMNE-Timestamp' );
		$nonce       = $request->get_header( 'X-OMNE-Nonce' );
		$signature   = $request->get_header( 'X-OMNE-Signature' );
		$raw_body    = $request->get_body();

		if ( ! $device_uuid || ! $timestamp || ! $nonce || ! $signature ) {
			Omne_MFS_Logger::audit( 'auth_failed', 'Missing authentication headers.' );
			return self::error( 'omne_auth_missing', 'Missing authentication headers.', 401 );
		}
		if ( self::rate_limit_exceeded( 'device:' . $device_uuid ) ) {
			return self::error( 'omne_rate_limited', 'Too many requests. Try again later.', 429 );
		}
		$device = Omne_MFS_DB::find_device_by_uuid( sanitize_text_field( $device_uuid ) );
		if ( ! $device || 'active' !== $device->status ) {
			Omne_MFS_Logger::audit( 'auth_failed', 'Unknown or revoked device.', array( 'device_id' => $device ? (int) $device->id : 0 ) );
			return self::error( 'omne_auth_failed', 'Device is not authorised.', 401 );
		}
		if ( ! Omne_MFS_Security::timestamp_is_valid( $timestamp ) ) {
			Omne_MFS_Logger::audit( 'auth_failed', 'Request timestamp outside allowed window.', array( 'device_id' => (int) $device->id ) );
			return self::error( 'omne_auth_stale', 'Request timestamp is outside the allowed window.', 401 );
		}
		// Replay protection: claim the nonce BEFORE verifying the
		// signature so a replayed request can never pass twice.
		$expires = gmdate( 'Y-m-d H:i:s', time() + Omne_MFS_Security::TIMESTAMP_WINDOW + 60 );
		if ( ! Omne_MFS_DB::claim_nonce( $nonce, (int) $device->id, $expires ) ) {
			Omne_MFS_Logger::audit( 'auth_failed', 'Replayed nonce.', array( 'device_id' => (int) $device->id ) );
			return self::error( 'omne_auth_replay', 'Nonce has already been used.', 401 );
		}
		Omne_MFS_DB::purge_expired_nonces();
		if ( ! Omne_MFS_Security::verify_signature( $device->secret_hash, $device_uuid, $timestamp, $nonce, $raw_body, $signature ) ) {
			Omne_MFS_Logger::audit( 'auth_failed', 'Invalid HMAC signature.', array( 'device_id' => (int) $device->id ) );
			return self::error( 'omne_auth_failed', 'Invalid signature.', 401 );
		}
		return $device;
	}

	// -- Pairing ---------------------------------------------------------

	/**
	 * POST /device/pair { pairing_code, device_name, device_model }
	 * The admin generates the code in WP Admin (Devices). It is valid
	 * once, for 10 minutes. Returns device_id + secret ONCE — the app
	 * must store it in Keystore-backed storage; it is never shown again.
	 */
	public static function pair_device( WP_REST_Request $request ) {
		$https_err = self::require_https( $request );
		if ( $https_err ) {
			return $https_err;
		}
		$params = $request->get_json_params();
		if ( ! is_array( $params ) ) {
			return self::error( 'omne_bad_request', 'Invalid JSON body.', 400 );
		}
		$code = isset( $params['pairing_code'] ) ? sanitize_text_field( $params['pairing_code'] ) : '';
		if ( '' === $code ) {
			return self::error( 'omne_bad_request', 'Pairing code is required.', 400 );
		}
		$stored = get_transient( 'omne_mfs_pairing_' . Omne_MFS_Security::hash_pairing_code( $code ) );
		if ( ! $stored ) {
			Omne_MFS_Logger::audit( 'pairing_failed', 'Invalid or expired pairing code.' );
			return self::error( 'omne_pairing_invalid', 'Pairing code is invalid or expired.', 401 );
		}
		// Single use.
		delete_transient( 'omne_mfs_pairing_' . Omne_MFS_Security::hash_pairing_code( $code ) );

		$device_uuid = function_exists( 'wp_generate_uuid4' ) ? wp_generate_uuid4() : wp_generate_password( 36, false );
		$secret      = Omne_MFS_Security::generate_secret();
		$id = Omne_MFS_DB::insert_device(
			array(
				'device_uuid'  => $device_uuid,
				'device_name'  => sanitize_text_field( isset( $params['device_name'] ) ? $params['device_name'] : 'Android device' ),
				'device_model' => sanitize_text_field( isset( $params['device_model'] ) ? $params['device_model'] : '' ),
				'secret_hash'  => Omne_MFS_Security::secret_to_key( $secret ),
				'status'       => 'active',
				'last_seen'    => current_time( 'mysql' ),
			)
		);
		if ( ! $id ) {
			return self::error( 'omne_server_error', 'Could not register device.', 500 );
		}
		Omne_MFS_Logger::audit( 'device_paired', 'Device paired.', array( 'device_id' => $id ) );
		return rest_ensure_response(
			array(
				'device_id' => $device_uuid,
				'secret'    => $secret, // Shown ONCE. Never stored in plain text.
			)
		);
	}

	// -- Heartbeat / config / revoke -------------------------------------

	public static function heartbeat( WP_REST_Request $request ) {
		$device = self::authenticate( $request );
		if ( is_wp_error( $device ) ) {
			return $device;
		}
		Omne_MFS_DB::update_device( (int) $device->id, array( 'last_seen' => current_time( 'mysql' ) ) );
		return rest_ensure_response( array( 'status' => 'ok', 'server_time' => time() ) );
	}

	public static function get_config( WP_REST_Request $request ) {
		$device = self::authenticate( $request );
		if ( is_wp_error( $device ) ) {
			return $device;
		}
		$settings = Omne_MFS_Settings::get_all();
		$providers = array();
		foreach ( array( 'bkash', 'nagad' ) as $p ) {
			$providers[ $p ] = array(
				'enabled'        => (bool) $settings[ $p ]['enabled'],
				'matching_hours' => (int) $settings['matching_hours'],
				// Sender IDs are sent so the app knows which senders to
				// accept; they are not secrets, but they are also not
				// proof of authenticity (see README).
				'sender_ids'     => Omne_MFS_Settings::sender_ids( $p ),
			);
		}
		return rest_ensure_response(
			array(
				'providers'      => $providers,
				'matching_hours' => (int) $settings['matching_hours'],
				'server_time'    => time(),
			)
		);
	}

	public static function revoke_device( WP_REST_Request $request ) {
		$device = self::authenticate( $request );
		if ( is_wp_error( $device ) ) {
			return $device;
		}
		Omne_MFS_DB::update_device( (int) $device->id, array( 'status' => 'revoked' ) );
		Omne_MFS_Logger::audit( 'device_revoked', 'Device revoked itself.', array( 'device_id' => (int) $device->id ) );
		return rest_ensure_response( array( 'status' => 'revoked' ) );
	}

	// -- Transactions ------------------------------------------------------

	/**
	 * POST /transactions — body (JSON, parsed by the Android app):
	 * { provider, transaction_id, amount, sender, reference,
	 *   parser_version, parser_verified, received_at, fingerprint }
	 * `amount` is the BDT amount as a string, e.g. "510.00".
	 * `parser_verified` must be true: the app only sends SMS that its
	 * verified incoming-credit parser recognised. Unknown formats are
	 * kept on the phone and never sent.
	 */
	public static function submit_transaction( WP_REST_Request $request ) {
		$device = self::authenticate( $request );
		if ( is_wp_error( $device ) ) {
			return $device;
		}
		$params = $request->get_json_params();
		if ( ! is_array( $params ) ) {
			return self::error( 'omne_bad_request', 'Invalid JSON body.', 400 );
		}

		$provider = isset( $params['provider'] ) ? sanitize_key( $params['provider'] ) : '';
		$trxid    = isset( $params['transaction_id'] ) ? Omne_MFS_Security::normalise_trxid( $params['transaction_id'] ) : '';
		$sender   = isset( $params['sender'] ) ? sanitize_text_field( $params['sender'] ) : '';
		$amount   = Omne_MFS_Amount::to_poisha( isset( $params['amount'] ) ? $params['amount'] : null );

		if ( ! Omne_MFS_Security::provider_is_valid( $provider ) ) {
			return self::error( 'omne_bad_request', 'Invalid provider.', 400 );
		}
		if ( ! Omne_MFS_Security::trxid_is_valid( $trxid ) ) {
			return self::error( 'omne_bad_request', 'Invalid transaction ID.', 400 );
		}
		if ( null === $amount ) {
			return self::error( 'omne_bad_request', 'Invalid amount.', 400 );
		}

		// Idempotency: same provider + TrxID already stored?
		$existing = Omne_MFS_DB::find_transaction( $provider, $trxid );
		if ( $existing ) {
			return rest_ensure_response(
				array(
					'status'         => 'duplicate',
					'transaction_id' => $trxid,
					'match_status'   => $existing->status,
					'order_id'       => $existing->order_id ? (int) $existing->order_id : null,
				)
			);
		}

		$received_at = isset( $params['received_at'] ) ? sanitize_text_field( $params['received_at'] ) : current_time( 'mysql' );
		$tx_id = Omne_MFS_DB::insert_transaction(
			array(
				'provider'       => $provider,
				'transaction_id' => $trxid,
				'amount_poisha'  => $amount,
				'reference'      => isset( $params['reference'] ) ? sanitize_text_field( $params['reference'] ) : '',
				'sender'         => $sender,
				'device_id'      => (int) $device->id,
				'parser_version' => isset( $params['parser_version'] ) ? sanitize_text_field( $params['parser_version'] ) : '',
				'fingerprint'    => isset( $params['fingerprint'] ) ? sanitize_text_field( $params['fingerprint'] ) : '',
				'status'         => 'received',
				'received_at'    => $received_at,
			)
		);
		if ( ! $tx_id ) {
			// Race: another request inserted the same TrxID first (the
			// UNIQUE constraint). Treat as duplicate, not an error.
			$existing = Omne_MFS_DB::find_transaction( $provider, $trxid );
			if ( $existing ) {
				return rest_ensure_response( array( 'status' => 'duplicate', 'transaction_id' => $trxid, 'match_status' => $existing->status ) );
			}
			return self::error( 'omne_server_error', 'Could not store transaction.', 500 );
		}
		Omne_MFS_DB::update_device( (int) $device->id, array( 'last_seen' => current_time( 'mysql' ) ) );
		Omne_MFS_Logger::audit( 'transaction_received', 'Transaction received from device.', array( 'transaction_id' => $trxid, 'device_id' => (int) $device->id ) );

		// Matching (only if enabled for this provider).
		$result = Omne_MFS_Plugin::process_transaction( $tx_id, $params );
		$tx     = Omne_MFS_DB::get_transaction( $tx_id );

		return rest_ensure_response(
			array(
				'status'         => 'ok',
				'transaction_id' => $trxid,
				'match_status'   => $tx ? $tx->status : 'received',
				'order_id'       => $tx && $tx->order_id ? (int) $tx->order_id : null,
				'match_result'   => $result,
			)
		);
	}
}
