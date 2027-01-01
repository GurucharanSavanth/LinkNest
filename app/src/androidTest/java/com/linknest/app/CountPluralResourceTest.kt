package com.linknest.app

import android.content.res.Configuration
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import com.linknest.feature.dashboard.R as DashboardR
import com.linknest.feature.settings.R as SettingsR

class CountPluralResourceTest {
    @Test fun englishCounts_andRestoreMessages_useSingularOnlyForOne() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resources = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            setLocale(Locale.ENGLISH)
        }).resources
        for (count in listOf(0, 1, 2, 300)) {
            val websites = "$count ${if (count == 1) "website" else "websites"}"
            val categories = "$count ${if (count == 1) "category" else "categories"}"
            assertEquals(websites, resources.getQuantityString(DashboardR.plurals.dashboard_website_count, count, count))
            assertEquals(websites, resources.getQuantityString(SettingsR.plurals.settings_website_count, count, count))
            assertEquals(categories, resources.getQuantityString(SettingsR.plurals.settings_category_count, count, count))
            val links = if (count == 1) "link" else "links"
            assertEquals("Checked $count $links", resources.getQuantityString(SettingsR.plurals.settings_checked_links, count, count))
            assertEquals("$count broken $links", resources.getQuantityString(SettingsR.plurals.settings_broken_links, count, count))
            assertEquals("$count $links ${if (count == 1) "needs" else "need"} attention",
                resources.getQuantityString(SettingsR.plurals.settings_attention_links, count, count))
            assertEquals("$count duplicate $links", resources.getQuantityString(SettingsR.plurals.settings_duplicate_links, count, count))
            assertEquals("$count unsorted $links", resources.getQuantityString(SettingsR.plurals.settings_unsorted_links, count, count))
            assertEquals("Restored $websites in $categories.", resources.getString(
                SettingsR.string.settings_restored_counts, websites, categories))
        }
        assertEquals(
            "Replace 1 website with 1 website in 1 category. A copy of your current library is kept, so you can undo this.",
            resources.getString(SettingsR.string.settings_replace_preview,
                resources.getQuantityString(SettingsR.plurals.settings_website_count, 1, 1),
                resources.getQuantityString(SettingsR.plurals.settings_website_count, 1, 1),
                resources.getQuantityString(SettingsR.plurals.settings_category_count, 1, 1)),
        )
    }
}
