package com.linknest.core.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.linknest.core.common.time.TimeProvider
import com.linknest.core.data.model.PersistWebsiteRequest
import com.linknest.core.data.model.WebsiteHealthUpdate
import com.linknest.core.database.LinkNestDatabase
import com.linknest.core.database.entity.WebsiteEntryEntity
import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.IconSource
import com.linknest.core.model.WebsitePriority
import com.linknest.core.network.UrlMetadataFetcher
import com.linknest.core.network.model.MetadataResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class MetadataRefreshPreservationTest {
    @Test fun generatedFallback_preservesAllExistingMetadataAndPersonalFields() = runBlocking {
        fixture(IconSource.EMOJI) { f ->
            val before = f.entry()
            f.repository.refreshStaleMetadata(10, 20) { url ->
                MetadataResult("example.com", null, url.normalizedUrl, "example.com", null, null, IconSource.GENERATED)
            }
            assertEquals(before, f.entry().copy(updatedAt = before.updatedAt))
        }
    }

    @Test fun successfulRefresh_preservesUserTitleAndExplicitIconChoices() = runBlocking {
        for (source in listOf(IconSource.EMOJI, IconSource.CUSTOM, IconSource.REL_ICON)) {
            fixture(source) { f ->
                val before = f.entry()
                f.repository.refreshStaleMetadata(10, 20) { freshMetadata() }
                val expectedSource = if (source == IconSource.REL_ICON) IconSource.OG_IMAGE else source
                assertEquals(before.copy(canonicalUrl = "https://example.com/new-canonical",
                    finalUrl = "https://example.com/new-final", ogImageUrl = "https://example.com/new-image",
                    faviconUrl = "https://example.com/new-icon", chosenIconSource = expectedSource,
                    updatedAt = 1_000), f.entry())
            }
        }
    }

    @Test fun lateProbe_afterUrlEdit_doesNotWriteOrReindex() = runBlocking {
        fixture(IconSource.EMOJI) { f ->
            val candidate = f.repository.getHealthCheckCandidates(staleBefore = 10, limit = 1).single()
            f.repository.addWebsite(f.captureRequest().copy(normalizedUrl = "https://example.com/changed"))
            val edited = f.entry()
            assertNotEquals(candidate.normalizedUrl, edited.normalizedUrl)

            f.repository.updateHealthStatuses(listOf(WebsiteHealthUpdate(candidate.websiteId, HealthStatus.DEAD, 30)))

            assertEquals(edited, f.entry())
        }
    }

    @Test fun lateProbe_afterUrlChangesAwayAndBack_doesNotWriteOrReindex() = runBlocking {
        fixture(IconSource.EMOJI) { f ->
            val candidate = f.repository.getHealthCheckCandidates(staleBefore = 10, limit = 1).single()
            val request = f.captureRequest()
            f.repository.addWebsite(request.copy(normalizedUrl = "https://example.com/changed"))
            f.repository.addWebsite(request)
            val edited = f.entry()
            assertEquals(candidate.normalizedUrl, edited.normalizedUrl)

            f.repository.updateHealthStatuses(listOf(WebsiteHealthUpdate(candidate.websiteId, HealthStatus.DEAD, 30)))

            assertEquals(edited, f.entry())
        }
    }

    @Test fun lateProbe_afterRestoreReusesIdAndUrl_doesNotWriteOrReindex() = runBlocking {
        fixture(IconSource.EMOJI) { f ->
            val candidate = f.repository.getHealthCheckCandidates(staleBefore = 10, limit = 1).single()
            val before = f.entry()
            val dao = f.database.websiteDao()
            dao.deleteWebsite(candidate.websiteId)
            assertNull(dao.getWebsiteById(candidate.websiteId))
            assertEquals(candidate.websiteId, dao.insertWebsite(f.seedEntry(IconSource.EMOJI)))
            val restored = f.entry()
            assertEquals(before.normalizedUrl, restored.normalizedUrl)
            assertEquals(before.createdAt, restored.createdAt)
            assertEquals(before.updatedAt, restored.updatedAt)

            f.repository.updateHealthStatuses(listOf(WebsiteHealthUpdate(candidate.websiteId, HealthStatus.DEAD, 30)))

            assertEquals(restored, f.entry())
        }
    }

    @Test fun sameUrlEdit_preservesProbeResult() = runBlocking {
        fixture(IconSource.EMOJI) { f ->
            val before = f.entry()
            f.repository.addWebsite(f.captureRequest().copy(title = "Edited title"))

            val edited = f.entry()
            assertEquals("Edited title", edited.title)
            assertEquals(before.healthStatus, edited.healthStatus)
            assertEquals(before.lastCheckedAt, edited.lastCheckedAt)
        }
    }

    @Test fun changedUrl_startsUnchecked() = runBlocking {
        fixture(IconSource.EMOJI) { f ->
            val changedUrl = "https://example.com/changed"
            f.repository.addWebsite(f.captureRequest().copy(normalizedUrl = changedUrl))

            val edited = f.entry()
            assertEquals(changedUrl, edited.normalizedUrl)
            assertEquals(HealthStatus.UNKNOWN, edited.healthStatus)
            assertNull(edited.lastCheckedAt)
        }
    }

    @Test fun newUrl_startsUnchecked() = runBlocking {
        fixture(IconSource.EMOJI) { f ->
            val newUrl = "https://example.com/new"
            val id = f.repository.addWebsite(f.captureRequest().copy(existingWebsiteId = null, normalizedUrl = newUrl))

            val added = f.entry(id)
            assertEquals(newUrl, added.normalizedUrl)
            assertEquals(HealthStatus.UNKNOWN, added.healthStatus)
            assertNull(added.lastCheckedAt)
        }
    }

    @Test fun concurrentEditOrReplacement_isNotOverwrittenByOldFetch() = runBlocking {
        for (replaceUrl in listOf(false, true)) {
            fixture(IconSource.EMOJI) { f ->
                val before = f.entry()
                val revised = if (replaceUrl) before.copy(normalizedUrl = "https://other.example/new", title = "Restored")
                    else before.copy(title = "Edited while fetching", note = "New note", updatedAt = 2)
                f.repository.refreshStaleMetadata(10, 20) {
                    f.database.websiteDao().updateWebsite(revised)
                    freshMetadata()
                }
                assertEquals(revised, f.entry())
            }
        }
    }

    private fun freshMetadata() = MetadataResult("Remote page title", "https://example.com/new-canonical",
        "https://example.com/new-final", "example.com", "https://example.com/new-image", "https://example.com/new-icon", IconSource.OG_IMAGE)

    private suspend fun fixture(source: IconSource, block: suspend (Fixture) -> Unit) {
        val fixture = Fixture()
        try { fixture.seed(source); block(fixture) } finally { fixture.database.close() }
    }

    private class Fixture {
        private val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, LinkNestDatabase::class.java).build()
        val repository = OfflineFirstWebsiteRepository(database, database.websiteDao(), database.iconCacheDao(),
            database.tagDao(), UrlMetadataFetcher(Dispatchers.IO), object : TimeProvider {
                override fun now() = 1_000L
            }, Dispatchers.Default)

        suspend fun entry(id: Long = 1): WebsiteEntryEntity = database.websiteDao().getWebsiteById(id)!!

        suspend fun captureRequest(): PersistWebsiteRequest {
            val saved = entry()
            return PersistWebsiteRequest(
                existingWebsiteId = saved.id,
                categoryId = saved.categoryId,
                title = saved.title,
                canonicalUrl = saved.canonicalUrl,
                finalUrl = saved.finalUrl,
                normalizedUrl = saved.normalizedUrl,
                domain = saved.domain,
                ogImageUrl = saved.ogImageUrl,
                faviconUrl = saved.faviconUrl,
                chosenIconSource = saved.chosenIconSource,
                customIconUri = saved.customIconUri,
                emojiIcon = saved.emojiIcon,
                tileSizeDp = saved.tileSizeDp,
                sortOrder = saved.sortOrder,
                isPinned = saved.isPinned,
                healthStatus = HealthStatus.REDIRECTED,
                note = saved.note,
                priority = saved.priority,
                createdAt = saved.createdAt,
                updatedAt = 20,
                lastCheckedAt = 20,
            )
        }

        fun seedEntry(source: IconSource) = WebsiteEntryEntity(
            id = 1,
            categoryId = 1,
            title = "My title",
            canonicalUrl = "https://example.com/canonical",
            finalUrl = "https://example.com/final",
            normalizedUrl = "https://example.com/",
            domain = "example.com",
            ogImageUrl = "https://example.com/image",
            faviconUrl = "https://example.com/icon",
            chosenIconSource = source,
            customIconUri = "file:///owned-custom.png",
            emojiIcon = "A",
            tileSizeDp = null,
            sortOrder = 7,
            isPinned = true,
            openCount = 5,
            lastOpenedAt = null,
            lastCheckedAt = 5,
            healthStatus = HealthStatus.OK,
            note = "Keep note",
            reasonSaved = null,
            priority = WebsitePriority.HIGH,
            followUpStatus = FollowUpStatus.NONE,
            revisitAt = null,
            sourceLabel = null,
            customLabel = null,
            createdAt = 1,
            updatedAt = 5,
        )

        suspend fun seed(source: IconSource) {
            withContext(Dispatchers.IO) {
                database.openHelper.writableDatabase.execSQL("INSERT INTO categories VALUES (1, 'Inbox', '#112233', 'AUTO', NULL, 0, 0, 0, 1, 1)")
            }
            database.websiteDao().insertWebsite(seedEntry(source))
        }
    }
}
