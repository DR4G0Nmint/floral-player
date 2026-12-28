package com.dragon.floral.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Locale

data class OpusTags(
    val comments: Map<String, String>,
    val picture: ByteArray?,
)

/**
 * Reads the Vorbis comment block and embedded cover art from an Ogg Opus file.
 * This gives Floral access to embedded lyrics and tags without a tag library.
 */
object OpusMetadataReader {

    private const val MAX_PACKET_BYTES = 12 * 1024 * 1024
    private const val MAX_PAGES = 96

    fun read(context: Context, uri: Uri): OpusTags = runCatching {
        context.contentResolver.openInputStream(uri)?.use(::read) ?: OpusTags(emptyMap(), null)
    }.getOrDefault(OpusTags(emptyMap(), null))

    fun readComments(context: Context, uri: Uri): Map<String, String> = read(context, uri).comments

    fun readPicture(context: Context, uri: Uri): ByteArray? = read(context, uri).picture

    fun read(input: InputStream): OpusTags {
        val header = ByteArray(27)
        val packet = ByteArrayOutputStream()
        var packetNumber = 0
        var pages = 0

        while (pages < MAX_PAGES) {
            if (!readFully(input, header, 27)) break
            if (header[0] != 'O'.code.toByte() ||
                header[1] != 'g'.code.toByte() ||
                header[2] != 'g'.code.toByte() ||
                header[3] != 'S'.code.toByte()
            ) {
                break
            }
            val segmentCount = header[26].toInt() and 0xFF
            val segments = ByteArray(segmentCount)
            if (!readFully(input, segments, segmentCount)) break

            var payloadSize = 0
            for (segment in segments) payloadSize += segment.toInt() and 0xFF
            val payload = ByteArray(payloadSize)
            if (!readFully(input, payload, payloadSize)) break

            var payloadOffset = 0
            for (segment in segments) {
                val length = segment.toInt() and 0xFF
                if (packet.size() + length <= MAX_PACKET_BYTES) {
                    packet.write(payload, payloadOffset, length)
                }
                payloadOffset += length
                if (length < 255) {
                    packetNumber++
                    if (packetNumber == 2) return parseOpusTags(packet.toByteArray())
                    if (packetNumber > 2) return OpusTags(emptyMap(), null)
                    packet.reset()
                }
            }
            pages++
        }
        return OpusTags(emptyMap(), null)
    }

    /** Reads the total duration from the last Ogg page granule position. */
    fun readDurationMs(file: File): Long {
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                val tailSize = minOf(length, 262_144L).toInt()
                if (tailSize < 27) return@use 0L
                val buffer = ByteArray(tailSize)
                raf.seek(length - tailSize)
                raf.readFully(buffer)
                for (i in tailSize - 27 downTo 0) {
                    if (buffer[i] != 'O'.code.toByte() ||
                        buffer[i + 1] != 'g'.code.toByte() ||
                        buffer[i + 2] != 'g'.code.toByte() ||
                        buffer[i + 3] != 'S'.code.toByte()
                    ) {
                        continue
                    }
                    var granule = 0L
                    for (byteIndex in 0 until 8) {
                        granule = granule or ((buffer[i + 6 + byteIndex].toLong() and 0xFF) shl (8 * byteIndex))
                    }
                    if (granule > 0L) return@use granule * 1000L / 48_000L
                }
                0L
            }
        }.getOrDefault(0L)
    }

    private fun parseOpusTags(bytes: ByteArray): OpusTags {
        if (bytes.size < 16) return OpusTags(emptyMap(), null)
        if (String(bytes, 0, 8, Charsets.UTF_8) != "OpusTags") return OpusTags(emptyMap(), null)

        var offset = 8
        val vendorLength = readIntLe(bytes, offset) ?: return OpusTags(emptyMap(), null)
        offset += 4
        if (vendorLength < 0 || offset + vendorLength + 4 > bytes.size) return OpusTags(emptyMap(), null)
        offset += vendorLength
        val count = readIntLe(bytes, offset) ?: return OpusTags(emptyMap(), null)
        offset += 4
        if (count < 0) return OpusTags(emptyMap(), null)

        val comments = LinkedHashMap<String, String>()
        var picture: ByteArray? = null
        var pictureType = Int.MAX_VALUE
        val maxComments = minOf(count, 4096)
        for (i in 0 until maxComments) {
            val length = readIntLe(bytes, offset) ?: break
            offset += 4
            if (length < 0 || offset + length > bytes.size) break
            val comment = String(bytes, offset, length, Charsets.UTF_8)
            offset += length
            val separator = comment.indexOf('=')
            if (separator <= 0) continue
            val key = comment.substring(0, separator).uppercase(Locale.ROOT)
            val value = comment.substring(separator + 1)
            if (key == "METADATA_BLOCK_PICTURE") {
                if (picture == null || pictureType != 3) {
                    val decoded = decodePicture(value) ?: continue
                    if (picture == null || decoded.first == 3) {
                        pictureType = decoded.first
                        picture = decoded.second
                    }
                }
            } else if (value.length <= 400_000) {
                comments.putIfAbsent(key, value)
            }
        }
        return OpusTags(comments, picture)
    }

    /** Decodes a FLAC picture block. Returns the picture type and image bytes. */
    private fun decodePicture(base64Value: String): Pair<Int, ByteArray>? {
        val raw = runCatching { Base64.decode(base64Value, Base64.DEFAULT) }.getOrNull() ?: return null
        if (raw.size < 32) return null

        fun be32(at: Int): Int {
            if (at < 0 || at + 4 > raw.size) return -1
            return ((raw[at].toInt() and 0xFF) shl 24) or
                ((raw[at + 1].toInt() and 0xFF) shl 16) or
                ((raw[at + 2].toInt() and 0xFF) shl 8) or
                (raw[at + 3].toInt() and 0xFF)
        }

        var cursor = 0
        val type = be32(cursor).takeIf { it >= 0 } ?: return null
        cursor += 4
        val mimeLength = be32(cursor).takeIf { it >= 0 } ?: return null
        cursor += 4
        if (mimeLength > raw.size - cursor) return null
        cursor += mimeLength
        val descriptionLength = be32(cursor).takeIf { it >= 0 } ?: return null
        cursor += 4
        if (descriptionLength > raw.size - cursor) return null
        cursor += descriptionLength
        if (cursor + 20 > raw.size) return null
        cursor += 16 // width, height, depth, colors
        val dataLength = be32(cursor).takeIf { it > 0 } ?: return null
        cursor += 4
        if (dataLength > raw.size - cursor) return null
        return type to raw.copyOfRange(cursor, cursor + dataLength)
    }

    private fun readIntLe(bytes: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun readFully(input: InputStream, buffer: ByteArray, length: Int): Boolean {
        var offset = 0
        while (offset < length) {
            val read = input.read(buffer, offset, length - offset)
            if (read < 0) return false
            offset += read
        }
        return true
    }
}
