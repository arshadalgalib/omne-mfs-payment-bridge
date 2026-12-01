# Verification — Android app

Date: 2026-12-01. Environment: this Linux VM (Java 17, no Android SDK
installed, no Android Studio). The Gradle build was therefore **not**
run here; it must be run on a machine with Android SDK 34
(`./gradlew testDebugUnitTest` is the authoritative Gradle test run).

## What was actually run (and passed)

The parser / money / HMAC code is pure Kotlin with no Android imports,
so it was compiled and tested on the JVM with the standalone Kotlin
compiler 1.9.24 (downloaded from JetBrains) — the **actual** source
files from `app/src/main/java` and the **actual** JUnit test files
from `app/src/test/java`, not copies:

```bash
kotlinc <pure sources> <test sources> -cp junit-4.13.2.jar:hamcrest-core-1.3.jar \
  -include-runtime -d tests.jar
java -cp tests.jar:junit.jar:hamcrest.jar org.junit.runner.JUnitCore \
  com.omneverse.mfspaymentbridge.parser.BkashSmsParserTest \
  com.omneverse.mfspaymentbridge.parser.NagadSmsParserTest \
  com.omneverse.mfspaymentbridge.parser.SmsParserRegistryTest \
  com.omneverse.mfspaymentbridge.util.MoneyTest \
  com.omneverse.mfspaymentbridge.util.HmacSignerTest
```

Result: **`OK (25 tests)`** — 25/25 JUnit tests passed.

A separate standalone harness (37 assertions, same fixtures and
negative cases) also passed 37/37, including exact field-by-field
checks of both verified fixtures:

- bKash: amount 40000 poisha, payer 01700000000, fee 0,
  balance 1817106 poisha, TrxID DHA3B6TKY3, 2026-08-10 13:44,
  reference null, fingerprint 64-char SHA-256 hex.
- Nagad: amount 51000 poisha, payer 01600000000, ref `Demo`,
  TxnID 743QEM4B, balance 51047 poisha, 2025-06-30 21:34,
  fingerprint 64-char SHA-256 hex.

Negative cases verified: bKash outgoing / cash-out / OTP / unknown
format / zero amount; Nagad outgoing / OTP / unknown format /
wrong amount format; unknown sender rejected by the registry;
money parsing rejects non-numeric / negative / 3-decimal amounts;
HMAC signing is deterministic, body-sensitive and secret-sensitive.

## What was NOT verified here

- `./gradlew assembleDebug` / `testDebugUnitTest` — needs Android SDK 34.
- Any Android-dependent code (Room, WorkManager, Retrofit, Compose UI,
  SmsReceiver, CredentialStore) — compiles only under the Android
  Gradle plugin; it was written to the documented APIs and reviewed,
  but not compiled in this environment.
- No APK was built here. No real SMS was received, no real device was
  used, and no WordPress server was contacted.

## To reproduce on a developer machine

```bash
cd android-app
./gradlew testDebugUnitTest     # JVM unit tests (authoritative)
./gradlew assembleDebug         # APK
```
