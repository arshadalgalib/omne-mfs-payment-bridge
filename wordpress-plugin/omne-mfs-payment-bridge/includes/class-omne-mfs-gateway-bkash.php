<?php
/** bKash SMS Payment gateway. @package OMNE_MFS */
if ( ! defined( 'ABSPATH' ) ) {
	exit;
}
class Omne_MFS_Gateway_Bkash extends Omne_MFS_Gateway_Base {
	protected $omne_provider = 'bkash';
	protected function get_provider_label() {
		return 'bKash';
	}
}
