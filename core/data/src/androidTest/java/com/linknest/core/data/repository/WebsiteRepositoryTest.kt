package com.linknest.core.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.linknest.core.common.time.TimeProvider
import com.linknest.core.data.model.PersistWebsiteRequest
import com.linknest.core.data.model.PersistedIconCache
import com.linknest.core.database.LinkNestDatabase
import com.linknest.core.database.entity.CategoryEntity
import com.linknest.core.model.IconSource
import com.linknest.core.model.IconType
import com.linknest.core.network.UrlMetadataFetcher
import com.linknest.core.network.model.MetadataResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class WebsiteRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, LinkNestDatabase::class.java,
    ).build()
    private val repository = OfflineFirstWebsiteRepository(database, database.websiteDao(), database.iconCacheDao(),
        database.tagDao(), UrlMetadataFetcher(Dispatchers.IO), object : TimeProvider {
            override fun now() = 1_000L
        }, Dispatchers.Default)

    @Before fun seedCategory() = runBlocking {
        database.categoryDao().insertCategory(CategoryEntity(
            id = 1, name = "Inbox", colorHex = "#112233", iconType = IconType.AUTO, iconValue = null, sortOrder = 0,
            isCollapsed = false, isArchived = false, createdAt = 1, updatedAt = 1,
        ))
        Unit
    }

    @After fun closeDatabase() = database.close()

    @Test fun newIcon_replacesTheStoredOne_andAnotherSiteDropsIt() = runBlocking {
        val id = repository.addWebsite(request("https://example.com/", iconCache = icon("a")))
        val edit = request("https://example.com/", iconCache = icon("b")).copy(existingWebsiteId = id)
        repository.addWebsite(edit)
        assertEquals("file:///b", storedIcon(id))

        repository.addWebsite(edit.copy(normalizedUrl = "https://example.com/other", iconCache = null))
        assertEquals("The same site keeps its icon", "file:///b", storedIcon(id))

        repository.addWebsite(request("https://other.example/").copy(existingWebsiteId = id, domain = "other.example"))
        assertNull(database.iconCacheDao().getByWebsiteId(id))
    }

    @Test fun everyLinkGetsOneIconAttempt_andAnEditedLinkRefusesTheOldOne() = runBlocking {
        val filled = repository.addWebsite(request("https://example.com/1"))
        val failed = repository.addWebsite(request("https://example.com/2"))
        val edited = repository.addWebsite(request("https://example.com/3"))
        val page = MetadataResult("Remote title", null, "https://example.com/", "example.com", null, null, IconSource.REL_ICON)
        assertEquals(setOf(filled, failed, edited), repository.refreshStaleMetadata(10, 20) { page }.toSet())
        assertEquals("Remote title", database.websiteDao().getWebsiteById(filled)!!.title)

        val beforeEdit = repository.getWebsiteById(edited)!!
        repository.addWebsite(request("https://example.com/changed").copy(existingWebsiteId = edited))
        repository.saveFetchedIcon(repository.getWebsiteById(filled)!!, IconSource.FAVICON_FALLBACK, icon("a"))
        repository.saveFetchedIcon(repository.getWebsiteById(failed)!!, IconSource.GENERATED, null)
        repository.saveFetchedIcon(beforeEdit, IconSource.REL_ICON, icon("b"))

        assertEquals("file:///a", storedIcon(filled))
        assertEquals(IconSource.FAVICON_FALLBACK, database.websiteDao().getWebsiteById(filled)!!.chosenIconSource)
        assertNotNull("A failed attempt is recorded", database.iconCacheDao().getByWebsiteId(failed))
        assertEquals(listOf(edited), repository.refreshStaleMetadata(2_000, 20) { page })
    }

    @Test fun exactDuplicate_winsOverANewerLinkWithTheSameTitle() = runBlocking {
        val exact = repository.addWebsite(request("https://example.com/a").copy(title = "Login"))
        repository.addWebsite(request("https://example.com/b").copy(title = "Login", updatedAt = 9))

        val result = repository.findDuplicates("https://example.com/a", null, "example.com", "Login")
        assertEquals(2, result.matches.size)
        assertEquals(exact, result.primaryMatch?.websiteId)

        repository.addWebsite(request("https://example.com/c"))
        assertFalse("A domain used as the title is no identity",
            repository.findDuplicates("https://example.com/d", null, "example.com", "example.com").hasDuplicates)
    }

    private suspend fun storedIcon(id: Long): String? = database.iconCacheDao().getByWebsiteId(id)?.localUri

    private fun icon(name: String) = PersistedIconCache("https://example.com/$name", "file:///$name", name, "image/png", 1, 1)

    private fun request(url: String, iconCache: PersistedIconCache? = null) = PersistWebsiteRequest(
        categoryId = 1, title = "example.com", canonicalUrl = null, finalUrl = null, normalizedUrl = url,
        domain = "example.com", ogImageUrl = null, faviconUrl = null, chosenIconSource = IconSource.GENERATED,
        customIconUri = null, emojiIcon = null, tileSizeDp = null, sortOrder = 0, isPinned = false,
        createdAt = 1, updatedAt = 1, iconCache = iconCache,
    )
}
