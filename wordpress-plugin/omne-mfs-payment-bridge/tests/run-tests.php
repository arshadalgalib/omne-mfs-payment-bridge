<?php
/**
 * Plain-PHP tests for the pure (WordPress-free) classes:
 * Omne_MFS_Amount, Omne_MFS_Security, Omne_MFS_Matcher.
 *
 * Run:  php tests/run-tests.php
 * No WordPress, WooCommerce, database or network needed.
 *
 * What this does NOT test (needs a live WP/Woo install — see TESTING.md):
 * gateways, REST endpoints, admin screens, order completion, HPOS.
 */
if ( PHP_SAPI !== 'cli' ) {
	exit( 'Run from the command line: php tests/run-tests.php' );
}
define( 'ABSPATH', __DIR__ . '/../' );
require __DIR__ . '/../includes/class-omne-mfs-amount.php';
require __DIR__ . '/../includes/class-omne-mfs-security.php';
require __DIR__ . '/../includes/class-omne-mfs-matcher.php';

$passed = 0;
$failed = 0;
function check( $name, $actual, $expected ) {
	global $passed, $failed;
	if ( $actual === $expected ) {
		$passed++;
		echo "PASS: $name\n";
	} else {
		$failed++;
		echo "FAIL: $name — expected " . var_export( $expected, true ) . ", got " . var_export( $actual, true ) . "\n";
	}
}
function check_true( $name, $actual ) { check( $name, (bool) $actual, true ); }
function check_false( $name, $actual ) { check( $name, (bool) $actual, false ); }

// --- Amount: integer poisha, never float -------------------------------
check( 'amount 510.00 -> 51000 poisha', Omne_MFS_Amount::to_poisha( '510.00' ), 51000 );
check( 'amount Tk 510.00 -> 51000', Omne_MFS_Amount::to_poisha( 'Tk 510.00' ), 51000 );
check( 'amount 400.00 -> 40000 (bKash fixture)', Omne_MFS_Amount::to_poisha( '400.00' ), 40000 );
check( 'amount 18,171.06 -> 1817106 (comma balance)', Omne_MFS_Amount::to_poisha( '18,171.06' ), 1817106 );
check( 'amount 510.47 -> 51047', Omne_MFS_Amount::to_poisha( '510.47' ), 51047 );
check( 'amount 510 -> 51000', Omne_MFS_Amount::to_poisha( '510' ), 51000 );
check( 'amount 0 -> null (not >0)', Omne_MFS_Amount::to_poisha( '0.00' ), null );
check( 'amount negative -> null', Omne_MFS_Amount::to_poisha( '-10.00' ), null );
check( 'amount abc -> null', Omne_MFS_Amount::to_poisha( 'abc' ), null );
check( 'amount empty -> null', Omne_MFS_Amount::to_poisha( '' ), null );
check( 'amount 10.005 -> null (3dp)', Omne_MFS_Amount::to_poisha( '10.005' ), null );
check( 'order total 510.00 float -> 51000', Omne_MFS_Amount::order_total_to_poisha( 510.00 ), 51000 );
check( 'format 51000 -> 510.00', Omne_MFS_Amount::format_poisha( 51000 ), '510.00' );
check_true( 'amount equals exact', Omne_MFS_Amount::equals( 51000, 51000 ) );
check_false( 'amount differs by 1 poisha', Omne_MFS_Amount::equals( 51000, 51001 ) );

// --- Security: HMAC, timestamp, TrxID ---------------------------------
$key = Omne_MFS_Security::secret_to_key( 'test-secret' );
$sig = Omne_MFS_Security::sign( $key, 'device-1', '1700000000', 'nonce-1', '{"a":1}' );
check_true( 'HMAC verifies', Omne_MFS_Security::verify_signature( $key, 'device-1', '1700000000', 'nonce-1', '{"a":1}', $sig ) );
check_false( 'HMAC fails on tampered body', Omne_MFS_Security::verify_signature( $key, 'device-1', '1700000000', 'nonce-1', '{"a":2}', $sig ) );
check_false( 'HMAC fails on wrong key', Omne_MFS_Security::verify_signature( 'other-key', 'device-1', '1700000000', 'nonce-1', '{"a":1}', $sig ) );
check_false( 'HMAC fails on empty signature', Omne_MFS_Security::verify_signature( $key, 'device-1', '1700000000', 'nonce-1', '{"a":1}', '' ) );
check_true( 'timestamp now is valid', Omne_MFS_Security::timestamp_is_valid( time(), time() ) );
check_true( 'timestamp +299s valid', Omne_MFS_Security::timestamp_is_valid( time() + 299, time() ) );
check_false( 'timestamp +301s stale', Omne_MFS_Security::timestamp_is_valid( time() + 301, time() ) );
check_false( 'timestamp -3600 stale', Omne_MFS_Security::timestamp_is_valid( time() - 3600, time() ) );
check( 'TrxID normalised', Omne_MFS_Security::normalise_trxid( ' dha3b6tky3 ' ), 'DHA3B6TKY3' );
check_true( 'TrxID DHA3B6TKY3 valid (bKash fixture)', Omne_MFS_Security::trxid_is_valid( 'DHA3B6TKY3' ) );
check_true( 'TrxID 743QEM4B valid (Nagad fixture)', Omne_MFS_Security::trxid_is_valid( '743QEM4B' ) );
check_false( 'TrxID too short invalid', Omne_MFS_Security::trxid_is_valid( 'AB' ) );
check_false( 'TrxID with space invalid', Omne_MFS_Security::trxid_is_valid( 'ABC 123' ) );
check_true( 'provider bkash valid', Omne_MFS_Security::provider_is_valid( 'bkash' ) );
check_false( 'provider rocket invalid', Omne_MFS_Security::provider_is_valid( 'rocket' ) );
check( 'secret_to_key is sha256 hex', strlen( Omne_MFS_Security::secret_to_key( 'x' ) ), 64 );

