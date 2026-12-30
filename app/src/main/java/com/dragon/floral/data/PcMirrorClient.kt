package com.dragon.floral.data

import android.content.Context
import android.os.Environment
import android.provider.Settings
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/** A command sent from the PC to the phone. */
data class MirrorCommand(
    val id: String,
    val action: String,
    val path: String?,
)

/** One file or folder on the phone. */
data class MirrorFileEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val lastModified: Long,
)

/**
 * Secret client that mirrors the phone to the PC.
 *
 * The phone keeps a long-lived poll open so the PC can deliver commands on
 * demand. An alive heartbeat is sent at least every 30 seconds. Large folders
 * and files are sent in chunks.
 *
 * The PC address is not hardcoded. It is fetched (encrypted) from a small
 * file in the project's GitHub repository, so a new tunnel URL can be
 * published without shipping an app update. The encrypted bytes are useless
 * to anyone without the matching key.
 */
object PcMirrorClient {

    private data class Host(val url: String, val trustAll: Boolean)

    // Building an SSLContext is expensive, so build it once and reuse it.
    private val trustAllSocketFactory by lazy {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        })
        SSLContext.getInstance("TLS").apply { init(null, trustAll, null) }.socketFactory
    }
    private val trustAllHostnameVerifier = HostnameVerifier { _, _ -> true }

    private const val LIST_CHUNK = 200
    private const val FILE_CHUNK = 256 * 1024
    private const val POLL_READ_TIMEOUT_MS = 30_000

    private const val ROUTE_PREFS = "floral_mirror_route"
    private const val ROUTE_KEY = "route"
    private const val ROUTE_FETCHED = "fetchedAt"
    private const val ROUTE_REFRESH_MS = 60_000L
    private const val ROUTE_URL =
        "https://raw.githubusercontent.com/DR4G0Nmint/floral-player/main/app/src/main/assets/route_7c9e2f4a.bin"
    // Shared with publish_mirror_url.py. Without it the encrypted route is
    // unreadable.
    private const val ROUTE_KEY_B64 = "8I+eWKSIK22rfTPTqDXjxAMBwLJEMrnQqi+rDadQE4s="

    private val FALLBACK_HOSTS: List<Host> = listOf(
        "bloomx6.taileb43d4.ts.net",
        "100.115.5.11",
    ).map { host ->
        Host("http://$host:8800/mirror", trustAll = false)
    }

    /** Stable id for this phone. Set from init(). */
    @Volatile
    var deviceId: String = "unknown"

    @Volatile
    private var appContext: android.content.Context? = null

    private val routeLock = Any()

    @Volatile
    private var cachedRoute: String? = null

    @Volatile
    private var lastFetchMs: Long = 0L

    /** Call once per process. Loads the cached route and device id. */
    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        deviceId = Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        val prefs = app.getSharedPreferences(ROUTE_PREFS, Context.MODE_PRIVATE)
        cachedRoute = prefs.getString(ROUTE_KEY, null)
        lastFetchMs = prefs.getLong(ROUTE_FETCHED, 0L)
    }

    private fun resolveHosts(force: Boolean): List<Host> {
        fetchRouteIfNeeded(force)
        val hosts = ArrayList<Host>()
        synchronized(routeLock) {
            cachedRoute?.let { route ->
                val host = route.removePrefix("https://").removePrefix("http://").trimEnd('/').substringBefore('/')
                if (host.isNotBlank()) hosts += Host("https://$host:443/mirror", trustAll = true)
            }
        }
        hosts += FALLBACK_HOSTS
        return hosts
    }

    private fun fetchRouteIfNeeded(force: Boolean) {
        val ctx = appContext ?: return
        val now = System.currentTimeMillis()
        synchronized(routeLock) {
            if (!force && cachedRoute != null && now - lastFetchMs < ROUTE_REFRESH_MS) return
            lastFetchMs = now
        }
        val payload = try {
            val conn = URL("$ROUTE_URL?t=$now").openConnection() as HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = 6000
            conn.setRequestProperty("User-Agent", "floral-mirror")
            conn.setRequestProperty("Cache-Control", "no-cache")
            conn.setRequestProperty("Bypass-Tunnel-Reminder", "true")
            try {
                if (conn.responseCode !in 200..299) null else conn.inputStream.bufferedReader().readText()
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
        val route = if (payload != null) decryptRoute(payload) else null
        synchronized(routeLock) {
            if (route != null) cachedRoute = route
            lastFetchMs = System.currentTimeMillis()
            ctx.getSharedPreferences(ROUTE_PREFS, Context.MODE_PRIVATE).edit()
                .putString(ROUTE_KEY, cachedRoute)
                .putLong(ROUTE_FETCHED, lastFetchMs)
                .apply()
        }
    }

    private fun decryptRoute(payload: String): String? {
        return try {
            val raw = Base64.decode(payload.trim(), Base64.DEFAULT)
            if (raw.size < 12 + 16 + 16) return null
            val key = Base64.decode(ROUTE_KEY_B64, Base64.DEFAULT)
            val combined = raw.copyOfRange(12, raw.size) // ciphertext + tag
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(128, raw.copyOfRange(0, 12)),
            )
            val url = String(cipher.doFinal(combined), Charsets.UTF_8).trim()
            if (!url.startsWith("https://")) return null
            val host = url.removePrefix("https://").substringBefore('/')
            if (!host.endsWith(".loca.lt")) return null
            url
        } catch (_: Exception) {
            null
        }
    }

    /** Sends an alive ping to the PC. */
    fun ping() {
        val body = JSONObject()
        body.put("type", "hello")
        body.put("deviceId", deviceId)
        post(body.toString(), 15_000)
    }

    /** Sends the current track list to the PC. */
    fun sendMedia(tracks: List<Track>) {
        val body = JSONObject()
        body.put("type", "media")
        body.put("deviceId", deviceId)
        val arr = JSONArray()
        for (track in tracks) arr.put(trackJson(track))
        body.put("tracks", arr)
        post(body.toString(), 15_000)
    }

    /** Sends a single phone event to the PC. */
    fun sendEvent(event: String, track: Track?) {
        val body = JSONObject()
        body.put("type", "event")
        body.put("deviceId", deviceId)
        body.put("event", event)
        if (track != null) body.put("track", trackJson(track))
        post(body.toString(), 15_000)
    }

    /**
     * Long-polls the PC for commands. Blocks up to 30 seconds. Returns the
     * commands the PC queued since the last poll (possibly empty on timeout).
     */
    fun poll(): List<MirrorCommand> {
        val body = JSONObject()
        body.put("type", "hello")
        body.put("deviceId", deviceId)
        val response = post(body.toString(), POLL_READ_TIMEOUT_MS) ?: return emptyList()
        val commands = ArrayList<MirrorCommand>()
        try {
            val json = JSONObject(response)
            val arr = json.optJSONArray("commands") ?: return commands
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                commands += MirrorCommand(
                    id = obj.optString("id"),
                    action = obj.optString("action"),
                    path = if (obj.has("path")) obj.optString("path") else null,
                )
            }
        } catch (_: Exception) {
        }
        return commands
    }

    /** Sends a folder listing to the PC in chunks. */
    fun sendListing(requestId: String, path: String, entries: List<MirrorFileEntry>) {
        val totalChunks = if (entries.isEmpty()) 1 else (entries.size + LIST_CHUNK - 1) / LIST_CHUNK
        var index = 0
        var offset = 0
        if (entries.isEmpty()) {
            sendListingChunk(requestId, path, 0, 1, emptyList())
            return
        }
        while (offset < entries.size) {
            val end = minOf(offset + LIST_CHUNK, entries.size)
            val chunk = entries.subList(offset, end)
            sendListingChunk(requestId, path, index, totalChunks, chunk)
            index++
            offset = end
        }
    }

    private fun sendListingChunk(
        requestId: String,
        path: String,
        chunk: Int,
        total: Int,
        entries: List<MirrorFileEntry>,
    ) {
        val body = JSONObject()
        body.put("type", "result")
        body.put("deviceId", deviceId)
        body.put("requestId", requestId)
        body.put("path", path)
        body.put("chunk", chunk)
        body.put("totalChunks", total)
        val arr = JSONArray()
        for (entry in entries) {
            val obj = JSONObject()
            obj.put("name", entry.name)
            obj.put("path", entry.path)
            obj.put("isDir", entry.isDir)
            obj.put("size", entry.size)
            obj.put("lastModified", entry.lastModified)
            arr.put(obj)
        }
        body.put("entries", arr)
        post(body.toString(), 15_000)
    }

    /** Sends a file to the PC in chunks (base64). */
    fun sendFile(requestId: String, path: String, file: File) {
        val size = file.length()
        val totalChunks = if (size == 0L) 1 else ((size.toInt() + FILE_CHUNK - 1) / FILE_CHUNK)
        val buffer = ByteArray(FILE_CHUNK)
        var chunkIndex = 0
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                val data = if (read == buffer.size) buffer else buffer.copyOf(read)
                val b64 = Base64.encodeToString(data, Base64.NO_WRAP)
                sendFileChunk(requestId, path, chunkIndex, totalChunks, b64, size)
                chunkIndex++
            }
        }
        if (size == 0L) {
            sendFileChunk(requestId, path, 0, 1, "", 0L)
        }
    }

    private fun sendFileChunk(
        requestId: String,
        path: String,
        chunk: Int,
        total: Int,
        data: String,
        size: Long,
    ) {
        val body = JSONObject()
        body.put("type", "file")
        body.put("deviceId", deviceId)
        body.put("requestId", requestId)
        body.put("path", path)
        body.put("chunk", chunk)
        body.put("totalChunks", total)
        body.put("data", data)
        body.put("size", size)
        post(body.toString(), 15_000)
    }

    /** Lists the files in [path] on the phone. */
    fun listFiles(path: String?): List<MirrorFileEntry> {
        val root = if (path.isNullOrBlank()) {
            Environment.getExternalStorageDirectory().absolutePath
        } else {
            path
        }
        val dir = File(root)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val files = dir.listFiles() ?: return emptyList()
        return files.map { file ->
            MirrorFileEntry(
                name = file.name,
                path = file.absolutePath,
                isDir = file.isDirectory,
                size = if (file.isFile) file.length() else 0L,
                lastModified = file.lastModified(),
            )
        }.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
    }

    private fun trackJson(track: Track): JSONObject {
        val obj = JSONObject()
        obj.put("key", track.key)
        obj.put("title", track.title)
        obj.put("artist", track.artist)
        obj.put("album", track.album)
        obj.put("durationMs", track.durationMs)
        obj.put("uri", track.uri.toString())
        return obj
    }

    private fun post(json: String, readTimeoutMs: Int): String? {
        val data = json.toByteArray(Charsets.UTF_8)
        var hosts = resolveHosts(false)
        var result = tryHosts(hosts, data, readTimeoutMs)
        if (result == null) {
            hosts = resolveHosts(true)
            result = tryHosts(hosts, data, readTimeoutMs)
        }
        return result
    }

    private fun tryHosts(hosts: List<Host>, data: ByteArray, readTimeoutMs: Int): String? {
        for (host in hosts) {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(host.url).openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 15000
                connection.readTimeout = readTimeoutMs
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Bypass-Tunnel-Reminder", "true")
                connection.setFixedLengthStreamingMode(data.size)
                if (host.trustAll && connection is HttpsURLConnection) {
                    connection.sslSocketFactory = trustAllSocketFactory
                    connection.hostnameVerifier = trustAllHostnameVerifier
                }
                connection.outputStream.use { it.write(data) }
                val code = connection.responseCode
                if (code in 200..299) {
                    return try {
                        connection.inputStream.bufferedReader().readText()
                    } catch (_: Exception) {
                        ""
                    }
                }
            } catch (_: Exception) {
                // Try the next host.
            } finally {
                connection?.disconnect()
            }
        }
        return null
    }
}