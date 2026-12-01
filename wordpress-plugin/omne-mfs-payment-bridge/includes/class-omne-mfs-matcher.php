<?php
/**
 * Strict transaction-matching engine — pure decision logic.
 *
 * A transaction may be automatically matched ONLY when EVERY condition
 * passes. Anything else is "needs_review" or "rejected" — never an
 * automatic payment completion.
 *
 * Conditions (all must be true for `matched`):
 *  1. Device is paired and authorised.
 *  2. Provider is enabled in settings.
 *  3. SMS sender matches a configured, tested provider sender ID.
 *  4. SMS matched a verified incoming-credit parser.
 *  5. Transaction ID is present and well-formed.
 *  6. Amount is valid and > 0.
 *  7. Transaction ID has never been processed before.
 *  8. The order exists and is eligible for payment.
 *  9. Received amount EXACTLY equals the payable order amount (poisha).
 * 10. Customer-submitted TrxID or unique reference identifies EXACTLY
 *     ONE eligible order.
 * 11. Transaction is within the configured matching period.
 *
 * Never match on amount alone. Never match one TrxID to multiple orders.
 * A customer-submitted TrxID is a hint, not proof — it must match the
 * incoming transaction data.
 *
 * No WordPress dependencies; testable in plain PHP.
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) && PHP_SAPI !== 'cli' ) {
	exit;
}

class Omne_MFS_Matcher {

	/**
	 * Evaluate a transaction against an order.
	 *
	 * @param array $ctx {
	 *   @type bool   $device_authorized   Device paired + not revoked.
	 *   @type bool   $provider_enabled
	 *   @type bool   $sender_verified     SMS sender in configured list.
	 *   @type bool   $parser_verified     Verified incoming-credit parser.
	 *   @type string $transaction_id      Normalised TrxID (or '').
	 *   @type int|null $amount_poisha     Received amount, or null.
	 *   @type bool   $is_duplicate        TrxID already processed.
	 *   @type bool   $order_exists
	 *   @type bool   $order_eligible      Not cancelled/refunded/paid,
	 *                                     status allows payment.
	 *   @type string $order_status        e.g. 'pending', 'on-hold'.
	 *   @type int|null $order_amount_poisha Payable amount, or null.
	 *   @type int    $candidate_count     Eligible orders identified by
	 *                                     TrxID/reference (must be 1).
	 *   @type bool   $within_period       Inside matching window.
	 *   @type bool   $amount_matches      (derived if both amounts given)
	 * }
	 * @return array {decision: matched|needs_review|rejected|duplicate,
	 *                reasons: string[], auto_complete_allowed: bool}
	 *         `matched` here means "all strict checks passed". Whether
	 *         WooCommerce is actually completed also depends on the
	 *         auto-completion setting (OFF by default) — the caller
	 *         decides that; this class never completes an order.
	 */
	public static function evaluate( array $ctx ) {
		$reasons = array();

		// Duplicate check first: a TrxID must never pay twice.
		if ( ! empty( $ctx['is_duplicate'] ) ) {
			return array(
				'decision'              => 'duplicate',
				'reasons'               => array( 'Transaction ID has already been processed.' ),
				'auto_complete_allowed' => false,
			);
		}

		if ( empty( $ctx['device_authorized'] ) ) {
			$reasons[] = 'Device is not paired or has been revoked.';
		}
		if ( empty( $ctx['provider_enabled'] ) ) {
			$reasons[] = 'Provider is disabled.';
		}
		if ( empty( $ctx['sender_verified'] ) ) {
			$reasons[] = 'SMS sender does not match a configured provider sender ID.';
		}
		if ( empty( $ctx['parser_verified'] ) ) {
			$reasons[] = 'SMS did not match a verified incoming-credit parser.';
		}
		if ( empty( $ctx['transaction_id'] ) || ! Omne_MFS_Security::trxid_is_valid( $ctx['transaction_id'] ) ) {
			$reasons[] = 'Transaction ID is missing or invalid.';
		}
		if ( empty( $ctx['amount_poisha'] ) || (int) $ctx['amount_poisha'] <= 0 ) {
			$reasons[] = 'Amount is missing or not greater than zero.';
		}
		if ( empty( $ctx['order_exists'] ) ) {
			$reasons[] = 'No order was found for this transaction.';
		}
		if ( ! empty( $ctx['order_exists'] ) && empty( $ctx['order_eligible'] ) ) {
			$reasons[] = 'Order is not eligible for payment (status: ' . ( isset( $ctx['order_status'] ) ? $ctx['order_status'] : 'unknown' ) . ' — cancelled, refunded or already paid).';
		}
		if ( empty( $ctx['within_period'] ) ) {
			$reasons[] = 'Transaction is outside the configured matching period.';
		}

		$candidates = isset( $ctx['candidate_count'] ) ? (int) $ctx['candidate_count'] : 0;
		if ( $candidates === 0 ) {
			$reasons[] = 'TrxID/reference did not identify any eligible order.';
		} elseif ( $candidates > 1 ) {
			$reasons[] = 'TrxID/reference identified multiple eligible orders — ambiguous, manual review required.';
		}

		// Amount: exact match in poisha, or a classified mismatch.
		if ( ! empty( $ctx['amount_poisha'] ) && ! empty( $ctx['order_amount_poisha'] ) ) {
			if ( (int) $ctx['amount_poisha'] !== (int) $ctx['order_amount_poisha'] ) {
				$diff = (int) $ctx['amount_poisha'] - (int) $ctx['order_amount_poisha'];
				$kind = $diff < 0 ? 'underpayment' : 'overpayment';
				$reasons[] = 'Amount mismatch (' . $kind . '): received ' . Omne_MFS_Amount::format_bdt( $ctx['amount_poisha'] ) . ', order requires ' . Omne_MFS_Amount::format_bdt( $ctx['order_amount_poisha'] ) . '.';
			}
		} elseif ( ! empty( $ctx['order_exists'] ) && empty( $ctx['order_amount_poisha'] ) ) {
			$reasons[] = 'Order amount could not be determined.';
		}

		if ( ! empty( $reasons ) ) {
			// Hard rejections: untrusted source or ineligible order.
			// Everything else goes to manual review, never auto-complete.
			$hard = ! empty( $ctx['device_authorized'] ) ? false : true;
			if ( empty( $ctx['sender_verified'] ) || empty( $ctx['parser_verified'] ) ) {
				$hard = true;
			}
			if ( ! empty( $ctx['order_exists'] ) && empty( $ctx['order_eligible'] ) ) {
				$hard = true;
			}
			return array(
				'decision'              => $hard ? 'rejected' : 'needs_review',
				'reasons'               => $reasons,
				'auto_complete_allowed' => false,
			);
		}

		return array(
			'decision'              => 'matched',
			'reasons'               => array( 'All strict matching conditions passed.' ),
			'auto_complete_allowed' => true, // Caller still checks the auto-complete setting.
		);
	}

	/** Order statuses that may still receive a payment. */
	public static function eligible_statuses() {
		return array( 'pending', 'on-hold', 'failed' );
	}

	/** Is this order status eligible for payment? */
	public static function order_status_is_eligible( $status ) {
		$status = str_replace( 'wc-', '', (string) $status );
		return in_array( $status, self::eligible_statuses(), true );
	}
}