// --- Matcher: strict, all-or-nothing ------------------------------------
function base_ctx() {
	return array(
		'device_authorized' => true, 'provider_enabled' => true,
		'sender_verified' => true, 'parser_verified' => true,
		'transaction_id' => 'DHA3B6TKY3', 'amount_poisha' => 40000,
		'is_duplicate' => false, 'order_exists' => true,
		'order_eligible' => true, 'order_status' => 'on-hold',
		'order_amount_poisha' => 40000, 'candidate_count' => 1,
		'within_period' => true,
	);
}
check( 'matcher: exact match -> matched', Omne_MFS_Matcher::evaluate( base_ctx() )['decision'], 'matched' );
check_true( 'matcher: exact match allows auto-complete check', Omne_MFS_Matcher::evaluate( base_ctx() )['auto_complete_allowed'] );

$c = base_ctx(); $c['amount_poisha'] = 39900;
check( 'matcher: underpayment -> needs_review', Omne_MFS_Matcher::evaluate( $c )['decision'], 'needs_review' );
$c = base_ctx(); $c['amount_poisha'] = 40100;
check( 'matcher: overpayment -> needs_review', Omne_MFS_Matcher::evaluate( $c )['decision'], 'needs_review' );
$c = base_ctx(); $c['is_duplicate'] = true;
check( 'matcher: duplicate -> duplicate', Omne_MFS_Matcher::evaluate( $c )['decision'], 'duplicate' );
$c = base_ctx(); $c['candidate_count'] = 2;
check( 'matcher: 2 candidates -> needs_review', Omne_MFS_Matcher::evaluate( $c )['decision'], 'needs_review' );
$c = base_ctx(); $c['candidate_count'] = 0; $c['order_exists'] = false;
check( 'matcher: no order -> needs_review (not matched)', Omne_MFS_Matcher::evaluate( $c )['decision'], 'needs_review' );
$c = base_ctx(); $c['sender_verified'] = false;
check( 'matcher: unverified sender -> rejected', Omne_MFS_Matcher::evaluate( $c )['decision'], 'rejected' );
$c = base_ctx(); $c['parser_verified'] = false;
check( 'matcher: unverified parser -> rejected', Omne_MFS_Matcher::evaluate( $c )['decision'], 'rejected' );
$c = base_ctx(); $c['device_authorized'] = false;
check( 'matcher: unauthorised device -> rejected', Omne_MFS_Matcher::evaluate( $c )['decision'], 'rejected' );
$c = base_ctx(); $c['order_eligible'] = false; $c['order_status'] = 'completed';
check( 'matcher: already-paid order -> rejected', Omne_MFS_Matcher::evaluate( $c )['decision'], 'rejected' );
$c = base_ctx(); $c['order_eligible'] = false; $c['order_status'] = 'cancelled';
check( 'matcher: cancelled order -> rejected', Omne_MFS_Matcher::evaluate( $c )['decision'], 'rejected' );
$c = base_ctx(); $c['within_period'] = false;
check( 'matcher: expired -> needs_review', Omne_MFS_Matcher::evaluate( $c )['decision'], 'needs_review' );
$c = base_ctx(); $c['provider_enabled'] = false;
check( 'matcher: provider disabled -> needs_review', Omne_MFS_Matcher::evaluate( $c )['decision'], 'needs_review' );
$c = base_ctx(); $c['transaction_id'] = '';
check( 'matcher: missing TrxID -> needs_review', Omne_MFS_Matcher::evaluate( $c )['decision'], 'needs_review' );

check_true( 'status on-hold eligible', Omne_MFS_Matcher::order_status_is_eligible( 'on-hold' ) );
check_true( 'status pending eligible', Omne_MFS_Matcher::order_status_is_eligible( 'pending' ) );
check_false( 'status completed not eligible', Omne_MFS_Matcher::order_status_is_eligible( 'completed' ) );
check_false( 'status wc-completed not eligible', Omne_MFS_Matcher::order_status_is_eligible( 'wc-completed' ) );

echo "\n$passed passed, $failed failed.\n";
exit( $failed > 0 ? 1 : 0 );
