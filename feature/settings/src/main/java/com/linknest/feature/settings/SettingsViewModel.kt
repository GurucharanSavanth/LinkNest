package com.linknest.feature.settings

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.linknest.core.data.backup.BackupFileManager
import com.linknest.core.data.backup.BackupSerializer
import com.linknest.core.data.backup.ReadResult
import com.linknest.core.data.backup.StagedBackupInfo
import com.linknest.core.data.backup.WriteResult
import com.linknest.core.data.backup.validateBackup
import com.linknest.core.data.model.BackupSnapshot
import com.linknest.core.data.repository.CategoryRepository
import com.linknest.core.data.usecase.ExportDataUseCase
import com.linknest.core.data.usecase.GetAllWebsiteItemsUseCase
import com.linknest.core.data.usecase.ImportDataUseCase
import com.linknest.core.data.usecase.ObserveUserPreferencesUseCase
import com.linknest.core.data.usecase.UpdateBackgroundHealthChecksUseCase
import com.linknest.core.data.usecase.UpdateBackupFolderUriUseCase
import com.linknest.core.data.usecase.UpdateTileDensityModeUseCase
import com.linknest.core.data.worker.MetadataRefreshWorker
import com.linknest.core.data.worker.refreshHomeWidgets
import com.linknest.core.model.SelectableCategory
import com.linknest.core.model.TileDensityMode
import com.linknest.core.model.UserPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException

sealed interface ExportStatus {
    object Idle : ExportStatus
    object Building : ExportStatus
    /** The export is staged on disk and waits for a destination. */
    data class ReadyToSave(val fileName: String) : ExportStatus
    data class Saved(val location: String) : ExportStatus
    data class Failed(val reason: String) : ExportStatus
}

sealed interface ImportStatus {
    object Idle : ImportStatus
    object Running : ImportStatus
    data class Preview(val snapshot: BackupSnapshot, val currentCount: Int) : ImportStatus
    data class Success(val websiteCount: Int, val categoryCount: Int) : ImportStatus
    data class Failed(val reason: String) : ImportStatus
}

