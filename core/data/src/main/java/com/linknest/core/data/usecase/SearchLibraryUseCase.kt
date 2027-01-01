package com.linknest.core.data.usecase

import com.linknest.core.common.coroutine.DefaultDispatcher
import com.linknest.core.common.time.TimeProvider
import com.linknest.core.data.model.isPlaceholderTitle
import com.linknest.core.data.repository.CategoryRepository
import com.linknest.core.model.DashboardCategory
import com.linknest.core.model.FollowUpStatus
import com.linknest.core.model.SavedFilterSpec
import com.linknest.core.model.WebsiteListItem
import java.text.Normalizer
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

class SearchLibraryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val timeProvider: TimeProvider,
    @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) {
    /** Live results for the current criteria; null while there are no criteria. */
    operator fun invoke(specs: Flow<SavedFilterSpec>): Flow<List<WebsiteListItem>?> =
        combine(specs, categoryRepository.observeDashboardCategories()) { spec, categories ->
            searchLibrary(categories, spec, timeProvider.now())
        }.flowOn(dispatcher)
}

// ponytail: scans every link for each change, about 90 ms at 5,000 links on an emulator. Keep the
// folded text of each link if libraries grow far past that.
internal fun searchLibrary(
    categories: List<DashboardCategory>,
    spec: SavedFilterSpec,
    now: Long,
): List<WebsiteListItem>? {
    val terms = queryTerms(spec.query)
    if (terms.isEmpty() && spec.copy(query = "") == SavedFilterSpec()) return null

    val duplicates = if (spec.duplicatesOnly) duplicateIds(categories.flatMap { it.websites }) else emptySet()
    val matches = categories.flatMap { category ->
        category.websites.filter { website ->
            website.passesFilters(spec, duplicates, now) && website.matchesAll(terms, category.name)
        }
    }
    val titlePrefix = terms.joinToString(" ")
    return matches.sortedWith(
        when {
            spec.recentOnly -> compareByDescending<WebsiteListItem> { it.lastOpenedAt }
            spec.duplicatesOnly -> compareBy<WebsiteListItem>({ it.domain }, { it.title.lowercase() })
            else -> compareByDescending<WebsiteListItem> { it.title.foldAccents().startsWith(titlePrefix, ignoreCase = true) }
                .thenByDescending { it.isPinned }
                .thenByDescending { it.openCount }
        },
    )
}

private fun WebsiteListItem.passesFilters(spec: SavedFilterSpec, duplicates: Set<Long>, now: Long): Boolean =
    (spec.categoryIds.isEmpty() || categoryId in spec.categoryIds) &&
        (spec.tagNames.isEmpty() || spec.tagNames.any { tag -> tagNames.any { it.equals(tag, ignoreCase = true) } }) &&
        (spec.healthStatuses.isEmpty() || healthStatus in spec.healthStatuses) &&
        (spec.followUpStatuses.isEmpty() || followUpStatus in spec.followUpStatuses) &&
        (spec.priorities.isEmpty() || priority in spec.priorities) &&
        (!spec.pinnedOnly || isPinned) &&
        (!spec.recentOnly || lastOpenedAt != null) &&
        (!spec.duplicatesOnly || id in duplicates) &&
        (!spec.includeNeedsAttention || needsAttention(now)) &&
        (!spec.unsortedOnly || isUnsorted)

internal fun WebsiteListItem.needsAttention(now: Long): Boolean =
    healthStatus.needsAttention ||
        (followUpStatus != FollowUpStatus.NONE && followUpStatus != FollowUpStatus.DONE) ||
        (revisitAt ?: Long.MAX_VALUE) <= now

/** The words of a query, ready for [matchesAll]. */
fun queryTerms(query: String): List<String> =
    query.trim().split(WHITESPACE).filter(String::isNotEmpty).map(String::foldAccents)

/** True when every one of the [queryTerms] is part of some text the user can see on the link or its category. */
fun WebsiteListItem.matchesAll(terms: List<String>, categoryName: String): Boolean = terms.all { term ->
    title.containsTerm(term) ||
        domain.containsTerm(term) ||
        normalizedUrl.containsTerm(term) ||
        finalUrl.containsTerm(term) ||
        note.containsTerm(term) ||
        reasonSaved.containsTerm(term) ||
        sourceLabel.containsTerm(term) ||
        customLabel.containsTerm(term) ||
        tagNames.any { it.containsTerm(term) } ||
        categoryName.containsTerm(term)
}

/** Links that share an address, or a title on the same site, with another link in [items]. */
fun duplicateIds(items: List<WebsiteListItem>): Set<Long> {
    val idsByKey = HashMap<Any, MutableSet<Long>>()
    items.forEach { item ->
        val title = (item.domain to item.title.lowercase()).takeUnless { isPlaceholderTitle(item.title, item.domain) }
        listOfNotNull<Any>(item.normalizedUrl, item.finalUrl, title).forEach { key ->
            idsByKey.getOrPut(key) { mutableSetOf() }.add(item.id)
        }
    }
    // A canonical address counts only when another link really leads there: many sites declare
    // their home page as the canonical address of every page.
    items.forEach { item -> item.canonicalUrl?.let { idsByKey[it] }?.add(item.id) }
    return idsByKey.values.filter { it.size > 1 }.flatten().toSet()
}

private fun String?.containsTerm(term: String): Boolean = this != null && foldAccents().contains(term, ignoreCase = true)

private fun String.foldAccents(): String =
    if (all { it.code < 128 }) this else Normalizer.normalize(this, Normalizer.Form.NFD).replace(COMBINING_MARKS, "")

private val WHITESPACE = Regex("\\s+")
private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")
