package com.dragon.floral.data

import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class PackMeta(
    val title: String?,
    val artist: String?,
    val album: String?,
)

data class PackSummary(
    val meta: PackMeta?,
    val hasLyrics: Boolean,
    val hasArtwork: Boolean,
    val hasSyncedLyrics: Boolean = false,
)

/**
 * The custom packed file that sits next to every song: [song].floral.
 *
 * It is a small ZIP archive:
 *  - meta.json      metadata for the song
 *  - lyrics.lrc     imported, edited or online-fetched lyrics
 *  - artwork.jpg    custom cover artwork
 *
 * Unknown entries are kept when the pack is updated, so future assets can use
 * the same file without a format change.
 */
object TrackPackage {

    const val PACK_EXTENSION = ".floral"
    const val META_ENTRY = "meta.json"
    const val LYRICS_ENTRY = "lyrics.lrc"
    private const val ARTWORK_PREFIX = "artwork."
    private const val LEGACY_LYRICS_ENTRY = "lyrics.txt"
    private const val MAX_ENTRY_BYTES = 32 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64 * 1024 * 1024

    fun packFile(audio: File): File = File(audio.parentFile, audio.name + PACK_EXTENSION)

    fun readMeta(audio: File): PackMeta? {
        val raw = readEntry(audio, META_ENTRY)?.toString(Charsets.UTF_8) ?: return null
        return parseMeta(raw)
    }

    /** Reads the pack once for the metadata, lyrics flag and artwork flag. */
    fun summarize(audio: File): PackSummary {
        val pack = packFile(audio)
        if (!pack.isFile) return PackSummary(null, hasLyrics = false, hasArtwork = false)
        return runCatching {
            ZipFile(pack).use { zip ->
                var meta: PackMeta? = null
                var lyrics = false
                var artwork = false
                var synced = false
                for (entry in zip.entries()) {
                    when {
                        entry.name == META_ENTRY -> {
                            if (entry.size <= MAX_ENTRY_BYTES) {
                                val raw = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                                meta = parseMeta(raw)
                            }
                        }

                        entry.name == LYRICS_ENTRY || entry.name == LEGACY_LYRICS_ENTRY -> {
                            lyrics = true
                            if (entry.size in 1..1_500_000) {
                                val raw = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                                synced = LrcParser.parse(raw)?.synced == true
                            }
                        }

                        entry.name.startsWith(ARTWORK_PREFIX) -> artwork = true
                    }
                }
                PackSummary(meta = meta, hasLyrics = lyrics, hasArtwork = artwork, hasSyncedLyrics = synced)
            }
        }.getOrDefault(PackSummary(null, hasLyrics = false, hasArtwork = false))
    }

    private fun parseMeta(raw: String): PackMeta? {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        fun value(key: String): String? = json.optString(key, "").trim().takeIf { it.isNotEmpty() }
        return PackMeta(
            title = value("title"),
            artist = value("artist"),
            album = value("album"),
        )
    }

    fun hasLyrics(audio: File): Boolean =
        hasEntry(audio, LYRICS_ENTRY) || hasEntry(audio, LEGACY_LYRICS_ENTRY)

    fun hasArtwork(audio: File): Boolean = hasEntryStartingWith(audio, ARTWORK_PREFIX)

    fun readLyrics(audio: File): String? {
        val bytes = readEntry(audio, LYRICS_ENTRY) ?: readEntry(audio, LEGACY_LYRICS_ENTRY) ?: return null
        return bytes.toString(Charsets.UTF_8)
    }

    /** Writes recognized title/artist/album into meta.json, keeping other pack entries. */
    fun writeMeta(audio: File, title: String?, artist: String?, album: String?) {
        update(audio) { entries ->
            val meta = entries[META_ENTRY]?.let {
                runCatching { JSONObject(String(it, Charsets.UTF_8)) }.getOrNull()
            } ?: JSONObject().put("format", "floral-track").put("version", 1)
            if (!title.isNullOrBlank()) meta.put("title", title.trim())
            if (!artist.isNullOrBlank()) meta.put("artist", artist.trim())
            if (!album.isNullOrBlank()) meta.put("album", album.trim())
            entries[META_ENTRY] = meta.toString(2).toByteArray(Charsets.UTF_8)
        }
    }

    fun writeLyrics(audio: File, raw: String) {
        update(audio) { entries ->
            entries.remove(LEGACY_LYRICS_ENTRY)
            entries[LYRICS_ENTRY] = raw.toByteArray(Charsets.UTF_8)
        }
    }

