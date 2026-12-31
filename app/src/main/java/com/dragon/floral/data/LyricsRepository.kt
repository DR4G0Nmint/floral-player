package com.dragon.floral.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class LyricsSource(val label: String) {
    PACKED("In song pack"),
    LRC_FILE("LRC file beside song"),
    EMBEDDED("Embedded in audio"),
}

sealed interface LyricsLoadResult {
    data class Found(
        val lyrics: ParsedLyrics,
        val source: LyricsSource,
        val canDelete: Boolean,
        val raw: String,
    ) : LyricsLoadResult

    data object None : LyricsLoadResult
}

/** Resolves lyrics from the song pack first, then a loose .lrc, then embedded tags. */
class LyricsRepository(private val context: Context) {

    suspend fun load(track: Track): LyricsLoadResult = withContext(Dispatchers.IO) {
        val audio = audioFile(track)

        if (audio != null) {
            val packedRaw = TrackPackage.readLyrics(audio)
            val packedParsed = packedRaw?.let(LrcParser::parse)
            if (packedRaw != null && packedParsed != null) {
                return@withContext LyricsLoadResult.Found(
                    lyrics = packedParsed,
                    source = LyricsSource.PACKED,
                    canDelete = true,
                    raw = packedRaw,
                )
            }

            val loose = File(audio.parentFile, audio.nameWithoutExtension + ".lrc")
            if (loose.isFile && loose.canRead()) {
                val raw = runCatching { loose.readText() }.getOrNull()
                val parsed = raw?.let(LrcParser::parse)
                if (raw != null && parsed != null) {
                    return@withContext LyricsLoadResult.Found(
                        lyrics = parsed,
                        source = LyricsSource.LRC_FILE,
                        canDelete = false,
                        raw = raw,
                    )
                }
            }
        }

        val embedded = embeddedLyrics(track)
        if (embedded != null) {
            val parsed = LrcParser.parse(embedded)
            if (parsed != null) {
                return@withContext LyricsLoadResult.Found(
                    lyrics = parsed,
                    source = LyricsSource.EMBEDDED,
                    canDelete = false,
                    raw = embedded,
                )
            }
        }

        LyricsLoadResult.None
    }

    suspend fun save(track: Track, raw: String): Boolean = withContext(Dispatchers.IO) {
        val audio = audioFile(track) ?: return@withContext false
        val cleaned = raw.trim()
        if (cleaned.isEmpty() || LrcParser.parse(cleaned) == null) return@withContext false
        runCatching {
            TrackPackage.writeLyrics(audio, cleaned)
            // Also embed the lyrics into the Opus tags so other players see them.
            runCatching { OpusTagEditor.writeTags(audio, lyrics = cleaned) }
            true
        }.getOrDefault(false)
    }

    suspend fun deleteSaved(track: Track) {
        withContext(Dispatchers.IO) {
            audioFile(track)?.let { runCatching { TrackPackage.removeLyrics(it) } }
        }
    }

    private fun embeddedLyrics(track: Track): String? {
        if (track.key.endsWith(".opus", ignoreCase = true)) {
            val comments = OpusMetadataReader.readComments(context, track.uri)
            return listOf("LYRICS", "SYNCEDLYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")
                .firstNotNullOfOrNull { key -> comments[key]?.takeIf { it.isNotBlank() } }
                ?.let(::normalizeLineBreaks)
        }
        return null
    }

    private fun audioFile(track: Track): File? =
        track.directPath?.let(::File)?.takeIf { it.isFile }

    private fun normalizeLineBreaks(raw: String): String {
        return if (!raw.contains('\n') && raw.contains("\\n")) raw.replace("\\n", "\n") else raw
    }
}
