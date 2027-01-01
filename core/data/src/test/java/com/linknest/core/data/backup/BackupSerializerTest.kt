package com.linknest.core.data.backup

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.GZIPOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupSerializerTest {
    private val serializer = BackupSerializer()

    @Test
    fun deserialize_v2Payload_preservesFullSnapshot() {
        val payload = v2Payload(snapshotJson())

        val parsed = serializer.deserialize(payload)

        assertEquals(6, parsed.schemaVersion)
        assertEquals("0.1.0", parsed.appVersion)
        assertEquals(1, parsed.categories.size)
        assertEquals(true, parsed.categories.single().isArchived)
        assertEquals(1, parsed.websites.size)
        assertEquals(1, parsed.tags.size)
        assertEquals(1, parsed.websiteTags.size)
        assertEquals(1, parsed.mappings.size)
        assertEquals(1, parsed.savedFilters.size)
        assertEquals(1, parsed.events.size)
        assertEquals(1, parsed.recentQueries.size)
        assertEquals("GRID", parsed.preferences?.layoutMode)
        assertEquals(false, parsed.preferences?.backgroundHealthChecksEnabled)
    }

    @Test
    fun deserialize_v2Payload_rejectsChecksumMismatch() {
        val payload = v2Payload(snapshotJson()).replace("sha256:", "sha256:bad")

        assertThrows(IllegalArgumentException::class.java) {
            serializer.deserialize(payload)
        }
    }

    @Test
    fun deserialize_legacyPayload_importsRequiredFields() {
        val parsed = serializer.deserialize(snapshotJson())

        assertEquals(1, parsed.websites.size)
        assertEquals("GRID", parsed.preferences?.layoutMode)
        // Older exports can carry icon cache rows for links that no longer exist; they must still import.
        validateBackup(parsed)
    }

    @Test
    fun serialize_roundTrip_unencrypted() {
        val snapshot = serializer.deserialize(snapshotJson())

        val pkg = serializer.serialize(snapshot)
        val restored = serializer.deserialize(pkg.payload)

        assertEquals(snapshot.categories.size, restored.categories.size)
        assertEquals(snapshot.websites.size, restored.websites.size)
        assertEquals(snapshot.tags.size, restored.tags.size)
        assertEquals(snapshot.preferences?.layoutMode, restored.preferences?.layoutMode)
    }

    @Test
    fun deserialize_unknownEnumValues_fallBackToDefaultsInsteadOfAborting() {
        // A backup written by a newer app version can carry enum values this build doesn't know.
        val json = snapshotJson()
            .replace("\"iconType\": \"EMOJI\"", "\"iconType\": \"FUTURE_ICON_TYPE\"")
            .replace("\"chosenIconSource\": \"REL_ICON\"", "\"chosenIconSource\": \"FUTURE_SOURCE\"")
            .replace("\"priority\": \"HIGH\"", "\"priority\": \"SUPER_URGENT\"")
            .replace("\"followUpStatus\": \"REVIEW\"", "\"followUpStatus\": \"FUTURE_STATUS\"")

        val parsed = serializer.deserialize(json)

        assertEquals(1, parsed.categories.size)
        assertEquals(1, parsed.websites.size)
        // Unknown values degrade to neutral defaults rather than throwing.
        assertEquals(com.linknest.core.model.WebsitePriority.NORMAL, parsed.websites.single().priority)
        assertEquals(com.linknest.core.model.FollowUpStatus.NONE, parsed.websites.single().followUpStatus)
    }

    @Test
    fun deserialize_preferencesMissingKeys_doesNotAbortImport() {
        // Drop three pref keys (single-token replacements avoid trimIndent whitespace fragility).
        val json = snapshotJson()
            .replace(", \"tileSizeDp\": 160", "")
            .replace(", \"tileDensityMode\": \"COMFORTABLE\"", "")
            .replace(", \"encryptedBackupsEnabled\": true", "")

        val parsed = serializer.deserialize(json)

        assertEquals(1, parsed.websites.size)
        assertEquals("GRID", parsed.preferences?.layoutMode)
        // Missing keys fall back to defaults instead of throwing JSONException.
        assertEquals("ADAPTIVE", parsed.preferences?.tileDensityMode)
        assertEquals(112, parsed.preferences?.tileSizeDp)
    }

    @Test
    fun deserialize_gzipBomb_abortsBeforeMaterializing() {
        // Decompressed content exceeds MAX_CHARS (32 MiB). Streamed here so the test itself
        // never holds a 32 MiB source string in memory.
        val compressed = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                val chunk = "A".repeat(64 * 1024)
                var written = 0L
                val target = 33L * 1024 * 1024
                while (written < target) {
                    writer.write(chunk)
                    written += chunk.length
                }
            }
        }.toByteArray()
        val payload = JSONObject()
            .put("kind", "linknest.backup")
            .put(
                "meta",
                JSONObject()
                    .put("version", 2)
                    .put("schemaVersion", 6)
                    .put("exportedAt", 1234L)
                    .put("checksum", compressed.sha256())
                    .put("compression", "GZIP"),
            )
            .put("data", Base64.getEncoder().encodeToString(compressed))
            .toString()

        assertThrows(IllegalArgumentException::class.java) {
            serializer.deserialize(payload)
        }
    }

    private fun v2Payload(snapshotJson: String): String {
        val compressed = gzip(snapshotJson)
        return JSONObject()
            .put("kind", "linknest.backup")
            .put(
                "meta",
                JSONObject()
                    .put("version", 2)
                    .put("appVersion", "0.1.0")
                    .put("schemaVersion", 6)
                    .put("exportedAt", 1234L)
                    .put("checksum", compressed.sha256())
                    .put("encryption", "none")
                    .put("compression", "GZIP"),
            )
            .put("data", Base64.getEncoder().encodeToString(compressed))
            .toString()
    }

    private fun snapshotJson(): String = """
    {
      "schemaVersion": 6,
      "exportedAt": 1234,
      "appVersion": "0.1.0",
      "categories": [
        {
          "id": 1, "name": "Archive", "colorHex": "#445566",
          "iconType": "EMOJI", "iconValue": "A", "sortOrder": 0,
          "isCollapsed": false, "isArchived": true, "createdAt": 10, "updatedAt": 20
        }
      ],
      "websites": [
        {
          "id": 2, "categoryId": 1, "title": "Example",
          "canonicalUrl": "https://example.com", "finalUrl": "https://example.com/",
          "normalizedUrl": "https://example.com/", "domain": "example.com",
          "ogImageUrl": "", "faviconUrl": "https://example.com/favicon.ico",
          "chosenIconSource": "REL_ICON", "customIconUri": "", "emojiIcon": "",
          "tileSizeDp": 144, "sortOrder": 0, "isPinned": true, "openCount": 4,
          "lastOpenedAt": 30, "lastCheckedAt": 40, "healthStatus": "OK",
          "note": "note", "reasonSaved": "reason", "priority": "HIGH",
          "followUpStatus": "REVIEW", "revisitAt": 50, "sourceLabel": "manual",
          "customLabel": "docs", "createdAt": 10, "updatedAt": 20
        }
      ],
      "tags": [{ "id": 3, "name": "dev" }],
      "websiteTags": [{ "websiteId": 2, "tagId": 3 }],
      "mappings": [{ "domain": "example.com", "categoryId": 1, "usageCount": 2, "lastUsedAt": 60 }],
      "savedFilters": [{ "id": 4, "name": "Pinned", "specJson": "{}", "createdAt": 10, "updatedAt": 20 }],
      "events": [{ "id": 5, "type": "BACKUP_EXPORT", "title": "Export", "summary": "ok", "successful": true, "createdAt": 70 }],
      "iconCache": [
        {
          "id": 6, "websiteId": 999, "sourceUrl": "https://example.com/favicon.ico",
          "localUri": "file://icon.webp", "contentHash": "abc", "mimeType": "image/webp",
          "etag": "v1", "fetchedAt": 80, "updatedAt": 90
        }
      ],
      "recentQueries": [{ "id": 7, "query": "example", "useCount": 3, "lastUsedAt": 100 }],
      "preferences": {
        "layoutMode": "GRID", "tileSizeDp": 160, "tileDensityMode": "COMFORTABLE",
        "backgroundHealthChecksEnabled": false, "encryptedBackupsEnabled": true
      }
    }
    """.trimIndent()

    private fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).bufferedWriter(StandardCharsets.UTF_8).use { it.write(text) }
        return out.toByteArray()
    }

    private fun ByteArray.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(this)
        return "sha256:" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
