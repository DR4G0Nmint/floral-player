package com.dragon.floral.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Floral keeps its own clean library in one folder:
 *   .../Android/data/com.dragon.floral/files/Music/Floral
 *
 * Only Opus, MP3 and WAV files in that folder are indexed. Imported files are
 * copied in, and every imported or downloaded asset is packed beside the song
 * in a [TrackPackage] file.
 */
class LibraryRepository(private val context: Context) {

    data class ImportResult(
        val imported: Int,
        val duplicates: Int,
        val unsupported: Int,
        val failed: Int,
        val lyricsAttached: Int,
    ) {
        fun summary(): String {
            val parts = ArrayList<String>()
            if (imported > 0) parts += if (imported == 1) Loc.t("Imported 1 song") else Loc.f("Imported %d songs", imported)
            if (lyricsAttached > 0) parts += if (lyricsAttached == 1) Loc.t("1 lyric file attached") else Loc.f("%d lyric files attached", lyricsAttached)
            if (duplicates > 0) parts += if (duplicates == 1) Loc.t("1 duplicate skipped") else Loc.f("%d duplicates skipped", duplicates)
            if (unsupported > 0) parts += if (unsupported == 1) Loc.t("1 unsupported file ignored") else Loc.f("%d unsupported files ignored", unsupported)
            if (failed > 0) parts += if (failed == 1) Loc.t("1 file could not be imported") else Loc.f("%d files could not be imported", failed)
            return if (parts.isEmpty()) Loc.t("Nothing to import") else parts.joinToString(" · ")
        }
    }

    private data class PendingLrc(val baseName: String, val bytes: ByteArray)

    // Resolve the folder once; the path does not change during a session.
    val libraryDir: File by lazy {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: File(context.filesDir, "Music")
        File(base, "Floral").apply { if (!exists()) mkdirs() }
    }

    private val supportedExtensions = setOf("opus", "mp3", "wav")

    suspend fun scan(): List<Track> = withContext(Dispatchers.IO) {
        val files = libraryDir.listFiles { file ->
            file.isFile && isSupportedFileName(file.name) && !file.name.startsWith(".")
        } ?: return@withContext emptyList()
        files.mapNotNull { file -> runCatching { buildTrack(file) }.getOrNull() }
    }

    suspend fun importUris(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        val dir = libraryDir
        var imported = 0
        var duplicates = 0
        var unsupported = 0
        var failed = 0
        var lyricsAttached = 0

        val audioUris = ArrayList<Pair<Uri, String>>()
        val pendingLrc = ArrayList<PendingLrc>()

        for (uri in uris) {
            val name = displayName(uri)
            when {
                name.endsWith(".lrc", ignoreCase = true) -> {
                    val bytes = readLimited(uri, 2 * 1024 * 1024)
                    if (bytes != null) {
                        pendingLrc += PendingLrc(name.substringBeforeLast('.'), bytes)
                    } else {
                        failed++
                    }
                }

                isSupportedFileName(name) -> audioUris += uri to name
                else -> unsupported++
            }
        }

        val usedLrc = HashSet<PendingLrc>()
        for ((uri, originalName) in audioUris) {
            val safeName = sanitizeFileName(originalName)
            val base = safeName.substringBeforeLast('.').ifBlank { "Track" }
            val extension = safeName.substringAfterLast('.').lowercase(Locale.ROOT)
            val temp = File(dir, ".floral-import-${System.nanoTime()}.part")
            if (!copyToFile(uri, temp)) {
                temp.delete()
                failed++
                continue
            }

            val target: File
            val existing = File(dir, safeName)
            if (existing.isFile) {
                if (filesEqual(temp, existing)) {
                    temp.delete()
                    target = existing
                    duplicates++
                    val lrc = pendingLrc.firstOrNull { it !in usedLrc && it.baseName.equals(base, ignoreCase = true) }
                    if (lrc != null && attachLyrics(target, lrc.bytes)) {
                        usedLrc += lrc
                        lyricsAttached++
                    }
                    continue
                }
                val unique = uniqueTarget(dir, base, extension)
                if (!temp.renameTo(unique)) {
                    temp.delete()
                    failed++
                    continue
                }
                target = unique
            } else {
                if (!temp.renameTo(existing)) {
                    temp.delete()
                    failed++
                    continue
                }
                target = existing
            }
            imported++

            val lrc = pendingLrc.firstOrNull { it !in usedLrc && it.baseName.equals(base, ignoreCase = true) }
            if (lrc != null && attachLyrics(target, lrc.bytes)) {
                usedLrc += lrc
                lyricsAttached++
            }
        }

        for (lrc in pendingLrc) {
            if (lrc in usedLrc) continue
            val match = dir.listFiles()?.firstOrNull { file ->
                file.isFile && isSupportedFileName(file.name) &&
                    file.nameWithoutExtension.equals(lrc.baseName, ignoreCase = true)
            }
            if (match != null && attachLyrics(match, lrc.bytes)) {
                usedLrc += lrc
                lyricsAttached++
            } else if (match == null) {
                failed++
            }
        }

        ImportResult(
            imported = imported,
            duplicates = duplicates,
            unsupported = unsupported,
            failed = failed,
            lyricsAttached = lyricsAttached,
        )
    }

