<?php
/**
 * Uninstall: remove plugin data.
 * Runs ONLY on plugin deletion (not deactivation).
 *
 * @package OMNE_MFS
 */
if ( ! defined( 'WP_UNINSTALL_PLUGIN' ) ) {
	exit;
}
global $wpdb;
foreach ( array( 'omne_mfs_transactions', 'omne_mfs_devices', 'omne_mfs_events', 'omne_mfs_nonces' ) as $table ) {
	$wpdb->query( 'DROP TABLE IF EXISTS ' . $wpdb->prefix . $table ); // phpcs:ignore WordPress.DB.PreparedSQL.NotPrepared
}
delete_option( 'omne_mfs_settings' );
delete_option( 'omne_mfs_db_version' );
wp_clear_scheduled_hook( 'omne_mfs_daily_cleanup' );
// Order meta (_omne_mfs_*) is left on orders intentionally: it is part
// of the order's payment history. Delete it manually if required.
