# Building the release (v1.0.0)

The APK and plugin ZIP in Release v1.0.0 are built by GitHub Actions
(`.github/workflows/build-release.yml` — this file must be added by the
repository owner, because the GitHub App used here cannot write workflow
files via the API).

Once the workflow file is in the repo, pushing it (or running it manually
from the Actions tab) builds the debug APK with Android SDK 34 / Gradle 8.7,
runs the unit tests, zips the plugin, and publishes Release v1.0.0 with both
files attached.

Local build alternative:

```bash
cd android-app
./gradlew testDebugUnitTest
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
cd ../wordpress-plugin
zip -r omne-mfs-payment-bridge-1.0.0.zip omne-mfs-payment-bridge
```
