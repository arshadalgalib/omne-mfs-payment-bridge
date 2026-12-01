# OMNEVERVE MFS SMS Payment Bridge — WordPress Plugin

SMS-based bKash / Nagad payment monitoring and WooCommerce payment
matching. An Android app on the store phone parses incoming payment
SMS and sends *parsed transaction data only* to this plugin, which
matches it to WooCommerce orders under strict rules.

> **Security limit, read first:** SMS-based matching is not equivalent
> to official payment-provider verification. SMS sender information or
> content may be spoofed or the device may be compromised. Enable
> automatic order payment completion only after evaluating and
> accepting this risk.
>
> Automatic completion is **OFF by default**. Matched orders stay
> on-hold for administrator confirmation unless you explicitly enable
> it.

## What this plugin does / does not do

- **Does:** adds bKash SMS Payment and Nagad SMS Payment gateways,
  collects a mandatory TrxID at checkout, receives HMAC-signed
  transactions from a paired Android device, matches them strictly,
  and lets an admin approve/reject ambiguous ones.
- **Does not:** talk to bKash/Nagad APIs, verify a payment with the
  provider, parse SMS on the server (the Android app parses; the
  server only validates the parsed payload), or store raw SMS bodies
  by default.

## Requirements

- WordPress 6.0+, PHP 7.4+, WooCommerce 7.0+ (tested up to 9.0).
- HTTPS on the site (required by default for the API).
- Classic (shortcode) checkout for the full flow.

### Checkout Blocks — limitation (honest)

v1.0.0 supports **classic checkout** fully. In Checkout Blocks the
gateway appears, but the custom TrxID field and detailed instructions
are classic-checkout fields and are **not** rendered by Blocks.
Blocks support needs a separate Blocks payment-method integration
(`registerPaymentMethod` + JS) and is a documented follow-up, not
included here. Use classic checkout for now.

## Install

1. Zip this folder (`omne-mfs-payment-bridge/`) — or use the
   plugin ZIP built from the repo — and upload it in
   **Plugins → Add New → Upload**, then Activate.
   Or copy the folder to `wp-content/plugins/` and activate.
2. Activation creates four tables:
   `wp_omne_mfs_transactions`, `wp_omne_mfs_devices`,
   `wp_omne_mfs_events`, `wp_omne_mfs_nonces`
   (prefix follows your site). Upgrades use `dbDelta()` and are safe
   to re-run. Deactivation keeps data; deletion (uninstall) drops
   the tables.
3. No WordPress core, WooCommerce core or theme files are modified.
   HPOS is declared compatible; orders are only touched via
   WooCommerce CRUD (`wc_get_order()`, `$order->payment_complete()`,
   order meta/notes) — never by direct SQL on order tables.

## Configure

**MFS Bridge → Settings** (per provider, bKash and Nagad):

- Enable/disable, receiving account number, display name,
  instructions, min/max amount, payment expiry.
- **Verified SMS sender ID(s)** — comma-separated, exactly as shown
  on the store phone. **Left empty by default on purpose.** No
  sender IDs are hardcoded in this plugin; a wrong or guessed sender
  list either blocks real payments or admits spoofed ones. Enter the
  sender ID you actually see, test it, and only then rely on it.
  With no sender list configured, automatic matching will not run.
- Automatic transaction matching (on by default) and automatic
  order completion (**off by default**, with the warning above).
- General: matching window (default 72 h), retention (default
  365 days, 0 = keep forever), rate limit, debug logging.

The same settings are also editable per-gateway under
**WooCommerce → Settings → Payments**; the plugin settings page is
the single place for matching/security settings.

### Receiving account

Enter your own receiving account number in Settings. It is never
hardcoded. If a personal account cannot legally/contractually be
used for business collection, use an authorised account instead —
this plugin implements no workaround for provider rules.

## Pairing the Android app

1. **MFS Bridge → Devices → Generate pairing code.** The code is
   shown once and is valid for 10 minutes.
2. In the Android app enter the site URL and the pairing code.
3. The site validates the code (once only), registers the device,
   and returns a device ID + secret **once**. The app must store
   the secret in Keystore-backed storage.
4. WordPress stores **only** `hash('sha256', secret)` — never the
   secret itself. The HMAC signing key is that hash. Treat any
   suspected database breach as a compromise and revoke devices.
5. Revoke any time: **Devices → Revoke**, or from the app
   (`POST /device/revoke`).

## REST API — `/wp-json/omne-mfs/v1/`

| Endpoint | Auth | Purpose |
|---|---|---|
| `POST /device/pair` | pairing code | One-time pairing → device credential |
| `POST /device/heartbeat` | HMAC | Liveness, updates last sync |
| `POST /transactions` | HMAC | Idempotent transaction ingest |
| `GET /device/config` | HMAC | Enabled providers, sender IDs, matching window |
| `POST /device/revoke` | HMAC | Device self-revocation |

