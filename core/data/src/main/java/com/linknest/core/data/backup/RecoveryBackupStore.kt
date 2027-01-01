package com.linknest.core.data.backup

import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Verified copies of the library, each taken just before a restore replaced it; the index lists them newest first.
 *
 * A restore calls [stage] before it deletes anything, then [prune] after its commit or [discard] after a failure.
 * If the process dies in between, an extra copy simply stays until the next restore has committed.
 * [BackupFileManager] makes sure that only one call runs at a time.
 */
internal class RecoveryBackupStore(
    private val directory: File,
    private val serializer: BackupSerializer,
    private val indexWriter: (AtomicFile, ByteArray) -> Unit = ::writeDurably,
) {
    private data class Copy(val name: String, val checksum: String)
    private val index get() = AtomicFile(File(directory, "recovery-index.json"))

    /** Returns the new copy, or null when the newest kept copy already holds this library. Deletes nothing. */
    fun stage(pkg: BackupPackage): File? {
        val library = serializer.deserialize(pkg.payload)
        validateBackup(library)
        val bytes = pkg.payload.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES) { "Recovery copy exceeds the 32 MiB encoded limit." }
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create recovery directory." }
        val kept = copies().filter(::isIntact).take(RETAINED)
        // Only the newest copy may be reused: an older match would leave a different library as the one to go back to.
        val newest = kept.firstOrNull()?.let { runCatching { serializer.deserialize(File(directory, it.name).readText()) }.getOrNull() }
        if (newest?.copy(exportedAt = library.exportedAt) == library) {
            publish(kept)
            File(directory, kept.first().name).setLastModified(System.currentTimeMillis()) // Shown as the undo date.
            return null
        }
        val target = File(directory, "recovery-${UUID.randomUUID()}.json")
        try {
            writeDurably(AtomicFile(target), bytes)
            check(target.readBytes().contentEquals(bytes)) { "Recovery copy verification failed." }
            publish(listOf(Copy(target.name, bytes.assetChecksum())) + kept)
        } catch (failure: Exception) {
            discard(target)
            throw failure
        }
        return target
    }

    /** A listed copy without a file does not count, so this undoes [stage] completely, even on a full disk. */
    fun discard(copy: File) = AtomicFile(copy).delete()

    /** Call only after the restore has committed: this is the one place where older copies are deleted. */
    fun prune() {
        val kept = readIndex().take(RETAINED)
        publish(kept)
        directory.listFiles().orEmpty().filter { file ->
            // AtomicFile keeps an interrupted write next to its target, as ".json.new".
            val name = file.name.substringBefore(".json") + ".json"
            name.matches(FILE_NAME) && kept.none { it.name == name }
        }.forEach { it.delete() }
    }

    fun latest(): File? = copies().firstOrNull(::isIntact)?.let { File(directory, it.name) }

    /** [stage] validated the content before it recorded the hash, so matching bytes need no second parse. */
    private fun isIntact(copy: Copy): Boolean =
        try { File(directory, copy.name).readBytes().assetChecksum() == copy.checksum } catch (_: IOException) { false }

    /** A damaged index must neither block a restore nor hide the copies, so they are then recognized by their content. */
    private fun copies(): List<Copy> = runCatching { readIndex() }.getOrElse {
        directory.listFiles().orEmpty().filter { it.name.matches(FILE_NAME) }.sortedByDescending { it.lastModified() }
            .mapNotNull { file ->
                runCatching {
                    val text = file.bufferedReader(Charsets.UTF_8).use { it.readBackupText() }
                    validateBackup(serializer.deserialize(text))
                    Copy(file.name, text.toByteArray(Charsets.UTF_8).assetChecksum())
                }.getOrNull()
            }
    }

    /** Older versions also wrote completed, phase, before and expected; only the name and the hash matter. */
    private fun readIndex(): List<Copy> {
        val text = index.openRead().bufferedReader(Charsets.UTF_8).use { it.readBackupText(4096) }
        val entries = JSONObject(text).getJSONArray("generations")
        return List(entries.length()) { position ->
            val entry = entries.getJSONObject(position)
            val name = entry.getString("name")
            require(name.matches(FILE_NAME)) { "Invalid recovery filename." }
            Copy(name, entry.getString("checksum"))
        }
    }

    private fun publish(copies: List<Copy>) {
        val entries = JSONArray(copies.map { JSONObject().put("name", it.name).put("checksum", it.checksum) })
        val bytes = JSONObject().put("version", 1).put("generations", entries).toString().toByteArray(Charsets.UTF_8)
        indexWriter(index, bytes)
        check(index.openRead().use { it.readBytes() }.contentEquals(bytes)) { "Recovery index could not be verified." }
    }

    private companion object {
        const val RETAINED = 2
        const val MAX_BYTES = 32 * 1024 * 1024
        val FILE_NAME = Regex("recovery-[0-9a-f-]{36}\\.json")
    }
}

/** AtomicFile only logs a failed rename, so callers read the published file back. */
internal fun writeDurably(file: AtomicFile, bytes: ByteArray) {
    val output = file.startWrite()
    try {
        output.write(bytes)
        output.flush()
        output.fd.sync()
        file.finishWrite(output)
    } catch (failure: Exception) {
        file.failWrite(output)
        throw failure
    }
}
