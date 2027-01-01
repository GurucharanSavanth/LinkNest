package com.linknest.core.data.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.linknest.core.common.coroutine.IoDispatcher
import com.linknest.core.data.storage.LinkNestStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

sealed interface ReadResult {
    data class Ok(val payload: String) : ReadResult
    data class Error(val message: String) : ReadResult
}

sealed interface WriteResult {
    data class Ok(val uriLabel: String) : WriteResult
    data class Error(val message: String) : WriteResult
}

@Singleton
class BackupFileManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /** Recorded in every backup, to tell which version wrote it. */
    val appVersion: String
        get() = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"

    private val recoveryStore get() = RecoveryBackupStore(
        LinkNestStorage.backupStagingDirectory(context), BackupSerializer(),
    )

    /** Only a restore takes, drops and prunes copies; see [RecoveryBackupStore] for the order. */
    @Synchronized internal fun stageRecovery(pkg: BackupPackage): File? = recoveryStore.stage(pkg)

    @Synchronized internal fun discardRecovery(copy: File) = recoveryStore.discard(copy)

    @Synchronized internal fun pruneRecovery() = recoveryStore.prune()

    @Synchronized fun getRecoveryBackupInfo(): StagedBackupInfo? =
        runCatching { recoveryStore.latest()?.let(::info) }.getOrNull()

    suspend fun readRecoveryBackup(): ReadResult = withContext(ioDispatcher) {
        readResult("Failed to read recovery") {
            synchronized(this@BackupFileManager) {
                val file = recoveryStore.latest()
                    ?: return@readResult ReadResult.Error("No verified recovery snapshot is available.")
                ReadResult.Ok(file.bufferedReader(Charsets.UTF_8).use { it.readBackupText() })
            }
        }
    }

    @Synchronized fun stageBackup(pkg: BackupPackage): File {
        val dir = LinkNestStorage.backupStagingDirectory(context).apply { mkdirs() }
        val file = File(dir, "latest-backup.json")
        val atomic = android.util.AtomicFile(file)
        writeDurably(atomic, pkg.payload.toByteArray(Charsets.UTF_8))
        val published = atomic.openRead().bufferedReader(Charsets.UTF_8).use { it.readBackupText() }
        if (published != pkg.payload) throw java.io.IOException("Staged backup publication could not be verified.")
        return file
    }

    @Synchronized private fun getStagedBackup(): File? {
        val file = File(LinkNestStorage.backupStagingDirectory(context), "latest-backup.json")
        return try {
            android.util.AtomicFile(file).openRead().use { }
            file.takeIf { it.length() > 0 }
        } catch (_: java.io.FileNotFoundException) { null }
    }

    fun getStagedBackupInfo(): StagedBackupInfo? = getStagedBackup()?.let(::info)

    private fun info(file: File) = StagedBackupInfo(file, file.lastModified(), file.length())

    suspend fun readStagedBackup(): ReadResult = withContext(ioDispatcher) {
        val file = getStagedBackup()
            ?: return@withContext ReadResult.Error("No backup found. Export first.")
        readResult("Failed to read backup") {
            val text = file.bufferedReader(Charsets.UTF_8).use { it.readBackupText() }
            if (text.isBlank()) ReadResult.Error("Staged backup file is empty.")
            else ReadResult.Ok(text)
        }
    }

    /**
     * Auto-saves [pkg] into a previously-granted SAF tree ([treeUri] from OpenDocumentTree),
     * creating a new document there. Used when the user has set a backup folder so exports save
     * without re-picking a location. Returns Error (caller falls back to the manual picker) if the
     * grant was revoked or the document can't be created.
     */
    suspend fun writeToFolder(
        resolver: ContentResolver,
        treeUri: Uri,
        pkg: BackupPackage,
    ): WriteResult = withContext(ioDispatcher) {
        var created: Uri? = null
        writeResult("Could not save to the chosen folder") {
            try {
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri),
                )
                val target = DocumentsContract.createDocument(
                    resolver,
                    parentDocUri,
                    "application/json",
                    pkg.fileName,
                ) ?: return@withContext WriteResult.Error("Could not create the backup file in the chosen folder.")
                created = target
                writeBackupPayload(resolver.openOutputStream(target), pkg.payload)
                WriteResult.Ok(target.toString())
            } catch (failure: Exception) {
                created?.let { runCatching { DocumentsContract.deleteDocument(resolver, it) } }
                throw failure
            }
        }
    }

    /** Saves the staged export, so a save still works when the app was recreated behind the picker. */
    suspend fun writeStagedToUri(
        resolver: ContentResolver,
        uri: Uri,
    ): WriteResult = withContext(ioDispatcher) {
        val file = getStagedBackup()
            ?: return@withContext WriteResult.Error("No staged backup to save.")
        writeResult("Write failed") {
            val payload = file.bufferedReader(Charsets.UTF_8).use { it.readBackupText() }
            writeBackupPayload(resolver.openOutputStream(uri, "wt"), payload)
            WriteResult.Ok(uri.toString())
        }
    }

    suspend fun readFromUri(
        resolver: ContentResolver,
        uri: Uri,
    ): ReadResult = withContext(ioDispatcher) {
        readResult("Failed to read file") {
            val text = resolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readBackupText() }
            when {
                text == null -> ReadResult.Error("Could not open selected file.")
                text.isBlank() -> ReadResult.Error("Selected file is empty.")
                else -> ReadResult.Ok(text)
            }
        }
    }

    private suspend inline fun readResult(label: String, block: () -> ReadResult): ReadResult {
        currentCoroutineContext().ensureActive()
        return try { block() } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { ReadResult.Error("$label: ${failure.message}") }
    }

    private suspend inline fun writeResult(label: String, block: () -> WriteResult): WriteResult {
        currentCoroutineContext().ensureActive()
        return try { block() } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { WriteResult.Error("$label: ${failure.message}") }
    }
}

data class StagedBackupInfo(
    val file: File,
    val modifiedAtMillis: Long,
    val sizeBytes: Long,
)
