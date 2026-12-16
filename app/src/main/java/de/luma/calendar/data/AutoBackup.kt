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
import java.time.LocalDate
import java.util.concurrent.TimeUnit

object AutoBackup {
    private const val WORK = "auto-backup"
    private const val KEEP = 4
    private fun prefs(context: Context) = context.getSharedPreferences("auto-backup", Context.MODE_PRIVATE)

    fun folder(context: Context): Uri? = prefs(context).getString("folder", null)?.let(Uri::parse)
    fun lastRun(context: Context): Long = prefs(context).getLong("last", 0)

    fun enable(context: Context, tree: Uri) {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        prefs(context).edit().putString("folder", tree.toString()).apply()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS).build())
    }

    fun disable(context: Context) {
        folder(context)?.let { runCatching { context.contentResolver.releasePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
        prefs(context).edit().remove("folder").apply()
        try { WorkManager.getInstance(context).cancelUniqueWork(WORK) } catch (_: IllegalStateException) { }
    }

    fun now(context: Context) { WorkManager.getInstance(context).enqueue(androidx.work.OneTimeWorkRequestBuilder<AutoBackupWorker>().build()) }

    fun folderName(context: Context): String? = folder(context)?.let { runCatching { DocumentsContract.getTreeDocumentId(it).substringAfter(':').ifBlank { "/" } }.getOrNull() }

    suspend fun run(context: Context) {
        val tree = folder(context) ?: return
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val name = "Gimbo-Kalender-auto-${LocalDate.now()}.zip"
        val target = DocumentsContract.createDocument(resolver, parent, "application/zip", name) ?: error("Datei kann nicht geöffnet werden.")
        try {
            resolver.openOutputStream(target, "wt")!!.use { AttachmentArchive.write(context, it) }
        } catch (error: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            throw error
        }
        prune(context, tree)
        prefs(context).edit().putLong("last", System.currentTimeMillis()).apply()
    }

    private fun prune(context: Context, tree: Uri) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val old = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) cursor.getString(1).takeIf { it.startsWith("Gimbo-Kalender-auto-") && it.endsWith(".zip") }?.let { old += cursor.getString(0) to it }
        }
        old.sortedByDescending { it.second }.drop(KEEP).forEach { (id, _) -> runCatching { DocumentsContract.deleteDocument(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) } }
    }
}

class AutoBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        AutoBackup.run(applicationContext)
        Result.success()
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
}
