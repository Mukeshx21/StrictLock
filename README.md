# StrictLock

StrictLock is a Kotlin app for Android 8.0+ (API 26). Select one or more distracting apps and start a timed block (default five minutes).
The timer runs immediately, including time asleep or in other apps. It uses elapsed
time on the same boot and a saved wall-clock deadline after reboot. Sessions from
the old usage-based version are ignored. There is no in-app cancellation.
Settings, launcher, dialer and other essentials remain available. Android users
can still disable Accessibility, clear storage or uninstall StrictLock.

## Build from the project root

Use JDK 17, Android SDK Platform 35 and Build Tools 34.0.0. Set ANDROID_HOME
to your SDK directory. The project uses Android Gradle Plugin 8.7.3 and Kotlin
1.9.25. Use the Gradle 8.9 wrapper (gradlew.bat on Windows).

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleDebug
```

The wrapper checks the Gradle distribution SHA-256 before installing it. Network access is required for uncached dependencies.

## CI

Pushes, pull requests and manual runs use Ubuntu 24.04 and Temurin 17.
The workflow runs the tasks above and uploads
`app/build/outputs/apk/debug/app-debug.apk` as StrictLock-debug.
There are no unit tests yet, so the test task may report NO-SOURCE.
Dependabot checks Gradle and GitHub Actions weekly.

## Emulator smoke test

Enable StrictLock Blocker. Select Clock only and start five minutes.
Check Clock immediately, again at 2 minutes and just before expiry. Verify
Home and Settings remain available. Close and reopen StrictLock and check
that the countdown continues. Include screen-off time. At five minutes,
verify Clock opens normally and StrictLock returns to setup.