data class SettingsUiState(
    val archivedCategories: List<SelectableCategory> = emptyList(),
    val isLoading: Boolean = true,
    val preferences: UserPreferences = UserPreferences(),
    val exportStatus: ExportStatus = ExportStatus.Idle,
    val importStatus: ImportStatus = ImportStatus.Idle,
    val stagedInfo: StagedBackupInfo? = null,
    val recoveryInfo: StagedBackupInfo? = null,
    /** True only while the library is being replaced; leaving then could edit a link of the old one. */
    val isRestoring: Boolean = false,
    val userMessage: String? = null,
) {
    val isExporting: Boolean get() = exportStatus is ExportStatus.Building
    /** Reading a file for the preview, or replacing the library. */
    val isImporting: Boolean get() = importStatus is ImportStatus.Running
    val hasStagedBackup: Boolean get() = stagedInfo != null
    val isBackupBusy: Boolean get() = isExporting || isImporting ||
        exportStatus is ExportStatus.ReadyToSave || importStatus is ImportStatus.Preview
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val categoryRepository: CategoryRepository,
    observeUserPreferencesUseCase: ObserveUserPreferencesUseCase,
    private val updateTileDensityModeUseCase: UpdateTileDensityModeUseCase,
    private val updateBackgroundHealthChecksUseCase: UpdateBackgroundHealthChecksUseCase,
    private val updateBackupFolderUriUseCase: UpdateBackupFolderUriUseCase,
    private val getAllWebsiteItemsUseCase: GetAllWebsiteItemsUseCase,
    private val exportDataUseCase: ExportDataUseCase,
    private val importDataUseCase: ImportDataUseCase,
    private val backupSerializer: BackupSerializer,
    private val backupFileManager: BackupFileManager,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            categoryRepository.observeArchivedCategories()
                .catch { failure -> _uiState.update { it.copy(userMessage = failure.message) } }
                .collect { categories -> _uiState.update { it.copy(archivedCategories = categories) } }
        }

        viewModelScope.launch {
            observeUserPreferencesUseCase().collect { prefs ->
                _uiState.update { it.copy(isLoading = false, preferences = prefs) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) { refreshBackupInfo() }
    }

    private fun refreshBackupInfo() {
        val staged = backupFileManager.getStagedBackupInfo()
        val recovery = backupFileManager.getRecoveryBackupInfo()
        _uiState.update { it.copy(stagedInfo = staged, recoveryInfo = recovery) }
    }

    // ── Preferences ──────────────────────────────────────────────────────────

    fun onTileDensityModeSelected(mode: TileDensityMode) = viewModelScope.launch { updateTileDensityModeUseCase(mode) }
    fun onBackgroundHealthChecksChanged(enabled: Boolean) = viewModelScope.launch { updateBackgroundHealthChecksUseCase(enabled) }

    fun onBackupFolderSelected(uri: String?) {
        viewModelScope.launch {
            updateBackupFolderUriUseCase(uri)
            _uiState.update {
                it.copy(userMessage = if (uri != null) appContext.getString(R.string.settings_folder_set) else appContext.getString(R.string.settings_folder_cleared))
            }
        }
    }

    // ── Export ───────────────────────────────────────────────────────────────

    fun onExportBackup() {
        if (uiState.value.isBackupBusy) return
        _uiState.update { it.copy(exportStatus = ExportStatus.Building, userMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val snapshot = exportDataUseCase()
                val pkg = backupSerializer.serialize(snapshot)
                backupFileManager.stageBackup(pkg)
                val info = backupFileManager.getStagedBackupInfo()
                val folderUri = uiState.value.preferences.backupFolderUri
                if (folderUri != null) {
                    // Save to the user's chosen folder; fall back to the manual picker on failure.
                    when (val result = backupFileManager.writeToFolder(appContext.contentResolver, folderUri.toUri(), pkg)) {
                        is WriteResult.Ok -> _uiState.update {
                            it.copy(exportStatus = ExportStatus.Saved(result.uriLabel), stagedInfo = info, userMessage = appContext.getString(R.string.settings_saved_to_folder))
                        }
                        is WriteResult.Error -> _uiState.update {
                            it.copy(exportStatus = ExportStatus.ReadyToSave(pkg.fileName), stagedInfo = info, userMessage = appContext.getString(R.string.settings_choose_destination, result.message))
                        }
                    }
                } else {
                    _uiState.update {
                        it.copy(exportStatus = ExportStatus.ReadyToSave(pkg.fileName), stagedInfo = info, userMessage = appContext.getString(R.string.settings_backup_ready))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        exportStatus = ExportStatus.Failed(e.message ?: appContext.getString(R.string.settings_export_failed)),
                        userMessage = e.message ?: appContext.getString(R.string.settings_export_failed),
                    )
                }
            }
        }
    }

    fun onSaveExportToUri(resolver: ContentResolver, uri: Uri) {
        val status = uiState.value.exportStatus
        // Idle here means the app was recreated while the picker was open; the staged file is still that export.
        if (status !is ExportStatus.ReadyToSave && status !is ExportStatus.Idle) return
        _uiState.update { it.copy(exportStatus = ExportStatus.Building) }
        viewModelScope.launch(Dispatchers.IO) {
            when (val result = backupFileManager.writeStagedToUri(resolver, uri)) {
                is WriteResult.Ok -> _uiState.update {
                    it.copy(
                        exportStatus = ExportStatus.Saved(result.uriLabel),
                        userMessage = appContext.getString(R.string.settings_save_success),
                    )
                }
                is WriteResult.Error -> _uiState.update {
                    it.copy(
                        exportStatus = ExportStatus.Failed(result.message),
                        userMessage = result.message,
                    )
                }
            }
        }
    }

    fun onExportSaveCancelled() {
        if (uiState.value.exportStatus !is ExportStatus.ReadyToSave) return
        _uiState.update {
            it.copy(
                exportStatus = ExportStatus.Idle,
                userMessage = appContext.getString(R.string.settings_save_cancelled),
            )
        }
    }

    // ── Import ───────────────────────────────────────────────────────────────

    fun onImportFromStaged() = previewImport { backupFileManager.readStagedBackup() }

    fun onImportFromRecovery() = previewImport { backupFileManager.readRecoveryBackup() }

    fun onImportFromUri(resolver: ContentResolver, uri: Uri) =
        previewImport { backupFileManager.readFromUri(resolver, uri) }

    fun onImportFromText(text: String) = previewImport { ReadResult.Ok(text) }

    private fun previewImport(read: suspend () -> ReadResult) {
        if (uiState.value.isBackupBusy) return
        _uiState.update { it.copy(importStatus = ImportStatus.Running, userMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val status: ImportStatus = try {
                when (val result = read()) {
                    is ReadResult.Ok -> {
                        val snapshot = backupSerializer.deserialize(result.payload)
                        validateBackup(snapshot)
                        ImportStatus.Preview(snapshot, getAllWebsiteItemsUseCase().size)
                    }
                    is ReadResult.Error -> ImportStatus.Failed(result.message)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: JSONException) {
                ImportStatus.Failed(appContext.getString(R.string.settings_backup_invalid))
            } catch (_: VirtualMachineError) {
                // A small crafted file can unfold into more objects or nesting than memory allows.
                ImportStatus.Failed(appContext.getString(R.string.settings_backup_invalid))
            } catch (failure: Exception) {
                ImportStatus.Failed(failure.message ?: appContext.getString(R.string.settings_backup_invalid))
            }
            _uiState.update { it.copy(importStatus = status) }
        }
    }

    fun confirmImport() {
        val preview = uiState.value.importStatus as? ImportStatus.Preview ?: return
        _uiState.update { it.copy(importStatus = ImportStatus.Running, isRestoring = true) }
        viewModelScope.launch {
            // A confirmed replacement must finish even if the user leaves Settings.
            withContext(Dispatchers.IO + NonCancellable) { replaceLibrary(preview.snapshot) }
        }
    }

    private suspend fun replaceLibrary(snapshot: BackupSnapshot) {
        try {
            MetadataRefreshWorker.cancel(appContext)
            val summary = importDataUseCase(snapshot)
            _uiState.update {
                it.copy(
                    importStatus = ImportStatus.Success(summary.importedWebsites, summary.importedCategories),
                    isRestoring = false,
                    userMessage = (listOf(appContext.getString(R.string.settings_restore_complete)) + summary.warnings).joinToString("\n"),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            _uiState.update {
                it.copy(
                    importStatus = ImportStatus.Failed(failure.message ?: appContext.getString(R.string.settings_restore_failed)),
                    isRestoring = false,
                )
            }
        }
        refreshBackupInfo()
        // Cached icons are never part of a backup, and widgets must not keep links of the old library.
        MetadataRefreshWorker.enqueue(appContext)
        refreshHomeWidgets(appContext)
    }

    fun resetImportStatus() {
        if (uiState.value.importStatus is ImportStatus.Running) return
        _uiState.update { it.copy(importStatus = ImportStatus.Idle) }
    }

    // ── Archived categories ──────────────────────────────────────────────────

    fun restoreCategory(id: Long) {
        viewModelScope.launch {
            try {
                categoryRepository.archiveCategory(id, false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _uiState.update { it.copy(userMessage = failure.message) }
            }
        }
    }

    fun onMessageConsumed() {
        _uiState.update { it.copy(userMessage = null) }
    }
}
