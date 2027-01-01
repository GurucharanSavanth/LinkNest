package com.linknest.feature.addedit

import com.linknest.core.model.IconSource
import com.linknest.core.model.MetadataPreview
import com.linknest.core.model.TagModel
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddEditUiStateTest {
    @Test fun titleText_followsThePageUntilTheUserTypes() {
        val fetched = AddEditUiState(metadataPreview = preview(title = "Example Page"))

        assertEquals("Example Page", fetched.titleText)
        assertEquals("Mine", fetched.copy(title = "Mine").titleText)
        assertEquals("", fetched.copy(title = "").titleText)
        assertEquals("", AddEditUiState(metadataPreview = preview(title = "Example.com")).titleText)
    }

    @Test fun offeredTags_matchTheTypedTextAndSkipSelectedOnes() {
        val state = AddEditUiState(
            availableTags = listOf(TagModel(1, "Kotlin"), TagModel(2, "Cooking"), TagModel(3, "Кино")),
            selectedTags = listOf("kotlin"),
        )

        assertEquals(listOf("Cooking", "Кино"), state.offeredTags.map { it.name })
        assertEquals(listOf("Кино"), state.copy(tagDraft = " ки ").offeredTags.map { it.name })
    }

    @Test fun details_openForAStoredRevisitDate() {
        val date = LocalDate.of(2027, 3, 14)
        val state = AddEditUiState(revisitAt = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())

        assertEquals(date, state.revisitDate)
        assertTrue(state.hasDetails)
        assertFalse(AddEditUiState(note = "A visible note").hasDetails)
    }

    @Test fun paste_takesTheFirstLineWithText() {
        assertEquals("https://example.com/a", " \r\n\n  https://example.com/a \r\nsecond line".firstTextLine())
        assertEquals(null, " \n\t".firstTextLine())
    }

    private fun preview(title: String) = MetadataPreview(
        title = title,
        normalizedUrl = "https://example.com/",
        canonicalUrl = null,
        domain = "example.com",
        ogImageUrl = null,
        faviconUrl = null,
        chosenIconSource = IconSource.GENERATED,
    )
}
