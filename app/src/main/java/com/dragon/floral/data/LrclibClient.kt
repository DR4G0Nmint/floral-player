package com.dragon.floral.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.min

sealed interface OnlineLyricsResult {
    data class Found(
        val raw: String,
        val synced: Boolean,
        val matchedTitle: String,
        val matchedArtist: String,
    ) : OnlineLyricsResult

    data object NotFound : OnlineLyricsResult
    data class Error(val message: String) : OnlineLyricsResult
}

/** Fetches synced or plain lyrics from the public LRCLIB catalog. */
object LrclibClient {

    private const val ENDPOINT = "https://lrclib.net/api/search"
    private const val USER_AGENT = "Floral/1.0 (com.dragon.floral)"

    suspend fun fetch(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
    ): OnlineLyricsResult = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return@withContext OnlineLyricsResult.NotFound
        val queryArtist = artist.substringBefore(',').trim()
            .takeIf { it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true) }

        val attempts = ArrayList<Map<String, String>>()
        attempts += buildMap {
            put("track_name", cleanTitle)
            if (queryArtist != null) put("artist_name", queryArtist)
            if (album.isNotBlank()) put("album_name", album.trim())
        }
        if (queryArtist != null) {
            attempts += mapOf("track_name" to cleanTitle, "artist_name" to queryArtist)
            attempts += mapOf("q" to "$cleanTitle $queryArtist")
        }
        attempts += mapOf("track_name" to cleanTitle)
        attempts += mapOf("q" to cleanTitle)

        try {
            var sawResults = false
            for (params in attempts) {
                val items = request(params)
                if (items.length() == 0) continue
                sawResults = true
                pickBest(items, cleanTitle, queryArtist, durationMs)?.let { return@withContext it }
            }
            // Empty or no acceptable match: let other sources try.
            OnlineLyricsResult.NotFound
        } catch (_: Exception) {
            OnlineLyricsResult.Error(Loc.t("Could not reach the lyrics service. Check your internet connection and try again."))
        }
    }

    private fun request(params: Map<String, String>): JSONArray {
        val query = params.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        val connection = (URL("$ENDPOINT?$query").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) error("Lyrics service returned $code")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (body.length > 4 * 1024 * 1024) error("Lyrics reply too large")
            JSONArray(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun pickBest(
        items: JSONArray,
        title: String,
        artist: String?,
        durationMs: Long,
    ): OnlineLyricsResult.Found? {
        var best: OnlineLyricsResult.Found? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val syncedRaw = optText(item, "syncedLyrics")
            val plainRaw = optText(item, "plainLyrics")
            val raw = syncedRaw ?: plainRaw ?: continue
            val synced = syncedRaw != null
            if (LrcParser.parse(raw) == null) continue

            val candidateTitle = item.optString("trackName", "")
            val candidateArtist = item.optString("artistName", "")
            val candidateDurationMs = (item.optDouble("duration", 0.0) * 1000.0).toLong()

            // Keep high standards: reject candidates whose title does not
            // match the requested song at all.
            if (!titlesMatch(title, candidateTitle)) continue
            val diffSec = if (durationMs > 0L && candidateDurationMs > 0L) {
                abs(candidateDurationMs - durationMs) / 1000L
            } else {
                -1L
            }
            // Reject clearly different songs when we know the duration,
            // but only when the artist is known. Without an artist we
            // cannot tell songs apart, so rank by duration instead.
            if (artist != null && diffSec >= 0L && diffSec > 30L) continue

            var score = if (synced) 80 else 0
            if (candidateTitle.equals(title, ignoreCase = true)) score += 10
            if (artist != null && candidateArtist.contains(artist, ignoreCase = true)) score += 20
            score += when {
                diffSec < 0L -> 0
                diffSec <= 2L -> 60
                diffSec <= 5L -> 35
                diffSec <= 12L -> 10
                diffSec <= 30L -> -10
                else -> -40.minus(min(40L, diffSec / 10L).toInt())
            }

            if (score > bestScore) {
                bestScore = score
                best = OnlineLyricsResult.Found(
                    raw = raw,
                    synced = synced,
                    matchedTitle = candidateTitle,
                    matchedArtist = candidateArtist,
                )
            }
        }
        // Only accept matches that are reasonably close. Reject low-quality guesses.
        if (best != null && bestScore < 40) return null
        return best
    }

    private fun titlesMatch(query: String, candidate: String): Boolean {
        val a = query.trim().lowercase()
        val b = candidate.trim().lowercase()
        if (a.isBlank() || b.isBlank()) return false
        return a == b || a.contains(b) || b.contains(a)
    }

    private fun optText(item: JSONObject, key: String): String? {
        if (item.isNull(key)) return null
        return item.optString(key, "").trim().takeIf { it.isNotEmpty() }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
