package io.github.mohamedxyz.prayercounter.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class BackupFiles(
    private val context: Context,
    private val repository: Repository,
    private val settings: SettingsStore,
) {
    private val safetyFile = File(context.filesDir, "before-import.json")
    private val lock = Mutex()

    val canUndoImport: Boolean get() = safetyFile.exists()

    fun fileName(): String = "$PREFIX${STAMP.format(Instant.now().atZone(ZoneId.systemDefault()))}.json"

    suspend fun export(uri: Uri) = withContext(Dispatchers.IO) {
        write(uri, BackupCodec.encode(repository.snapshot()))
    }

    /** A file another app can read, for Android's share menu. */
    suspend fun shareFile(): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
        File(dir, fileName()).apply { writeText(BackupCodec.encode(repository.snapshot())) }
    }

    suspend fun read(uri: Uri): Backup = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            // Real backups are far smaller; this stops a wrongly picked video filling memory.
            val buffer = ByteArray(MAX_BYTES + 1)
            var size = 0
            while (size < buffer.size) {
                val n = input.read(buffer, size, buffer.size - size)
                if (n < 0) break
                size += n
            }
            buffer.copyOf(size)
        } ?: throw IOException("Can't open $uri")
        if (bytes.size > MAX_BYTES) throw BackupException(BackupException.Kind.NOT_A_BACKUP)
        BackupCodec.decode(bytes.decodeToString())
    }

    suspend fun import(backup: Backup) = withContext(Dispatchers.IO) {
        safetyFile.writeText(BackupCodec.encode(repository.snapshot()))
        repository.replaceAll(backup)
    }

    suspend fun undoImport() = withContext(Dispatchers.IO) {
        repository.replaceAll(BackupCodec.decode(safetyFile.readText()))
        safetyFile.delete()
    }

    fun chooseFolder(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(uri, FLAGS)
        settings.update { it.copy(backupFolder = uri.toString(), lastBackupAt = 0, backupFailed = false) }
    }

    fun forgetFolder() {
        settings.current.backupFolder?.let {
            try {
                context.contentResolver.releasePersistableUriPermission(Uri.parse(it), FLAGS)
            } catch (_: SecurityException) {
                // Access was already gone.
            }
        }
        settings.update { it.copy(backupFolder = null, backupFailed = false) }
    }

    /** Saves the weekly copy if one is due. Returns false if it was due and failed. */
    suspend fun backUpIfDue(force: Boolean = false): Boolean = lock.withLock {
        withContext(Dispatchers.IO) {
            val s = settings.current
            val folder = s.backupFolder ?: return@withContext true
            val due = System.currentTimeMillis() - s.lastBackupAt >= WEEK_MS
            if (!s.onboarded || !(due || force || s.backupFailed)) return@withContext true
            val ok = try {
                saveTo(Uri.parse(folder))
                true
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalArgumentException) {
                false
            }
            settings.update {
                if (ok) it.copy(lastBackupAt = System.currentTimeMillis(), backupFailed = false)
                else it.copy(backupFailed = true)
            }
            ok
        }
    }

    private suspend fun saveTo(folder: Uri) {
        val dir = DocumentFile.fromTreeUri(context, folder)
        if (dir == null || !dir.canWrite()) throw IOException("Folder is gone")
        val name = fileName()
        val text = BackupCodec.encode(repository.snapshot())
        val file = dir.createFile("application/json", name) ?: throw IOException("Can't create file")
        write(file.uri, text)
        BackupCodec.decode(
            context.contentResolver.openInputStream(file.uri)?.use { it.readBytes().decodeToString() }
                ?: throw IOException("Can't read the copy back"),
        )
        // Only clean up once the new copy is known to be good.
        dir.listFiles()
            .filter { it.name?.startsWith(PREFIX) == true && it.name?.endsWith(".json") == true }
            .sortedByDescending { it.name }
            .drop(KEEP)
            .forEach { it.delete() }
    }

    private fun write(uri: Uri, text: String) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
            ?: throw IOException("Can't write $uri")
    }

    companion object {
        const val WEEK_MS = 7 * 86_400_000L
        private const val KEEP = 4
        private const val MAX_BYTES = 20_000_000
        private const val PREFIX = "prayer-counter-"
        private const val FLAGS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.ROOT)
    }
}
