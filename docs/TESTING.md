# Testing — v1.0.0

## Verified 2026-12-01 (this machine)

- WordPress: `php -l` clean on all 15 PHP files; `php wordpress-plugin/omne-mfs-payment-bridge/tests/run-tests.php` — **50 passed, 0 failed** (amount normalisation incl. both SMS fixtures, HMAC verify/tamper/stale-timestamp, TrxID validation, 17 matcher cases).
- Android: pure-Kotlin parser/money/HMAC code compiled with standalone kotlinc 1.9.24 and the actual JUnit test files run — **OK (25 tests)**, plus a 37-assertion harness. See `android-app/docs/VERIFICATION.md` for the exact commands.

## Still to test (needs live systems — not claimed as done)

1. WordPress: activation + table creation, gateways in classic checkout, TrxID mandatory field, REST pairing/heartbeat/transactions/revoke end-to-end, duplicate 409, replayed nonce, revoked device, HPOS on/off, existing store intact.
2. Android: `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` on a machine with Android SDK 34; install APK, grant RECEIVE_SMS, pair, receive a real bKash and a real Nagad payment SMS and confirm History + WordPress sync.
3. End-to-end: order → customer submits TrxID → SMS arrives → app parses + syncs → WordPress matches exactly one order → manual approve (or auto-complete only if explicitly enabled) → order status correct. Also confirm duplicate, wrong-amount, ambiguous and spoofed-sender cases cannot auto-complete.
4. Offline/reboot: data off → SMS → data on → sync; app killed / phone restarted → queue survives.
