<?php
/**
 * Shared gateway logic for bKash / Nagad SMS payments.
 *
 * Checkout Blocks: NOT supported for the custom TrxID field and the
 * detailed payment instructions in this version. The gateway WILL
 * appear in Checkout Blocks, but the TrxID field is a classic-checkout
 * field. Use classic (shortcode) checkout for the full flow — see
 * README.md "Checkout Blocks limitation". If Blocks support is needed,
 * it requires a separate Blocks payment-method integration
 * (registerPaymentMethod + JS), which is a documented follow-up, not
 * silently faked here.
 *
 * @package OMNE_MFS
 */

if ( ! defined( 'ABSPATH' ) ) {
	exit;
}

abstract class Omne_MFS_Gateway_Base extends WC_Payment_Gateway {

	/** Provider slug: 'bkash' or 'nagad'. Set by the child class. */
	protected $omne_provider = '';

	public function __construct() {
		$cfg = Omne_MFS_Settings::get_provider( $this->omne_provider );

		$this->id                 = 'omne_mfs_' . $this->omne_provider;
		$this->method_title       = $this->get_provider_label() . ' SMS Payment';
		$this->method_description = sprintf(
			/* translators: %s: provider name. */
			__( 'Pay with %s (Send Money) and enter the transaction ID. The store matches the payment from the SMS received on the store phone. SMS matching is not official provider verification.', 'omne-mfs' ),
			$this->get_provider_label()
		);
		$this->has_fields = true;
		$this->supports   = array( 'products' );

		$this->init_form_fields();
		$this->init_settings();

		$this->title       = ! empty( $this->settings['title'] ) ? $this->settings['title'] : $this->method_title;
		$this->description = ! empty( $this->settings['description'] ) ? $this->settings['description'] : '';
		$this->enabled     = isset( $this->settings['enabled'] ) ? $this->settings['enabled'] : 'no';

		add_action( 'woocommerce_update_options_payment_gateways_' . $this->id, array( $this, 'process_admin_options' ) );
	}

	abstract protected function get_provider_label();

	public function init_form_fields() {
		$cfg = Omne_MFS_Settings::get_provider( $this->omne_provider );
		$this->form_fields = array(
			'enabled'        => array(
				'title'   => __( 'Enable/Disable', 'omne-mfs' ),
				'type'    => 'checkbox',
				'label'   => sprintf( __( 'Enable %s SMS Payment', 'omne-mfs' ), $this->get_provider_label() ),
				'default' => 'no',
			),
			'title'          => array(
				'title'       => __( 'Title', 'omne-mfs' ),
				'type'        => 'text',
				'description' => __( 'Title shown at checkout.', 'omne-mfs' ),
				'default'     => $this->get_provider_label() . ' SMS Payment',
			),
			'description'    => array(
				'title'       => __( 'Description', 'omne-mfs' ),
				'type'        => 'textarea',
				'description' => __( 'Short description shown at checkout.', 'omne-mfs' ),
				'default'     => '',
			),
			'account_number' => array(
				'title'       => __( 'Receiving account number', 'omne-mfs' ),
				'type'        => 'text',
				'description' => __( 'The account number customers send money to. Never hardcode it — enter it here.', 'omne-mfs' ),
				'default'     => isset( $cfg['account_number'] ) ? $cfg['account_number'] : '',
			),
			'display_name'   => array(
				'title'       => __( 'Account display name', 'omne-mfs' ),
				'type'        => 'text',
				'default'     => isset( $cfg['display_name'] ) ? $cfg['display_name'] : '',
			),
			'instructions'   => array(
				'title'       => __( 'Payment instructions', 'omne-mfs' ),
				'type'        => 'textarea',
				'description' => __( 'Shown at checkout. Explain Send Money, the exact amount, and entering the TrxID.', 'omne-mfs' ),
				'default'     => isset( $cfg['instructions'] ) ? $cfg['instructions'] : '',
			),
			'min_amount'     => array(
				'title'       => __( 'Minimum amount (BDT)', 'omne-mfs' ),
				'type'        => 'number',
				'default'     => '',
			),
			'max_amount'     => array(
				'title'       => __( 'Maximum amount (BDT)', 'omne-mfs' ),
				'type'        => 'number',
				'default'     => '',
			),
			'expiry_hours'   => array(
				'title'       => __( 'Payment expiry (hours)', 'omne-mfs' ),
				'type'        => 'number',
				'description' => __( 'After this, the pending order is treated as expired for matching.', 'omne-mfs' ),
				'default'     => 24,
			),
			'auto_match'     => array(
				'title'   => __( 'Automatic transaction matching', 'omne-mfs' ),
				'type'    => 'checkbox',
				'label'   => __( 'Automatically try to match incoming SMS transactions to orders', 'omne-mfs' ),
				'default' => 'yes',
			),
			'auto_complete'  => array(
				'title'       => __( 'Automatic order completion', 'omne-mfs' ),
				'type'        => 'checkbox',
				'label'       => __( 'Automatically mark matched orders as paid', 'omne-mfs' ),
				'description' => Omne_MFS_Settings::auto_complete_warning(),
				'default'     => 'no',
			),
			'sender_ids'     => array(
				'title'       => __( 'Verified SMS sender ID(s)', 'omne-mfs' ),
				'type'        => 'text',
				'description' => __( 'Comma-separated sender IDs exactly as shown on the store phone. Leave empty until verified — with no sender list, automatic matching will not run.', 'omne-mfs' ),
				'default'     => isset( $cfg['sender_ids'] ) ? $cfg['sender_ids'] : '',
			),
		);
	}

