package com.linknest.app.startup

import android.content.Context
import com.linknest.app.HealthWorkScheduler
import com.linknest.app.shortcut.ShortcutPublisher
import com.linknest.core.data.usecase.ObserveUserPreferencesUseCase
import com.linknest.core.data.worker.MetadataRefreshWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Process-wide startup work, started by the first activity so widget and worker wake-ups skip it. */
@Singleton
class DeferredStartupCoordinator @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val observeUserPreferencesUseCase: ObserveUserPreferencesUseCase,
    private val healthWorkScheduler: HealthWorkScheduler,
    private val shortcutPublisher: ShortcutPublisher,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false

    /** Main thread only; later calls in the same process do nothing. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            observeUserPreferencesUseCase()
                .map { preferences -> preferences.backgroundHealthChecksEnabled }
                .distinctUntilChanged()
                .collectLatest { backgroundHealthChecksEnabled ->
                    healthWorkScheduler.sync(backgroundHealthChecksEnabled)
                }
        }
        scope.launch(Dispatchers.IO) {
            delay(STARTUP_DELAY_MILLIS)
            runCatching { shortcutPublisher.publishDynamicShortcuts() }
            runCatching { MetadataRefreshWorker.enqueue(appContext) }
            // Index left behind by versions that still used AppSearch.
            File(appContext.filesDir, "appsearch").deleteRecursively()
        }
    }

    private companion object {
        const val STARTUP_DELAY_MILLIS = 1_500L
    }
}
