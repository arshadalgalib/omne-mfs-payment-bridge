<?php
/**
 * Plugin Name: OMNEVERVE MFS SMS Payment Bridge
 * Plugin URI: https://github.com/arshadalgalib/omne-mfs-payment-bridge
 * Description: SMS-based bKash/Nagad payment monitoring and automatic WooCommerce payment matching. An Android app parses incoming payment SMS and sends verified transaction data to this plugin, which matches it to orders under strict rules. SMS matching is NOT official provider verification.
 * Version: 1.0.0
 * Requires at least: 6.0
 * Requires PHP: 7.4
 * Author: OMNEVERVE
 * License: GPLv2 or later
 * License URI: https://www.gnu.org/licenses/gpl-2.0.html
 * Text Domain: omne-mfs
 * Domain Path: /languages
 * WC requires at least: 7.0
 * WC tested up to: 9.0
 * HPOS: compatible
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) ) {
	exit;
}

define( 'OMNE_MFS_VERSION', '1.0.0' );
define( 'OMNE_MFS_PLUGIN_FILE', __FILE__ );
define( 'OMNE_MFS_PLUGIN_DIR', plugin_dir_path( __FILE__ ) );
define( 'OMNE_MFS_PLUGIN_URL', plugin_dir_url( __FILE__ ) );

require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-amount.php';
require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-security.php';
require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-matcher.php';
require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-settings.php';
require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-db.php';
require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-activator.php';
require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-logger.php';
require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-api.php';
require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-admin.php';

/**
 * Declare HPOS compatibility before WooCommerce loads the plugin.
 */
add_action(
	'before_woocommerce_init',
	function () {
		if ( class_exists( \Automattic\WooCommerce\Utilities\FeaturesUtil::class ) ) {
			\Automattic\WooCommerce\Utilities\FeaturesUtil::declare_compatibility( 'custom_order_tables', __FILE__, true );
		}
	}
);

register_activation_hook( __FILE__, array( 'Omne_MFS_Activator', 'activate' ) );
register_deactivation_hook( __FILE__, array( 'Omne_MFS_Activator', 'deactivate' ) );

class Omne_MFS_Plugin {

	public static function init() {
		add_action( 'init', array( 'Omne_MFS_Activator', 'maybe_upgrade' ) );
		add_action( 'rest_api_init', array( 'Omne_MFS_API', 'register_routes' ) );
		add_filter( 'woocommerce_payment_gateways', array( __CLASS__, 'register_gateways' ) );
		add_action( 'woocommerce_checkout_create_order', array( __CLASS__, 'assign_order_reference' ), 10, 2 );
		add_action( 'woocommerce_thankyou', array( __CLASS__, 'thankyou_reference' ) );
		add_action( 'admin_menu', array( 'Omne_MFS_Admin', 'register_menu' ) );
		add_action( 'admin_init', array( 'Omne_MFS_Admin', 'handle_actions' ) );
		add_action( 'admin_enqueue_scripts', array( 'Omne_MFS_Admin', 'enqueue_assets' ) );
		// Daily retention cleanup (uses WP-Cron; harmless if cron is disabled).
		add_action( 'omne_mfs_daily_cleanup', array( __CLASS__, 'daily_cleanup' ) );
		if ( ! wp_next_scheduled( 'omne_mfs_daily_cleanup' ) ) {
			wp_schedule_event( time(), 'daily', 'omne_mfs_daily_cleanup' );
		}
	}

	public static function register_gateways( $gateways ) {
		if ( ! class_exists( 'WC_Payment_Gateway' ) ) {
			return $gateways;
		}
		require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-gateway-base.php';
		require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-gateway-bkash.php';
		require_once OMNE_MFS_PLUGIN_DIR . 'includes/class-omne-mfs-gateway-nagad.php';
		$gateways[] = 'Omne_MFS_Gateway_Bkash';
		$gateways[] = 'Omne_MFS_Gateway_Nagad';
		return $gateways;
	}

	/** Unique, human-usable order reference, e.g. OMNE-123-7F3K. */
	public static function generate_reference( $order_id ) {
		return 'OMNE-' . (int) $order_id . '-' . strtoupper( wp_generate_password( 4, false, false ) );
	}

