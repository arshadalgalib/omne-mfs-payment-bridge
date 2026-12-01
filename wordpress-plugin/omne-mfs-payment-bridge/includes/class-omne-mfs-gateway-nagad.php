<?php
/** Nagad SMS Payment gateway. @package OMNE_MFS */
if ( ! defined( 'ABSPATH' ) ) {
	exit;
}
class Omne_MFS_Gateway_Nagad extends Omne_MFS_Gateway_Base {
	protected $omne_provider = 'nagad';
	protected function get_provider_label() {
		return 'Nagad';
	}
}
