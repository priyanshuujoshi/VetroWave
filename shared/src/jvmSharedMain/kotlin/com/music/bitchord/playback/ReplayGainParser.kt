package com.music.bitchord.playback

import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.util.Locale
import kotlin.math.pow

/**
 * Lightweight parser for embedded ReplayGain tags (`REPLAYGAIN_TRACK_GAIN` and
 * `REPLAYGAIN_ALBUM_GAIN`) across ID3v2 (MP3), FLAC/Ogg Vorbis Comments, and MP4/M4A atoms.
 *
 * Reads only metadata header blocks from disk (never buffering whole files) so local tracks
 * without YouTube loudness metadata participate seamlessly in VetroWave's loudness normalization.
 */
object ReplayGainParser {

    /**
     * Parses ReplayGain track gain (falling back to album gain) in dB from a local file path,
     * clamped to a safe `-18.0..+12.0` dB range, or `null` if no ReplayGain tag is present.
     */
    fun readGainDb(filePath: String): Double? {
        if (filePath.isBlank()) return null
        return runCatching {
            RandomAccessFile(filePath, "r").use { raf ->
                if (raf.length() < 16L) return null
                val header = ByteArray(12)
                raf.readFully(header)
                val headStr = String(header, Charsets.US_ASCII)
                val rawDb = when {
                    headStr.startsWith("ID3") -> parseId3v2(raf, header)
                    headStr.startsWith("fLaC") -> parseFlac(raf)
                    headStr.startsWith("OggS") -> parseOgg(raf)
                    headStr.length >= 8 && headStr.substring(4, 8) == "ftyp" -> parseMp4(raf)
                    else -> null
                }
                rawDb?.coerceIn(-18.0, 12.0)
            }
        }.getOrNull()
    }

    /** Converts a parsed ReplayGain dB adjustment to LUFS-equivalent target offset for `LoudnessProcessor`. */
    fun toLinearGain(gainDb: Double): Float = 10.0.pow(gainDb / 20.0).toFloat()

