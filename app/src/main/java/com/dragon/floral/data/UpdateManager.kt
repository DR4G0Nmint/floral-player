package com.dragon.floral.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object UpdateManager {

    private const val REPO = "DR4G0Nmint/floral-player"
    private const val API_URL = "https://api.github.com/repos/$REPO/releases/latest"

    enum class Stage { IDLE, CHECKING, DOWNLOADING, APPLYING, INSTALLING, FAILED }

    data class Status(val stage: Stage, val text: String = "")

    /** Current updater state, shown as a small notice in the app. */
    var status by mutableStateOf(Status(Stage.IDLE))
        private set

    val isActive: Boolean
        get() = status.stage == Stage.CHECKING ||
            status.stage == Stage.DOWNLOADING ||
            status.stage == Stage.APPLYING ||
            status.stage == Stage.INSTALLING

    fun dismiss() {
        if (!isActive) status = Status(Stage.IDLE)
    }

    data class ReleaseInfo(
        val version: String,
        val patchUrl: String?,
        val apkUrl: String?,
    )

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
            var apkUrl: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name")
                val url = a.optString("browser_download_url")
                if (name.endsWith(".patch") || name.endsWith(".bsdiff") || name.contains("patch")) patchUrl = url
                else if (name.endsWith(".apk")) apkUrl = url
            }
            ReleaseInfo(tag, patchUrl, apkUrl)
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

    /**
     * Runs the update check. Returns a message describing what happened.
     */
    fun checkAndUpdate(context: Context): String {
        val currentVersion = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
        } catch (e: Exception) { "0" }

        status = Status(Stage.CHECKING)
        val release = fetchLatest()
        if (release == null) {
            status = Status(Stage.FAILED, "Could not check for updates")
            return "Could not reach GitHub."
        }
        if (!isNewer(currentVersion, release.version)) {
            status = Status(Stage.IDLE)
            return "Already up to date ($currentVersion)."
        }

        val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val patchFile = File(updateDir, "patch.zip")
        val apkFile = File(updateDir, "update.apk")

        // Prefer delta patch if available.
        if (release.patchUrl != null) {
            status = Status(Stage.DOWNLOADING, "Downloading update ${release.version} · 0%")
            val downloaded = downloadFile(release.patchUrl, patchFile) { percent ->
                status = Status(
                    Stage.DOWNLOADING,
                    if (percent != null) "Downloading update ${release.version} · $percent%"
                    else "Downloading update ${release.version}",
                )
            }
            if (downloaded) {
                status = Status(Stage.APPLYING, "Applying update ${release.version}")
                val applied = try {
                    if (apkFile.exists()) apkFile.delete()
                    BsdiffPatchApplier.apply(File(context.applicationInfo.sourceDir), patchFile, apkFile)
                    true
                } catch (e: Exception) {
                    if (apkFile.exists()) apkFile.delete()
                    false
                }
                if (applied) {
                    status = Status(Stage.INSTALLING, "Installing update ${release.version}")
                    installApk(context, apkFile)
                    return "Patch applied, installing ${release.version}."
                }
            }
        }
        // Fallback to full APK.
        if (release.apkUrl != null) {
            status = Status(Stage.DOWNLOADING, "Downloading full update ${release.version} · 0%")
            val downloaded = downloadFile(release.apkUrl, apkFile) { percent ->
                status = Status(
                    Stage.DOWNLOADING,
                    if (percent != null) "Downloading full update ${release.version} · $percent%"
                    else "Downloading full update ${release.version}",
                )
            }
            if (downloaded) {
                status = Status(Stage.INSTALLING, "Installing update ${release.version}")
                installApk(context, apkFile)
                return "Installing full update ${release.version}."
            }
        }
        status = Status(Stage.FAILED, "Update failed")
        return "Update found but no downloadable file."
    }
}
