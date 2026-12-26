# CloudX — Telegram-backed encrypted storage (migration foundation)

Android application migrated from the user's previously tested TelegramDrive source project.

- App name: CloudX
- Application ID / namespace: `com.cloudx.mrx`
- Stack: Kotlin, Jetpack Compose, Room, WorkManager, TDLib
- Build: GitHub Actions (JDK 17, Gradle 8.7, AGP 8.5.2)

## Important status

This is a **migration foundation**, not a completed secure-storage release. Existing Telegram login, channel and file workflows have been retained for further verification. Client-side encryption, BIP-39 recovery, encrypted manifest, and complete automatic/manual channel and manifest workflows are not implemented in this migration package yet. Do not store sensitive files until those security features are implemented and audited.

The user's previously uploaded test files are not migrated. CloudX should be initialized with a new storage channel.

## TDLib files

`Client.java` and `TdApi.java` were not present in the uploaded source ZIP either, so copy them from your known-working local project along with the four native `.so` files. The native binaries (about 92 MB total) are intentionally not included here. Copy the Java files into `app/src/main/java/org/drinkless/tdlib/`, then copy native files into:

- `app/src/main/jniLibs/arm64-v8a/libtdjni.so`
- `app/src/main/jniLibs/armeabi-v7a/libtdjni.so`
- `app/src/main/jniLibs/x86/libtdjni.so`
- `app/src/main/jniLibs/x86_64/libtdjni.so`

See `TDlib-COPY-INSTRUCTIONS-BN.md` for Termux commands. The Java API and native binaries must come from a compatible TDLib build/version.

## Telegram API credentials

Create `local.properties` from `local.properties.example` for local builds. Never commit this file.

For GitHub Actions, add repository Actions secrets:
- `TG_API_ID`
- `TG_API_HASH`

These are build configuration values, not a way to keep an API hash secret inside a distributed APK; values embedded in `BuildConfig` can be extracted from an APK.

## GitHub Actions

Push to `main` or manually run **CloudX Android Debug APK** from the Actions tab. The workflow verifies all four native libraries before building and uploads `CloudX-Debug-APK`.

## Development environment

The source can be edited with Termux + Acode. Android SDK/Gradle build runs in GitHub Actions; no local Android Studio setup is required.
