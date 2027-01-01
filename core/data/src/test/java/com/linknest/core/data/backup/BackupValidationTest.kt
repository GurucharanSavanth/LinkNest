package com.linknest.core.data.backup

import com.linknest.core.data.model.BackupSavedFilter
import com.linknest.core.data.model.BackupSnapshot
import com.linknest.core.data.model.BackupTag
import com.linknest.core.data.model.BackupCategory
import com.linknest.core.model.IconType
import org.json.JSONException
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupValidationTest {
    private val empty = BackupSnapshot(schemaVersion = 6, exportedAt = 1, categories = emptyList(),
        websites = emptyList(), tags = emptyList(), websiteTags = emptyList(), mappings = emptyList())

    @Test fun acceptsEmptyLibrary() { validateBackup(empty) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateTagNamesBeforeDatabaseWrites() {
        validateBackup(empty.copy(tags = listOf(BackupTag(1, "Tag"), BackupTag(2, "Tag"))))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidIdentity() { validateBackup(empty.copy(tags = listOf(BackupTag(0, "Tag")))) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsIdsThatWouldExhaustTheDatabase() { validateBackup(empty.copy(tags = listOf(BackupTag(Long.MAX_VALUE, "Tag")))) }

    @Test(expected = JSONException::class)
    fun rejectsSavedSearchTheAppCannotRead() {
        validateBackup(empty.copy(savedFilters = listOf(BackupSavedFilter(1, "Broken", "{\"categoryIds\":[\"work\"]}", 1, 1))))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedSchema() { validateBackup(empty.copy(schemaVersion = 0)) }

    @Test fun newerSchemaAsksForAnUpdateBeforeAnyOtherCheck() {
        val failure = assertThrows(IllegalArgumentException::class.java) {
            validateBackup(empty.copy(schemaVersion = 7, mediaVersion = 2))
        }
        assertTrue(failure.message.orEmpty().contains("newer version of LinkNest"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMalformedCategoryColorBeforeItReachesTheEditor() {
        validateBackup(empty.copy(categories = listOf(category("not-a-color"))))
    }

    @Test fun acceptsRgbAndArgbCategoryColors() {
        listOf("#123aBC", "#ff123aBC").forEach { color ->
            validateBackup(empty.copy(categories = listOf(category(color))))
        }
    }

    private fun category(color: String) = BackupCategory(1, "Inbox", color, IconType.AUTO, null,
        0, false, false, 1, 1)
}
