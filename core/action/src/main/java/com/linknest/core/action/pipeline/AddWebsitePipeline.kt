package com.linknest.core.action.pipeline

import com.linknest.core.action.model.AddWebsitePipelineInput
import com.linknest.core.action.model.AddWebsitePipelineOutput
import com.linknest.core.action.model.keepPersonalFieldsOf
import com.linknest.core.data.mapper.asPreview
import com.linknest.core.data.model.PersistWebsiteRequest
import com.linknest.core.data.model.fillMissing
import com.linknest.core.data.model.mergeMetadataInto
import com.linknest.core.data.repository.DomainCategoryMappingRepository
import com.linknest.core.data.repository.TagRepository
import com.linknest.core.data.repository.WebsiteRepository
import com.linknest.core.data.storage.IconStorageManager
import com.linknest.core.model.DuplicateDecision
import com.linknest.core.model.HealthStatus
import com.linknest.core.model.IconSource
import com.linknest.core.model.MetadataPreview
import com.linknest.core.network.DEVICE_SCHEMES
import com.linknest.core.network.UrlMetadataFetcher
import com.linknest.core.network.UrlNormalizer
import com.linknest.core.network.model.MetadataResult
import com.linknest.core.network.model.NormalizedUrl
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class AddWebsitePipeline @Inject constructor(
    private val urlNormalizer: UrlNormalizer,
    private val metadataFetcher: UrlMetadataFetcher,
    private val iconStorageManager: IconStorageManager,
    private val websiteRepository: WebsiteRepository,
    private val tagRepository: TagRepository,
    private val mappingRepository: DomainCategoryMappingRepository,
) {
    /** Throws with a user-readable message, leaving every saved link unchanged, when this one cannot be saved. */
    suspend operator fun invoke(input: AddWebsitePipelineInput): AddWebsitePipelineOutput {
        val isEditMode = input.existingWebsiteId != null
        val normalized = urlNormalizer.normalize(input.rawUrl).getOrElse { cause ->
            throw IllegalArgumentException(cause.message ?: "Unable to normalize URL.", cause)
        }
        val metadata = metadataFor(input, normalized)
        val categoryId = requireNotNull(
            input.selectedCategoryId
                ?: mappingRepository.suggestCategory(normalized.domain, contextHint = metadata.title)?.categoryId,
        ) { "Select or accept a category before saving." }
        val title = input.title?.takeIf(String::isNotBlank) ?: metadata.title
            .replace(Regex("\\s*[|\\-•]\\s*${Regex.escape(normalized.domain)}\$"), "")
            .trim()
            .ifBlank { metadata.title }
            .ifBlank { normalized.domain }

        val duplicateCheck = if (isEditMode) {
            null
        } else {
            websiteRepository.findDuplicates(
                normalizedUrl = normalized.normalizedUrl,
                finalUrl = metadata.finalUrl,
                domain = normalized.domain,
                // A bare domain is only a placeholder title, so it must not match other links of the site.
                title = title.takeUnless { it.equals(normalized.domain, ignoreCase = true) }.orEmpty(),
            )
        }
        val output = AddWebsitePipelineOutput(
            websiteId = null,
            metadataPreview = metadata.asPreview(normalized.normalizedUrl),
            duplicateCheck = duplicateCheck,
            requiresDuplicateDecision = duplicateCheck?.hasDuplicates == true && input.duplicateDecision == null,
            warnings = normalized.warnings(),
        )
        if (output.requiresDuplicateDecision) return output

        val existingId = input.existingWebsiteId ?: when (input.duplicateDecision) {
            null, DuplicateDecision.KEEP_BOTH -> null
            DuplicateDecision.CANCEL_SAVE -> error("Save cancelled.")
            DuplicateDecision.REPLACE_EXISTING,
            DuplicateDecision.MERGE_METADATA,
            DuplicateDecision.MOVE_EXISTING,
            -> checkNotNull(duplicateCheck?.primaryMatch?.websiteId) {
                "The original website no longer exists. Review duplicates again."
            }
        }
        val existing = existingId?.let { id ->
            checkNotNull(websiteRepository.getWebsiteById(id)) { "The original website no longer exists." }
        }
        // Ids survive a restore, so after one the same id can belong to another link.
        check(!isEditMode || input.preview == null || existing?.normalizedUrl == input.preview.normalizedUrl) {
            "This link changed since you opened it. Open it again."
        }
        if (existing != null && input.duplicateDecision == DuplicateDecision.MOVE_EXISTING) {
            websiteRepository.moveWebsiteToCategory(existing.id, categoryId)
            return output.copy(websiteId = existing.id)
        }

        // A page that could not be read must not replace what the saved link already knows.
        val known = existing?.takeIf { !isEditMode && metadata.chosenIconSource == IconSource.GENERATED }
        // An edit saves exactly what the form shows, so that a value can be cleared.
        val fields = if (isEditMode || existing == null) input else input.keepPersonalFieldsOf(existing)
        val now = System.currentTimeMillis()
        val keptIcon = existing?.takeIf { saved ->
            when (saved.chosenIconSource) {
                IconSource.CUSTOM -> fields.customIconUri != null
                IconSource.EMOJI -> fields.emojiIcon != null
                // Older versions chose the share banner; the next edit swaps it for the site's own icon.
                // If that download fails, addWebsite leaves the cached banner in place.
                IconSource.OG_IMAGE -> false
                else -> isEditMode && saved.normalizedUrl == normalized.normalizedUrl &&
                    saved.cachedIconUri?.endsWith(".svg") == false
            }
        }
        val (iconSource, iconCache) = keptIcon?.let { it.chosenIconSource to null }
            ?: iconStorageManager.resolveIcon(metadata, fetchedAt = now)

        val mergeTarget = existing.takeIf { input.duplicateDecision == DuplicateDecision.MERGE_METADATA }
        val request = PersistWebsiteRequest(
            existingWebsiteId = existing?.id,
            categoryId = categoryId,
            title = if (input.title.isNullOrBlank()) known?.title ?: title else title,
            canonicalUrl = metadata.canonicalUrl ?: known?.canonicalUrl,
            finalUrl = metadata.finalUrl,
            normalizedUrl = normalized.normalizedUrl,
            domain = normalized.domain,
            ogImageUrl = metadata.ogImageUrl ?: known?.ogImageUrl,
            faviconUrl = metadata.faviconUrl ?: known?.faviconUrl,
            chosenIconSource = iconSource,
            customIconUri = fields.customIconUri,
            emojiIcon = fields.emojiIcon,
            tileSizeDp = fields.tileSizeDp,
            sortOrder = existing?.takeIf { it.categoryId == categoryId }?.sortOrder
                ?: websiteRepository.getNextSortOrder(categoryId),
            isPinned = fields.isPinned,
            // Only a probe sets health; addWebsite keeps the last result while the URL stays the same.
            healthStatus = HealthStatus.UNKNOWN,
            lastCheckedAt = null,
            note = fields.note,
            reasonSaved = fields.reasonSaved,
            priority = fields.priority,
            followUpStatus = fields.followUpStatus,
            revisitAt = fields.revisitAt,
            sourceLabel = fields.sourceLabel,
            customLabel = fields.customLabel,
            createdAt = now,
            updatedAt = now,
            tagIds = tagRepository.ensureTags(fields.tagNames).map { it.id },
            iconCache = iconCache,
        ).let { captured -> mergeTarget?.let(captured::mergeMetadataInto) ?: captured }
        val websiteId = websiteRepository.addWebsite(request)

        try {
            mappingRepository.recordUsage(domain = request.domain, categoryId = request.categoryId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The link is saved; losing one category hint must not report a failed save.
        }
        return output.copy(websiteId = websiteId)
    }

    private suspend fun metadataFor(input: AddWebsitePipelineInput, normalized: NormalizedUrl): MetadataResult {
        val saved = input.preview?.takeIf { it.normalizedUrl == normalized.normalizedUrl }?.toMetadataResult()
        // A page that loaded always has at least a fallback favicon. Without one the link was saved
        // offline, so editing it tries again.
        if (saved != null && (input.existingWebsiteId == null || saved.faviconUrl != null)) return saved
        val fresh = metadataFetcher.fetch(normalized)
        return if (saved == null) fresh else fresh.fillMissing(saved)
    }

    private fun MetadataPreview.toMetadataResult(): MetadataResult = MetadataResult(
        title = title,
        canonicalUrl = canonicalUrl,
        finalUrl = finalUrl ?: normalizedUrl,
        domain = domain,
        ogImageUrl = ogImageUrl,
        faviconUrl = faviconUrl,
        chosenIconSource = chosenIconSource,
    )

    private fun NormalizedUrl.warnings(): List<String> = buildList {
        if (normalizedUrl.length > WARNING_URL_LENGTH) add("URL is unusually long and may not work in every app.")
        if (wasInsecureSchemeUpgraded) add("Insecure HTTP input was upgraded to HTTPS.")
        if (isInternationalizedHost) add("Internationalized domain was normalized to a punycode-safe host.")
        val scheme = normalizedUrl.substringBefore(':').lowercase()
        if (scheme in DEVICE_SCHEMES) {
            add("Saved. It opens in an app that supports ${scheme.uppercase()}. LinkNest does not read its title or check its health.")
        } else if (hasUnsupportedScheme) {
            add("This link is saved, but LinkNest cannot open it, fetch its title or check its health, because it is not a web address.")
        }
    }

    private companion object {
        const val WARNING_URL_LENGTH = 2048
    }
}
