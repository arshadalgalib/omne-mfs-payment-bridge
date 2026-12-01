# Testing

## Runnable now (no WordPress needed)

```bash
php -l omne-mfs-payment-bridge.php
php -l includes/*.php
php tests/run-tests.php
```

`run-tests.php` covers, in plain PHP:
- Amount normalisation to integer poisha (incl. the two user-supplied
  fixtures: Nagad Tk 510.00 / TxnID 743QEM4B and bKash Tk 400.00 /
  TrxID DHA3B6TKY3), float-safety, invalid/negative amounts.
- HMAC signing/verification, tampered-body rejection, timestamp window.
- TrxID normalisation/validation.
- Matcher: exact match, under/overpayment, duplicate, ambiguous
  (0 or 2 candidates), unverified sender/parser, unauthorised device,
  already-paid/cancelled orders, expired transactions, disabled provider.

## Needs a live WordPress + WooCommerce install (not yet done)

- Plugin activation/deactivation, table creation and upgrades (dbDelta).
- Gateways appear in classic checkout; TrxID field is mandatory;
  order goes on-hold with reference + TrxID meta.
- REST: pairing (one-time code), heartbeat, transaction ingest,
  duplicate rejection, invalid signature, replayed nonce, stale
  timestamp, rate limiting, revoked device, config, revoke.
- Matching end-to-end: order -> TrxID -> real SMS -> Android sync ->
  matched / needs-review / rejected, manual approve/reject.
- HPOS enabled + disabled, classic checkout; Checkout Blocks is
  documented as unsupported for the custom TrxID field in v1.0.0.
- Existing store functionality intact (no core/theme changes).

Do not present any of the above as "tested" until run against a real
site. Simulated payloads are not proof of a real SMS flow.
