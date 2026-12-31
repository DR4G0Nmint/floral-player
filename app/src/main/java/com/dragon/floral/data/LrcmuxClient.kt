package com.dragon.floral.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Fetches synced LRC lyrics from lrcmux.dev, which aggregates several providers. */
object LrcmuxClient {

    private const val ENDPOINT = "https://api.lrcmux.dev/get"
    private const val USER_AGENT = "Floral/1.0 (com.dragon.floral)"

    suspend fun fetch(title: String, artist: String, album: String, durationMs: Long): OnlineLyricsResult =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.trim()
            if (cleanTitle.isBlank()) return@withContext OnlineLyricsResult.NotFound
            val cleanArtist = artist.trim().takeIf {
                it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true)
            } ?: return@withContext OnlineLyricsResult.NotFound
            if (durationMs <= 0L) return@withContext OnlineLyricsResult.NotFound

            try {
                val query = buildString {
                    append("artist=").append(encode(cleanArtist))
                    append("&title=").append(encode(cleanTitle))
                    if (album.isNotBlank()) append("&album=").append(encode(album.trim()))
                    append("&duration=").append((durationMs / 1000L).coerceAtLeast(1L))
                    append("&level=line&format=lrc")
                }
                val connection = (URL("$ENDPOINT?$query").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "text/plain")
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    connection.disconnect()
                    return@withContext OnlineLyricsResult.NotFound
                }
                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                connection.disconnect()
                val lyrics = body.trim()
                if (lyrics.isBlank()) return@withContext OnlineLyricsResult.NotFound
                if (LrcParser.parse(lyrics) == null) return@withContext OnlineLyricsResult.NotFound
                OnlineLyricsResult.Found(
                    raw = lyrics,
                    synced = true,
                    matchedTitle = cleanTitle,
                    matchedArtist = cleanArtist,
                )
            } catch (_: Exception) {
                OnlineLyricsResult.Error(Loc.t("Could not reach the lyrics service. Check your internet connection and try again."))
            }
        }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}