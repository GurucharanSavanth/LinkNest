package com.linknest.core.data.backup

import android.content.Context
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.linknest.core.data.model.BackupCategory
import com.linknest.core.data.model.BackupPreferences
import com.linknest.core.data.model.BackupSnapshot
import com.linknest.core.data.storage.LinkNestStorage
import com.linknest.core.model.IconType
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RecoveryBackupStoreTest {
    private val serializer = BackupSerializer()

    private fun pkg(number: Int, exportedAt: Long = number.toLong()) = serializer.serialize(BackupSnapshot(
        schemaVersion = 6, exportedAt = exportedAt,
        categories = listOf(BackupCategory(1, "Library $number", "#000000", IconType.AUTO, null, 0, false, false, 1, 1)),
        websites = emptyList(), tags = emptyList(), websiteTags = emptyList(), mappings = emptyList(),
        preferences = BackupPreferences("LIST", 80 + number, "ADAPTIVE", true),
    ))

    @Test fun everyRestoreKeepsACopyAndOnlyTheTwoNewestStay() = fixture { context ->
        val manager = manager(context)
        val first = manager.keep(1)
        val second = manager.keep(2)
        assertEquals(setOf(first, second), files(context))
        val third = manager.keep(3)
        assertEquals(setOf(second, third), files(context))
        val fourth = manager.keep(4)
        assertEquals(setOf(third, fourth), files(context))
        assertEquals(pkg(4).payload, latest(context))
    }

    @Test fun failedRestoreLeavesEarlierCopiesUntouched() = fixture { context ->
        val manager = manager(context)
        val kept = setOf(manager.keep(1), manager.keep(2))
        val failed = requireNotNull(manager.stageRecovery(pkg(3)))
        assertEquals("Nothing may be deleted before the restore has committed", kept + failed, files(context))
        manager.discardRecovery(failed)
        assertEquals(kept, files(context))
        assertEquals(pkg(2).payload, latest(context))
        assertEquals(setOf(kept.last(), manager.keep(4)), files(context))
    }

    @Test fun onlyTheNewestCopyIsReusedForAnIdenticalLibrary() = fixture { context ->
        val manager = manager(context)
        val first = manager.keep(1)
        assertNull(manager.stageRecovery(pkg(1, exportedAt = 999)))
        assertEquals(setOf(first), files(context))
        val second = manager.keep(2)
        // The library is back at 1, so undoing the next restore must offer 1 and not the newer 2.
        val again = manager.keep(1)
        assertNotEquals(first, again)
        assertEquals(setOf(second, again), files(context))
        assertEquals(pkg(1).payload, latest(context))
    }

    @Test fun restoreInterruptedByProcessDeathIsPrunedByTheNextOne() = fixture { context ->
        val first = manager(context).keep(1)
        val second = manager(context).keep(2)
        val interrupted = requireNotNull(manager(context).stageRecovery(pkg(3)))
        val partial = File(first.parentFile, "recovery-${UUID.randomUUID()}.json.new").apply { writeText("partial") }
        assertEquals(setOf(first, second, interrupted, partial), files(context))
        assertEquals(pkg(3).payload, latest(context))

        val next = requireNotNull(manager(context).stageRecovery(pkg(4)))
        assertTrue("Nothing may be deleted before the restore has committed", files(context).containsAll(setOf(first, second, interrupted)))
        manager(context).pruneRecovery()
        assertEquals(setOf(interrupted, next), files(context))

        // The same library is restored again after another interruption: its copy is already there.
        val retried = requireNotNull(manager(context).stageRecovery(pkg(5)))
        assertNull(manager(context).stageRecovery(pkg(5)))
        manager(context).pruneRecovery()
        assertEquals(setOf(next, retried), files(context))
    }

    @Test fun unresolvedRestoresOfOlderVersionsStayReadableAndBlockNothing() = fixture { context ->
        val directory = LinkNestStorage.backupStagingDirectory(context).apply { check(mkdirs()) }
        val (newest, oldest) = listOf(2, 1).map { number ->
            File(directory, "recovery-${UUID.randomUUID()}.json").apply { writeText(pkg(number).payload) }
        }
        val entries = listOf(newest to "PREPARED", oldest to "STAGED").map { (file, phase) ->
            JSONObject().put("name", file.name).put("checksum", file.readBytes().assetChecksum()).put("completed", false)
                .put("createdAt", 5L).put("phase", phase).put("before", "sha256:before").put("expected", "sha256:expected")
        }
        File(directory, "recovery-index.json").writeText(JSONObject().put("version", 1).put("generations", JSONArray(entries)).toString())
        assertEquals(pkg(2).payload, latest(context))
        assertEquals(newest, manager(context).getRecoveryBackupInfo()?.file)
        assertEquals(setOf(newest, manager(context).keep(3)), files(context))
    }

    @Test fun damagedIndexNeitherHidesCopiesNorBlocksTheNextRestore() = fixture { context ->
        val first = manager(context).keep(1).apply { check(setLastModified(1_000_000)) }
        val second = manager(context).keep(2).apply { check(setLastModified(2_000_000)) }
        val index = File(first.parentFile, "recovery-index.json")
        for (damage in listOf("", "{\"generations\":[{\"name\":\"../latest-backup.json\",\"checksum\":\"0\"}]}")) {
            index.writeText(damage)
            assertEquals(pkg(2).payload, latest(context))
        }
        assertEquals(setOf(second, manager(context).keep(3)), files(context))
    }

    @Test fun damagedNewestCopyFallsBackToTheOlderOne() = fixture { context ->
        val first = manager(context).keep(1)
        val second = manager(context).keep(2)
        manager(context).stageBackup(pkg(3))
        assertEquals("An export must not replace the recovery copy", pkg(2).payload, latest(context))
        second.writeText("corrupt")
        assertEquals(pkg(1).payload, latest(context))
        assertEquals(first, manager(context).getRecoveryBackupInfo()?.file)
        assertEquals("The intact copy must win over the newer damaged one", setOf(first, manager(context).keep(4)), files(context))
    }

    @Test fun copyThatCannotBeWrittenOrReadBackLeavesTheKeptCopies() = fixture { context ->
        val manager = manager(context)
        val kept = setOf(manager.keep(1), manager.keep(2))
        val fullDisk = RecoveryBackupStore(LinkNestStorage.backupStagingDirectory(context), serializer) { _, _ ->
            throw IOException("injected ENOSPC while the index is written")
        }
        assertThrows(IOException::class.java) { fullDisk.stage(pkg(3)) }
        assertThrows(JSONException::class.java) { manager.stageRecovery(pkg(3).copy(payload = "truncated")) }
        assertEquals(kept, files(context))
        assertEquals(pkg(2).payload, latest(context))
    }

    @Test fun interruptedFileWritesAreRecoveredBeforeDiscovery() = fixture { context ->
        val export = manager(context).stageBackup(pkg(1))
        assertTrue(export.renameTo(File(export.path + ".bak")))
        export.writeText("interrupted")
        assertEquals(pkg(1).payload, manager(context).getStagedBackupInfo()?.file?.readText())
        val recovery = manager(context).keep(2)
        val index = File(recovery.parentFile, "recovery-index.json")
        assertTrue(index.renameTo(File(index.path + ".bak")))
        index.writeText("interrupted")
        assertEquals(recovery, manager(context).getRecoveryBackupInfo()?.file)
    }

    /** A new instance knows only what is on disk, like the app after a restart. */
    private fun manager(context: Context) = BackupFileManager(context, Dispatchers.IO)

    /** The two calls of a restore that commits, for a library that no kept copy holds yet. */
    private fun BackupFileManager.keep(number: Int): File =
        requireNotNull(stageRecovery(pkg(number))).also { pruneRecovery() }

    private fun latest(context: Context): String =
        runBlocking { (manager(context).readRecoveryBackup() as ReadResult.Ok).payload }

    private fun files(context: Context): Set<File> = LinkNestStorage.backupStagingDirectory(context).listFiles().orEmpty()
        .filter { it.name.startsWith("recovery-") && !it.name.startsWith("recovery-index") }.toSet()

    private fun fixture(test: (Context) -> Unit) {
        val real = InstrumentationRegistry.getInstrumentation().targetContext
        val owned = File(real.cacheDir, "recovery-test-${UUID.randomUUID()}")
        check(owned.mkdir())
        val context = object : ContextWrapper(real) { override fun getFilesDir(): File = owned }
        try { test(context) } finally { check(owned.deleteRecursively()) }
    }
}
