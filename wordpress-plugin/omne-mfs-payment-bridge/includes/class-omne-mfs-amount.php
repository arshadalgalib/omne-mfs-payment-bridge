<?php
/**
 * Amount handling in integer poisha.
 *
 * Money is NEVER compared as float. 1 BDT = 100 poisha.
 * All amounts are stored and compared as integers.
 *
 * This class has no WordPress dependencies so it can be unit-tested
 * in plain PHP (see tests/run-tests.php).
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) && PHP_SAPI !== 'cli' ) {
	exit;
}

class Omne_MFS_Amount {

	/**
	 * Parse a human / SMS amount string into integer poisha.
	 *
	 * Accepts: "510.00", "Tk 510.00", "1,234.56", "400", 510.00 (float input
	 * is stringified first — callers should prefer strings).
	 * Rejects: empty, non-numeric, negative, more than 2 decimal places
	 * with a non-zero third digit (e.g. "10.005"), absurd values.
	 *
	 * @param mixed $value Amount as string/int/float.
	 * @return int|null Poisha, or null when the value is not a valid amount.
	 */
	public static function to_poisha( $value ) {
		if ( is_int( $value ) ) {
			// An int is already assumed to be poisha only when it comes from
			// our own storage. For a raw input int, treat it as BDT only if
			// the caller used from_bdt(). Here: treat int as BDT.
			// To avoid ambiguity this method treats int input as BDT.
			if ( $value < 0 || $value > 100000000 ) {
				return null;
			}
			return $value * 100;
		}
		if ( is_float( $value ) ) {
			// Floats are lossy; stringify with 2 decimals and re-parse.
			$value = number_format( $value, 2, '.', '' );
		}
		if ( ! is_string( $value ) ) {
			return null;
		}
		$value = trim( $value );
		if ( '' === $value ) {
			return null;
		}
		// Strip currency markers / labels, keep digits, comma, dot, minus.
		$value = str_replace( array( 'Tk', 'BDT', '৳', ' ', "\t" ), '', $value );
		$value = trim( $value );
		if ( '' === $value ) {
			return null;
		}
		if ( ! preg_match( '/^-?[0-9][0-9,]*(\.[0-9]{1,3})?$/', $value ) ) {
			return null;
		}
		if ( strpos( $value, '-' ) === 0 ) {
			return null; // Negative amounts are never valid payments.
		}
		$value = str_replace( ',', '', $value );
		$parts = explode( '.', $value, 2 );
		$taka  = (int) $parts[0];
		$poisha = 0;
		if ( isset( $parts[1] ) ) {
			$frac = $parts[1];
			if ( strlen( $frac ) === 3 && substr( $frac, 2, 1 ) !== '0' ) {
				return null; // More than 2 meaningful decimal places.
			}
			$frac   = substr( str_pad( $frac, 2, '0' ), 0, 2 );
			$poisha = (int) $frac;
		}
		if ( $taka < 0 || $taka > 100000000 ) {
			return null;
		}
		$total = $taka * 100 + $poisha;
		if ( $total <= 0 ) {
			return null;
		}
		return $total;
	}

	/**
	 * Convert a WooCommerce order total (float, e.g. 510.00) to poisha
	 * without float comparison errors: round to 2 decimals via string.
	 *
	 * @param float|string $total Order total in BDT.
	 * @return int|null
	 */
	public static function order_total_to_poisha( $total ) {
		if ( is_float( $total ) || is_int( $total ) ) {
			$total = number_format( (float) $total, 2, '.', '' );
		}
		return self::to_poisha( $total );
	}

	/** Format poisha back to a display string, e.g. 51000 => "510.00". */
	public static function format_poisha( $poisha ) {
		$poisha = (int) $poisha;
		return number_format( $poisha / 100, 2, '.', ',' );
	}

	/** Format poisha with the Tk prefix. */
	public static function format_bdt( $poisha ) {
		return 'Tk ' . self::format_poisha( $poisha );
	}

	/** Exact equality — the only amount comparison the matcher may use. */
	public static function equals( $a_poisha, $b_poisha ) {
		return (int) $a_poisha === (int) $b_poisha;
	}
}
