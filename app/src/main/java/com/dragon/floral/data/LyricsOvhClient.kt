package com.dragon.floral.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Fetches plain (unsynced) lyrics from lyrics.ovh as a second source. */
object LyricsOvhClient {

    private const val ENDPOINT = "https://api.lyrics.ovh/v1"
    private const val USER_AGENT = "Floral/1.0 (com.dragon.floral)"

    suspend fun fetch(title: String, artist: String): OnlineLyricsResult = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return@withContext OnlineLyricsResult.NotFound
        val cleanArtist = artist.trim().takeIf {
            it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true)
        } ?: return@withContext OnlineLyricsResult.NotFound

        try {
            val url = "$ENDPOINT/${encode(cleanArtist)}/${encode(cleanTitle)}"
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                connection.disconnect()
                return@withContext OnlineLyricsResult.NotFound
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            connection.disconnect()
            if (body.length > 2 * 1024 * 1024) return@withContext OnlineLyricsResult.NotFound
            val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext OnlineLyricsResult.NotFound
            val lyrics = json.optString("lyrics", "").trim()
            if (lyrics.isBlank()) return@withContext OnlineLyricsResult.NotFound
            if (LrcParser.parse(lyrics) == null) return@withContext OnlineLyricsResult.NotFound
            OnlineLyricsResult.Found(
                raw = lyrics,
                synced = false,
                matchedTitle = cleanTitle,
                matchedArtist = cleanArtist,
            )
        } catch (_: Exception) {
            OnlineLyricsResult.Error(Loc.t("Could not reach the lyrics service. Check your internet connection and try again."))
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}