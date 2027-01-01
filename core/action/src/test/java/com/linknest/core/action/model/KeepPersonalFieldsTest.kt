package com.linknest.core.action.model

import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.IconSource
import com.linknest.core.model.WebsiteListItem
import com.linknest.core.model.WebsitePriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepPersonalFieldsTest {
    private val saved = WebsiteListItem(
        id = 7, categoryId = 2, title = "Saved title", domain = "example.com",
        normalizedUrl = "https://example.com/", finalUrl = null, canonicalUrl = null, ogImageUrl = null,
        faviconUrl = null, chosenIconSource = IconSource.CUSTOM, customIconUri = "file:///icon.png",
        emojiIcon = "*", tileSizeDp = 112, cachedIconUri = null, isPinned = true, openCount = 9,
        lastOpenedAt = 3, lastCheckedAt = 4, healthStatus = HealthStatus.OK, note = "Saved note",
        reasonSaved = "Research", priority = WebsitePriority.HIGH, followUpStatus = FollowUpStatus.REVIEW,
        revisitAt = 20, sourceLabel = "Work", customLabel = "Read", sortOrder = 5, tagNames = listOf("Saved"),
    )
    private val blankForm = AddWebsitePipelineInput(rawUrl = "example.com", selectedCategoryId = 9)

    @Test fun blankForm_keepsEverySavedPersonalValue() {
        val expected = blankForm.copy(
            customIconUri = "file:///icon.png", emojiIcon = "*", tileSizeDp = 112, isPinned = true,
            tagNames = listOf("Saved"), note = "Saved note", reasonSaved = "Research",
            priority = WebsitePriority.HIGH, followUpStatus = FollowUpStatus.REVIEW, revisitAt = 20,
            sourceLabel = "Work", customLabel = "Read",
        )
        assertEquals(expected, blankForm.keepPersonalFieldsOf(saved))
    }

    @Test fun filledForm_winsAndTagsAreCombined() {
        val form = blankForm.copy(
            tagNames = listOf("New"), note = "New note", priority = WebsitePriority.LOW,
            followUpStatus = FollowUpStatus.DONE, revisitAt = 30,
        )
        val result = form.keepPersonalFieldsOf(saved)
        assertEquals(listOf("Saved", "New"), result.tagNames)
        assertEquals("New note", result.note); assertEquals(WebsitePriority.LOW, result.priority)
        assertEquals(FollowUpStatus.DONE, result.followUpStatus); assertEquals(30L, result.revisitAt)
        assertEquals("Work", result.sourceLabel); assertTrue(result.isPinned)
    }
}