    fun removeLyrics(audio: File) {
        if (!packFile(audio).isFile) return
        update(audio) { entries ->
            entries.remove(LYRICS_ENTRY)
            entries.remove(LEGACY_LYRICS_ENTRY)
        }
    }

    fun readArtwork(audio: File): ByteArray? {
        val pack = packFile(audio)
        if (!pack.isFile) return null
        return runCatching {
            ZipFile(pack).use { zip ->
                val names = zip.entries().asSequence().map { it.name }.filter { it.startsWith(ARTWORK_PREFIX) }.toList()
                names.firstNotNullOfOrNull { name ->
                    val entry = zip.getEntry(name) ?: return@firstNotNullOfOrNull null
                    if (entry.size > MAX_ENTRY_BYTES) return@firstNotNullOfOrNull null
                    zip.getInputStream(entry).use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_ENTRY_BYTES) return@firstNotNullOfOrNull null
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }
                }
            }
        }.getOrNull()
    }

    fun writeArtwork(audio: File, bytes: ByteArray, extension: String = "jpg") {
        val safeExtension = extension.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "jpg" }
        update(audio) { entries ->
            entries.keys.removeAll { it.startsWith(ARTWORK_PREFIX) }
            entries["$ARTWORK_PREFIX$safeExtension"] = bytes
        }
    }

    fun removeArtwork(audio: File) {
        if (!packFile(audio).isFile) return
        update(audio) { entries ->
            entries.keys.removeAll { it.startsWith(ARTWORK_PREFIX) }
        }
    }

    private fun hasEntry(audio: File, name: String): Boolean {
        val pack = packFile(audio)
        if (!pack.isFile) return false
        return runCatching {
            ZipFile(pack).use { zip -> zip.getEntry(name) != null }
        }.getOrDefault(false)
    }

    private fun hasEntryStartingWith(audio: File, prefix: String): Boolean {
        val pack = packFile(audio)
        if (!pack.isFile) return false
        return runCatching {
            ZipFile(pack).use { zip -> zip.entries().asSequence().any { it.name.startsWith(prefix) } }
        }.getOrDefault(false)
    }

    private fun readEntry(audio: File, name: String): ByteArray? {
        val pack = packFile(audio)
        if (!pack.isFile) return null
        return runCatching {
            ZipFile(pack).use { zip ->
                val entry = zip.getEntry(name) ?: return@use null
                if (entry.size > MAX_ENTRY_BYTES) return@use null
                zip.getInputStream(entry).use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_ENTRY_BYTES) return@use null
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                }
            }
        }.getOrNull()
    }

    private fun update(audio: File, transform: (LinkedHashMap<String, ByteArray>) -> Unit) {
        val pack = packFile(audio)
        val entries = readAll(pack)
        transform(entries)
        val meta = entries[META_ENTRY]?.let { runCatching { JSONObject(String(it, Charsets.UTF_8)) }.getOrNull() }
            ?: JSONObject().put("format", "floral-track").put("version", 1)
        meta.put("updatedAt", System.currentTimeMillis())
        entries[META_ENTRY] = meta.toString(2).toByteArray(Charsets.UTF_8)
        writeAll(pack, entries)
    }

    private fun readAll(pack: File): LinkedHashMap<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        if (!pack.isFile) return entries
        runCatching {
            ZipFile(pack).use { zip ->
                var total = 0
                for (entry in zip.entries()) {
                    if (entry.isDirectory) continue
                    if (entry.size > MAX_ENTRY_BYTES) continue
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    if (bytes.size > MAX_ENTRY_BYTES) continue
                    total += bytes.size
                    if (total > MAX_TOTAL_BYTES) break
                    entries[entry.name] = bytes
                }
            }
        }
        return entries
    }

    private fun writeAll(pack: File, entries: Map<String, ByteArray>) {
        if (entries.isEmpty()) {
            if (pack.exists()) pack.delete()
            return
        }
        val temp = File(pack.parentFile, pack.name + ".tmp")
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(temp))).use { out ->
                for ((name, bytes) in entries) {
                    val entry = ZipEntry(name)
                    entry.time = System.currentTimeMillis()
                    out.putNextEntry(entry)
                    out.write(bytes)
                    out.closeEntry()
                }
            }
            if (pack.exists() && !pack.delete()) error("Could not replace song pack")
            if (!temp.renameTo(pack)) error("Could not save song pack")
        } catch (error: Throwable) {
            temp.delete()
            throw error
        }
    }
}
