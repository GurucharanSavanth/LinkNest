package com.linknest.app

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.filters.SdkSuppress
import com.linknest.app.testing.ProfilingEntryPoint
import com.linknest.app.testing.SelectionTestDependencies
import com.linknest.core.data.backup.BackupSerializer
import com.linknest.core.data.model.BackupCategory
import com.linknest.core.model.IconType
import com.linknest.feature.settings.ExportStatus
import com.linknest.feature.settings.ImportStatus
import com.linknest.feature.settings.SettingsViewModel
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class SettingsOperationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun rapidImportRequests_openOnlyOneStream_andCannotResetRunningOperation() {
        val provider = GatedBackupProvider()
        provider.attachInfo(compose.activity, ProviderInfo().apply { authority = "com.linknest.test.invalid-backup" })
        val resolver = ContentResolver.wrap(provider)
        lateinit var viewModel: SettingsViewModel
        try {
            compose.runOnIdle {
                viewModel = ViewModelProvider(compose.activity)[SettingsViewModel::class.java]
                viewModel.onImportFromUri(resolver, Uri.parse("content://com.linknest.test.invalid-backup/input"))
                assertTrue(viewModel.uiState.value.importStatus is ImportStatus.Running)
                viewModel.resetImportStatus()
                assertTrue(viewModel.uiState.value.importStatus is ImportStatus.Running)
                viewModel.onImportFromUri(resolver, Uri.parse("content://com.linknest.test.invalid-backup/input"))
                viewModel.onExportBackup()
            }
            assertTrue(provider.opened.await(5, TimeUnit.SECONDS))
        } finally {
            provider.release.countDown()
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.importStatus is ImportStatus.Failed
        }
        assertEquals(1, provider.openCount.get())
        assertEquals(ExportStatus.Idle, viewModel.uiState.value.exportStatus)
    }

    @Test fun repeatedExportCallback_keepsBackupBusyUntilFirstWriteFinishes() {
        val output = File.createTempFile("settings-export-", ".json", compose.activity.cacheDir)
        val provider = GatedBackupProvider(output)
        val authority = "com.linknest.test.export-backup"
        provider.attachInfo(compose.activity, ProviderInfo().apply { this.authority = authority })
        val resolver = ContentResolver.wrap(provider)
        val uri = Uri.parse("content://$authority/output")
        try {
            val viewModel = compose.runOnIdle { ViewModelProvider(compose.activity)[SettingsViewModel::class.java] }
            val payload = stageExport(viewModel)
            try {
                compose.runOnIdle { viewModel.onSaveExportToUri(resolver, uri) }
                assertTrue(provider.opened.await(5, TimeUnit.SECONDS))
                compose.runOnIdle {
                    viewModel.onSaveExportToUri(resolver, uri)
                    assertEquals(ExportStatus.Building, viewModel.uiState.value.exportStatus)
                    assertTrue(viewModel.uiState.value.isBackupBusy)
                }
            } finally {
                provider.release.countDown()
            }
            compose.waitUntil(timeoutMillis = 10_000) { !viewModel.uiState.value.isBackupBusy }
            assertEquals(ExportStatus.Saved(uri.toString()), viewModel.uiState.value.exportStatus)
            assertEquals(1, provider.openCount.get())
            assertEquals(payload, output.readText())
        } finally {
            output.delete()
        }
    }

    @Test fun exportCallback_afterViewModelRecreation_savesTheStagedBackup() {
        val output = File.createTempFile("settings-recreated-", ".json", compose.activity.cacheDir)
        val provider = GatedBackupProvider(output).apply { release.countDown() }
        val authority = "com.linknest.test.recreated-export"
        provider.attachInfo(compose.activity, ProviderInfo().apply { this.authority = authority })
        try {
            val exporter = compose.runOnIdle { ViewModelProvider(compose.activity)["before-recreation", SettingsViewModel::class.java] }
            val payload = stageExport(exporter)
            val recreated = compose.runOnIdle { ViewModelProvider(compose.activity)["after-recreation", SettingsViewModel::class.java] }
            compose.runOnIdle {
                assertEquals(ExportStatus.Idle, recreated.uiState.value.exportStatus)
                recreated.onSaveExportToUri(ContentResolver.wrap(provider), Uri.parse("content://$authority/output"))
            }
            compose.waitUntil(timeoutMillis = 10_000) { !recreated.uiState.value.isBackupBusy }
            assertEquals(ExportStatus.Saved("content://$authority/output"), recreated.uiState.value.exportStatus)
            assertEquals(payload, output.readText())
        } finally {
            output.delete()
        }
    }

    @Test fun confirmedImport_finishesAfterTheScreenIsGone_andCanBeUndone() {
        val application = compose.activity.application
        val library = EntryPointAccessors.fromApplication(application, SelectionTestDependencies::class.java)
        val categories = EntryPointAccessors.fromApplication(application, ProfilingEntryPoint::class.java).categories()
        val current = runBlocking {
            // The dashboard seeds the first category at its own pace; the comparison below needs it in place.
            categories.seedDefaultCategoryIfEmpty()
            library.exportData()()
        }
        assumeTrue("This test replaces the library; run it on an empty, disposable install", current.websites.isEmpty())
        val imported = BackupCategory(
            id = (current.categories.maxOfOrNull { it.id } ?: 0L) + 1, name = "Imported ${UUID.randomUUID()}",
            colorHex = "#7C4DFF", iconType = IconType.AUTO, iconValue = null, sortOrder = current.categories.size,
            isCollapsed = false, isArchived = false, createdAt = 1L, updatedAt = 1L,
        )
        val payload = BackupSerializer().serialize(current.copy(categories = current.categories + imported)).payload
        val screen = ViewModelStore()
        val viewModel = compose.runOnIdle {
            ViewModelProvider(screen, compose.activity.defaultViewModelProviderFactory, compose.activity.defaultViewModelCreationExtras)[SettingsViewModel::class.java]
                .also { it.onImportFromText(payload) }
        }
        try {
            compose.waitUntil(timeoutMillis = 10_000) { viewModel.uiState.value.importStatus is ImportStatus.Preview }
            compose.runOnIdle {
                viewModel.confirmImport()
                screen.clear()
            }
            compose.waitUntil(timeoutMillis = 20_000) { viewModel.uiState.value.importStatus !is ImportStatus.Running }
            assertEquals(ImportStatus.Success(0, current.categories.size + 1), viewModel.uiState.value.importStatus)
            assertEquals(imported.name, runBlocking { categories.getCategoryById(imported.id)?.name })

            val undo = compose.runOnIdle { ViewModelProvider(compose.activity)[SettingsViewModel::class.java] }
            compose.waitUntil(timeoutMillis = 10_000) { undo.uiState.value.recoveryInfo != null }
            compose.runOnIdle { undo.onImportFromRecovery() }
            compose.waitUntil(timeoutMillis = 10_000) { undo.uiState.value.importStatus is ImportStatus.Preview }
            val kept = (undo.uiState.value.importStatus as ImportStatus.Preview).snapshot
            assertEquals(current.categories, kept.categories)
            assertEquals(current.websites, kept.websites)
            compose.runOnIdle { undo.confirmImport() }
            compose.waitUntil(timeoutMillis = 20_000) { undo.uiState.value.importStatus !is ImportStatus.Running }
            assertEquals(ImportStatus.Success(0, current.categories.size), undo.uiState.value.importStatus)
            assertNull(runBlocking { categories.getCategoryById(imported.id) })
        } finally {
            runBlocking {
                if (categories.getCategoryById(imported.id)?.name == imported.name) categories.deleteCategory(imported.id)
            }
        }
    }

    /** Exports until the backup is staged and waiting for a destination, and returns the staged text. */
    private fun stageExport(viewModel: SettingsViewModel): String {
        compose.waitUntil(timeoutMillis = 10_000) { !viewModel.uiState.value.isLoading }
        compose.runOnIdle {
            check(viewModel.uiState.value.preferences.backupFolderUri == null) { "Use a disposable install without an export folder" }
            viewModel.onExportBackup()
        }
        compose.waitUntil(timeoutMillis = 10_000) { viewModel.uiState.value.exportStatus is ExportStatus.ReadyToSave }
        return requireNotNull(viewModel.uiState.value.stagedInfo).file.readText()
    }

    private class GatedBackupProvider(private val output: File? = null) : ContentProvider() {
        val opened = CountDownLatch(1)
        val release = CountDownLatch(1)
        val openCount = AtomicInteger()
        override fun onCreate() = true
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            openCount.incrementAndGet()
            opened.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            if (output != null) {
                return ParcelFileDescriptor.open(output, ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE)
            }
            // Invalid JSON fails before preview, recovery staging, or database replacement.
            val pipe = ParcelFileDescriptor.createPipe()
            ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { it.write("{}".toByteArray()) }
            return pipe[0]
        }
        override fun getType(uri: Uri) = "application/json"
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    }
}
