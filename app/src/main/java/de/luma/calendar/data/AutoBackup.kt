package de.luma.calendar.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import java.util.concurrent.TimeUnit

object AutoBackup {
    private const val WORK = "auto-backup"
    private const val KEEP = 4
    private const val PREFIX = "Gimbo-Kalender-auto-"
    private fun prefs(context: Context) = context.getSharedPreferences("auto-backup", Context.MODE_PRIVATE)

    fun folder(context: Context): Uri? = prefs(context).getString("folder", null)?.let(Uri::parse)
    fun lastRun(context: Context): Long = prefs(context).getLong("last", 0)
    fun failed(context: Context): Boolean = prefs(context).getBoolean("failed", false)
    internal fun markFailed(context: Context, keyMissing: Boolean = false) = prefs(context).edit().putBoolean("failed", true).putBoolean("key-missing", keyMissing).apply()
    internal fun keyMissing(context: Context) = prefs(context).getBoolean("key-missing", false)

    fun enable(context: Context, tree: Uri) {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        folder(context)?.takeIf { it != tree }?.let { release(context, it) }
        prefs(context).edit().apply { if ((folder(context)?.toString() ?: prefs(context).getString("place", null)) != tree.toString()) remove("written").remove("writing").putStringSet("mine", emptySet()) }.putString("folder", tree.toString()).apply()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS).setInitialDelay(7, TimeUnit.DAYS).build())
    }

    fun disable(context: Context) {
        folder(context)?.let { release(context, it) }
        prefs(context).edit().putString("place", prefs(context).getString("folder", null)).remove("folder").remove("failed").apply()
        de.luma.calendar.reminders.Notices.backup(context, false)
        try { WorkManager.getInstance(context).cancelUniqueWork(WORK) } catch (_: IllegalStateException) { }
    }

    private fun release(context: Context, tree: Uri) = runCatching { context.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }

    fun now(context: Context) { WorkManager.getInstance(context).enqueueUniqueWork("$WORK-now", androidx.work.ExistingWorkPolicy.KEEP, androidx.work.OneTimeWorkRequestBuilder<AutoBackupWorker>().build()) }

    fun finished(context: Context) = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("$WORK-now").map { works -> works.map { it.state to it.runAttemptCount } }.distinctUntilChanged()
        .filter { works -> works.isNotEmpty() && works.all { (state, attempts) -> state.isFinished || state == androidx.work.WorkInfo.State.ENQUEUED && attempts > 0 } }

    fun folderName(context: Context): String? = folder(context)?.let { runCatching { DocumentsContract.getTreeDocumentId(it).substringAfter(':').ifBlank { "/" } }.getOrNull() }

    suspend fun run(context: Context) {
        val tree = folder(context) ?: return
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val day = "$PREFIX${LocalDate.now()}"
        children(context, tree).filter { it.second.startsWith(PREFIX) && it.second.endsWith(".part") }.forEach { (id, _) -> runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) } }
        val own = prefs(context).getString("written", null); val unfinished = prefs(context).getString("writing", null)
        val before = children(context, tree)
        val mine = prefs(context).getStringSet("mine", null)?.toSet() ?: if (lastRun(context) > 0) before.map { it.first }.toSet() else emptySet()
        val earlier = before.filter { it.second.startsWith(day) && it.first == own || it.second.startsWith(PREFIX) && it.first == unfinished }
        val secret = AutoBackupKey.secret(context)
        val name = day + if (secret == null) ".zip" else BackupCrypto.EXTENSION
        val temp = java.io.File.createTempFile("auto-backup", ".tmp", context.cacheDir)
        val written = try {
            temp.outputStream().use { out -> if (secret == null) AttachmentArchive.write(context, out) else try { BackupCrypto.encrypt(out, secret, BackupCrypto.KIND_ZIP).use { AttachmentArchive.write(context, it) } } finally { secret.wipe() } }
            store(context, parent, name, if (secret == null) "application/zip" else "application/octet-stream", temp)
        } finally { temp.delete() }
        val kept = DocumentsContract.getDocumentId(written)
        prefs(context).edit().putString("written", kept).remove("writing").putStringSet("mine", mine + kept).commit()
        earlier.filter { it.first != kept }.forEach { (id, _) -> runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) } }
        val all = children(context, tree).filter { it.first == kept || it.first in mine }
        stale(all.map { it.second }).forEach { old -> all.filter { it.second == old }.forEach { (id, _) -> runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) } } }
        val left = children(context, tree).map { it.first }; val known = mine + kept
        prefs(context).edit().putStringSet("mine", if (kept in left) known.intersect(left.toSet()) else known).putLong("last", System.currentTimeMillis()).putBoolean("failed", false).apply()
        de.luma.calendar.reminders.Notices.backup(context, false)
    }

    private fun store(context: Context, parent: Uri, name: String, mime: String, file: java.io.File): Uri {
        val resolver = context.contentResolver
        fun write(target: Uri) = try { resolver.openWritable(target).use { out -> file.inputStream().use { it.copyTo(out) } } }
            catch (error: Exception) {
                val id = DocumentsContract.getDocumentId(target)
                if (runCatching { DocumentsContract.deleteDocument(resolver, target) }.getOrDefault(false) && prefs(context).getString("writing", null) == id) prefs(context).edit().remove("writing").commit()
                throw error
            }
        val part = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", "$name.part") ?: error("Datei kann nicht geöffnet werden.")
        write(part)
        runCatching { DocumentsContract.renameDocument(resolver, part, name) }.getOrNull()?.let { return it }
        runCatching { DocumentsContract.deleteDocument(resolver, part) }
        val target = DocumentsContract.createDocument(resolver, parent, mime, name) ?: error("Datei kann nicht geöffnet werden.")
        prefs(context).edit().putString("writing", DocumentsContract.getDocumentId(target)).commit()
        write(target)
        return target
    }

    internal fun stale(names: List<String>) = names.filter { it.startsWith(PREFIX) && (it.endsWith(".zip") || it.endsWith(BackupCrypto.EXTENSION)) }.distinct().groupBy { it.removePrefix(PREFIX).take(10) }.toSortedMap(reverseOrder()).values.drop(KEEP).flatten()

    private fun children(context: Context, tree: Uri): List<Pair<String, String>> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val result = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null)?.use { cursor ->
            while (cursor.moveToNext()) result += cursor.getString(0) to cursor.getString(1)
        }
        return result
    }
}

class AutoBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        AutoBackup.run(applicationContext)
        Result.success()
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (error: Exception) {
        AutoBackup.markFailed(applicationContext, error.message == AutoBackupKey.MISSING)
        if (runAttemptCount >= 3) de.luma.calendar.reminders.Notices.backup(applicationContext, true) else de.luma.calendar.reminders.Notices.refresh(applicationContext)
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }
}