	public static function assign_order_reference( $order, $data ) {
		if ( ! $order instanceof WC_Order ) {
			return;
		}
		$method = isset( $data['payment_method'] ) ? $data['payment_method'] : '';
		if ( in_array( $method, array( 'omne_mfs_bkash', 'omne_mfs_nagad' ), true ) && ! $order->get_meta( '_omne_mfs_reference', true ) ) {
			$order->update_meta_data( '_omne_mfs_reference', self::generate_reference( $order->get_id() ) );
		}
	}

	public static function thankyou_reference( $order_id ) {
		$order = wc_get_order( $order_id );
		if ( ! $order ) {
			return;
		}
		$ref = $order->get_meta( '_omne_mfs_reference', true );
		if ( $ref && in_array( $order->get_payment_method(), array( 'omne_mfs_bkash', 'omne_mfs_nagad' ), true ) ) {
			echo '<p class="omne-mfs-thankyou">' . esc_html__( 'Your payment reference is:', 'omne-mfs' ) . ' <strong>' . esc_html( $ref ) . '</strong>. ' . esc_html__( 'If your payment method supports a reference field, use this reference when sending money.', 'omne-mfs' ) . '</p>';
		}
	}

	public static function daily_cleanup() {
		Omne_MFS_DB::purge_expired_nonces();
		Omne_MFS_DB::purge_old_transactions( Omne_MFS_Settings::get( 'retention_days', 365 ) );
	}

	// -- Order lookup ----------------------------------------------------

	/**
	 * Find eligible orders identified by a customer TrxID or reference.
	 * Searches order meta _omne_mfs_customer_trxid and _omne_mfs_reference.
	 * Returns WC_Order[] (may be 0, 1 or many — the matcher decides).
	 */
	public static function find_candidate_orders( $provider, $trxid, $reference ) {
		if ( ! function_exists( 'wc_get_orders' ) ) {
			return array();
		}
		$meta_queries = array( 'relation' => 'OR' );
		if ( $trxid ) {
			$meta_queries[] = array( 'key' => '_omne_mfs_customer_trxid', 'value' => $trxid, 'compare' => '=' );
		}
		if ( $reference ) {
			$meta_queries[] = array( 'key' => '_omne_mfs_reference', 'value' => $reference, 'compare' => '=' );
		}
		if ( count( $meta_queries ) <= 1 ) {
			return array();
		}
		$orders = wc_get_orders(
			array(
				'limit'      => 10,
				'meta_query' => $meta_queries, // phpcs:ignore WordPress.DB.SlowDBQuery.slow_db_query_meta_query
				'return'     => 'objects',
			)
		);
		// Keep only orders for this provider (if the order recorded one).
		$filtered = array();
		foreach ( $orders as $order ) {
			$order_provider = $order->get_meta( '_omne_mfs_provider', true );
			if ( $order_provider && $order_provider !== $provider ) {
				continue;
			}
			$filtered[] = $order;
		}
		return $filtered;
	}

	// -- Matching orchestration -------------------------------------------

