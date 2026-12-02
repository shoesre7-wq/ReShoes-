# Building ReShoes

## Requirements

- JDK 17 or newer to launch Gradle. Gradle's daemon is pinned to Temurin 17 in
  `gradle/gradle-daemon-jvm.properties` and can be provisioned by Foojay.
- Android SDK platform 36.1 and the Android SDK build tools.
- Gradle 9.3.1 is downloaded by the checked-in Gradle Wrapper. Its distribution
  checksum is verified by the wrapper.

The Android app compiles Java and Kotlin sources for JVM 11. Kotlin's JVM target
follows `android.compileOptions.targetCompatibility`; Kotlin Compose and KSP
plugin versions are pinned in `gradle/libs.versions.toml`.

## Build and test

On Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

On macOS or Linux:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The first wrapper invocation downloads the pinned Gradle distribution. Android
SDK packages may be installed with `sdkmanager` if they are not already present:

```powershell
sdkmanager "platforms;android-36.1" "platform-tools" "build-tools;36.0.0"
```

## Google Sign-In setup

The app's Android application ID is `com.aistudio.reshoestech.krmvqz`. To enable
real Google login:

1. In the intended Firebase project, enable **Authentication > Sign-in method >
   Google** and configure its support email.
2. Register an Android app with the exact application ID above in that same
   Firebase project. Add the SHA-1 and SHA-256 fingerprints of the certificate
   that signs the APK being tested. For the project's local debug key, print
   those fingerprints with:

   ```powershell
   keytool -list -v -alias androiddebugkey -keystore debug.keystore -storepass android
   ```

   Add both fingerprints in Firebase project settings for this Android app.
   The command prints public certificate fingerprints, not the private key.
   Never upload or commit a keystore.
3. Ensure the same Google Cloud project has the Android OAuth client for this
   package/fingerprint and a Web OAuth client. The app obtains its web client ID
   from the generated `default_web_client_id`; do not hardcode a client ID.
4. Download the updated `google-services.json` from that Firebase project to
   `app/google-services.json` and build using the same signing key whose
   fingerprints were registered.

Debug and release APKs have different signing certificates. For release builds,
register the release certificate fingerprints; for Play-distributed apps, also
register the **Play App Signing** certificate fingerprints from Play Console.
An OAuth mismatch, disabled Google provider, wrong Firebase project, or
application ID mismatch prevents login even if the app builds successfully.
After Google authentication, ReShoes also checks the workshop membership list;
using an uninvited Gmail account will show the access gate until the Owner
invites that account.

Keep `app/google-services.json` and signing keys local; do not commit them. The
debug build expects a root `debug.keystore` with alias `androiddebugkey` and
password `android`. Generate a local debug key with:

```powershell
keytool -genkeypair -noprompt -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

The CI workflow creates test-only Firebase values and a temporary debug key.
Those placeholder values are only for compilation and tests; an APK built with
them cannot authenticate to the real Firebase project or support real Google
login. It is not a distributable release APK.

To update the Gradle daemon JVM requirement, use JDK 17 and run:

```powershell
.\gradlew.bat updateDaemonJvm --jvm-version=17 --jvm-vendor=ADOPTIUM
```

Review the generated criteria and URLs before committing the change.