	/** Checkout display: account, instructions, amount, reference, TrxID field. */
	public function payment_fields() {
		$cfg = Omne_MFS_Settings::get_provider( $this->omne_provider );
		// Prefer gateway settings (the WooCommerce settings screen) and
		// fall back to the plugin settings page — both are admin-entered.
		$account = ! empty( $this->settings['account_number'] ) ? $this->settings['account_number'] : $cfg['account_number'];
		$name    = ! empty( $this->settings['display_name'] ) ? $this->settings['display_name'] : $cfg['display_name'];
		$instr   = ! empty( $this->settings['instructions'] ) ? $this->settings['instructions'] : $cfg['instructions'];
		$total   = WC()->cart ? WC()->cart->get_total( 'edit' ) : '';

		echo '<div class="omne-mfs-checkout">';
		if ( $instr ) {
			echo '<p>' . wp_kses_post( nl2br( esc_html( $instr ) ) ) . '</p>';
		}
		if ( $account ) {
			echo '<p><strong>' . esc_html__( 'Send money to:', 'omne-mfs' ) . '</strong> ' . esc_html( $account );
			if ( $name ) {
				echo ' (' . esc_html( $name ) . ')';
			}
			echo '</p>';
		}
		if ( '' !== $total ) {
			echo '<p><strong>' . esc_html__( 'Exact amount:', 'omne-mfs' ) . '</strong> ' . esc_html( wc_price( $total ) ) . '</p>';
		}
		echo '<p>' . esc_html__( 'After sending, enter the transaction ID (TrxID) from your payment confirmation below. A unique order reference will be shown on the thank-you page — include it in the transfer reference if your payment method supports a reference field.', 'omne-mfs' ) . '</p>';
		echo '<p class="form-row form-row-wide"><label for="omne_mfs_trxid">' . esc_html__( 'Transaction ID (TrxID) *', 'omne-mfs' ) . '</label>';
		echo '<input type="text" id="omne_mfs_trxid" name="omne_mfs_trxid" class="input-text" autocomplete="off" required placeholder="e.g. DHA3B6TKY3" /></p>';
		echo '</div>';
	}

	public function validate_fields() {
		$trxid = isset( $_POST['omne_mfs_trxid'] ) ? Omne_MFS_Security::normalise_trxid( wp_unslash( $_POST['omne_mfs_trxid'] ) ) : ''; // phpcs:ignore WordPress.Security.NonceVerification.Missing
		if ( '' === $trxid ) {
			wc_add_notice( __( 'Please enter the transaction ID (TrxID) of your payment.', 'omne-mfs' ), 'error' );
			return false;
		}
		if ( ! Omne_MFS_Security::trxid_is_valid( $trxid ) ) {
			wc_add_notice( __( 'The transaction ID looks invalid. Please check it and try again.', 'omne-mfs' ), 'error' );
			return false;
		}
		return true;
	}

	public function process_payment( $order_id ) {
		$order = wc_get_order( $order_id );
		if ( ! $order ) {
			return array( 'result' => 'failure' );
		}
		$trxid = isset( $_POST['omne_mfs_trxid'] ) ? Omne_MFS_Security::normalise_trxid( wp_unslash( $_POST['omne_mfs_trxid'] ) ) : ''; // phpcs:ignore WordPress.Security.NonceVerification.Missing
		if ( '' === $trxid || ! Omne_MFS_Security::trxid_is_valid( $trxid ) ) {
			wc_add_notice( __( 'Please enter a valid transaction ID (TrxID).', 'omne-mfs' ), 'error' );
			return array( 'result' => 'failure' );
		}

		// Unique order reference, generated at order creation (see main
		// plugin file hook) and stored as order meta. Fallback here.
		$reference = $order->get_meta( '_omne_mfs_reference', true );
		if ( ! $reference ) {
			$reference = Omne_MFS_Plugin::generate_reference( $order_id );
			$order->update_meta_data( '_omne_mfs_reference', $reference );
		}
		$order->update_meta_data( '_omne_mfs_customer_trxid', $trxid );
		$order->update_meta_data( '_omne_mfs_provider', $this->omne_provider );
		$order->update_meta_data( '_omne_mfs_trxid_submitted_at', current_time( 'mysql' ) );

		$order->update_status(
			'on-hold',
			sprintf(
				/* translators: 1: provider, 2: TrxID, 3: reference. */
				__( 'Awaiting %1$s SMS payment verification. Customer TrxID: %2$s. Order reference: %3$s.', 'omne-mfs' ),
				$this->get_provider_label(),
				$trxid,
				$reference
			)
		);
		$order->save();

		Omne_MFS_Logger::audit(
			'trxid_submitted',
			'Customer submitted TrxID for order.',
			array( 'transaction_id' => $trxid, 'order_id' => $order_id )
		);

		// Do NOT mark as paid here. Payment is only completed by the
		// matching engine (or manual admin approval) after the SMS arrives.
		return array(
			'result'   => 'success',
			'redirect' => $this->get_return_url( $order ),
		);
	}
}
