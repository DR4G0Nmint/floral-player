package com.dragon.floral.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Looks for new GitHub releases and installs them only when the user asks.
 * A check never downloads anything: it reports the new version and the size of
 * the small patch and the full APK, then the Home page and the Settings page
 * show an Update button.
 */
object UpdateManager {

    private const val REPO = "DR4G0Nmint/floral-player"
    private const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val UPDATE_CHANNEL_ID = "floral_updates"
    private const val UPDATE_NOTIFICATION_ID = 4110
    private const val PREFS = "floral_updates"

    enum class Stage { IDLE, CHECKING, DOWNLOADING, APPLYING, INSTALLING, FAILED }

    data class Status(val stage: Stage, val text: String = "")

    data class ReleaseInfo(
        val version: String,
        val patchUrl: String?,
        val patchSize: Long,
        val apkUrl: String?,
        val apkSize: Long,
    ) {
        /** The file Floral will download: the small patch when it exists. */
        val downloadSize: Long
            get() = if (patchUrl != null) patchSize else apkSize
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Current updater state, shown as a small notice in the app. */
    var status by mutableStateOf(Status(Stage.IDLE))
        private set

    /** Newer release found by the last check, if any. */
    var available by mutableStateOf<ReleaseInfo?>(null)
        private set

    /** True when a new release arrived and the user has not seen it yet. */
    var homeNotice by mutableStateOf(false)
        private set

    /** Last result of a manual or automatic check, shown on Settings. */
    var lastCheckMessage by mutableStateOf("")
        private set

    val isActive: Boolean
        get() = status.stage == Stage.CHECKING ||
            status.stage == Stage.DOWNLOADING ||
            status.stage == Stage.APPLYING ||
            status.stage == Stage.INSTALLING

    fun dismiss() {
        if (!isActive) status = Status(Stage.IDLE)
    }

    fun dismissHomeNotice() {
        homeNotice = false
    }

    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (e: Exception) {
        "0"
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return Loc.t("unknown size")
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        }
    }

