package com.linknest.feature.settings

import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linknest.core.designsystem.component.GlassPanel
import com.linknest.core.designsystem.component.LinkNestGradientBackground
import com.linknest.core.model.TileDensityMode

@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onOpenHealthReport: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var folderPickerOpen by rememberSaveable { mutableStateOf(false) }
    var importPickerOpen by rememberSaveable { mutableStateOf(false) }

    (uiState.importStatus as? ImportStatus.Preview)?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::resetImportStatus,
            title = { Text(stringResource(R.string.settings_replace_title)) },
            text = {
                Text(stringResource(
                    R.string.settings_replace_preview,
                    pluralStringResource(R.plurals.settings_website_count, preview.currentCount, preview.currentCount),
                    pluralStringResource(R.plurals.settings_website_count, preview.snapshot.websites.size, preview.snapshot.websites.size),
                    pluralStringResource(R.plurals.settings_category_count, preview.snapshot.categories.size, preview.snapshot.categories.size),
                ))
            },
            confirmButton = { TextButton(onClick = viewModel::confirmImport) { Text(stringResource(R.string.settings_replace_library)) } },
            dismissButton = { TextButton(onClick = viewModel::resetImportStatus) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }

    val backupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        folderPickerOpen = false
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }.onSuccess { viewModel.onBackupFolderSelected(uri.toString()) }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) {
            viewModel.onExportSaveCancelled()
        } else {
            viewModel.onSaveExportToUri(context.contentResolver, uri)
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        importPickerOpen = false
        if (uri != null) {
            viewModel.onImportFromUri(context.contentResolver, uri)
        }
    }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.onMessageConsumed()
        }
    }

    // Guard against a second Save-As picker launching after rotation: the status stays
    // ReadyToSave while the picker is open, and a recreated LaunchedEffect would re-fire.
    // fileName is unique per export, so a fresh export still launches. Survives rotation.
    var launchedSaveFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(uiState.exportStatus) {
        val status = uiState.exportStatus
        if (status is ExportStatus.ReadyToSave && launchedSaveFor != status.fileName) {
            launchedSaveFor = status.fileName
            saveLauncher.launch(status.fileName)
        } else if (status !is ExportStatus.ReadyToSave) {
            launchedSaveFor = null
        }
    }

    SettingsScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onRestoreCategory = viewModel::restoreCategory,
        onBack = onBack,
        onOpenHealthReport = onOpenHealthReport,
        onTileDensityModeSelected = viewModel::onTileDensityModeSelected,
        onBackgroundHealthChecksChanged = viewModel::onBackgroundHealthChecksChanged,
        onSetBackupFolder = {
            if (!folderPickerOpen && !uiState.isBackupBusy) {
                folderPickerOpen = true
                backupFolderLauncher.launch(null)
            }
        },
        onClearBackupFolder = { viewModel.onBackupFolderSelected(null) },
        onExportBackup = viewModel::onExportBackup,
        onImportFromStaged = viewModel::onImportFromStaged,
        onImportFromRecovery = viewModel::onImportFromRecovery,
        onImportFromFile = {
            if (!importPickerOpen && !uiState.isBackupBusy) {
                importPickerOpen = true
                importFileLauncher.launch(arrayOf("*/*"))
            }
        },
        onImportFromText = viewModel::onImportFromText,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(
    onRestoreCategory: (Long) -> Unit,
    uiState: SettingsUiState,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onOpenHealthReport: () -> Unit,
    onTileDensityModeSelected: (TileDensityMode) -> Unit,
    onBackgroundHealthChecksChanged: (Boolean) -> Unit,
    onSetBackupFolder: () -> Unit,
    onClearBackupFolder: () -> Unit,
    onExportBackup: () -> Unit,
    onImportFromStaged: () -> Unit,
    onImportFromRecovery: () -> Unit,
    onImportFromFile: () -> Unit,
    onImportFromText: (String) -> Unit,
) {
    var showPasteDialog by rememberSaveable { mutableStateOf(false) }

    if (showPasteDialog) {
        PasteImportDialog(
            onDismiss = { showPasteDialog = false },
            onImport = { text ->
                showPasteDialog = false
                onImportFromText(text)
            },
        )
    }

    // A form opened from the old library could overwrite a link of the restored one.
    BackHandler(enabled = uiState.isRestoring) {}

    LinkNestGradientBackground(modifier = modifier) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.settings_settings)) },
                    navigationIcon = {
                        IconButton(onClick = onBack, enabled = !uiState.isRestoring) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_go_back))
                        }
                    },
                )
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    GlassPanel {
                        SectionTitle(stringResource(R.string.settings_appearance))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(stringResource(R.string.settings_tile_density), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TileDensityMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = uiState.preferences.tileDensityMode == mode,
                                    onClick = { onTileDensityModeSelected(mode) },
                                    label = { Text(when (mode) {
                                        TileDensityMode.ADAPTIVE -> stringResource(R.string.settings_adaptive)
                                        TileDensityMode.COMPACT -> stringResource(R.string.settings_compact)
                                        TileDensityMode.COMFORTABLE -> stringResource(R.string.settings_comfortable)
                                    }) },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.settings_controls_how_many_tiles_fit_per_row_in_grid_mode),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                item {
                    GlassPanel {
                        SectionTitle(stringResource(R.string.settings_link_health))
                        Spacer(modifier = Modifier.height(12.dp))
                        SettingToggle(
                            title = stringResource(R.string.settings_background_health_monitoring),
                            description = stringResource(R.string.settings_periodic_health_checks_in_background_with_network_constraints),
                            checked = uiState.preferences.backgroundHealthChecksEnabled,
                            icon = { Icon(Icons.Rounded.HealthAndSafety, contentDescription = null) },
                            onCheckedChange = onBackgroundHealthChecksChanged,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(onClick = onOpenHealthReport, enabled = !uiState.isRestoring) { Text(stringResource(R.string.settings_library_health)) }
                    }
                }

                item {
                    BackupRestorePanel(
                        uiState = uiState,
                        onSetBackupFolder = onSetBackupFolder,
                        onClearBackupFolder = onClearBackupFolder,
                        onExportBackup = onExportBackup,
                        onImportFromStaged = onImportFromStaged,
                        onImportFromRecovery = onImportFromRecovery,
                        onImportFromFile = onImportFromFile,
                        onPasteImport = { showPasteDialog = true },
                    )
                }

                if (uiState.archivedCategories.isNotEmpty()) {
                    item(key = "archived-categories") {
                        GlassPanel {
                            SectionTitle(stringResource(R.string.settings_archived_categories))
                            uiState.archivedCategories.forEach { category ->
                                TextButton(onClick = { onRestoreCategory(category.id) }, enabled = !uiState.isRestoring) {
                                    Text(stringResource(R.string.settings_restore_category, category.name))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun BackupRestorePanel(
    uiState: SettingsUiState,
    onSetBackupFolder: () -> Unit,
    onClearBackupFolder: () -> Unit,
    onExportBackup: () -> Unit,
    onImportFromStaged: () -> Unit,
    onImportFromRecovery: () -> Unit,
    onImportFromFile: () -> Unit,
    onPasteImport: () -> Unit,
) {
    GlassPanel {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(stringResource(R.string.settings_backup_restore))
            if (uiState.exportStatus is ExportStatus.Saved) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = stringResource(R.string.settings_saved), tint = Color(0xFF4CAF50), modifier = Modifier.size(20.dp))
            }
        }

        uiState.stagedInfo?.let { info ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(
                    R.string.settings_last_export_summary,
                    info.modifiedAtMillis.formatTimestamp(),
                    Formatter.formatShortFileSize(LocalContext.current, info.sizeBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Export section
        Text(stringResource(R.string.settings_export), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onExportBackup,
            enabled = !uiState.isBackupBusy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (uiState.isExporting) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.padding(start = 6.dp))
            Text(stringResource(R.string.settings_export_backup))
        }

        // Backup folder row
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                val folderUri = uiState.preferences.backupFolderUri
                Text(
                    text = if (folderUri != null) stringResource(R.string.settings_export_folder_set) else stringResource(R.string.settings_no_export_folder),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (folderUri != null) FontWeight.SemiBold else FontWeight.Normal,
                )
                if (folderUri != null) {
                    Text(folderUri.toUri().lastPathSegment.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        FlowRow {
            TextButton(onClick = onSetBackupFolder) {
                Text(if (uiState.preferences.backupFolderUri != null) stringResource(R.string.settings_change) else stringResource(R.string.settings_set))
            }
            if (uiState.preferences.backupFolderUri != null) {
                TextButton(onClick = onClearBackupFolder) { Text(stringResource(R.string.settings_clear)) }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

        // Import section
        Text(stringResource(R.string.settings_import), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(8.dp))

        when (val status = uiState.importStatus) {
            is ImportStatus.Running -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(if (uiState.isRestoring) R.string.settings_restoring_data else R.string.settings_reading_backup), style = MaterialTheme.typography.bodyMedium)
                }
            }
            is ImportStatus.Success -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF4CAF50), modifier = Modifier.size(20.dp))
                    Text(
                        stringResource(
                            R.string.settings_restored_counts,
                            pluralStringResource(R.plurals.settings_website_count, status.websiteCount, status.websiteCount),
                            pluralStringResource(R.plurals.settings_category_count, status.categoryCount, status.categoryCount),
                        ),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF4CAF50),
                    )
                    if (uiState.recoveryInfo != null) {
                        TextButton(onClick = onImportFromRecovery, enabled = !uiState.isBackupBusy) {
                            Text(stringResource(R.string.settings_undo))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            is ImportStatus.Failed -> {
                Text(stringResource(R.string.settings_import_failed, status.reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.height(8.dp))
            }
            else -> Unit
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Right after a restore the success message already offers Undo.
            uiState.recoveryInfo?.takeIf { uiState.importStatus !is ImportStatus.Success }?.let { info ->
                OutlinedButton(
                    onClick = onImportFromRecovery,
                    enabled = !uiState.isBackupBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.settings_undo_last_restore, info.modifiedAtMillis.formatTimestamp()))
                }
            }
            if (uiState.hasStagedBackup) {
                Button(
                    onClick = onImportFromStaged,
                    enabled = !uiState.isBackupBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.padding(start = 6.dp))
                    Text(stringResource(R.string.settings_import_last_export, uiState.stagedInfo?.let { stringResource(R.string.settings_parenthesized_date, it.modifiedAtMillis.formatTimestamp()) }.orEmpty()))
                }
            }
            OutlinedButton(
                onClick = onImportFromFile,
                enabled = !uiState.isBackupBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.settings_import_from_file))
            }
            OutlinedButton(
                onClick = onPasteImport,
                enabled = !uiState.isBackupBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.settings_paste_backup_text))
            }
        }
    }
}

@Composable
private fun PasteImportDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_paste_backup)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.settings_backup_payload_json)) },
                minLines = 5,
                maxLines = 12,
            )
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onImport(text) }, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.settings_import))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
private fun SettingToggle(
    title: String,
    description: String,
    checked: Boolean,
    icon: @Composable () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
