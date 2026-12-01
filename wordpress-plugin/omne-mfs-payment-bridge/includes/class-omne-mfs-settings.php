<?php
/**
 * Settings: defaults and typed accessors for the `omne_mfs_settings` option.
 *
 * No account numbers, secrets or sender IDs are hardcoded anywhere.
 * Every provider value is empty / safe until the administrator configures it.
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) ) {
	exit;
}

class Omne_MFS_Settings {

	const OPTION = 'omne_mfs_settings';

	/** Default sender IDs are intentionally EMPTY. The admin must enter
	 * the exact sender ID shown on their own phone and test it. Do not
	 * guess sender IDs — a wrong sender list either blocks real payments
	 * or, worse, admits spoofed ones. See README.md. */
	public static function provider_defaults() {
		return array(
			'enabled'        => false,
			'account_number' => '',
			'display_name'   => '',
			'instructions'   => '',
			'min_amount'     => '',
			'max_amount'     => '',
			'expiry_hours'   => 24,
			'auto_match'     => true,
			'auto_complete'  => false, // OFF by default. See warning in README.
			'sender_ids'     => '', // Comma-separated, e.g. entered by admin.
		);
	}

	public static function defaults() {
		return array(
			'bkash'             => self::provider_defaults(),
			'nagad'             => self::provider_defaults(),
			'matching_hours'    => 72,   // Transaction must arrive within this window.
			'retention_days'    => 365,  // 0 = keep forever.
			'debug_logging'     => false,
			'require_https'     => true,
			'rate_limit_per_min' => 60,
		);
	}

	public static function get_all() {
		$saved = get_option( self::OPTION, array() );
		if ( ! is_array( $saved ) ) {
			$saved = array();
		}
		$defaults = self::defaults();
		foreach ( $defaults as $key => $value ) {
			if ( is_array( $value ) ) {
				$saved[ $key ] = array_merge( $value, isset( $saved[ $key ] ) && is_array( $saved[ $key ] ) ? $saved[ $key ] : array() );
			} elseif ( ! isset( $saved[ $key ] ) ) {
				$saved[ $key ] = $value;
			}
		}
		return $saved;
	}

	public static function get_provider( $provider ) {
		$all = self::get_all();
		return isset( $all[ $provider ] ) ? $all[ $provider ] : self::provider_defaults();
	}

	public static function get( $key, $default = null ) {
		$all = self::get_all();
		return isset( $all[ $key ] ) ? $all[ $key ] : $default;
	}

	/** Parse the configured sender IDs for a provider into an array. */
	public static function sender_ids( $provider ) {
		$cfg = self::get_provider( $provider );
		$raw = isset( $cfg['sender_ids'] ) ? (string) $cfg['sender_ids'] : '';
		$ids = array_filter( array_map( 'trim', explode( ',', $raw ) ) );
		return array_values( $ids );
	}

	public static function sender_is_configured( $provider, $sender ) {
		$ids = self::sender_ids( $provider );
		if ( empty( $ids ) ) {
			return false; // No sender list configured => nothing verifies.
		}
		foreach ( $ids as $id ) {
			if ( strcasecmp( $id, trim( (string) $sender ) ) === 0 ) {
				return true;
			}
		}
		return false;
	}

	public static function auto_complete_warning() {
		return 'SMS-based matching is not equivalent to official payment-provider verification. SMS sender information or content may be spoofed or the device may be compromised. Enable automatic order payment completion only after evaluating and accepting this risk.';
	}
}