    fun isSupportedFileName(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in supportedExtensions

    private fun attachLyrics(audioFile: File, bytes: ByteArray): Boolean {
        val text = bytes.toString(Charsets.UTF_8).trim()
        if (text.isEmpty() || LrcParser.parse(text) == null) return false
        return runCatching {
            TrackPackage.writeLyrics(audioFile, text)
            true
        }.getOrDefault(false)
    }

    private fun buildTrack(file: File): Track {
        val uri = Uri.fromFile(file)
        val extension = file.extension.lowercase(Locale.ROOT)
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var trackNumber = 0
        var durationMs = 0L

        if (extension == "opus") {
            val tags = OpusMetadataReader.read(context, uri)
            title = cleanTag(tags.comments["TITLE"])
            artist = cleanTag(tags.comments["ARTIST"]) ?: cleanTag(tags.comments["ALBUMARTIST"])
            album = cleanTag(tags.comments["ALBUM"])
            trackNumber = tags.comments["TRACKNUMBER"]?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0
            durationMs = OpusMetadataReader.readDurationMs(file)
            if (durationMs <= 0L) durationMs = retrieverDuration(file)
        } else {
            MediaMetadataRetriever().let { retriever ->
                try {
                    retriever.setDataSource(file.absolutePath)
                    title = cleanTag(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
                    artist = cleanTag(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                    album = cleanTag(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                } catch (_: Exception) {
                    // A file can still be played even if its tags cannot be read.
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }

        val packSummary = TrackPackage.summarize(file)
        val meta = packSummary.meta
        val pack = TrackPackage.packFile(file)
        return Track(
            key = file.name,
            uri = uri,
            title = meta?.title ?: title ?: file.nameWithoutExtension.ifBlank { Loc.t("Untitled") },
            artist = meta?.artist ?: artist ?: Loc.t("Unknown artist"),
            album = meta?.album ?: album.orEmpty(),
            durationMs = durationMs,
            trackNumber = trackNumber,
            dateAddedSec = file.lastModified() / 1000L,
            pathKey = file.name.lowercase(Locale.ROOT),
            directPath = file.absolutePath,
            hasCustomArtwork = packSummary.hasArtwork,
            hasCustomLyrics = packSummary.hasLyrics,
            hasSyncedLyrics = packSummary.hasSyncedLyrics,
            artworkStamp = if (pack.isFile) pack.lastModified() else 0L,
        )
    }

    private fun retrieverDuration(file: File): Long {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrDefault(0L)
    }

    private fun cleanTag(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.equals("<unknown>", ignoreCase = true)) return null
        return trimmed
    }

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.replace('/', '_').replace('\\', '_').trim().ifBlank { "Track" }
        return if (cleaned.startsWith(".")) "_$cleaned" else cleaned
    }

    private fun uniqueTarget(dir: File, base: String, extension: String): File {
        // Collect existing names once instead of checking the disk for each candidate.
        val existing = dir.list()?.toHashSet() ?: emptySet()
        var index = 2
        while (true) {
            val candidateName = "$base ($index).$extension"
            if (candidateName !in existing) return File(dir, candidateName)
            index++
        }
    }

    private fun displayName(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val value = cursor.getString(0)
                    if (!value.isNullOrBlank()) return value
                }
            }
        }
        val raw = uri.lastPathSegment.orEmpty().substringAfterLast('/').substringAfterLast(':')
        return runCatching { Uri.decode(raw) }.getOrDefault(raw)
    }

    private fun readLimited(uri: Uri, limit: Int): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) return null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()

    private fun copyToFile(uri: Uri, destination: File): Boolean = runCatching {
        val input = context.contentResolver.openInputStream(uri) ?: return false
        input.buffered().use { source ->
            destination.outputStream().buffered().use { target -> source.copyTo(target) }
        }
        destination.length() > 0L
    }.getOrDefault(false)

    private fun filesEqual(first: File, second: File): Boolean {
        if (first.length() != second.length()) return false
        return runCatching {
            var equal = true
            first.inputStream().buffered().use { a ->
                second.inputStream().buffered().use { b ->
                    val bufferA = ByteArray(32 * 1024)
                    val bufferB = ByteArray(32 * 1024)
                    var done = false
                    while (!done) {
                        val readA = a.read(bufferA)
                        val readB = b.read(bufferB)
                        if (readA != readB) {
                            equal = false
                            done = true
                        } else if (readA <= 0) {
                            done = true
                        } else {
                            for (index in 0 until readA) {
                                if (bufferA[index] != bufferB[index]) {
                                    equal = false
                                    done = true
                                    break
                                }
                            }
                        }
                    }
                }
            }
            equal
        }.getOrDefault(false)
    }
}
