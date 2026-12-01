<?php
/**
 * Database layer for the plugin's own custom tables.
 *
 * Tables (prefix is the site's $wpdb->prefix, usually wp_):
 *  - {prefix}omne_mfs_transactions
 *  - {prefix}omne_mfs_devices
 *  - {prefix}omne_mfs_events
 *  - {prefix}omne_mfs_nonces
 *
 * WooCommerce orders are NEVER touched directly — only via WC CRUD APIs.
 * Raw SMS bodies are NOT stored by default.
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) ) {
	exit;
}

class Omne_MFS_DB {

	public static function table_transactions() {
		global $wpdb;
		return $wpdb->prefix . 'omne_mfs_transactions';
	}
	public static function table_devices() {
		global $wpdb;
		return $wpdb->prefix . 'omne_mfs_devices';
	}
	public static function table_events() {
		global $wpdb;
		return $wpdb->prefix . 'omne_mfs_events';
	}
	public static function table_nonces() {
		global $wpdb;
		return $wpdb->prefix . 'omne_mfs_nonces';
	}

	// -- Transactions -------------------------------------------------

	public static function find_transaction( $provider, $transaction_id ) {
		global $wpdb;
		$trxid = Omne_MFS_Security::normalise_trxid( $transaction_id );
		return $wpdb->get_row(
			$wpdb->prepare(
				'SELECT * FROM ' . self::table_transactions() . ' WHERE provider = %s AND transaction_id = %s LIMIT 1',
				$provider,
				$trxid
			)
		);
	}

	public static function insert_transaction( $data ) {
		global $wpdb;
		$defaults = array(
			'provider'       => '',
			'transaction_id' => '',
			'amount_poisha'  => 0,
			'reference'      => '',
			'order_id'       => null,
			'sender'         => '',
			'device_id'      => null,
			'parser_version' => '',
			'fingerprint'    => '',
			'status'         => 'received',
			'match_result'   => '',
			'received_at'    => current_time( 'mysql' ),
		);
		$data = array_merge( $defaults, $data );
		$data['transaction_id'] = Omne_MFS_Security::normalise_trxid( $data['transaction_id'] );
		$ok = $wpdb->insert( self::table_transactions(), $data );
		return $ok ? (int) $wpdb->insert_id : 0;
	}

	public static function update_transaction( $id, $data ) {
		global $wpdb;
		$data['updated_at'] = current_time( 'mysql' );
		return $wpdb->update( self::table_transactions(), $data, array( 'id' => (int) $id ) );
	}

	public static function get_transaction( $id ) {
		global $wpdb;
		return $wpdb->get_row( $wpdb->prepare( 'SELECT * FROM ' . self::table_transactions() . ' WHERE id = %d LIMIT 1', (int) $id ) );
	}

	// -- Devices ------------------------------------------------------

	public static function find_device_by_uuid( $device_uuid ) {
		global $wpdb;
		return $wpdb->get_row(
			$wpdb->prepare( 'SELECT * FROM ' . self::table_devices() . ' WHERE device_uuid = %s LIMIT 1', $device_uuid )
		);
	}

	public static function insert_device( $data ) {
		global $wpdb;
		$ok = $wpdb->insert( self::table_devices(), $data );
		return $ok ? (int) $wpdb->insert_id : 0;
	}

	public static function update_device( $id, $data ) {
		global $wpdb;
		$data['updated_at'] = current_time( 'mysql' );
		return $wpdb->update( self::table_devices(), $data, array( 'id' => (int) $id ) );
	}

	// -- Events (audit trail) ------------------------------------------

	public static function log_event( $type, $message, $args = array() ) {
		global $wpdb;
		$wpdb->insert(
			self::table_events(),
			array(
				'event_type'     => substr( (string) $type, 0, 64 ),
				'transaction_id' => isset( $args['transaction_id'] ) ? substr( (string) $args['transaction_id'], 0, 64 ) : '',
				'order_id'       => isset( $args['order_id'] ) ? (int) $args['order_id'] : null,
				'device_id'      => isset( $args['device_id'] ) ? (int) $args['device_id'] : null,
				'message'        => substr( (string) $message, 0, 1000 ),
				'created_at'     => current_time( 'mysql' ),
			)
		);
	}

	// -- Nonces (replay protection) -------------------------------------

	/** Claim a nonce; returns false if it was already used. */
	public static function claim_nonce( $nonce, $device_id, $expires_at ) {
		global $wpdb;
		$ok = $wpdb->insert(
			self::table_nonces(),
			array(
				'nonce'      => substr( (string) $nonce, 0, 128 ),
				'device_id'  => (int) $device_id,
				'expires_at' => $expires_at,
			)
		);
		return false !== $ok;
	}

	public static function purge_expired_nonces() {
		global $wpdb;
		$wpdb->query( $wpdb->prepare( 'DELETE FROM ' . self::table_nonces() . ' WHERE expires_at < %s', current_time( 'mysql' ) ) );
	}

	// -- Retention ------------------------------------------------------

	public static function purge_old_transactions( $retention_days ) {
		global $wpdb;
		$days = (int) $retention_days;
		if ( $days <= 0 ) {
			return 0; // 0 = keep forever.
		}
		return $wpdb->query(
			$wpdb->prepare(
				'DELETE FROM ' . self::table_transactions() . ' WHERE created_at < DATE_SUB(%s, INTERVAL %d DAY)',
				current_time( 'mysql' ),
				$days
			)
		);
	}
}
