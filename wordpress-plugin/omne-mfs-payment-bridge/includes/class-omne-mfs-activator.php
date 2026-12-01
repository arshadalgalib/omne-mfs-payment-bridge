<?php
/**
 * Activation / deactivation / schema upgrades.
 *
 * Uses dbDelta() so re-activation and version upgrades are safe and
 * idempotent. The stored schema version is `omne_mfs_db_version`.
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) ) {
	exit;
}

class Omne_MFS_Activator {

	const DB_VERSION = '1.0.0';

	public static function activate() {
		self::create_tables();
		update_option( 'omne_mfs_db_version', self::DB_VERSION );
		if ( false === get_option( Omne_MFS_Settings::OPTION ) ) {
			add_option( Omne_MFS_Settings::OPTION, Omne_MFS_Settings::defaults() );
		}
		// Flush rewrite rules so the REST namespace is registered cleanly.
		flush_rewrite_rules();
	}

	public static function deactivate() {
		// Data is deliberately KEPT on deactivation (only uninstall
		// removes it — see uninstall.php). Just flush rewrites.
		flush_rewrite_rules();
	}

	/** Run on every init if the stored version is older: safe upgrades. */
	public static function maybe_upgrade() {
		$stored = get_option( 'omne_mfs_db_version', '0' );
		if ( version_compare( $stored, self::DB_VERSION, '<' ) ) {
			self::create_tables();
			update_option( 'omne_mfs_db_version', self::DB_VERSION );
		}
	}

	public static function create_tables() {
		global $wpdb;
		require_once ABSPATH . 'wp-admin/includes/upgrade.php';
		$charset = $wpdb->get_charset_collate();

		$tx = Omne_MFS_DB::table_transactions();
		$dv = Omne_MFS_DB::table_devices();
		$ev = Omne_MFS_DB::table_events();
		$nc = Omne_MFS_DB::table_nonces();

		// Transactions: UNIQUE(provider, transaction_id) enforces
		// "one TrxID pays at most once, per provider" at the DB level.
		$sql_tx = "CREATE TABLE $tx (
			id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
			provider varchar(20) NOT NULL DEFAULT '',
			transaction_id varchar(64) NOT NULL DEFAULT '',
			amount_poisha bigint(20) NOT NULL DEFAULT 0,
			reference varchar(64) NOT NULL DEFAULT '',
			order_id bigint(20) unsigned DEFAULT NULL,
			sender varchar(32) NOT NULL DEFAULT '',
			device_id bigint(20) unsigned DEFAULT NULL,
			parser_version varchar(32) NOT NULL DEFAULT '',
			fingerprint varchar(64) NOT NULL DEFAULT '',
			status varchar(32) NOT NULL DEFAULT 'received',
			match_result text NULL,
			received_at datetime NOT NULL DEFAULT '0000-00-00 00:00:00',
			created_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
			updated_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
			PRIMARY KEY (id),
			UNIQUE KEY provider_trxid (provider, transaction_id),
			KEY order_id (order_id),
			KEY received_at (received_at),
			KEY status (status),
			KEY provider_status (provider, status)
		) $charset;";

		$sql_dv = "CREATE TABLE $dv (
			id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
			device_uuid varchar(64) NOT NULL DEFAULT '',
			device_name varchar(128) NOT NULL DEFAULT '',
			device_model varchar(128) NOT NULL DEFAULT '',
			secret_hash varchar(255) NOT NULL DEFAULT '',
			status varchar(20) NOT NULL DEFAULT 'active',
			last_seen datetime DEFAULT NULL,
			created_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
			updated_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
			PRIMARY KEY (id),
			UNIQUE KEY device_uuid (device_uuid),
			KEY status (status)
		) $charset;";

		$sql_ev = "CREATE TABLE $ev (
			id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
			event_type varchar(64) NOT NULL DEFAULT '',
			transaction_id varchar(64) NOT NULL DEFAULT '',
			order_id bigint(20) unsigned DEFAULT NULL,
			device_id bigint(20) unsigned DEFAULT NULL,
			message text NOT NULL,
			created_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
			PRIMARY KEY (id),
			KEY event_type (event_type),
			KEY order_id (order_id),
			KEY created_at (created_at)
		) $charset;";

		$sql_nc = "CREATE TABLE $nc (
			id bigint(20) unsigned NOT NULL AUTO_INCREMENT,
			nonce varchar(128) NOT NULL DEFAULT '',
			device_id bigint(20) unsigned DEFAULT NULL,
			expires_at datetime NOT NULL DEFAULT '0000-00-00 00:00:00',
			PRIMARY KEY (id),
			UNIQUE KEY nonce (nonce),
			KEY expires_at (expires_at)
		) $charset;";

		dbDelta( $sql_tx );
		dbDelta( $sql_dv );
		dbDelta( $sql_ev );
		dbDelta( $sql_nc );
	}
}