    fun fetchLatest(): ReleaseInfo? {
        return try {
            val conn = URL(API_URL).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode !in 200..299) return null
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val tag = json.optString("tag_name").removePrefix("v")
            val assets = json.optJSONArray("assets") ?: JSONArray()
            var patchUrl: String? = null
            var patchSize = 0L
            var apkUrl: String? = null
            var apkSize = 0L
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name")
                val url = a.optString("browser_download_url")
                val size = a.optLong("size", 0L)
                if (name.endsWith(".patch") || name.endsWith(".bsdiff") || name.contains("patch")) {
                    patchUrl = url
                    patchSize = size
                } else if (name.endsWith(".apk")) {
                    apkUrl = url
                    apkSize = size
                }
            }
            ReleaseInfo(tag, patchUrl, patchSize, apkUrl, apkSize)
        } catch (e: Exception) {
            null
        }
    }

    fun isNewer(current: String, remote: String): Boolean {
        val c = current.split(".").map { it.toIntOrNull() ?: 0 }
        val r = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val n = maxOf(c.size, r.size)
        for (i in 0 until n) {
            val ci = c.getOrElse(i) { 0 }
            val ri = r.getOrElse(i) { 0 }
            if (ri != ci) return ri > ci
        }
        return false
    }

    /**
     * Checks GitHub for a newer release. It never downloads anything.
     * The first time a version arrives, the Home page notice and a system
     * notification are shown. Later launches keep the release on Settings only.
     */
    fun checkForUpdate(context: Context): String {
        status = Status(Stage.CHECKING)
        val currentVersion = currentVersion(context)
        val release = fetchLatest()
        if (release == null) {
            status = Status(Stage.FAILED, Loc.t("Could not check for updates"))
            lastCheckMessage = Loc.t("Could not reach GitHub.")
            return lastCheckMessage
        }
        if (!isNewer(currentVersion, release.version)) {
            available = null
            homeNotice = false
            status = Status(Stage.IDLE)
            lastCheckMessage = Loc.f("Floral is up to date (%s).", currentVersion)
            return lastCheckMessage
        }
        available = release
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val notified = prefs.getString("notified_version", null)
        if (notified != release.version) {
            prefs.edit().putString("notified_version", release.version).apply()
            homeNotice = true
            postUpdateNotification(context, release)
        }
        status = Status(Stage.IDLE)
        lastCheckMessage = Loc.f("Version %s is available.", release.version)
        return lastCheckMessage
    }

    private fun postUpdateNotification(context: Context, release: ReleaseInfo) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                manager.getNotificationChannel(UPDATE_CHANNEL_ID) == null
            ) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        UPDATE_CHANNEL_ID,
                        Loc.t("Floral updates"),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = Loc.t("Tells you when a new Floral version is ready to install")
                    },
                )
            }
            val intent = Intent(context, Class.forName("com.dragon.floral.MainActivity")).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                context,
                UPDATE_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val sizeText = if (release.patchUrl != null) {
                Loc.f("Small update: %s", formatSize(release.patchSize))
            } else {
                Loc.f("Full update: %s", formatSize(release.apkSize))
            }
            val notification = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
                .setSmallIcon(com.dragon.floral.R.drawable.ic_stat_floral)
                .setContentTitle(Loc.f("Floral %s is available", release.version))
                .setContentText(Loc.f("%s · Tap to open Settings and update", sizeText))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(UPDATE_NOTIFICATION_ID, notification)
        }
    }

    /** Downloads the patch (or full APK) and opens the system installer. */
    fun startUpdate(context: Context) {
        val release = available ?: return
        if (isActive) return
        val appContext = context.applicationContext
        scope.launch {
            val updateDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            val patchFile = File(updateDir, "patch.zip")
            val apkFile = File(updateDir, "update.apk")
            val version = release.version

            if (release.patchUrl != null) {
                status = Status(Stage.DOWNLOADING, Loc.f("Downloading small update %s · %d%%", version, 0))
                val downloaded = downloadFile(release.patchUrl, patchFile) { percent ->
                    status = Status(
                        Stage.DOWNLOADING,
                        if (percent != null) Loc.f("Downloading small update %s · %d%%", version, percent)
                        else Loc.f("Downloading small update %s", version),
                    )
                }
                if (downloaded) {
                    status = Status(Stage.APPLYING, Loc.f("Applying small update %s", version))
                    val applied = try {
                        if (apkFile.exists()) apkFile.delete()
                        BsdiffPatchApplier.apply(File(appContext.applicationInfo.sourceDir), patchFile, apkFile)
                        true
                    } catch (e: Exception) {
                        if (apkFile.exists()) apkFile.delete()
                        false
                    }
                    if (applied) {
                        status = Status(Stage.INSTALLING, Loc.f("Installing update %s", version))
                        withMain { installApk(appContext, apkFile) }
                        return@launch
                    }
                }
            }
            if (release.apkUrl != null) {
                status = Status(Stage.DOWNLOADING, Loc.f("Downloading full update %s · %d%%", version, 0))
                val downloaded = downloadFile(release.apkUrl, apkFile) { percent ->
                    status = Status(
                        Stage.DOWNLOADING,
                        if (percent != null) Loc.f("Downloading full update %s · %d%%", version, percent)
                        else Loc.f("Downloading full update %s", version),
                    )
                }
                if (downloaded) {
                    status = Status(Stage.INSTALLING, Loc.f("Installing update %s", version))
                    withMain { installApk(appContext, apkFile) }
                    return@launch
                }
            }
            status = Status(Stage.FAILED, Loc.t("Update failed"))
        }
    }

    private suspend fun withMain(block: () -> Unit) {
        kotlinx.coroutines.withContext(Dispatchers.Main) { block() }
    }

    fun downloadFile(url: String, dest: File, onProgress: (Int?) -> Unit = {}): Boolean {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 30000
            conn.readTimeout = 60000
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        onProgress(if (total > 0) ((done * 100) / total).toInt() else null)
                    }
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(settingsIntent)
                return
            }
        }
        context.startActivity(intent)
    }
}
