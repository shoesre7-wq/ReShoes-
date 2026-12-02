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

For a real Firebase-backed build, provide the project-specific
`app/google-services.json`; do not commit it. The debug build also expects a
root `debug.keystore` with alias `androiddebugkey` and password `android`.
Generate a local debug key with:

```powershell
keytool -genkeypair -noprompt -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

The CI workflow creates test-only Firebase values and a temporary debug key.
Those placeholder values are only for compilation and tests; they cannot
authenticate to Firebase and must not be used for distribution.

To update the Gradle daemon JVM requirement, use JDK 17 and run:

```powershell
.\gradlew.bat updateDaemonJvm --jvm-version=17 --jvm-vendor=ADOPTIUM
```

Review the generated criteria and URLs before committing the change.
