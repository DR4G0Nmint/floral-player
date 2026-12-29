package com.dragon.floral.data

import com.lalilu.fpcalc.Fpcalc
import com.lalilu.fpcalc.FpcalcParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A song identity returned by the AcoustID fingerprint lookup. */
data class AcoustIdMatch(
    val title: String,
    val artist: String,
    val album: String?,
    val score: Double,
)

/**
 * Recognizes a song with the AcoustID fingerprint service.
 *
 * The fingerprint is computed locally with Chromaprint (MediaCodec decoder),
 * then sent to https://api.acoustid.org/v2/lookup. Only a confident match is
 * returned, so callers can leave the song untouched when nothing is found.
 */
object AcoustIdClient {

    private const val ENDPOINT = "https://api.acoustid.org/v2/lookup"
    private const val APP_KEY = "fX32jSuZHY"
    private const val USER_AGENT = "Floral/1.0 (com.dragon.floral)"
    private const val MIN_SCORE = 0.5
    private val fpcalcMutex = Mutex()

    suspend fun recognize(file: File, durationMs: Long): AcoustIdMatch? = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext null
        val result = fpcalcMutex.withLock {
            runCatching {
                Fpcalc.calc(
                    FpcalcParams(
                        targetFilePath = file.absolutePath,
                        gMaxDuration = 120,
                        gAlgorithm = 2,
                    ),
                )
            }.getOrNull()
        }
        val fingerprint = result?.fingerprint?.takeIf { it.isNotBlank() } ?: return@withContext null
        val seconds = when {
            result.sourceDurationMs > 0L -> result.sourceDurationMs / 1000.0
            durationMs > 0L -> durationMs / 1000.0
            else -> 0.0
        }
        val duration = seconds.toLong().coerceAtLeast(1L)

        runCatching { lookup(fingerprint, duration) }.getOrNull()
    }

    private fun lookup(fingerprint: String, durationSec: Long): AcoustIdMatch? {
        val body = buildString {
            append("duration=").append(durationSec)
            append("&fingerprint=").append(URLEncoder.encode(fingerprint, "UTF-8"))
            append("&meta=").append(URLEncoder.encode("recordings", "UTF-8"))
        }.toByteArray(Charsets.UTF_8)
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Acoustid-App-Key", APP_KEY)
            setFixedLengthStreamingMode(body.size)
        }
        return try {
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            if (code !in 200..299) return null
            val raw = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (raw.length > 2 * 1024 * 1024) return null
            parse(raw)
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(raw: String): AcoustIdMatch? {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (json.optString("status") != "ok") return null
        val results = json.optJSONArray("results") ?: return null
        val candidates = ArrayList<Pair<Double, JSONObject>>()
        for (i in 0 until results.length()) {
            val result = results.optJSONObject(i) ?: continue
            val score = result.optDouble("score", 0.0)
            if (score >= MIN_SCORE) candidates += score to result
        }
        candidates.sortByDescending { it.first }
        for ((score, result) in candidates) {
            val recordings = result.optJSONArray("recordings") ?: continue
            for (i in 0 until recordings.length()) {
                val recording = recordings.optJSONObject(i) ?: continue
                val title = recording.optString("title", "").trim()
                if (title.isEmpty()) continue
                val artist = joinArtists(recording)
                if (artist.isEmpty()) continue
                val album = firstReleaseTitle(recording)
                return AcoustIdMatch(title = title, artist = artist, album = album, score = score)
            }
        }
        return null
    }

    private fun joinArtists(recording: JSONObject): String {
        val artists = recording.optJSONArray("artists") ?: return ""
        val text = StringBuilder()
        for (i in 0 until artists.length()) {
            val artist = artists.optJSONObject(i) ?: continue
            val name = artist.optString("name", "").trim()
            if (name.isEmpty()) continue
            text.append(name)
            text.append(artist.optString("joinphrase", "").ifEmpty { if (i < artists.length() - 1) ", " else "" })
        }
        return text.toString().trim().trimEnd(',')
    }

    private fun firstReleaseTitle(recording: JSONObject): String? {
        val releases = recording.optJSONArray("releases") ?: return null
        for (i in 0 until releases.length()) {
            val title = releases.optJSONObject(i)?.optString("title", "")?.trim().orEmpty()
            if (title.isNotEmpty()) return title
        }
        return null
    }
}