	/**
	 * Run the matching engine for a stored transaction.
	 *
	 * @param int   $tx_id  Row id in omne_mfs_transactions.
	 * @param array $params Raw API payload (sender, parser_verified, ...).
	 * @return array Match decision + reasons (for the API response / logs).
	 */
	public static function process_transaction( $tx_id, $params = array() ) {
		$tx = Omne_MFS_DB::get_transaction( $tx_id );
		if ( ! $tx ) {
			return array( 'decision' => 'failed', 'reasons' => array( 'Transaction not found.' ) );
		}
		$provider = $tx->provider;
		$cfg      = Omne_MFS_Settings::get_provider( $provider );

		$candidates = self::find_candidate_orders( $provider, $tx->transaction_id, $tx->reference );
		// Only ONE eligible order may be identified; count eligible ones.
		$eligible = array();
		foreach ( $candidates as $order ) {
			if ( Omne_MFS_Matcher::order_status_is_eligible( $order->get_status() ) ) {
				$eligible[] = $order;
			}
		}
		$order = count( $eligible ) === 1 ? $eligible[0] : null;
		// If several candidates exist but only one is eligible, that one
		// is the match candidate; if several are eligible, it is ambiguous.
		$eligible_count = count( $eligible );

		$order_amount_poisha = null;
		$order_status        = '';
		$order_eligible      = false;
		if ( $order ) {
			$order_amount_poisha = Omne_MFS_Amount::order_total_to_poisha( $order->get_total() );
			$order_status        = $order->get_status();
			$order_eligible      = Omne_MFS_Matcher::order_status_is_eligible( $order_status );
		} elseif ( ! empty( $candidates ) ) {
			// Candidates exist but none is eligible (e.g. already paid).
			$first          = $candidates[0];
			$order_status   = $first->get_status();
			$order_amount_poisha = Omne_MFS_Amount::order_total_to_poisha( $first->get_total() );
		}

		// Matching window: received_at vs now.
		$matching_hours = (int) Omne_MFS_Settings::get( 'matching_hours', 72 );
		$within_period  = true;
		if ( $tx->received_at && '0000-00-00 00:00:00' !== $tx->received_at ) {
			$received_ts = strtotime( $tx->received_at . ' UTC' );
			if ( $received_ts && ( time() - $received_ts ) > $matching_hours * HOUR_IN_SECONDS ) {
				$within_period = false;
			}
		}

		$ctx = array(
			'device_authorized'   => true, // API already authenticated the device.
			'provider_enabled'    => ! empty( $cfg['enabled'] ),
			'sender_verified'     => Omne_MFS_Settings::sender_is_configured( $provider, $tx->sender ),
			'parser_verified'     => ! empty( $params['parser_verified'] ),
			'transaction_id'      => $tx->transaction_id,
			'amount_poisha'       => (int) $tx->amount_poisha,
			'is_duplicate'        => false, // Duplicates were rejected before insert.
			'order_exists'        => null !== $order || ! empty( $candidates ),
			'order_eligible'      => $order_eligible,
			'order_status'        => $order_status,
			'order_amount_poisha' => $order_amount_poisha,
			'candidate_count'     => $eligible_count,
			'within_period'       => $within_period,
		);
		$result = Omne_MFS_Matcher::evaluate( $ctx );

		$status_map = array(
			'matched'      => 'matched',
			'needs_review' => 'needs_review',
			'rejected'     => 'rejected',
			'duplicate'    => 'duplicate',
		);
		$new_status = isset( $status_map[ $result['decision'] ] ) ? $status_map[ $result['decision'] ] : 'needs_review';

		$update = array(
			'status'       => $new_status,
			'match_result' => implode( ' ', $result['reasons'] ),
		);
		if ( $order ) {
			$update['order_id'] = $order->get_id();
		}
		Omne_MFS_DB::update_transaction( $tx_id, $update );
		Omne_MFS_Logger::audit(
			'transaction_' . $new_status,
			'Transaction ' . $result['decision'] . ': ' . implode( ' ', $result['reasons'] ),
			array( 'transaction_id' => $tx->transaction_id, 'order_id' => $order ? $order->get_id() : 0 )
		);

		// Auto-matching off for this provider => hold for manual review
		// even if the matcher passed (unless an admin reviews it).
		if ( 'matched' === $result['decision'] && empty( $cfg['auto_match'] ) ) {
			Omne_MFS_DB::update_transaction( $tx_id, array( 'status' => 'needs_review', 'match_result' => 'Automatic matching is disabled for this provider. Awaiting manual review.' ) );
			return array( 'decision' => 'needs_review', 'reasons' => array( 'Automatic matching is disabled for this provider.' ) );
		}

		if ( 'matched' === $result['decision'] && $order ) {
			self::handle_matched_order( $order, $tx, $cfg );
		}
		return $result;
	}

