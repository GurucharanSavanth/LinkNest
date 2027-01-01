# Maintenance and upgrades

How to keep LinkNest healthy and how to change it safely. What the app does today is in [current state](architecture/current-state.md), and why is in [decisions](architecture/decisions.md).

## What runs by itself

| Task | Where | When |
| --- | --- | --- |
| Debug build, shrunk release build, device-test APKs, JVM tests, debug lint | `.github/workflows/android.yml` | Every push to `main` and every pull request |
| Room schema file is committed | Same workflow | Same |
| No commit credits Claude as author or co-author | Same workflow; `.claude/settings.json` stops Claude Code from adding the lines | Same |
| Library, plugin and GitHub Actions updates | `.github/dependabot.yml` opens pull requests | Monthly |

## What you do

| Task | When |
| --- | --- |
| Review and merge Dependabot pull requests | When CI is green; see [Upgrade dependencies](#upgrade-dependencies) |
| Run the device tests | Before a release, and after changes to Room, backup, Compose, WorkManager or the SDK |
| Sign and publish | Follow [Release](../README.md#release). The key never enters this repository or CI |
| Measure scrolling with `scripts/profile-scroll.py` | After changing the dashboard list or grid |
| Read the known limits: `git grep -n "ponytail:"` | When a library grows far beyond 5,000 links, or a limit is reported |

### Device tests

`connectedDebugAndroidTest` runs on every connected device and uninstalls LinkNest there, including its library. Name one disposable emulator first:

```powershell
$env:ANDROID_SERIAL = "emulator-5580"
.\gradlew.bat connectedDebugAndroidTest
```

Two tests skip themselves by design: the portable media export and the profiling fixture.

### When CI fails

| Step | Meaning | Fix |
| --- | --- | --- |
| Commits credit only people | A commit has a Claude co-author or "Generated with" line | If that commit is not pushed, reword it. If it is pushed, removing it needs a history rewrite and a force push |
| Install Android SDK platform | `compileSdk` changed, or the SDK tool moved | Use the same platform as `compileSdk` |
| Build, test, and lint | Compile, shrink, test or lint error | Run the same command locally |
| Room schema is committed | An entity changed without a new schema file | Follow [Change the database](#change-the-database) and commit the new JSON file |

## Upgrade dependencies

All versions are in `gradle/libs.versions.toml`, except the Gradle wrapper and the toolchain resolver in `settings.gradle.kts`.

1. Upgrade one group at a time, so a failure has one cause.
2. Keep these together: AGP with the Gradle version it requires, and Kotlin with a KSP version that supports it. The Compose BOM sets every Compose version; never pin one library.
3. Run `.\gradlew.bat test lintDebug :app:assembleRelease`, then the device tests for Room, Compose, WorkManager, Hilt or AGP.
4. Install the shrunk build (`.\gradlew.bat :app:installOptimizedQa`, on a disposable emulator) and save, search, export and restore once. Shrinking errors only show at run time.

Gradle itself, with the checksum from <https://gradle.org/release-checksums/>:

```powershell
.\gradlew.bat wrapper --gradle-version <version> --gradle-distribution-sha256-sum <sha256>
```

### Raise the Android SDK

1. Read the behaviour changes of the new Android version first.
2. Change `compileSdk` in every module (`git grep -n "compileSdk" -- "*.kts"`) and the platform in `.github/workflows/android.yml`.
3. Raise `targetSdk` in `app/build.gradle.kts` as a separate change, and run the device tests on an emulator with that version.
4. Update the versions in `README.md`, `CLAUDE.md` and `docs/architecture/current-state.md`.

## Change the app

### Change the database

1. Edit `core/database/.../entity/Entities.kt`, and raise `version` in `LinkNestDatabase.kt`.
2. Add `MIGRATION_<old>_<new>` to `DatabaseMigrations.kt` and to its `ALL` list. Never edit a migration that has shipped.
3. Build. Room writes `core/database/schemas/.../<new>.json`. Commit it and leave the older files unchanged.
4. In `MigrationPreservationTest`, raise the target version and assert the new column. Build the database test APK again if it reports a stale schema.
5. Add an index only if `EXPLAIN QUERY PLAN` uses it with a large library.

An older app cannot open a newer database, so a release with a migration cannot be rolled back. See [Release](../README.md#release).

### Add a field to links

1. Change the database as above.
2. Map it: `core/model/.../Models.kt`, and `EntityMappers.kt` and `WebsiteModels.kt` in `core/data`. For a field the user edits, also `PipelineModels.kt` and `AddWebsitePipeline.kt` in `core/action`.
3. Back it up: `BackupModels.kt`, `BackupSerializer.kt`, `BackupValidation.kt` and `OfflineFirstBackupRepository.kt`. Give it a default, so older backups still load. Raise `BACKUP_SCHEMA_VERSION` if an older app must not silently drop the field.
4. Extend `BackupSerializerTest` and `BackupRestoreTest`, and update [backup format](backup-format.md).
5. Show it in `feature/addedit`. Make it searchable in `SearchLibraryUseCase.kt`.

### Add a setting

1. Add it to `UserPreferences` in `core/model/.../Models.kt` and give it a key in `LinkNestPreferencesDataSource.kt`.
2. Expose it through `OfflineFirstUserPreferencesRepository.kt` and `UserPreferencesUseCases.kt`, then show it in `feature/settings`.
3. Add it to the backup files named above, with a default, and to `BackupSerializerTest`.

### Add a link protocol

Add the scheme to `DEVICE_SCHEMES` in `UrlNormalizer.kt`. Storing, sharing and opening all read that set, and `UrlNormalizerTest` covers every entry. Never add a scheme that can run code or read local data: `file`, `javascript`, `data` and `content` stay blocked.

Names that routers hand out (`*.lan`, `*.home.arpa` and others) are in `LOCAL_SUFFIXES` in `UrlSecurityPolicy.kt`. They keep `http` and are never fetched.

### Add a screen

1. Add the route and screen to the feature module it belongs to, like `SearchNavigation.kt`. A new module also needs `include(...)` in `settings.gradle.kts` and a dependency in `app/build.gradle.kts`.
2. Connect it in `LinkNestNavHost.kt`.
3. Cover the empty, loading and error states, large text, and rotation. The expectations are in [state coverage](../feature/STATE_COVERAGE.md).

### Add background work

Follow `MetadataRefreshWorker.kt`: a unique work name, constraints for network and battery, and small batches. Start it from `DeferredStartupCoordinator.kt`, never in the way of the dashboard. Requests go through `PublicWebClient`, which blocks private addresses on every redirect.

## Rules that protect user data

- Enum constant names in `core/model` are stored in the database, preferences and backups. Add new ones; never rename or remove one.
- Every restore keeps a verified copy of the library first. Do not add a path around `importSnapshot`.
- Only health checks write `health_status`, and only to a link they claimed.
- Links with passwords stay rejected, because links are stored and exported as plain text.
- Keep the release key and `mapping.txt` of each release outside the repository. Without the key nobody can update, and without the mapping file crash reports cannot be read.

## Finish a change

1. `.\gradlew.bat test lintDebug :app:assembleRelease` passes, and the device tests where the table above asks for them.
2. `docs/architecture/current-state.md` still describes the app. A choice with a real alternative gets an entry in `decisions.md`.
3. Commits carry only the author's own name.
