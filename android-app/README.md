# OMNEVERVE Payment Monitor — Android App

Native Kotlin Android app for the **OMNEVERVE MFS SMS Payment Bridge**.
It detects incoming bKash / Nagad payment SMS on the owner's phone, parses
them locally, stores them in a durable offline queue (Room), and syncs only
the parsed transaction fields to WordPress over an HMAC-signed HTTPS API.

- App name: **OMNEVERVE Payment Monitor**
- Package: `com.omneverse.mfspaymentbridge`
- Min SDK 26, target/compile SDK 34, Kotlin 1.9.24, Jetpack Compose (Material 3)
- Stack: Room, WorkManager, Retrofit + OkHttp, DataStore, Android Keystore
  (via EncryptedSharedPreferences), Jetpack Compose

## What it does

```
bKash/Nagad SMS → SmsReceiver → verified parser → Room (PENDING)
              → WorkManager (online, exponential backoff) → WordPress
              → /wp-json/omne-mfs/v1/transactions (HMAC-signed, idempotent)
```

- **Dashboard:** connection / pairing status, bKash & Nagad monitoring,
  today's transactions and amount, matched / unmatched, pending / failed
  sync, last sync and last heartbeat.
- **History:** every parsed transaction (amount, TrxID, sender, ref,
  sync + matching status, error, retries) and local-only diagnostics for
  unsupported SMS.
- **Settings:** site URL, one-time pairing code, provider toggles, sender
  allow-lists, auto-sync, test connection, revoke & unlink.

## Permissions — deliberately minimal

| Permission | Why |
|---|---|
| `RECEIVE_SMS` | Only permission needed: detect incoming payment SMS. |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Sync to WordPress. |
| `RECEIVE_BOOT_COMPLETED` | Re-enqueue sync after reboot. |
| `POST_NOTIFICATIONS` | Optional status notifications (Android 13+). |

**Not requested:** `READ_SMS`, `SEND_SMS`, `WRITE_SMS`. The app never
reads the inbox, never sends SMS, and is never the default SMS handler.

## Verified SMS formats (parser v1)

Only these two user-supplied formats are accepted. Anything else is
`Unsupported` (kept locally for diagnostics, never uploaded) or `Rejected`
(outgoing / debit / cash-out / recharge / OTP / promo).

**Nagad** — expected: amount 51000 poisha, sender 01600000000, ref `Demo`,
TxnID `743QEM4B`, balance 51047 poisha, 2025-06-30 21:34
```
Money Received.
Amount: Tk 510.00
Sender: 01600000000
Ref: Demo
TxnID: 743QEM4B
Balance: Tk 510.47
30/06/2025 21:34
```

**bKash** — expected: amount 40000 poisha, sender 01700000000, fee 0,
balance 1817106 poisha, TrxID `DHA3B6TKY3`, 2026-08-10 13:44
```
You have received Tk 400.00 from 01700000000. Fee Tk 0.00.
Balance Tk 18,171.06. TrxID DHA3B6TKY3 at 10/08/2026 13:44
```

bKash Send Money carries no reference field, so bKash matching relies on
the customer-submitted TrxID + exact amount. Amounts are integer poisha
everywhere — no floating point. Sender IDs default to `bKash` / `Nagad`
and are editable in Settings / fetched from `GET /device/config`;
**confirm the exact sender IDs on the real device** — they can vary by
operator and over time.

## Build

```bash
cd android-app
./gradlew assembleDebug        # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # requires a signing config (see below)
./gradlew testDebugUnitTest    # JVM unit tests (parsers, money, HMAC)
./gradlew connectedDebugAndroidTest   # needs a device/emulator
```

