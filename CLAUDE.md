> Repository rules: follow [AGENTS.md](AGENTS.md). How to change and upgrade the app: [docs/maintenance.md](docs/maintenance.md). This reference is descriptive; dated audit status may be superseded by repair evidence.

# LinkNest — Project Reference

## 1. PROJECT OVERVIEW

**Name:** LinkNest
**Purpose:** Offline-first Android bookmark manager with health checks, backup/restore, search, categories, widgets, share-intent support.
**Architecture:** Clean Architecture + MVVM + Repository Pattern
**UI:** Jetpack Compose + Navigation Compose
**DI:** Hilt
**Persistence:** Room + DataStore
**Background:** WorkManager
**Networking:** Guarded OkHttp transport (metadata, icons and health) + Jsoup HTML parsing
**Image Loading:** Coil

## 2. MODULE DEPENDENCY GRAPH

```
:app
├── :core:model
├── :core:network
├── :core:designsystem
├── :core:data
├── :core:action
├── :feature:dashboard
├── :feature:addedit
├── :feature:settings
└── :feature:search
```

## 3. SCREEN FLOW DIAGRAM

```
Splash → Dashboard → Add/Edit → Search → Settings
         ↓           ↓           ↓
      Categories   Metadata    Filters
```

## 4. DATA FLOW DIAGRAM

```
UI → ViewModel → UseCase → Repository → DAO → Room DB
     ↓           ↓          ↓          ↓
 StateFlow    Result<T>  Flow<T>    @Transaction
```

## 5. BUILD CONFIGURATION

- minSdk: 26 | targetSdk: 37 | compileSdk: 37.1 | Gradle daemon: JetBrains JDK 21, bytecode 17
- Gradle: 9.9.2 (wrapper) | Kotlin: 2.4.21 | KSP: 2.3.14
- AGP: 9.4.0

## 6. CRITICAL PATHS

- **App Launch:** MainActivity → NavHost → Dashboard (no health gate)
- **Add Website:** Share Intent / Manual URL → Metadata Fetch → Save to Room
- **Backup:** Export tables + preferences → gzip + SHA-256 envelope → SAF (user-selected file)
- **Restore:** Verify checksum → Validate schema/FKs → Transactional import

## 7. KNOWN ISSUES

- [x] URL validation now lenient (accepts any URL format) - PATCH 2.5 done
- [x] Dashboard uses Material Surface instead of decorative GlassPanel - PATCH 2.3 partial
- [ ] No @Stable/@Immutable on some data classes

## 8. PERFORMANCE TARGETS (not measured results)

- App start: < 1.5s cold
- Scroll: 90th percentile < 16ms (target)
- Memory: < 80MB average

## 9. SECURITY CHECKLIST

- Backup integrity: SHA-256 checksum + gzip envelope (encryption removed in d2a691f)
- SQL injection prevention: Room parameterized queries
- R8 rules: Enabled for release
- Outbound fetch (metadata/icons/health): UrlSecurityPolicy.requirePublicWebTarget blocks
  private/loopback/link-local targets before any request; redirects validated per hop
- URL storage: any scheme except file, javascript, data and content. Opening needs a host and http/https or one of DEVICE_SCHEMES; only
  LinkNest's own requests pass the SSRF guard, so private hosts can be opened but are never fetched