Authenticated requests send headers `X-OMNE-Device-Id`,
`X-OMNE-Timestamp` (Unix seconds, ±300 s), `X-OMNE-Nonce`
(single-use), `X-OMNE-Signature`:
`HMAC-SHA256(signing_key, device_id + "\n" + timestamp + "\n" +
nonce + "\n" + raw_body)`, where `signing_key =
hash('sha256', secret)` (hex). See
`includes/class-omne-mfs-security.php`.

`POST /transactions` body (JSON):

```json
{
  "provider": "bkash",
  "transaction_id": "DHA3B6TKY3",
  "amount": "400.00",
  "sender": "<sender ID as configured>",
  "reference": "OMNE-123-XXXX",
  "parser_version": "bkash/1",
  "parser_verified": true,
  "received_at": "2026-08-10 13:44:00",
  "fingerprint": "<device-side message fingerprint>"
}
```

Only SMS the app's verified incoming-credit parser recognised are
sent (`parser_verified: true`). Unknown formats stay on the phone.

## Matching rules (strict — all must pass)

1. Device paired and authorised (not revoked).
2. Provider enabled.
3. SMS sender matches a configured, tested sender ID.
4. Verified incoming-credit parser.
5. TrxID present and well-formed.
6. Amount valid and > 0.
7. TrxID never processed before (DB unique constraint on
   provider + normalised TrxID, plus an idempotency check).
8. Order exists and is eligible (`pending` / `on-hold` / `failed`
   only — not cancelled, refunded or already paid).
9. Received amount **exactly** equals the order total, in integer
   poisha (no float comparison).
10. Customer-submitted TrxID or unique order reference identifies
    **exactly one** eligible order.
11. Transaction within the configured matching window.

Never amount-only. Never one TrxID to multiple orders. A
customer-submitted TrxID is a hint, not proof — it must match the
incoming transaction data.

Outcomes: `received`, `matched`, `needs_review`, `rejected`,
`duplicate`, `unmatched`, `failed`. Ambiguous, partial, over- and
underpayments go to **Needs review** and are never auto-completed.
Every decision is written to the audit trail
(`wp_omne_mfs_events`, viewable via the Transactions screen).

## Checkout flow

1. Customer picks bKash/Nagad, sees the receiving account,
   instructions and exact amount.
2. Customer sends money, then enters the TrxID (mandatory).
3. Order is placed **on-hold** with the TrxID, provider and a unique
   reference (`OMNE-<order>-<random>`) in order meta. It is **not**
   marked paid at this point.
4. When the SMS arrives, the app sends the parsed transaction; the
   plugin matches it. If auto-completion is off (default), the order
   stays on-hold for admin confirmation.

## Admin

- **Overview:** matched / pending / needs-review / unmatched /
  rejected / duplicate counts, total received, per-provider totals,
  device status and last sync.
- **Transactions:** search (TrxID/reference/sender), filter by
  status/provider, pagination, and Approve/Reject for manual review.
  Approve re-runs the strict checks before calling
  `$order->payment_complete()`.
- **Devices:** pairing-code generation, paired devices, last sync,
  revocation.
- **Settings:** as above.

## Verified SMS fixtures (user-supplied, 2026-12-01)

These are the only SMS formats treated as verified in this project.
They are fixtures for the **Android** parsers; the server does not
parse SMS, it validates the parsed payload (amount/TrxID) against
them in tests.

- Nagad — `Money Received. Amount: Tk 510.00 Sender: 01600000000
  Ref: Demo TxnID: 743QEM4B Balance: Tk 510.47 30/06/2025 21:34`
- bKash — `You have received Tk 400.00 from 01700000000. Fee Tk 0.00.
  Balance Tk 18,171.06. TrxID DHA3B6TKY3 at 10/08/2026 13:44`

Do not invent other formats. If a real SMS does not match a verified
parser, the app must classify it as unsupported and not send it.

## Tests

```bash
php -l omne-mfs-payment-bridge.php && php -l includes/*.php
php tests/run-tests.php
```

See `tests/TESTING.md` for what is covered in plain PHP and what
still needs a live WordPress/WooCommerce install (activation,
gateways, REST, end-to-end matching, HPOS, Blocks).

## Troubleshooting

- **Transactions stuck in "needs_review":** check the Result column
  — it names the failing condition (amount mismatch, no/ambiguous
  order, unverified sender, expired, …).
- **"Sender does not match":** the sender ID in Settings must match
  the SMS sender exactly; check the phone, not a guess.
- **Duplicate:** the TrxID was already processed; the API returns
  the existing status and does not re-pay.
- **Auth failures:** logged in the events table; check device status
  (revoked?), clock skew (>5 min), and that the secret was stored
  correctly at pairing.
- **No gateway at checkout:** check the gateway is enabled in
  WooCommerce → Payments and that WooCommerce is active.