Requires Android Studio Hedgehog+ / Android SDK 34 and JDK 17.
This environment had no Android SDK, so the Gradle build was **not**
run here — see [Verification](#verification) for what was actually run.

Release signing: create `keystore.properties` (never commit it) with
`storeFile`, `storePassword`, `keyAlias`, `keyPassword`, and wire it in
`app/build.gradle.kts`, or sign in Android Studio (Build → Generate
Signed Bundle / APK).

## Install — private APK (sideload)

1. Build the debug APK (above) or the signed release APK.
2. Copy it to the phone and install it (allow "Install unknown apps"
   for the file manager / browser used).
3. Open the app, grant **RECEIVE_SMS** when asked, and (recommended)
   exempt the app from battery optimisation so SMS delivery and
   WorkManager sync are not delayed by Doze / OEM restrictions.

**Google Play:** SMS permission is a restricted permission and Play
approval is **not guaranteed**. Do not publish to Play expecting
approval — v1 distribution is a privately sideloaded APK on the
owner's own phone. Publishing is a separate compliance task.

## Pairing with WordPress

1. In WordPress admin → OMNEVERVE → Devices, generate a one-time
   pairing code.
2. In the app → Settings, enter the site URL (`https://…`) and the code,
   tap **Pair device**.
3. The app calls `POST /device/pair` and stores the returned
   `device_id` + `device_secret` in Keystore-backed
   EncryptedSharedPreferences. The secret is never logged or shown.
4. Tap **Test connection** (heartbeat + config fetch). Revoke any time
   from WordPress admin or in-app (Settings → Revoke & unlink).

## API contract (`/wp-json/omne-mfs/v1/`)

Must match the WordPress plugin exactly:

| Endpoint | Purpose |
|---|---|
| `POST /device/pair` | One-time code → `device_id` + `device_secret` (unsigned) |
| `POST /device/heartbeat` | Liveness + pending count → server config |
| `POST /transactions` | One parsed transaction (idempotent) |
| `GET /device/config` | Enabled providers, sender IDs, matching window |
| `POST /device/revoke` | Revoke this device |

Authenticated requests carry `X-Omne-Device-Id`, `X-Omne-Timestamp`
(Unix seconds), `X-Omne-Nonce` (fresh UUID) and `X-Omne-Signature`:
HMAC-SHA256 hex over
`timestamp + "\n" + nonce + "\n" + METHOD + "\n" + path + "\n" + sha256Hex(body)`.
See `data/security/HmacSigner.kt`. A `409` from `POST /transactions`
is treated as success (duplicate already recorded server-side).

`POST /transactions` body (JSON, snake_case):
```json
{
  "provider": "bkash", "txn_id": "DHA3B6TKY3", "amount_poisha": 40000,
  "reference": null, "sender_number": "01700000000", "sender": "bKash",
  "fee_poisha": 0, "balance_poisha": 1817106,
  "transaction_timestamp": "2026-08-10T07:44:00Z",
  "parser_version": 1, "fingerprint": "<sha256 hex>", "device_id": "<id>"
}
```
No raw SMS body is ever sent. Only parsed fields + fingerprint.

## Security & privacy

- Device secret: Keystore-backed EncryptedSharedPreferences only.
- HMAC proves the request came from a paired device and was not
  altered — it does **not** prove the SMS came from bKash/Nagad.
  SMS sender/content can be spoofed, which is why the server must
  apply strict matching and keep automatic order completion off by
  default (see the WordPress plugin docs).
- No bKash/Nagad PIN, OTP, or password is ever requested or stored.
- Unsupported SMS are logged locally (sender + reason + fingerprint
  only). Rejected SMS (outgoing/OTP/promo) are ignored entirely.
- HTTPS only (`usesCleartextTraffic=false`). Plain `http://` is
  rejected in the pairing UI with a warning and should only be used
  for local testing.

## Project layout

```
app/src/main/java/com/omneverse/mfspaymentbridge/
  MainActivity.kt  OmneApp.kt  AppContainer.kt
  data/parser/     BkashSmsParser.kt  NagadSmsParser.kt
                   SmsParser.kt  SmsParserRegistry.kt
  data/db/         AppDatabase.kt  TransactionEntity.kt (DAO included)
  data/api/        OmneApi.kt  ApiModels.kt
  data/security/   CredentialStore.kt  HmacSigner.kt
  data/sync/       SyncRepository.kt  SyncWorker.kt
  data/            SettingsStore.kt
  receiver/        SmsReceiver.kt  BootReceiver.kt
  ui/screens/      DashboardScreen.kt  HistoryScreen.kt  SettingsScreen.kt
  ui/viewmodel/    MainViewModel.kt
  ui/theme/        Theme.kt
  util/            Money.kt  Fingerprint.kt
app/src/test/...    parser + money + HMAC unit tests
```

## Verification

See `docs/VERIFICATION.md` for the exact test run and its results.
In short: the pure-Kotlin parsers / money / HMAC code was compiled and
exercised on the JVM with `kotlinc` (no Android SDK in this environment),
running the same assertions as the JUnit tests in `app/src/test/`.
`./gradlew testDebugUnitTest` still needs to be run on a machine with
the Android SDK — it is the authoritative Gradle test run.

## What still needs real-device testing

- [ ] Install the APK on the owner's phone; grant RECEIVE_SMS.
- [ ] Confirm the real sender IDs (`bKash` / `Nagad` vs numeric short codes).
- [ ] Send a real bKash and a real Nagad payment to the configured
      account; verify both appear in History with the correct amount,
      TrxID, and timestamp, and sync to WordPress.
- [ ] Verify multipart SMS handling on the real device (long messages).
- [ ] Verify offline queueing: turn off data, receive a payment SMS,
      turn data back on, confirm it syncs.
- [ ] Verify behaviour after a reboot and after the app is swiped away
      (Doze / battery-optimisation behaviour on that handset).
- [ ] Verify pairing, heartbeat, revoke, and duplicate handling
      end-to-end against the real WordPress plugin.
- [ ] Confirm a spoofed / wrong-amount / duplicate TrxID SMS does
      **not** auto-complete an order (server-side, with auto-completion
      off by default).
