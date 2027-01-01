package com.linknest.app

import android.content.Intent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.linknest.app.testing.ProfilingEntryPoint
import com.linknest.core.data.model.CategoryUpsertRequest
import com.linknest.core.data.model.PersistWebsiteRequest
import com.linknest.core.data.model.WebsiteHealthUpdate
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.IconSource
import com.linknest.core.model.IconType
import com.linknest.feature.search.R as SearchR
import com.linknest.feature.settings.R as SettingsR
import dagger.hilt.android.EntryPointAccessors
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class LibraryHealthTilesTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun eachTile_opensTheSearchThatListsExactlyItsLinks() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val entry = EntryPointAccessors.fromApplication(context, ProfilingEntryPoint::class.java)
        val websites = entry.websites()
        val categories = entry.categories()
        assumeTrue("This test requires an empty library on a disposable install", runBlocking {
            websites.getAllWebsiteItems().isEmpty()
        })
        val title = "Health tiles ${UUID.randomUUID()}"
        val category = runBlocking {
            categories.upsertCategory(CategoryUpsertRequest(
                name = title, colorHex = "#7C4DFF", iconType = IconType.AUTO, iconValue = null,
            ))
        }
        try {
            // Two broken links without tags that share a title on one site: every tile counts both.
            runBlocking {
                val now = System.currentTimeMillis()
                repeat(2) { index ->
                    websites.addWebsite(PersistWebsiteRequest(
                        categoryId = category.id, title = title,
                        normalizedUrl = "https://health-tiles.invalid/$index", domain = "health-tiles.invalid",
                        canonicalUrl = null, finalUrl = null, ogImageUrl = null, faviconUrl = null,
                        chosenIconSource = IconSource.GENERATED, customIconUri = null, emojiIcon = null,
                        tileSizeDp = null, sortOrder = index, isPinned = false, healthStatus = HealthStatus.UNKNOWN,
                        createdAt = now, updatedAt = now, lastCheckedAt = null,
                    ))
                }
                val claimed = websites.getHealthCheckCandidates(staleBefore = now, limit = 2)
                websites.updateHealthStatuses(claimed.map { WebsiteHealthUpdate(it.websiteId, HealthStatus.DEAD, now) })
            }
            val intent = Intent(Intent.ACTION_VIEW, "linknest://health-report".toUri(), context, MainActivity::class.java)
            ActivityScenario.launch<MainActivity>(intent).use {
                val editResult = context.getString(SearchR.string.search_edit_website, title)
                for ((spokenCount, chip) in listOf(
                    SettingsR.plurals.settings_broken_links to SearchR.string.search_broken,
                    SettingsR.plurals.settings_attention_links to SearchR.string.search_needs_attention,
                    SettingsR.plurals.settings_duplicate_links to SearchR.string.search_duplicates,
                    SettingsR.plurals.settings_unsorted_links to SearchR.string.search_unsorted,
                )) {
                    val tile = context.resources.getQuantityString(spokenCount, 2, 2)
                    waitForDescription(tile, count = 1)
                    compose.onNodeWithContentDescription(tile).performClick()
                    waitForDescription(editResult, count = 2)
                    compose.onNode(hasText(context.getString(chip)) and isSelectable()).assertIsSelected()
                    compose.onNodeWithContentDescription(context.getString(SearchR.string.search_back)).performClick()
                }
            }
        } finally {
            runBlocking { categories.deleteCategory(category.id) }
        }
    }

    private fun waitForDescription(description: String, count: Int) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().size == count
        }
    }
}
