# LinkNest

Current behaviour: [current state](docs/architecture/current-state.md), [decisions](docs/architecture/decisions.md), [backup format and recovery](docs/backup-format.md). Maintaining and extending the app: [maintenance and upgrades](docs/maintenance.md). Quality reports up to V22: [audit index](docs/audit/README.md).

LinkNest is an Android app for collecting, organizing, searching, and maintaining a personal library of websites.

It is built as a modular offline-first project with Jetpack Compose, Room, DataStore, Hilt, and WorkManager. The app focuses on fast local organization, metadata-aware capture, health monitoring, and lightweight maintenance workflows for saved links.

## What It Does

- Save websites into categories with icon support, notes, labels, pinning, and priority/follow-up state.
- Organize links with reordering, category moves, pinning, and archive/delete flows.
- Keep links to routers, NAS, cameras and servers too: `http`, FTP, SFTP, SMB, NFS, WebDAV, SSH, Telnet, VNC, RDP, RTSP and more open in an app that supports them.
- Search locally across titles, addresses, categories, tags, notes, and labels. Results update as you type.
- Narrow results with quick filters (pinned, recent, duplicates, needs attention), recent queries, and saved searches.
- Run link health checks and review broken, redirected, timed-out, blocked, or login-required entries.
- Export and import checksummed gzip/base64 JSON backups. Backups are not encrypted.
- See library health in one place: broken links, links that need attention, duplicates, and unsorted links, each one tap away.
- Publish shortcuts and refresh app widgets for quick access.
- Accept shared content into the app through a dedicated share-entry flow.
- Launch directly to the dashboard while background health monitoring runs separately when enabled.

## Main Screens

- Dashboard
- Add / Edit Website
- Search
- Settings
- Library health

## Tech Stack

- Kotlin
- Jetpack Compose
- Navigation Compose
- Hilt
- Room
- DataStore
- WorkManager
- Coil
- Jsoup

## Requirements

- Android Studio with a valid Android SDK installation
- JetBrains JDK 21 for the Gradle daemon (Java bytecode target 17)
- Android `minSdk = 26`
- Android `targetSdk = 37`
- Android `compileSdk = 37` with minor API level 1

## Project Structure

- `app`
  Android application entry point, navigation, widgets, shortcuts, share flow, and app-level wiring.
- `core/common`
  Shared utilities and cross-cutting helpers.
- `core/model`
  Shared domain models.
- `core/database`
  Room database, DAOs, entities, and migrations.
- `core/datastore`
  Persistent preferences storage.
- `core/network`
  Metadata fetching and URL health monitoring.
- `core/designsystem`
  Theme, surfaces, gradients, and reusable Compose components.
- `core/data`
  Offline-first repositories, storage helpers, backup logic, and use cases.
- `core/action`
  The save-a-link and health-check pipelines, and the health worker.
- `feature/dashboard`
  Library overview, category organization, and quick actions.
- `feature/addedit`
  Website capture and editing flow.
- `feature/search`
  Offline search, filters, and saved searches.
- `feature/settings`
  Preferences, backup, restore with undo, and library health.

## Build

From the project root:

```powershell
.\gradlew.bat :app:assembleDebug
```

GitHub Actions builds the debug and shrunk release apps and runs JVM tests and debug lint on pull requests and pushes to `main`. Dependabot proposes dependency updates every month. Device tests, signing and publishing stay manual.

## Release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`. V1 to V22 all shipped as `versionCode` 1.
2. Run `.\gradlew.bat test lintDebug :app:assembleRelease`, and the [device tests](docs/maintenance.md#device-tests) on a disposable emulator. They uninstall the app and its library from every connected device.
3. Sign `app/build/outputs/apk/release/app-release-unsigned.apk` with the release key, which is never stored in this repository: `apksigner sign --ks <keystore> --out LinkNest.apk app-release-unsigned.apk`.
4. Check the certificate with `apksigner verify --print-certs LinkNest.apk`. It must be the one that signed the previous release, or nobody can update.
5. Install it over the previous release with `adb install -r` and open the library.
6. Keep `app/build/outputs/mapping/release/mapping.txt` of exactly this build. The next build overwrites it, and crash reports cannot be read without it.

Rollback: publish a fixed build with a higher `versionCode`. An older APK cannot be installed over a newer one and cannot open its database. To go back on one device, export a backup, uninstall, install the old version, and import the backup.

## Local Setup

1. Open the project in Android Studio.
2. Make sure `local.properties` points at your Android SDK.
3. Sync Gradle.
4. Run the `app` configuration on a device or emulator.

## Useful Commands

```powershell
.\gradlew.bat test
.\gradlew.bat lintDebug
.\gradlew.bat :core:network:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease
```

## Engineering Notes

See `AGENTS.md` for repository conventions, `docs/maintenance.md` for routine work and step-by-step upgrades, and `docs/architecture/current-state.md` for current module, screen, and data flow. `docs/audit` and `docs/testing` hold historical reports.

## Troubleshooting

If Gradle reports that configuration cache cannot be reused, that is usually informational and not a failure.

If a Windows build fails with a locked dex file such as `classes.dex`, stop Gradle daemons and rerun:

```powershell
.\gradlew.bat --stop
.\gradlew.bat :app:assembleRelease --console=plain
```

If Android Gradle Plugin complains about the Android user directory in a restricted environment, ensure a writable Android home is available before building.

## Visual Assets

- `linknest_logo.svg`
- `prototype 1.png`
- `Prototype 2.png`
