package com.dragon.floral.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("floral_prefs", Context.MODE_PRIVATE)

    data class SavedPlayback(
        val keys: List<String>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean,
        val repeatMode: Int,
    )

    fun userName(): String? = prefs.getString(KEY_USER_NAME, null)?.takeIf { it.isNotBlank() }

    fun saveUserName(name: String) {
        prefs.edit().putString(KEY_USER_NAME, name.trim()).apply()
    }

    fun favorites(): Set<String> = prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet().orEmpty()

    fun toggleFavorite(key: String): Set<String> {
        val next = favorites().toMutableSet()
        if (!next.add(key)) next.remove(key)
        prefs.edit().putStringSet(KEY_FAVORITES, next).apply()
        return next
    }

    // ---- Listening history (recents / most played) ----

    fun playCounts(): Map<String, Long> = readLongMap(KEY_PLAY_COUNTS)

    fun lastPlayed(): Map<String, Long> = readLongMap(KEY_LAST_PLAYED)

    fun recordPlay(key: String, atMs: Long = System.currentTimeMillis()) {
        val counts = playCounts().toMutableMap()
        counts[key] = (counts[key] ?: 0L) + 1L
        val last = lastPlayed().toMutableMap()
        last[key] = atMs
        prefs.edit()
            .putString(KEY_PLAY_COUNTS, JSONObject(counts).toString())
            .putString(KEY_LAST_PLAYED, JSONObject(last).toString())
            .apply()
    }

    fun clearHistory() {
        prefs.edit()
            .remove(KEY_PLAY_COUNTS)
            .remove(KEY_LAST_PLAYED)
            .apply()
    }

    private fun readLongMap(key: String): Map<String, Long> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val name = keys.next()
                    put(name, json.optLong(name, 0L))
                }
            }
        }.getOrDefault(emptyMap())
    }

    // ---- Per-song settings ----

    fun lyricsOffsetMs(trackKey: String): Long {
        val raw = prefs.getString(KEY_LYRICS_OFFSETS, null) ?: return 0L
        return runCatching { JSONObject(raw).optLong(trackKey, 0L) }.getOrDefault(0L)
    }

    fun setLyricsOffsetMs(trackKey: String, offsetMs: Long) {
        val raw = prefs.getString(KEY_LYRICS_OFFSETS, null)
        val json = runCatching { JSONObject(raw ?: "{}") }.getOrElse { JSONObject() }
        if (offsetMs == 0L) json.remove(trackKey) else json.put(trackKey, offsetMs)
        prefs.edit().putString(KEY_LYRICS_OFFSETS, json.toString()).apply()
    }

    // ---- AOD brightness / UI preferences ----

    fun aodBrightnessMode(): AodBrightnessMode {
        val name = prefs.getString(KEY_AOD_BRIGHTNESS, null)
        return AodBrightnessMode.entries.firstOrNull { it.name == name } ?: AodBrightnessMode.AUTO
    }

    fun setAodBrightnessMode(mode: AodBrightnessMode) {
        prefs.edit().putString(KEY_AOD_BRIGHTNESS, mode.name).apply()
    }

    fun hapticsEnabled(): Boolean = prefs.getBoolean(KEY_HAPTICS, true)

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply()
    }

    fun tutorialSeen(): Boolean = prefs.getBoolean(KEY_TUTORIAL_SEEN, false)

    fun setTutorialSeen() {
        prefs.edit().putBoolean(KEY_TUTORIAL_SEEN, true).apply()
    }

    // ---- Language and internet location ----

    fun language(): AppLanguage {
        val name = prefs.getString(KEY_LANGUAGE, null)
        return AppLanguage.entries.firstOrNull { it.name == name } ?: AppLanguage.AUTO
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
    }

    fun detectedCountry(): String? = prefs.getString(KEY_DETECTED_COUNTRY, null)

    fun detectedCountryAtMs(): Long = prefs.getLong(KEY_DETECTED_COUNTRY_AT, 0L)

    fun setDetectedCountry(country: String, atMs: Long) {
        prefs.edit()
            .putString(KEY_DETECTED_COUNTRY, country)
            .putLong(KEY_DETECTED_COUNTRY_AT, atMs)
            .apply()
    }

    fun playlists(): List<Playlist> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val name = item.optString("name")
                    if (id.isBlank() || name.isBlank()) continue
                    val keysArray = item.optJSONArray("keys") ?: JSONArray()
                    val keys = buildList {
                        for (j in 0 until keysArray.length()) {
                            val key = keysArray.optString(j)
                            if (key.isNotBlank()) add(key)
                        }
                    }
                    add(Playlist(id = id, name = name, trackKeys = keys))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePlaylists(playlists: List<Playlist>) {
        val array = JSONArray()
        playlists.forEach { playlist ->
            val keys = JSONArray()
            playlist.trackKeys.forEach(keys::put)
            array.put(
                JSONObject()
                    .put("id", playlist.id)
                    .put("name", playlist.name)
                    .put("keys", keys),
            )
        }
        prefs.edit().putString(KEY_PLAYLISTS, array.toString()).apply()
    }

    fun savePlayback(
        keys: List<String>,
        index: Int,
        positionMs: Long,
        shuffle: Boolean,
        repeatMode: Int,
    ) {
        if (keys.isEmpty()) {
            clearPlayback()
            return
        }
        val array = JSONArray()
        keys.forEach(array::put)
        prefs.edit()
            .putString(KEY_QUEUE, array.toString())
            .putInt(KEY_QUEUE_INDEX, index.coerceIn(0, keys.lastIndex))
            .putLong(KEY_POSITION, positionMs.coerceAtLeast(0L))
            .putBoolean(KEY_SHUFFLE, shuffle)
            .putInt(KEY_REPEAT, repeatMode)
            .apply()
    }

    fun savedPlayback(): SavedPlayback? {
        val raw = prefs.getString(KEY_QUEUE, null) ?: return null
        val keys = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val key = array.optString(i)
                    if (key.isNotBlank()) add(key)
                }
            }
        }.getOrNull().orEmpty()
        if (keys.isEmpty()) return null
        return SavedPlayback(
            keys = keys,
            index = prefs.getInt(KEY_QUEUE_INDEX, 0).coerceIn(0, keys.lastIndex),
            positionMs = prefs.getLong(KEY_POSITION, 0L).coerceAtLeast(0L),
            shuffle = prefs.getBoolean(KEY_SHUFFLE, false),
            repeatMode = prefs.getInt(KEY_REPEAT, 0),
        )
    }

    fun clearPlayback() {
        prefs.edit()
            .remove(KEY_QUEUE)
            .remove(KEY_QUEUE_INDEX)
            .remove(KEY_POSITION)
            .remove(KEY_SHUFFLE)
            .remove(KEY_REPEAT)
            .apply()
    }

    fun lastYtdlpUpdateMs(): Long = prefs.getLong(KEY_YTDLP_UPDATE, 0L)

    fun setLastYtdlpUpdateMs(value: Long) {
        prefs.edit().putLong(KEY_YTDLP_UPDATE, value).apply()
    }

    fun lastAutoDetectDate(): String? = prefs.getString(KEY_AUTO_DETECT_DATE, null)

    fun setLastAutoDetectDate(value: String) {
        prefs.edit().putString(KEY_AUTO_DETECT_DATE, value).apply()
    }

    private companion object {
        const val KEY_USER_NAME = "user_name"
        const val KEY_FAVORITES = "favorites"
        const val KEY_PLAYLISTS = "playlists"
        const val KEY_QUEUE = "queue_keys"
        const val KEY_QUEUE_INDEX = "queue_index"
        const val KEY_POSITION = "queue_position"
        const val KEY_SHUFFLE = "queue_shuffle"
        const val KEY_REPEAT = "queue_repeat"
        const val KEY_YTDLP_UPDATE = "ytdlp_last_update"
        const val KEY_AUTO_DETECT_DATE = "auto_detect_date"
        const val KEY_PLAY_COUNTS = "play_counts"
        const val KEY_LAST_PLAYED = "last_played"
        const val KEY_LYRICS_OFFSETS = "lyrics_offsets"
        const val KEY_AOD_BRIGHTNESS = "aod_brightness_mode"
        const val KEY_HAPTICS = "haptics_enabled"
        const val KEY_TUTORIAL_SEEN = "tutorial_seen"
        const val KEY_LANGUAGE = "app_language"
        const val KEY_DETECTED_COUNTRY = "detected_country"
        const val KEY_DETECTED_COUNTRY_AT = "detected_country_at"
    }
}
