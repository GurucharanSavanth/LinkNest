package com.linknest.core.data.storage

import android.content.Context
import android.graphics.BitmapFactory
import com.linknest.core.common.coroutine.IoDispatcher
import com.linknest.core.data.backup.assetChecksum
import com.linknest.core.data.model.PersistedIconCache
import com.linknest.core.model.IconSource
import com.linknest.core.network.PublicWebClient
import com.linknest.core.network.model.MetadataResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

class IconStorageManager @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /** Caches the site's own icon, or its preview image when that icon cannot be used. */
    suspend fun resolveIcon(
        metadata: MetadataResult,
        fetchedAt: Long,
    ): Pair<IconSource, PersistedIconCache?> {
        cacheIcon(metadata.faviconUrl, fetchedAt)?.let { icon ->
            val source = when (metadata.chosenIconSource) {
                IconSource.APPLE_TOUCH_ICON, IconSource.REL_ICON -> metadata.chosenIconSource
                // Older bookmarks can carry OG_IMAGE or GENERATED next to a favicon address.
                else -> IconSource.FAVICON_FALLBACK
            }
            return source to icon
        }
        cacheIcon(metadata.ogImageUrl, fetchedAt)?.let { return IconSource.OG_IMAGE to it }
        return IconSource.GENERATED to null
    }

    suspend fun cacheIcon(
        sourceUrl: String?,
        fetchedAt: Long,
    ): PersistedIconCache? = withContext(ioDispatcher) {
        if (sourceUrl.isNullOrBlank()) return@withContext null
        var pendingFile: File? = null
        try {
            val response = PublicWebClient.fetch(sourceUrl, MAX_ICON_BYTES, timeoutMillis = TIMEOUT_MILLIS)
            if (response.code !in 200..299) return@withContext null
            // Trust the bytes, not the Content-Type header: an SVG or an HTML error page is no icon.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(response.bytes, 0, response.bytes.size, bounds)
            if (bounds.outWidth <= 0) return@withContext null
            val hash = response.bytes.assetChecksum()
            val iconDir = LinkNestStorage.iconCacheDirectory(appContext).apply { mkdirs() }
            val iconFile = File(iconDir, hash)
            val tempFile = File.createTempFile("icon-", ".tmp", iconDir).also { pendingFile = it }
            tempFile.writeBytes(response.bytes)
            // Replace even an identical file: the new modification time keeps cleanup away from it
            // until the bookmark that uses it is saved.
            if (!tempFile.renameTo(iconFile)) tempFile.copyTo(iconFile, overwrite = true)
            PersistedIconCache(
                sourceUrl = sourceUrl,
                localUri = iconFile.toURI().toString(),
                contentHash = hash,
                mimeType = bounds.outMimeType,
                fetchedAt = fetchedAt,
                updatedAt = fetchedAt,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            pendingFile?.delete()
        }
    }

    private companion object {
        const val MAX_ICON_BYTES = 512 * 1024
        const val TIMEOUT_MILLIS = 5_000L
    }
}
