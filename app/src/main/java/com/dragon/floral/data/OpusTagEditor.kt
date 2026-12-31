package com.dragon.floral.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale

/**
 * Writes Vorbis comments (title, artist, album, lyrics) into an Ogg Opus file.
 *
 * The comment header lives in its own Ogg page(s) right after the OpusHead
 * page, so Floral rebuilds only those pages, renumbers all page sequence
 * numbers and recomputes the Ogg checksums. Audio data is copied unchanged.
 * Existing comments and embedded cover art are kept.
 */
object OpusTagEditor {

    private val crcTable = IntArray(256).also { table ->
        for (i in 0 until 256) {
            var r = i shl 24
            for (bit in 0 until 8) {
                r = if (r and 0x80000000.toInt() != 0) (r shl 1) xor 0x04c11db7 else r shl 1
            }
            table[i] = r
        }
    }

    /**
     * Embeds the given metadata into an Opus file. Pass null to leave a field
     * unchanged. Returns true when the file was updated.
     */
    fun writeTags(
        file: File,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        lyrics: String? = null,
    ): Boolean {
        if (!file.isFile || !file.name.endsWith(".opus", ignoreCase = true)) return false
        return runCatching {
            val bytes = file.readBytes()
            val pages = parsePages(bytes)
            if (pages.size < 2) return false

            val head = pages[0]
            if (head.data.size < 8 || String(head.data, 0, 8, Charsets.UTF_8) != "OpusHead") return false

            // Rebuild the comment packet from the pages that follow OpusHead.
            val tagPacket = ByteArrayOutputStream()
            var tagEndPage = -1
            var packetOpen = true
            loop@ for (index in 1 until pages.size) {
                val page = pages[index]
                var valueOffset = 0
                for (segment in page.lacing) {
                    val length = segment.toInt() and 0xFF
                    tagPacket.write(page.data, valueOffset, length)
                    valueOffset += length
                    if (length < 255) {
                        tagEndPage = index
                        packetOpen = !isPacketComplete(page, index, pages)
                        break@loop
                    }
                }
            }
            if (tagEndPage < 0) return false
            // Tags must not share a page with audio packets; if they do, leave
            // the file alone rather than risk corrupting the audio stream.
            if (packetOpen) return false

            val newPacket = updateCommentPacket(tagPacket.toByteArray(), title, artist, album, lyrics) ?: return false
            val tagPages = buildTagPages(newPacket, head.serial)

            val result = ByteArrayOutputStream(bytes.size + 1024)
            val allPages = ArrayList<OggPage>(pages.size + 2)
            allPages += head
            allPages += tagPages
            for (index in tagEndPage + 1 until pages.size) allPages += pages[index]

            var sequence = 0
            for (page in allPages) {
                result.write(encodePage(page, sequence))
                sequence++
            }
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeBytes(result.toByteArray())
            if (file.exists() && !file.delete()) error("Could not replace audio file")
            if (!temp.renameTo(file)) error("Could not save audio file")
            true
        }.getOrDefault(false)
    }

    private fun isPacketComplete(page: OggPage, index: Int, pages: List<OggPage>): Boolean {
        // The packet ended on this page with a finishing segment (<255). If the
        // page holds more segments after it, they belong to another packet.
        val segments = page.lacing
        var count = 0
        var position = 0
        for (segment in segments) {
            count++
            val length = segment.toInt() and 0xFF
            position += length
            if (length < 255) break
        }
        if (count < segments.size) return false
        return true
    }

    private fun updateCommentPacket(
        packet: ByteArray,
        title: String?,
        artist: String?,
        album: String?,
        lyrics: String?,
    ): ByteArray? {
        if (packet.size < 16) return null
        if (String(packet, 0, 8, Charsets.UTF_8) != "OpusTags") return null
        var offset = 8
        val vendorLength = readIntLe(packet, offset) ?: return null
        offset += 4
        if (vendorLength < 0 || offset + vendorLength + 4 > packet.size) return null
        val vendor = String(packet, offset, vendorLength, Charsets.UTF_8)
        offset += vendorLength
        val count = readIntLe(packet, offset) ?: return null
        offset += 4
        if (count < 0) return null

        val comments = ArrayList<String>()
        for (i in 0 until minOf(count, 4096)) {
            val length = readIntLe(packet, offset) ?: break
            offset += 4
            if (length < 0 || offset + length > packet.size) break
            comments += String(packet, offset, length, Charsets.UTF_8)
            offset += length
        }

        fun replace(key: String, value: String?) {
            if (value == null) return
            comments.removeAll { it.substringBefore('=').uppercase(Locale.ROOT) == key }
            val clean = value.trim()
            if (clean.isNotEmpty()) comments += "$key=$clean"
        }
        replace("TITLE", title)
        replace("ARTIST", artist)
        replace("ALBUM", album)
        replace("LYRICS", lyrics)

        val out = ByteArrayOutputStream()
        out.write("OpusTags".toByteArray(Charsets.UTF_8))
        val vendorBytes = vendor.toByteArray(Charsets.UTF_8)
        out.write(intLe(vendorBytes.size))
        out.write(vendorBytes)
        out.write(intLe(comments.size))
        for (comment in comments) {
            val data = comment.toByteArray(Charsets.UTF_8)
            // Keep large comments such as embedded cover art.
            if (data.size > 16 * 1024 * 1024) continue
            out.write(intLe(data.size))
            out.write(data)
        }
        return out.toByteArray()
    }

