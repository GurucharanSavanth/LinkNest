package com.linknest.feature.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linknest.core.action.model.HealthCheckPipelineOutput
import com.linknest.core.action.pipeline.HealthCheckPipeline
import com.linknest.core.data.usecase.ObserveLibraryHealthUseCase
import com.linknest.core.model.LibraryHealth
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The counts on the Library health screen; each one opens the search that lists its links. */
enum class LibraryIssue { BROKEN, NEEDS_ATTENTION, DUPLICATES, UNSORTED }

data class HealthReportUiState(
    val isLoading: Boolean = true,
    /** Null until the library was read, and when it could not be read. */
    val health: LibraryHealth? = null,
    val isRunning: Boolean = false,
    /** Completed and total probes of the current run; null until the first result arrives. */
    val progress: Pair<Int, Int>? = null,
    val summary: HealthCheckPipelineOutput? = null,
    val userMessage: String? = null,
)

@HiltViewModel
class HealthReportViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observeLibraryHealthUseCase: ObserveLibraryHealthUseCase,
    private val healthCheckPipeline: HealthCheckPipeline,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HealthReportUiState())
    val uiState: StateFlow<HealthReportUiState> = _uiState.asStateFlow()

    init {
        observeLibraryHealthUseCase()
            .onEach { health -> _uiState.update { it.copy(isLoading = false, health = health) } }
            .catch { failure -> _uiState.update { it.copy(isLoading = false, userMessage = failure.message) } }
            .launchIn(viewModelScope)
        // Once per launch of the shortcut, not again when the process is restored.
        if (savedStateHandle.get<Boolean>(HEALTH_REPORT_AUTO_RUN_ARG) == true) {
            savedStateHandle[HEALTH_REPORT_AUTO_RUN_ARG] = false
            runHealthCheck()
        }
    }

    /** Every result is stored as the run goes and reaches the screen through the observed library. */
    fun runHealthCheck() {
        if (uiState.value.isRunning) return
        _uiState.update { it.copy(isRunning = true, progress = null, userMessage = null) }
        viewModelScope.launch {
            try {
                val summary = healthCheckPipeline(
                    onProgress = { completed, total -> _uiState.update { it.copy(progress = completed to total) } },
                )
                _uiState.update { it.copy(isRunning = false, summary = summary) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _uiState.update { it.copy(isRunning = false, userMessage = failure.message) }
            }
        }
    }

    fun onMessageConsumed() {
        _uiState.update { it.copy(userMessage = null) }
    }
}
