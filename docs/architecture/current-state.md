# Current State

LinkNest is an offline-first modular Android application. The app launches directly into the dashboard. `DeferredStartupCoordinator` observes `backgroundHealthChecksEnabled` from DataStore and syncs periodic health work through `HealthWorkScheduler`. The 12-hour WorkManager job requires a connected network and a battery that is not low; it does not require charging or an unmetered connection.

## Screen Flow

- Dashboard is the app start destination.
- Dashboard opens add/edit, search, settings, health report, and external web links.
- Add/edit normalizes the URL, reads the page title and a category hint while the form is open, reviews duplicates, resolves an icon, and saves through `AddWebsitePipeline`.
- Settings exposes appearance, background checks, backup, restore with undo, archived categories, and Library health. Library health counts broken, attention, duplicate, and unsorted links live and opens each group in Search.
- Search exposes live offline search, quick filters, and saved searches.

## Data Flow

- Feature ViewModels call `core:data` repositories and use cases, or one of the two `core:action` pipelines (save a link, check health). Pipelines throw with a readable message; ViewModels show it.
- Repositories in `core:data` coordinate Room DAOs, DataStore, metadata fetchers, and storage helpers. Search filters the observed library in memory (`SearchLibraryUseCase`); there is no separate index.
- Room entities and migrations live in `core:database`; exported schemas currently exist for versions 1 through 7. Version 7 adds `health_check_claimed` and drops indices no query used.
- URL metadata and health checks use `core:network`; URL security blocks local/private web targets and unsafe schemes.

## Health Checks

Manual checks select up to 20 candidates, and background checks select up to 24. Neither is a full-library sweep. Measure the age of the oldest eligible links before changing the cadence or adding parallel checks. A probe may only write to a row it claimed when it was selected; changing the URL or restoring a backup drops the claim, so a late result never lands on another link. Only probes set health, never a save or a metadata refresh.

## Missing Icons

`MetadataRefreshWorker` fills missing icons and placeholder titles. Freshness policy: each link gets one attempt, recorded as an `icon_cache` row, on an unmetered network with a battery that is not low. It is enqueued on app start and after a restore. There is no periodic refresh.

## Search Measurements

Debug build, API 37 emulator, 1,000 / 5,000 links: the former AppSearch index took 7.8 s / 14.5 s to rebuild in every process and about 430 ms / 410 ms per query including hit validation. Filtering the loaded library takes 20 ms / 91 ms. Measure again before adding an index.

## Build Configuration

The project uses the Gradle wrapper and JetBrains JDK 21 for the daemon, with Java bytecode target 17. It compiles against Android API 37.1, targets API 37, and supports API 26 and up.
