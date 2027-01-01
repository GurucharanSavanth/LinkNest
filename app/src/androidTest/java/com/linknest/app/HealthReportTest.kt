package com.linknest.app

import android.content.Intent
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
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
import com.linknest.feature.settings.R as SettingsR
import dagger.hilt.android.EntryPointAccessors
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class HealthReportTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun emptyManualBatch_keepsStoredReportVisible() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val entry = EntryPointAccessors.fromApplication(context, ProfilingEntryPoint::class.java)
        val websites = entry.websites()
        val categories = entry.categories()
        assumeTrue("This test requires an empty library on a disposable install", runBlocking {
            websites.getAllWebsiteItems().isEmpty()
        })
        val title = "Health report ${UUID.randomUUID()}"
        val category = runBlocking {
            categories.upsertCategory(CategoryUpsertRequest(
                name = title, colorHex = "#7C4DFF", iconType = IconType.AUTO, iconValue = null,
            ))
        }
        try {
            val id = runBlocking {
                val now = System.currentTimeMillis()
                val id = websites.addWebsite(PersistWebsiteRequest(
                    categoryId = category.id, title = title,
                    normalizedUrl = "https://health-report.invalid/", domain = "health-report.invalid",
                    canonicalUrl = null, finalUrl = null, ogImageUrl = null, faviconUrl = null,
                    chosenIconSource = IconSource.GENERATED, customIconUri = null, emojiIcon = null,
                    tileSizeDp = null, sortOrder = 0, isPinned = false, healthStatus = HealthStatus.UNKNOWN,
                    createdAt = now, updatedAt = now, lastCheckedAt = null,
                ))
                val candidate = websites.getHealthCheckCandidates(staleBefore = now, limit = 1).single()
                websites.updateHealthStatuses(listOf(WebsiteHealthUpdate(candidate.websiteId, HealthStatus.OK, now)))
                assertTrue(websites.getHealthCheckCandidates(staleBefore = now - 1, limit = 1).isEmpty())
                id
            }
            val intent = Intent(Intent.ACTION_VIEW, "linknest://health-report".toUri(), context, MainActivity::class.java)
            ActivityScenario.launch<MainActivity>(intent).use {
                val runCheck = context.getString(SettingsR.string.settings_run_health_check)
                compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(runCheck).performClick()

                val checkedLinks = context.resources.getQuantityString(SettingsR.plurals.settings_checked_links, 0, 0)
                val zeroSummary = context.getString(SettingsR.string.settings_health_result, checkedLinks, 0, 0, 0)
                compose.waitUntil(10_000) { compose.onAllNodesWithText(zeroSummary).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(hasScrollAction()).performScrollToKey(id)
                compose.onNodeWithText(title).assertExists()
            }
        } finally {
            runBlocking { categories.deleteCategory(category.id) }
        }
    }
}
