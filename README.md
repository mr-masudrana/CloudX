# CloudX

CloudX is a private Android cloud storage app. It uses your own Telegram account as storage, and files are encrypted on your phone before they are uploaded.

## Status

Phase 1 (project foundation): Compose and Material 3 theme, five-tab navigation, Home dashboard, placeholder screens, and Debug APK build through GitHub Actions.

Not built yet: Telegram connection, encryption, file storage, backup, and recovery.

## Technology

- Kotlin, Jetpack Compose, Material 3
- Navigation Compose
- Application ID: `com.cloudx.mrx`
- minSdk 26, targetSdk 35

## Build

Debug APKs are built by GitHub Actions on every push to `main`. Download the APK from the workflow run's artifacts.

## Privacy notes

- Files will be encrypted on the device before upload.
- Telegram private channels are not Telegram Secret Chats. Telegram can still see metadata such as channel activity, timestamps, and file sizes.
- A recovery phrase alone cannot restore data. Restoring also needs your Telegram account and the storage channel.