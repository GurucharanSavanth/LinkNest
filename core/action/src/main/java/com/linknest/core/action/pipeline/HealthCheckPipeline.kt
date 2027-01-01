package com.linknest.core.action.pipeline

import android.content.Context
import android.net.ConnectivityManager
import com.linknest.core.action.model.HealthCheckPipelineOutput
import com.linknest.core.data.repository.WebsiteRepository
import com.linknest.core.data.usecase.CheckWebsiteHealthUseCase
import com.linknest.core.model.HealthStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class HealthCheckPipeline @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val websiteRepository: WebsiteRepository,
    private val checkWebsiteHealthUseCase: CheckWebsiteHealthUseCase,
) {
    /** Checks links one at a time and saves each result at once, so stopping early loses nothing. */
    suspend operator fun invoke(
        staleBefore: Long = System.currentTimeMillis() - STALE_AFTER_MILLIS,
        limit: Int = 20,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): HealthCheckPipelineOutput {
        val candidates = websiteRepository.getHealthCheckCandidates(staleBefore = staleBefore, limit = limit)
        var okCount = 0
        var failedCount = 0
        candidates.forEachIndexed { index, candidate ->
            val update = checkWebsiteHealthUseCase(candidate)
            // Without a network every link looks broken, so such a result must not be saved.
            // ponytail: Wi-Fi without internet still counts as a network. NET_CAPABILITY_VALIDATED
            // would catch it, but is false on working networks that block Google's probe.
            check(update.status == HealthStatus.OK || hasNetwork()) {
                "No internet connection. Try the health check again when you are online."
            }
            websiteRepository.updateHealthStatuses(listOf(update))
            if (update.status == HealthStatus.OK) okCount++
            if (update.status.isBroken) failedCount++
            onProgress(index + 1, candidates.size)
        }
        return HealthCheckPipelineOutput(
            checkedCount = candidates.size,
            okCount = okCount,
            failedCount = failedCount,
        )
    }

    private fun hasNetwork(): Boolean =
        context.getSystemService(ConnectivityManager::class.java).activeNetwork != null

    private companion object {
        const val STALE_AFTER_MILLIS = 12L * 60L * 60L * 1000L
    }
}