    private fun buildTagPages(packet: ByteArray, serial: Int): List<OggPage> {
        val pages = ArrayList<OggPage>()
        var offset = 0
        var first = true
        while (offset < packet.size || first) {
            val lacing = ArrayList<Int>()
            val payload = ByteArrayOutputStream()
            var budget = 255 * 255
            while (offset < packet.size && budget > 0 && lacing.size < 255) {
                val chunk = minOf(255, packet.size - offset, budget)
                lacing += chunk
                payload.write(packet, offset, chunk)
                offset += chunk
                budget -= chunk
                if (chunk < 255) break
            }
            if (lacing.isEmpty() || (offset >= packet.size && lacing.last() == 255)) {
                lacing += 0
            }
            pages += OggPage(
                headerType = if (first) 0 else 1,
                granule = 0L,
                serial = serial,
                sequence = 0,
                lacing = lacing.map { it.toByte() }.toByteArray(),
                data = payload.toByteArray(),
            )
            first = false
            if (offset >= packet.size) break
        }
        return pages
    }

    private data class OggPage(
        val headerType: Int,
        val granule: Long,
        val serial: Int,
        val sequence: Int,
        val lacing: ByteArray,
        val data: ByteArray,
    )

    private fun parsePages(bytes: ByteArray): List<OggPage> {
        val pages = ArrayList<OggPage>()
        var offset = 0
        while (offset + 27 <= bytes.size) {
            if (String(bytes, offset, 4, Charsets.UTF_8) != "OggS") break
            val headerType = bytes[offset + 5].toInt() and 0xFF
            var granule = 0L
            for (i in 0 until 8) {
                granule = granule or ((bytes[offset + 6 + i].toLong() and 0xFF) shl (8 * i))
            }
            val serial = readIntLe(bytes, offset + 14) ?: break
            val sequence = readIntLe(bytes, offset + 18) ?: break
            val segmentCount = bytes[offset + 26].toInt() and 0xFF
            val lacingStart = offset + 27
            if (lacingStart + segmentCount > bytes.size) break
            val lacing = bytes.copyOfRange(lacingStart, lacingStart + segmentCount)
            var dataLength = 0
            for (segment in lacing) dataLength += segment.toInt() and 0xFF
            val dataStart = lacingStart + segmentCount
            if (dataStart + dataLength > bytes.size) break
            val data = bytes.copyOfRange(dataStart, dataStart + dataLength)
            pages += OggPage(headerType, granule, serial, sequence, lacing, data)
            offset = dataStart + dataLength
        }
        return pages
    }

    private fun encodePage(page: OggPage, sequence: Int): ByteArray {
        val header = ByteArray(27 + page.lacing.size)
        header[0] = 'O'.code.toByte()
        header[1] = 'g'.code.toByte()
        header[2] = 'g'.code.toByte()
        header[3] = 'S'.code.toByte()
        header[4] = 0
        header[5] = page.headerType.toByte()
        for (i in 0 until 8) {
            header[6 + i] = ((page.granule shr (8 * i)) and 0xFF).toByte()
        }
        writeIntLe(header, 14, page.serial)
        writeIntLe(header, 18, sequence)
        header[26] = page.lacing.size.toByte()
        page.lacing.forEachIndexed { index, value -> header[27 + index] = value }

        val pageBytes = ByteArray(header.size + page.data.size)
        header.copyInto(pageBytes, 0)
        page.data.copyInto(pageBytes, header.size)
        // Checksum field is bytes 22..25; compute over the page with zeros there.
        for (i in 22..25) pageBytes[i] = 0
        var crc = 0
        for (byte in pageBytes) {
            crc = (crc shl 8) xor crcTable[((crc ushr 24) xor (byte.toInt() and 0xFF)) and 0xFF]
        }
        writeIntLe(pageBytes, 22, crc)
        return pageBytes
    }

    private fun readIntLe(bytes: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun writeIntLe(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value shr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value shr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun intLe(value: Int): ByteArray {
        val out = ByteArray(4)
        writeIntLe(out, 0, value)
        return out
    }
}