    /** Visible helper for unit tests and in-memory buffer inspection. */
    internal fun parseGainValue(text: String): Double? {
        val cleaned = text.trim()
            .removePrefix("+")
            .replace("db", "", ignoreCase = true)
            .trim()
        return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun parseId3v2(raf: RandomAccessFile, header: ByteArray): Double? {
        val major = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagSize = syncSafeInt(header, 6)
        if (tagSize <= 0 || tagSize > 4 * 1024 * 1024) return null

        val data = ByteArray(tagSize)
        raf.seek(10L)
        val n = raf.read(data)
        if (n <= 0) return null

        var offset = 0
        if ((flags and 0x40) != 0 && n >= 4) {
            val extSize = if (major >= 4) syncSafeInt(data, 0) else bigEndianInt(data, 0)
            offset += extSize.coerceIn(0, n)
        }

        var albumFallback: Double? = null
        while (offset + 10 <= n) {
            val frameId = String(data, offset, 4, Charsets.US_ASCII)
            if (frameId.all { it == '\u0000' }) break
            val frameSize = if (major >= 4) syncSafeInt(data, offset + 4) else bigEndianInt(data, offset + 4)
            if (frameSize <= 0 || offset + 10 + frameSize > n) break
            if (frameId == "TXXX") {
                val parsed = decodeTxxx(data, offset + 10, frameSize)
                if (parsed != null) {
                    val key = parsed.first.uppercase(Locale.ROOT)
                    if (key == "REPLAYGAIN_TRACK_GAIN") {
                        parseGainValue(parsed.second)?.let { return it }
                    } else if (key == "REPLAYGAIN_ALBUM_GAIN" && albumFallback == null) {
                        albumFallback = parseGainValue(parsed.second)
                    }
                }
            }
            offset += 10 + frameSize
        }
        return albumFallback
    }

    private fun decodeTxxx(buf: ByteArray, start: Int, len: Int): Pair<String, String>? {
        if (len < 2) return null
        val encoding = buf[start].toInt() and 0xFF
        val payloadStart = start + 1
        val payloadEnd = start + len
        return when (encoding) {
            0, 3 -> {
                val cs = if (encoding == 3) Charsets.UTF_8 else Charsets.ISO_8859_1
                var sep = payloadStart
                while (sep < payloadEnd && buf[sep] != 0.toByte()) sep++
                val desc = String(buf, payloadStart, sep - payloadStart, cs)
                val valStart = if (sep < payloadEnd) sep + 1 else sep
                val value = String(buf, valStart, payloadEnd - valStart, cs).trimEnd('\u0000')
                desc to value
            }
            1, 2 -> {
                val cs = if (encoding == 2) Charset.forName("UTF-16BE") else Charset.forName("UTF-16")
                var sep = payloadStart
                while (sep + 1 < payloadEnd && !(buf[sep] == 0.toByte() && buf[sep + 1] == 0.toByte())) {
                    sep += 2
                }
                val desc = String(buf, payloadStart, sep - payloadStart, cs)
                val valStart = if (sep + 1 < payloadEnd) sep + 2 else sep
                val value = String(buf, valStart, payloadEnd - valStart, cs).trimEnd('\u0000')
                desc to value
            }
            else -> null
        }
    }

    private fun parseFlac(raf: RandomAccessFile): Double? {
        raf.seek(4L)
        var last = false
        while (!last && raf.filePointer + 4 <= raf.length()) {
            val head = ByteArray(4)
            raf.readFully(head)
            val b0 = head[0].toInt() and 0xFF
            last = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val length = ((head[1].toInt() and 0xFF) shl 16) or
                ((head[2].toInt() and 0xFF) shl 8) or
                (head[3].toInt() and 0xFF)
            if (length < 0 || length > 4 * 1024 * 1024) break
            if (blockType == 4) {
                val block = ByteArray(length)
                raf.readFully(block)
                return parseVorbisCommentBlock(block)
            } else {
                raf.seek(raf.filePointer + length)
            }
        }
        return null
    }

    private fun parseOgg(raf: RandomAccessFile): Double? {
        val scanLen = minOf(raf.length(), 128L * 1024L).toInt()
        val bytes = ByteArray(scanLen)
        raf.seek(0L)
        raf.readFully(bytes)
        return scanRawGainStrings(bytes)
    }

    private fun parseMp4(raf: RandomAccessFile): Double? {
        val scanLen = minOf(raf.length(), 512L * 1024L).toInt()
        val bytes = ByteArray(scanLen)
        raf.seek(0L)
        raf.readFully(bytes)
        return scanRawGainStrings(bytes)
    }

    private fun parseVorbisCommentBlock(block: ByteArray): Double? {
        if (block.size < 8) return null
        var off = 0
        val vendorLen = littleEndianInt(block, off)
        off += 4
        if (vendorLen < 0 || off + vendorLen + 4 > block.size) return null
        off += vendorLen
        val count = littleEndianInt(block, off)
        off += 4
        var albumFallback: Double? = null
        for (i in 0 until count.coerceIn(0, 512)) {
            if (off + 4 > block.size) break
            val itemLen = littleEndianInt(block, off)
            off += 4
            if (itemLen < 0 || off + itemLen > block.size) break
            val entry = String(block, off, itemLen, Charsets.UTF_8)
            off += itemLen
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).uppercase(Locale.ROOT)
                val valStr = entry.substring(eq + 1)
                if (key == "REPLAYGAIN_TRACK_GAIN") {
                    parseGainValue(valStr)?.let { return it }
                } else if (key == "REPLAYGAIN_ALBUM_GAIN" && albumFallback == null) {
                    albumFallback = parseGainValue(valStr)
                }
            }
        }
        return albumFallback
    }

    private fun scanRawGainStrings(bytes: ByteArray): Double? {
        val text = String(bytes, Charsets.ISO_8859_1)
        val regex = Regex("""REPLAYGAIN_(?:TRACK|ALBUM)_GAIN[^\d+\-]{0,32}([+\-]?\d+(?:\.\d+)?)\s*dB""", RegexOption.IGNORE_CASE)
        val matches = regex.findAll(text).toList()
        val track = matches.firstOrNull { it.value.contains("TRACK", ignoreCase = true) }
        val chosen = track ?: matches.firstOrNull() ?: return null
        return chosen.groupValues.getOrNull(1)?.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun syncSafeInt(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0x7F) shl 21) or
            ((b[o + 1].toInt() and 0x7F) shl 14) or
            ((b[o + 2].toInt() and 0x7F) shl 7) or
            (b[o + 3].toInt() and 0x7F)

    private fun bigEndianInt(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)

    private fun littleEndianInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)
}
