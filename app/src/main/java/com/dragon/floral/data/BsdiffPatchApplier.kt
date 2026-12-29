package com.dragon.floral.data

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Arrays

object BsdiffPatchApplier {

    /**
     * Applies a BSDIFF40 patch to [oldFile] and writes the result to [newFile].
     *
     * Classic bsdiff stores int64 values in sign-magnitude form: the highest
     * bit of the last byte is the sign, the lower 63 bits are the magnitude.
     *
     * The patch is streamed from disk so large APKs do not exhaust the heap.
     */
    fun apply(oldFile: File, patchFile: File, newFile: File) {
        RandomAccessFile(patchFile, "r").use { patch ->
            val header = ByteArray(32)
            patch.readFully(header)
            val magic = String(header, 0, 8, Charsets.US_ASCII)
            require(magic == "BSDIFF40") { "bad magic: $magic" }

            val controlLen = readOffset(header, 8).toInt()
            val diffLen = readOffset(header, 16).toInt()
            val newSize = readOffset(header, 24).toInt()
            require(controlLen >= 0 && diffLen >= 0 && newSize >= 0) { "bad header" }

            val controlStart = 32L
            val diffStart = controlStart + controlLen
            val extraStart = diffStart + diffLen
            val extraLen = patchFile.length() - extraStart
            require(extraLen >= 0) { "patch too small" }

            val control = decompress(slice(patchFile, controlStart, controlLen.toLong()))
                .use { it.readBytes() }
            val diffIn = BufferedInputStream(
                decompress(slice(patchFile, diffStart, diffLen.toLong())),
            )
            val extraIn = BufferedInputStream(
                decompress(slice(patchFile, extraStart, extraLen)),
            )

            RandomAccessFile(oldFile, "r").use { old ->
                BufferedOutputStream(FileOutputStream(newFile)).use { out ->
                    val diffBuf = ByteArray(64 * 1024)
                    val oldBuf = ByteArray(64 * 1024)
                    val oldSize = old.length()
                    var oldPos = 0L
                    var newPos = 0L
                    var ctrlPos = 0

                    val numControls = control.size / 24
                    for (ctrlIndex in 0 until numControls) {
                        val add = readOffset(control, ctrlPos).toInt()
                        val copy = readOffset(control, ctrlPos + 8).toInt()
                        val seek = readOffset(control, ctrlPos + 16)
                        ctrlPos += 24

                        if (add < 0 || copy < 0) throw IllegalStateException("bad control block")
                        if (newPos + add + copy > newSize) {
                            throw IllegalStateException("block out of range")
                        }

                        // Add the diff bytes to the old file bytes.
                        var remainingAdd = add
                        while (remainingAdd > 0) {
                            val chunk = minOf(remainingAdd, diffBuf.size)
                            readFully(diffIn, diffBuf, chunk)
                            if (oldPos in 0 until oldSize) {
                                old.seek(oldPos)
                                val avail = minOf(chunk.toLong(), oldSize - oldPos).toInt()
                                old.readFully(oldBuf, 0, avail)
                                for (i in 0 until avail) {
                                    diffBuf[i] = ((diffBuf[i].toInt() + oldBuf[i].toInt()) and 0xFF).toByte()
                                }
                                Arrays.fill(diffBuf, avail, chunk, 0)
                            } else {
                                Arrays.fill(diffBuf, 0, chunk, 0)
                            }
                            out.write(diffBuf, 0, chunk)
                            oldPos += chunk
                            remainingAdd -= chunk
                        }
                        newPos += add

                        // Copy the extra bytes.
                        var remainingCopy = copy
                        while (remainingCopy > 0) {
                            val chunk = minOf(remainingCopy, oldBuf.size)
                            readFully(extraIn, oldBuf, chunk)
                            out.write(oldBuf, 0, chunk)
                            remainingCopy -= chunk
                        }
                        newPos += copy

                        oldPos += seek
                        if (oldPos < 0) oldPos = 0
                        if (newPos >= newSize) break
                    }
                }
            }
        }
    }

    /** Opens a stream over a byte range of [file]. */
    private fun slice(file: File, offset: Long, length: Long): InputStream {
        val fis = FileInputStream(file)
        fis.channel.position(offset)
        return BoundedInputStream(BufferedInputStream(fis), length)
    }

    private fun readFully(input: InputStream, buffer: ByteArray, length: Int) {
        var read = 0
        while (read < length) {
            val n = input.read(buffer, read, length - read)
            if (n < 0) throw IllegalStateException("unexpected end of patch")
            read += n
        }
    }

    /** Opens the bzip2 stream in [input]. */
    private fun decompress(input: InputStream): InputStream {
        return BZip2CompressorInputStream(input)
    }

    /** Limits reads to [remaining] bytes so one bzip2 stream cannot consume the next. */
    private class BoundedInputStream(
        private val inner: InputStream,
        private var remaining: Long,
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = inner.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val n = inner.read(b, off, minOf(len.toLong(), remaining).toInt())
            if (n > 0) remaining -= n
            return n
        }

        override fun close() = inner.close()
    }

    /** Reads a bsdiff sign-magnitude int64 from [offset]. */
    private fun readOffset(buffer: ByteArray, offset: Int): Long {
        var value = (buffer[offset + 7].toInt() and 0x7F).toLong()
        for (i in 6 downTo 0) {
            value = (value shl 8) or (buffer[offset + i].toLong() and 0xFF)
        }
        return if ((buffer[offset + 7].toInt() and 0x80) != 0) -value else value
    }
}