	/**
	 * A matched transaction: if auto-completion is explicitly enabled,
	 * complete the order via WC CRUD only. Otherwise leave it on-hold
	 * with a note for the admin to confirm.
	 */
	private static function handle_matched_order( $order, $tx, $cfg ) {
		$order->update_meta_data( '_omne_mfs_transaction_id', $tx->transaction_id );
		$order->update_meta_data( '_omne_mfs_matched_at', current_time( 'mysql' ) );
		$order->add_order_note(
			sprintf(
				/* translators: 1: provider, 2: TrxID, 3: amount. */
				__( 'SMS payment matched: %1$s TrxID %2$s, amount %3$s.', 'omne-mfs' ),
				ucfirst( $tx->provider ),
				$tx->transaction_id,
				Omne_MFS_Amount::format_bdt( $tx->amount_poisha )
			)
		);
		if ( ! empty( $cfg['auto_complete'] ) ) {
			// Only reached after EVERY strict check passed.
			$order->payment_complete( $tx->transaction_id );
			Omne_MFS_Logger::audit( 'order_completed', 'Order marked paid by automatic SMS matching.', array( 'transaction_id' => $tx->transaction_id, 'order_id' => $order->get_id() ) );
		} else {
			$order->update_status(
				'on-hold',
				__( 'SMS payment matched. Awaiting administrator confirmation (automatic completion is disabled).', 'omne-mfs' )
			);
			Omne_MFS_Logger::audit( 'order_on_hold', 'Matched order held for admin confirmation.', array( 'transaction_id' => $tx->transaction_id, 'order_id' => $order->get_id() ) );
		}
		$order->save();
	}

	/**
	 * Manual admin approval from the Transactions screen.
	 * Re-runs the strict matcher; only completes the order if it still
	 * passes every check and the order is still eligible.
	 *
	 * @return true|string True on success, error message on failure.
	 */
	public static function manual_approve( $tx_id ) {
		$tx = Omne_MFS_DB::get_transaction( $tx_id );
		if ( ! $tx || ! $tx->order_id ) {
			return 'No matched order for this transaction.';
		}
		$order = wc_get_order( (int) $tx->order_id );
		if ( ! $order ) {
			return 'Order not found.';
		}
		if ( ! Omne_MFS_Matcher::order_status_is_eligible( $order->get_status() ) ) {
			return 'Order is no longer eligible for payment (status: ' . $order->get_status() . ').';
		}
		$order_amount = Omne_MFS_Amount::order_total_to_poisha( $order->get_total() );
		if ( (int) $tx->amount_poisha !== (int) $order_amount ) {
			return 'Amount does not exactly match the order total.';
		}
		$order->update_meta_data( '_omne_mfs_transaction_id', $tx->transaction_id );
		$order->add_order_note( sprintf( __( 'SMS payment manually approved by administrator. TrxID %s.', 'omne-mfs' ), $tx->transaction_id ) );
		$order->payment_complete( $tx->transaction_id );
		$order->save();
		Omne_MFS_DB::update_transaction( $tx_id, array( 'status' => 'matched', 'match_result' => 'Manually approved by administrator.' ) );
		Omne_MFS_Logger::audit( 'order_completed_manual', 'Order manually approved by administrator.', array( 'transaction_id' => $tx->transaction_id, 'order_id' => $order->get_id() ) );
		return true;
	}

	public static function manual_reject( $tx_id ) {
		$tx = Omne_MFS_DB::get_transaction( $tx_id );
		if ( ! $tx ) {
			return 'Transaction not found.';
		}
		Omne_MFS_DB::update_transaction( $tx_id, array( 'status' => 'rejected', 'match_result' => 'Rejected by administrator.' ) );
		if ( $tx->order_id ) {
			$order = wc_get_order( (int) $tx->order_id );
			if ( $order ) {
				$order->add_order_note( sprintf( __( 'SMS payment rejected by administrator. TrxID %s.', 'omne-mfs' ), $tx->transaction_id ) );
				$order->save();
			}
		}
		Omne_MFS_Logger::audit( 'transaction_rejected', 'Transaction rejected by administrator.', array( 'transaction_id' => $tx->transaction_id, 'order_id' => (int) $tx->order_id ) );
		return true;
	}
}

Omne_MFS_Plugin::init();
