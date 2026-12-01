<?php
/**
 * Debug logging + audit-trail helper.
 *
 * - Audit events always go to the events table (Omne_MFS_DB::log_event).
 * - Debug output goes to the WooCommerce logger when available, else
 *   error_log(). Never log secrets, pairing codes, raw SMS or full
 *   request bodies.
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) ) {
	exit;
}

class Omne_MFS_Logger {

	public static function debug( $message, $context = array() ) {
		if ( ! Omne_MFS_Settings::get( 'debug_logging', false ) ) {
			return;
		}
		$line = '[omne-mfs] ' . $message;
		if ( ! empty( $context ) ) {
			$line .= ' ' . wp_json_encode( $context );
		}
		if ( function_exists( 'wc_get_logger' ) ) {
			wc_get_logger()->debug( $line, array( 'source' => 'omne-mfs' ) );
		} else {
			error_log( $line ); // phpcs:ignore WordPress.PHP.DevelopmentFunctions.error_log_error_log
		}
	}

	public static function audit( $type, $message, $args = array() ) {
		Omne_MFS_DB::log_event( $type, $message, $args );
		self::debug( $type . ': ' . $message, $args );
	}
}
