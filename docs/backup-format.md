# Backup format and recovery

LinkNest writes format-v2 JSON envelopes containing kind `linknest.backup`, metadata, and base64-encoded GZIP snapshot data. SHA-256 covers compressed bytes. This detects accidental corruption; it does not authenticate a file and is not encryption. Legacy plain snapshots and backup schemas 1 through 6 remain readable. The backup schema (`BACKUP_SCHEMA_VERSION`, 6) is separate from the Room database version: a database migration that does not change the payload does not bump it. Newer schemas are rejected with a request to update the app. Unknown JSON keys are ignored, including the retired `iconCache` rows and `encryptedBackupsEnabled` preference of older exports.

Encoded input and expanded snapshot text each have a 32 MiB character limit. Streaming external reads stop at that limit. The serializer also rejects envelopes exceeding the import limit. Snapshots contain categories, websites, tags, relationships, mappings, saved filters, integrity events, recent queries and optional preferences. Enum/database identifiers are unchanged. The current device's backup-folder preference and permission grant are never replaced from JSON.

## Replacement boundary

Promise: before every restore LinkNest keeps a verified copy of your library. The two newest copies are kept. A restore is never refused because of an earlier one, and a failed restore changes nothing, including the kept copies.

Import previews incoming/current counts and requires replacement confirmation. The whole replacement is one repository call, `importSnapshot(snapshot)`, and callers cannot skip the copy:

1. The incoming snapshot is validated. Its custom images are validated and published under generated names.
2. One Room transaction reads the current library, writes it as a recovery copy, and only then deletes and inserts rows. No other write can fall between the copy and the deletion. The copy is validated, fsynced and read back; if that fails, for example on a full disk, nothing is deleted.
3. After the commit, copies beyond the two newest are pruned, unreferenced images are removed and preferences are written.

Any failure before the commit rolls Room back, deletes the copy this attempt created, removes its images and reports `BackupRestoreException`, which always means that nothing was changed. Ordinary failures after the commit are warnings on a completed replacement. Once validation has passed, the operation runs to its end even if the caller is cancelled: Room returns from a cancelled transaction before that transaction has ended, so the outcome would be unknown and the copy could be discarded while the replacement still commits. A cancellation raised after the commit, for example by the preference store, still propagates.

Room, files and DataStore are not one cross-store transaction. If Android kills the process during a restore, SQLite keeps either the complete old or the complete new library, and the copy of the old one stays on disk in both cases. Nothing needs to be reconciled.

## Recovery retention

Exports use only `latest-backup.json`, and a manual save always copies that staged file, so it still works when Android recreates the app behind the file picker. Recovery uses generated `recovery-<UUID>.json` files and an AtomicFile-published `recovery-index.json` that lists file name and whole-file SHA-256, newest first. Recovery copies contain their own portable images. Ordinary exports cannot overwrite or delete them.

Two copies of at most 32 MiB encoded bytes each are kept. Until a restore has committed, its new copy is a third one, and no older file is deleted before that. A process death in between leaves the third copy; it is tolerated and pruned, together with any partly written file, after the next restore that commits. Because the newest copy is the one offered for undo, an interrupted restore that had not committed offers a copy of the library that is still present.

If the library is identical to the newest kept copy, ignoring the export time, that copy is reused and is not discarded when the restore fails. An older identical copy is not reused, because the newest copy must always be the library that the last restore replaced.

Structure is validated when a copy is written. Discovery verifies each file against its recorded hash and skips missing or damaged ones, so a damaged newest copy falls back to the older one; previewing a copy parses and validates it again. File names from the index must match the generated pattern. AtomicFile first restores `.bak` and discards interrupted `.new` writes of the index. If the index still cannot be read, the copies are found by file name, ordered by modification time and accepted only if their content validates, so a damaged index neither blocks a restore nor hides the copies. Indexes of older versions, which also recorded completion state, phase and fingerprints, are read by ignoring those keys. Staged exports open exactly `latest-backup.json` with AtomicFile recovery. Published files are read back because AtomicFile may only log a failed rename.

Settings distinguishes Import last export from undoing the last restore. Both preview and require replacement confirmation, and an undo keeps a copy like any other restore, so it can be undone too. External exports remain recommended for device loss.

## Portable custom images (additive media version 1)

The snapshot adds `mediaVersion: 1`, `assets`, `omittedCustomImages`, and optional website `customIconAssetId`. Each asset has `id` (lowercase SHA-256 of decoded file bytes), `mimeType` and base64 `data`. Duplicate byte-identical images share one ID. No asset filename/path is accepted from JSON. Legacy custom URI fields are read only for compatibility and are never opened during import; legacy icon cache rows are ignored.

Exports include only canonical files directly inside this installation's app-owned `icon-cache` or `backup-media` directory. Foreign file paths and content URIs are omitted and counted for preview/reporting; this implementation does not export grant-backed content URIs. Exported custom URI fields are cleared. Regenerable remote caches and their paths are omitted; there are no network downloads during import/export. Existing custom image source preference remains intact, with a local fallback when the image is unavailable.

Limits: 128 assets, 512 KiB encoded-file bytes per image, 8 MiB total file bytes, PNG/JPEG/WebP only, maximum 2048 pixels per side and 4,194,304 pixels per image, and 8,388,608 pixels across assets (approximately 32 MiB decoded RGBA). Before publishing files, import checks IDs/references, duplicate/missing assets, base64 and checksums, byte budgets, actual decoder MIME/dimensions and successful bitmap decoding. Assets cannot provide permissions or traversal names.

Published files use generated app-private `backup-media/asset-<UUID>.image` names. All assets validate before any file or database replacement. Files are fsynced before database references are written. Rollback checks live Room references and removes unreferenced generated files; the next export/import also reconciles abandoned files after restart. A background startup-only cleanup hook is not established. Prior library media is recoverable from the kept self-contained recovery copies. The same cleanup deletes files in the app-owned `icon-cache` directory that no custom icon and no `icon_cache` row references and that are more than one hour old; the margin protects an icon whose row is still being saved. Files outside these two directories, and unknown files in `backup-media`, are never deleted by media cleanup.

## Regression evidence

`BackupOutputTest` covers successful UTF-8 write/close, null stream and injected write/flush/close failure. `BackupAssetsTest` covers additive compatibility and malformed/oversized asset metadata. `RecoveryBackupStoreTest` covers two-copy retention, rollback of a failed restore, reuse of only the newest identical copy, pruning after process death, indexes of older versions, damaged index and damaged-newest fallback, export independence, injected index-publication failure and AtomicFile recovery. `BackupBoundaryTest` covers consecutive restores and undo, a failed restore leaving library and copies unchanged, refusal without a copy, cancellation and a concurrent write inside the transaction, post-commit warnings/cancellation, separate isolated source/destination media round-trip without the source file, reopen, media rollback/recovery, icon cache cleanup, malformed decoder input and foreign-path omission. `BackupRestoreTest` covers all backed-up relational tables, preferences, cache preservation on rollback and original transaction failure.

These are test definitions, not execution claims. BackupProviderTest adds an isolated wrapped DocumentsProvider exercising null streams, revoked access, streamed chunks/truncation, creation/open failures, broken-pipe writes, successful output and cleanup ownership. Pure output tests inject flush/close exceptions at the stream boundary; these are not claims about every real SAF provider. Real provider-specific revocation/creation/close behavior, process interruption at every filesystem phase, grant-backed custom image export and every disk-pressure/restart combination remain distinct from these deterministic checks.
