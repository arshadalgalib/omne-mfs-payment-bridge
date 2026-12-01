# OMNEVERVE MFS SMS Payment Bridge

SMS-based payment monitoring and automatic WooCommerce payment matching for bKash and Nagad — without requiring customers to upload payment screenshots.

> **Important:** SMS-based matching is **not** equivalent to official payment-provider verification. SMS sender information or content may be spoofed or the device may be compromised. Automatic order payment completion is **off by default** — enable it only after evaluating and accepting this risk.

## What this is

1. **Android app** (`android-app/`) — *OMNEVERVE Payment Monitor*. Detects incoming bKash/Nagad credit SMS on your own phone, parses the transaction, stores it locally in Room, and syncs only the parsed transaction to WordPress over a signed API. `RECEIVE_SMS` only. No inbox upload, no PINs/OTPs/passwords.
2. **WordPress plugin** (`wordpress-plugin/omne-mfs-payment-bridge/`) — WooCommerce bKash/Nagad SMS payment gateways, secure device pairing + HMAC REST API, strict transaction matching, admin dashboard and manual review. HPOS-compatible, classic checkout supported.

## Repository layout

```
omne-mfs-payment-bridge/
├── android-app/                  # Kotlin Android Studio project
│   ├── README.md
│   └── docs/VERIFICATION.md      # what was actually tested, and what was not
├── wordpress-plugin/
│   ├── omne-mfs-payment-bridge/  # plugin source (install this folder)
│   └── omne-mfs-payment-bridge.zip  # installable ZIP — built locally, see note below
└── docs/
    ├── API.md
    └── TESTING.md
```

## Verified SMS fixtures (parser v1)

These are the **only** SMS formats the parsers accept. They came from user-supplied samples on 2026-12-01. Do not add a format without a new verified sample.

**Nagad** — `Money Received. Amount: Tk 510.00 / Sender: 01600000000 / Ref: Demo / TxnID: 743QEM4B / Balance: Tk 510.47 / 30/06/2025 21:34`
→ 51000 poisha, TxnID `743QEM4B`, ref `Demo`

**bKash** — `You have received Tk 400.00 from 01700000000. Fee Tk 0.00. Balance Tk 18,171.06. TrxID DHA3B6TKY3 at 10/08/2026 13:44`
→ 40000 poisha, TrxID `DHA3B6TKY3`, no reference field (bKash Send Money carries none — matching uses the customer-submitted TrxID + exact amount)

## Matching rules (strict — all must pass)

Paired/authorized device · provider enabled · verified sender ID · verified incoming-credit parser · TrxID present · amount > 0 and **exactly** equal in poisha · TrxID never used before · exactly one eligible order · within the matching window. Never amount-only, never one TrxID to multiple orders. Under/overpayment, ambiguous, expired, cancelled or already-paid orders go to manual review, never auto-complete.

Sender IDs are **empty by default** — nothing is hardcoded. Enter the exact sender ID you see on your phone in the plugin settings, otherwise auto-matching will not run.

## Quick start

**WordPress:** Upload `wordpress-plugin/omne-mfs-payment-bridge.zip` (or the plugin folder) via Plugins → Add New → Upload, activate, then go to **OMNE MFS → Settings**: enable bKash/Nagad, set each receiving account number, instructions, min/max, expiry, and sender IDs. Orders are placed **on-hold** until matched.

**Android:** Open `android-app/` in Android Studio, run `./gradlew testDebugUnitTest`, then `./gradlew assembleDebug`. Install the APK on your own phone (private sideload — Play Store SMS-permission approval is not guaranteed), grant `RECEIVE_SMS`, enter your site URL, and pair with the one-time code from **OMNE MFS → Devices** in WordPress.

Full install, pairing, API and testing instructions: `android-app/README.md`, `wordpress-plugin/omne-mfs-payment-bridge/README.md`, `docs/API.md`, `docs/TESTING.md`.

## What was verified on 2026-12-01 (v1.0.0)

- WordPress plugin: `php -l` clean on all 15 PHP files; `php tests/run-tests.php` — **50 passed, 0 failed** (amounts, HMAC, matcher cases).
- Android parsers: standalone Kotlin/JUnit run of the actual parser + test files — **25/25 tests passed**, plus a 37-assertion harness, both fixtures field-by-field.

## What was NOT verified yet

- No live WordPress/WooCommerce site test (activation, checkout, REST end-to-end, HPOS on/off).
- No Gradle build / APK here — this machine has no Android SDK 34. Run `./gradlew assembleDebug` on a developer machine.
- No real SMS, real device, or real payment end-to-end. Real sender IDs may differ by operator — confirm them on your phone.
- **Checkout Blocks is unsupported in v1.0.0** for the custom TrxID field/instructions; classic checkout is supported.

## Notes on this repo

- The Gradle wrapper JAR (`android-app/gradle/wrapper/gradle-wrapper.jar`) and the plugin ZIP are binary files and are **not** pushed by the snapshot tool used for the first upload; the wrapper JAR can be restored by Gradle/Android Studio, and the ZIP can be rebuilt from `wordpress-plugin/omne-mfs-payment-bridge/` with `zip -r ../omne-mfs-payment-bridge.zip omne-mfs-payment-bridge`.
- Never hardcode receiving account numbers, credentials, or secrets. All are configured in WordPress settings / the Android app.
