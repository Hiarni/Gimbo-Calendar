package de.luma.calendar

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.pm.PackageInfoCompat
import de.luma.calendar.i18n.AppLocale
import de.luma.calendar.i18n.text
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val version: String, val url: String, val size: Long, val notes: List<Pair<String, String>>, val sha256: String? = null)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String, val info: UpdateInfo?) : UpdateState
}

object Updater {
    private const val API = "https://api.github.com/repos/Hiarni/Gimbo-Calendar/releases/latest"
    private const val EVERY = 3 * 60 * 60 * 1000L
    private const val ACTION = "de.luma.calendar.UPDATE"
    const val RELEASE_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEY17IkfehibhVpfmGC4h0kt1b6QXaCzVynZzdr0Ibz7iSvvnkT+8VSGMuR5zUBccxXTsyIMCxtP+lw90BXVDVWg=="

    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        internal set

    fun infoOf(s: UpdateState): UpdateInfo? = when (s) {
        is UpdateState.Available -> s.info
        is UpdateState.Downloading -> s.info
        is UpdateState.Installing -> s.info
        is UpdateState.Failed -> s.info
        else -> null
    }

    private val busy get() = state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Installing
    private fun text(ctx: Context, key: String) = AppLocale.wrap(ctx).text(key)

    fun checkIfDue(ctx: Context) {
        if (state !is UpdateState.Downloading && state !is UpdateState.Installing) File(ctx.cacheDir, "update").deleteRecursively()
        if (Build.FINGERPRINT == "robolectric") return
        de.luma.calendar.reminders.Notices.schedule(ctx)
        de.luma.calendar.reminders.Notices.settle(ctx)
        val p = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE)
        if (!p.getBoolean("auto", true)) return
        val age = System.currentTimeMillis() - p.getLong("checked", 0)
        if (age in 0 until EVERY && state != UpdateState.Idle) return
        check(ctx)
    }

    fun keepFile(ctx: Context) = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).getBoolean("keep-file", false)
    fun keepFile(ctx: Context, on: Boolean) = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().putBoolean("keep-file", on).apply()
    fun lastChecked(ctx: Context) = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).getLong("checked", 0)

    fun check(ctx: Context, fetch: () -> UpdateInfo? = ::latest) {
        if (busy) return
        val before = infoOf(state)
        state = UpdateState.Checking
        val info = runCatching { fetch() }
        if (info.isSuccess) ctx.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().putLong("checked", System.currentTimeMillis()).apply()
        state = when {
            info.isFailure -> before?.let { UpdateState.Available(it) } ?: UpdateState.Failed(text(ctx, "Keine Verbindung zu GitHub"), null)
            else -> offered(ctx, info.getOrNull(), BuildConfig.VERSION_NAME)
        }
    }
    fun offered(ctx: Context, info: UpdateInfo?, current: String): UpdateState = when {
        info == null || !newer(current, info.version) -> UpdateState.UpToDate
        info.sha256 == null -> UpdateState.Failed(text(ctx, "Das Update ist nicht signiert"), null)
        else -> UpdateState.Available(info)
    }

    fun install(ctx: Context) {
        val info = infoOf(state) ?: return
        if (state is UpdateState.Downloading || state is UpdateState.Installing) return
        val app = ctx.applicationContext
        val file = File(File(app.cacheDir, "update").apply { mkdirs(); listFiles()?.forEach { it.delete() } }, "Gimbo-Calendar.apk")
        state = UpdateState.Downloading(info, 0f)
        if (runCatching { download(info, file) }.isFailure) {
            state = UpdateState.Failed(text(ctx, "Download fehlgeschlagen"), info)
            return
        }
        val pm = app.packageManager
        val problem = verify(file, info.sha256, { pm.getPackageArchiveInfo(file.path, 0)?.let { it.packageName to PackageInfoCompat.getLongVersionCode(it) } },
            app.packageName, PackageInfoCompat.getLongVersionCode(pm.getPackageInfo(app.packageName, 0)))
        if (problem != null) {
            file.delete()
            state = UpdateState.Failed(text(ctx, problem), info)
            return
        }
        state = UpdateState.Installing(info)
        val kept = if (keepFile(app)) runCatching { keepInDownloads(app, file, info.version) }.getOrNull() else null
        val committed = runCatching { commit(app, file) }.onFailure { state = UpdateState.Failed(text(ctx, "Installation fehlgeschlagen"), info) }.isSuccess
        kept?.let { uri -> runCatching { if (committed) app.contentResolver.update(uri, android.content.ContentValues().apply { put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) else app.contentResolver.delete(uri, null, null) } }
        file.delete()
    }
    private fun sha256(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val buf = ByteArray(64 * 1024); while (true) { val n = input.read(buf); if (n < 0) break; digest.update(buf, 0, n) } }
        return de.luma.calendar.model.hex(digest.digest())
    }
    fun signed(notes: String, name: String, sha: String, key: String = RELEASE_KEY): Boolean = runCatching {
        val match = Regex("^${Regex.escape(name)} ([A-Za-z0-9+/]+={0,2})\\s*$", RegexOption.MULTILINE).find(notes) ?: return false
        val raw = java.util.Base64.getDecoder().decode(match.groupValues[1])
        if (raw.size != 64) return false
        fun int(b: ByteArray): ByteArray { var i = 0; while (i < b.size - 1 && b[i] == 0.toByte()) i++; val v = b.copyOfRange(i, b.size); return if (v[0] < 0) byteArrayOf(0) + v else v }
        val r = int(raw.copyOfRange(0, 32)); val s = int(raw.copyOfRange(32, 64))
        val sequence = byteArrayOf(2, r.size.toByte()) + r + byteArrayOf(2, s.size.toByte()) + s
        java.security.Signature.getInstance("SHA256withECDSA").run {
            initVerify(java.security.KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(java.util.Base64.getDecoder().decode(key))))
            update("$name\n${sha.lowercase()}".toByteArray())
            verify(byteArrayOf(0x30, sequence.size.toByte()) + sequence)
        }
    }.getOrDefault(false)
    internal fun verify(file: File, sha256: String?, archive: () -> Pair<String?, Long?>?, packageName: String, installedVersion: Long): String? = when {
        sha256 == null || sha256(file) != sha256 -> "Das Update ist nicht signiert"
        else -> archive().let { if (isValidUpdate(it?.first, it?.second, packageName, installedVersion)) null else "Die Datei ist kein gültiges Update" }
    }
    fun isValidUpdate(archivePackage: String?, archiveVersion: Long?, packageName: String, installedVersion: Long) =
        archivePackage == packageName && archiveVersion != null && archiveVersion > installedVersion
    private fun keepInDownloads(app: Context, file: File, version: String): android.net.Uri? {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "Gimbo-Calendar-$version.apk")
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Gimbo")
            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = app.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        val copied = runCatching { app.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } } }.isSuccess
        if (!copied) { app.contentResolver.delete(uri, null, null); return null }
        return uri
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
        setRequestProperty("User-Agent", "Gimbo-Calendar")
    }

    private fun latest(): UpdateInfo? {
        val c = open(API).apply { setRequestProperty("Accept", "application/vnd.github+json") }
        try {
            kotlin.check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            val root = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            if (root.optBoolean("draft") || root.optBoolean("prerelease")) return null
            val assets = root.optJSONArray("assets") ?: return null
            val version = root.getString("tag_name").removePrefix("v")
            val name = "Gimbo-Calendar-$version.apk"
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == name } ?: return null
            val url = apk.getString("browser_download_url")
            kotlin.check(url.startsWith("https://")) { "url" }
            val sha = apk.optString("digest").removePrefix("sha256:").lowercase().takeIf { it.length == 64 }
            val body = root.optString("body")
            return UpdateInfo(version, url, apk.optLong("size"), notes(body), sha?.takeIf { signed(body, name, it) })
        } finally {
            c.disconnect()
        }
    }

    fun notes(body: String): List<Pair<String, String>> = body.lines().map { it.trim() }.filter { it.startsWith("- ") && " · " in it }.map {
        val text = it.removePrefix("- ")
        val cut = text.lastIndexOf(" · ")
        text.substring(0, cut) to text.substring(cut + 3)
    }

    fun newer(current: String, latest: String): Boolean {
        val a = current.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val b = latest.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = b.getOrElse(i) { 0 } - a.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return '-' in current && '-' !in latest
    }

    private fun download(info: UpdateInfo, file: File) {
        val c = open(info.url)
        try {
            kotlin.check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            val total = if (info.size > 0) info.size else c.contentLength.toLong()
            var done = 0L
            var shown = -1
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != shown) { shown = pct; state = UpdateState.Downloading(info, pct / 100f) }
                    }
                }
            }
            kotlin.check(info.size <= 0 || file.length() == info.size) { "size" }
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }

    private fun commit(ctx: Context, file: File) {
        val installer = ctx.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(ctx.packageName); if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }
        val id = installer.createSession(params)
        session = id
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                session.commit(PendingIntent.getBroadcast(ctx, id, Intent(ctx, UpdateReceiver::class.java).setAction(ACTION), flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    @Volatile internal var session = -1

    class UpdateReceiver : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            if (id != -1 && session != -1 && id != session) return
            when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    infoOf(state)?.let { de.luma.calendar.reminders.Notices.installReady(ctx, it.version, confirm); state = UpdateState.Available(it) }
                    runCatching { ctx.startActivity(confirm) }
                }
                PackageInstaller.STATUS_SUCCESS -> Unit
                else -> { de.luma.calendar.reminders.Notices.installDone(ctx); state = UpdateState.Failed(AppLocale.wrap(ctx).text(if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "Installation abgebrochen" else "Installation fehlgeschlagen"), infoOf(state)) }
            }
        }
    }
}

data class ChangelogEntry(val version: String, val points: List<String>, val fixes: List<String>)

object Changelog {
    fun load(ctx: Context, german: Boolean): List<ChangelogEntry> = runCatching {
        parse(ctx.assets.open(if (german) "changelog.de.md" else "changelog.en.md").bufferedReader().use { it.readText() })
    }.getOrDefault(emptyList())

    private val fixRow = Regex("""^\|\s*<picture>.*?</picture>\s*\|(.*)\|\s*$""")

    fun parse(markdown: String): List<ChangelogEntry> {
        val out = mutableListOf<ChangelogEntry>()
        var version: String? = null
        var points = mutableListOf<String>()
        var fixes = mutableListOf<String>()
        fun flush() { version?.let { out += ChangelogEntry(it, points, fixes) }; points = mutableListOf(); fixes = mutableListOf() }
        for (raw in markdown.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("## ") -> { flush(); version = line.drop(3).trim() }
                version == null -> Unit
                line.startsWith("- ") -> points += clean(line.drop(2))
                else -> fixRow.find(line)?.let { fixes += clean(it.groupValues[1]) }
            }
        }
        flush()
        return out
    }

    private fun clean(s: String) = s.replace("**", "").replace("`", "").trim()
}
