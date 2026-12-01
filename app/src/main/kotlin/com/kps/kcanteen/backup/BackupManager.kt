package com.kps.kcanteen.backup

import android.content.Context
import android.net.Uri
import com.kps.kcanteen.database.AppDatabase
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Backup is a byte-for-byte copy of the SQLite file.
 *
 * A JSON dump would be prettier, but a canteen phone that dies mid-service
 * needs a restore that cannot half-work. Copying the file either succeeds or
 * leaves the old data untouched, and it survives schema changes the same way
 * an upgrade does.
 */
class BackupManager(private val context: Context) {

    private val prefs = Prefs(context)

    data class Info(val file: File, val sizeBytes: Long, val createdAt: Long)

    sealed class Result {
        data class Ok(val info: Info) : Result()
        data class Failed(val message: String) : Result()
    }

    val backupDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "backups")
            .apply { mkdirs() }

    private val shareDir: File
        get() = File(context.filesDir, "shared").apply { mkdirs() }

    fun lastBackupAt(): Long = prefs.lastBackupAt

    fun existingBackups(): List<Info> = backupDir.listFiles()
        ?.filter { it.isFile && it.name.endsWith(EXT) }
        ?.sortedByDescending { it.lastModified() }
        ?.map { Info(it, it.length(), it.lastModified()) }
        .orEmpty()

    /** Writes a new backup into the app's own folder on the phone (FR-8.3). */
    suspend fun backupToStorage(): Result = withContext(Dispatchers.IO) {
        try {
            val source = context.getDatabasePath(AppDatabase.DB_NAME)
            if (!source.exists()) return@withContext Result.Failed("No data to back up yet.")

            checkpoint()
            val target = File(backupDir, "kcanteen-${DateUtil.stamp()}$EXT")
            source.copyTo(target, overwrite = true)
            pruneOldBackups()

            prefs.lastBackupAt = System.currentTimeMillis()
            prefs.lastBackupPath = target.absolutePath
            Result.Ok(Info(target, target.length(), target.lastModified()))
        } catch (e: Exception) {
            Result.Failed(e.message ?: "Backup failed.")
        }
    }

    /** Copies a backup out to wherever the owner picked (Downloads, Drive app…). */
    suspend fun exportTo(uri: Uri, source: File): Result = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: return@withContext Result.Failed("Could not open that location.")
            Result.Ok(Info(source, source.length(), System.currentTimeMillis()))
        } catch (e: Exception) {
            Result.Failed(e.message ?: "Export failed.")
        }
    }

    /**
     * Replaces the live database. The current file is kept as .before-restore
     * until the new one opens cleanly, so a bad file cannot wipe the canteen.
     */
    suspend fun restoreFrom(uri: Uri): Result = withContext(Dispatchers.IO) {
        try {
            val staged = File(context.cacheDir, "restore-staged$EXT")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(staged).use { input.copyTo(it) }
            } ?: return@withContext Result.Failed("Could not read that file.")

            if (!looksLikeSqlite(staged)) {
                staged.delete()
                return@withContext Result.Failed("That file is not a K-Canteen backup.")
            }

            val live = context.getDatabasePath(AppDatabase.DB_NAME)
            val rollback = File(live.parentFile, "${AppDatabase.DB_NAME}.before-restore")

            Repo.reset()
            if (live.exists()) live.copyTo(rollback, overwrite = true)
            deleteSideFiles(live)
            staged.copyTo(live, overwrite = true)
            staged.delete()

            val opened = try {
                Repo.get(context).profile.get()
                true
            } catch (e: Exception) {
                false
            }

            if (!opened) {
                Repo.reset()
                if (rollback.exists()) rollback.copyTo(live, overwrite = true)
                return@withContext Result.Failed("Backup could not be opened. Nothing changed.")
            }

            Result.Ok(Info(live, live.length(), System.currentTimeMillis()))
        } catch (e: Exception) {
            Result.Failed(e.message ?: "Restore failed.")
        }
    }

    /** A copy in files/shared so FileProvider can hand it to another app. */
    fun shareableCopy(source: File): File {
        val target = File(shareDir, source.name)
        source.copyTo(target, overwrite = true)
        return target
    }

    fun suggestedFileName(): String = "kcanteen-${DateUtil.stamp()}$EXT"

    // ── internals ──────────────────────────────────────────────────────────

    /** Flushes the write-ahead log so the copied file holds every bill. */
    private fun checkpoint() {
        try {
            Repo.get(context).db.writableDatabase
                .rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
        } catch (ignored: Exception) {
        }
    }

    private fun deleteSideFiles(live: File) {
        listOf("-wal", "-shm", "-journal").forEach {
            File(live.absolutePath + it).delete()
        }
    }

    private fun looksLikeSqlite(file: File): Boolean = try {
        file.inputStream().use { input ->
            val header = ByteArray(16)
            input.read(header)
            String(header, Charsets.ISO_8859_1).startsWith("SQLite format 3")
        }
    } catch (e: Exception) {
        false
    }

    private fun pruneOldBackups() {
        existingBackups().drop(KEEP).forEach { it.file.delete() }
    }

    companion object {
        const val EXT = ".kcb"
        const val MIME = "application/octet-stream"
        private const val KEEP = 10
    }
}
