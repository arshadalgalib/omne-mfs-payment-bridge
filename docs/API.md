# API — /wp-json/omne-mfs/v1/

Base: `https://YOUR-SITE/wp-json/omne-mfs/v1/` (HTTPS required by default).

Auth: device-specific credential issued once at pairing (only its SHA-256 hash is stored in WordPress). Every request is HMAC-SHA256 signed over `timestamp\nnonce\nMETHOD\npath\nsha256(body)`, with a ±300 s timestamp window and single-use nonces (replay protection). Rate limit: 60/min per device. HMAC proves the request came from a paired device — it does **not** prove the SMS came from bKash/Nagad.

| Endpoint | Method | Purpose |
|---|---|---|
| `/device/pair` | POST | Exchange a one-time, 10-minute pairing code (generated in WP admin → Devices) for a device credential. Credential is returned once only. |
| `/device/heartbeat` | POST | Device liveness / last-sync update. |
| `/transactions` | POST | Submit one parsed transaction. Idempotent on provider + normalised TrxID — a duplicate returns 409 and is not re-processed. |
| `/device/config` | GET | Provider enablement, sender IDs, matching window, auto-match/auto-complete flags. |
| `/device/revoke` | POST | Revoke this device (admin can also revoke from WP admin → Devices). |

Transaction payload (parsed fields only — never a raw SMS body): `provider` (`bkash`|`nagad`), `txn_id`, `amount_poisha` (integer), `reference` (Nagad ref, or null for bKash), `sender` (SMS sender ID), `payer_number`, `fee_poisha`, `balance_poisha`, `txn_timestamp`, `parser_version`, `fingerprint` (SHA-256 of sender+body, for dedup/diagnostics).

Full field details and error codes: see `wordpress-plugin/omne-mfs-payment-bridge/README.md` and `includes/class-omne-mfs-api.php`.
