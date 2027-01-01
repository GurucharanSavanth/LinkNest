package com.linknest.core.data.worker

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import com.linknest.core.data.usecase.RefreshWebsiteMetadataUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
class MetadataRefreshWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val refreshWebsiteMetadataUseCase: RefreshWebsiteMetadataUseCase,
) : CoroutineWorker(appContext, workerParams) {
    // Each link is stored as soon as it is done, so a stopped or retried run continues where it ended.
    override suspend fun doWork(): Result = try {
        val connectivityManager = applicationContext.getSystemService(ConnectivityManager::class.java)
        if (refreshWebsiteMetadataUseCase(isOnline = { connectivityManager.hasInternet() })) {
            Result.success()
        } else {
            Result.retry()
        }
    } catch (cancellationException: CancellationException) {
        throw cancellationException
    } catch (_: Exception) {
        Result.retry()
    } finally {
        // Titles may have changed while the app was in the background.
        refreshHomeWidgets(applicationContext)
    }

    // Wi-Fi without internet would use up every link's only attempt.
    private fun ConnectivityManager.hasInternet(): Boolean =
        getNetworkCapabilities(activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    companion object {
        private const val UNIQUE_WORK_NAME = "linknest-missing-icons"

        /** Cheap to call on every start: the work ends at once when no link is missing its attempt. */
        fun enqueue(context: Context) {
            // A new request already retries with exponential backoff, starting at 30 seconds.
            val request = OneTimeWorkRequestBuilder<MetadataRefreshWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }

        /** Icons fetched for links that a restore is about to replace would be wasted. */
        suspend fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME).await()
        }
    }
}
