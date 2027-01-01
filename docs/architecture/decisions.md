# Architecture Decisions

## 2026-05-06: Dashboard is the start destination

Decision: Remove the blocking launch-gate route and start navigation at `DASHBOARD_ROUTE`.

Rationale: Health checks are maintenance work and should not block the primary app workflow. Background health checks remain scheduled through WorkManager when enabled.

Validation: `:app:assembleDebug`, `lintDebug`, and `test` passed.

## 2026-05-06: URL storage is more lenient than URL automation

Decision: Allow practical non-web schemes to be stored while keeping metadata fetch and health automation limited to safe HTTP(S) URLs. Unsafe schemes such as `file`, `javascript`, `data`, and `content` are rejected.

Rationale: Users may need to save app-specific links, but LinkNest should not fetch or probe arbitrary schemes. Normalized HTTP input still upgrades to HTTPS, private/local web targets remain blocked, and custom schemes return warnings.

Validation: `UrlNormalizerTest`, `:core:network:testDebugUnitTest`, `test`, and `:app:assembleDebug` passed.

## 2026-05-07: Background health checks are battery-constrained

Decision: Keep health checks as non-blocking WorkManager maintenance and require unmetered network, charging, and non-low-battery states for periodic execution.

Rationale: Link health checks are useful maintenance, but they should not compete with foreground startup or drain battery on metered/mobile conditions.

Validation: `:app:assembleDebug`, `lintDebug`, and `test` passed on 2026-05-07.

Superseded: periodic checks now require a connected network and a battery that is not low (see `HealthWorkScheduler`).

## 2027-01-01: Search runs in memory, without AppSearch

Decision: Remove the AppSearch index and filter the observed Room library in `SearchLibraryUseCase`.

Rationale: The index was rebuilt in every process, returned prefix matches in arbitrary order, hid better substring matches, and made up 13.6 MB of a 17.5 MB release APK. Measurements are in `current-state.md`.

## 2027-01-01: Private addresses keep HTTP

Decision: An `http://` or scheme-less address of a private or local host (192.168.x.x, `localhost`, `*.local`, `*.lan`, `*.home.arpa` and similar router names, dotless names) is stored with `http`. Public hosts are still upgraded to `https`. Private hosts are still never fetched or probed.

Device protocols, current and legacy (`DEVICE_SCHEMES`: FTP, SFTP, SMB, NFS, WebDAV, SSH, Telnet, VNC, RDP, RTSP and others), are stored as typed and opened in an app that supports them. Links with a password are rejected, because links are stored and exported as plain text. Health checks select only `https` links.

Rationale: Routers and home servers rarely offer HTTPS, so upgraded links could not be opened. This replaces the 2026-05-06 rule that every HTTP input is upgraded.

## 2027-01-01: Web pages cannot open `linknest://` links

Decision: Remove `BROWSABLE` from the deep-link filter.

Rationale: Any page could drive the app. Widgets, shortcuts and sharing address the app explicitly and still work.

## 2027-01-01: Restores are never blocked and can be undone

Decision: Every restore keeps a verified copy of the current library inside the same transaction. The two newest copies are kept. The prepare/commit/reconcile protocol is removed.

Rationale: One interrupted restore could block every later import, and the protection it gave was unreachable in the UI. Details: [backup format](../backup-format.md).

## 2027-01-01: One Library health screen

Decision: Merge the Integrity Center into the health report.

Rationale: Its numbers repeated other screens and led nowhere. Each count now opens the matching links.

## 2027-01-01: Only probes set link health

Decision: Saving, editing, and metadata refresh never write `health_status`. A probe writes only to a row it claimed.

Rationale: Guessed statuses replaced real ones, and late results were stamped on edited or restored links.

## 2027-01-01: Routine maintenance is automated

Decision: CI also builds the shrunk release app and the device-test APKs, and rejects a missing Room schema file or a commit that credits Claude. Dependabot proposes updates monthly. Device tests, signing and publishing stay manual.

Rationale: These mistakes are easy to miss by hand and expensive later. Signing needs the release key, which must not leave its owner.

## 2027-01-01: History rewritten from 20 July 2026

Decision: Remove 13 Claude co-author lines from the commit messages. `main`, `V21` and `v22` were moved to the new commits. Files, authors and dates are unchanged.

Consequence: Commit IDs from 20 July 2026 onward changed. Clones made before this date must be cloned again.
