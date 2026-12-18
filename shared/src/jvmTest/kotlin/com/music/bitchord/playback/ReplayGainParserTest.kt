package com.music.bitchord.playback

import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplayGainParserTest {

    @Test
    fun parseGainValueHandlesSignedAndUnsignedDecibels() {
        assertEquals(-6.42, ReplayGainParser.parseGainValue("-6.42 dB")!!, 1e-4)
        assertEquals(2.15, ReplayGainParser.parseGainValue("+2.15dB")!!, 1e-4)
        assertEquals(-3.0, ReplayGainParser.parseGainValue("  -3.0  ")!!, 1e-4)
        assertNull(ReplayGainParser.parseGainValue("not-a-number"))
    }

    @Test
    fun readGainDbParsesId3v2TxxxTrackGain() {
        val temp = File.createTempFile("rg-id3", ".mp3")
        try {
            val framePayload = byteArrayOf(3) +
                "REPLAYGAIN_TRACK_GAIN".toByteArray(Charsets.UTF_8) +
                byteArrayOf(0) +
                "-5.75 dB".toByteArray(Charsets.UTF_8)
            val tagSize = 10 + framePayload.size
            val out = ByteArrayOutputStream()
            out.write("ID3".toByteArray(Charsets.US_ASCII))
            out.write(byteArrayOf(3, 0, 0))
            out.write(syncSafe(tagSize))
            out.write("TXXX".toByteArray(Charsets.US_ASCII))
            out.write(bigEndian(framePayload.size))
            out.write(byteArrayOf(0, 0))
            out.write(framePayload)
            out.write(ByteArray(32))
            temp.writeBytes(out.toByteArray())

            val gain = ReplayGainParser.readGainDb(temp.absolutePath)
            assertNotNull(gain)
            assertTrue(abs(gain - (-5.75)) < 1e-3)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun readGainDbParsesFlacVorbisComments() {
        val temp = File.createTempFile("rg-flac", ".flac")
        try {
            val comment = ByteArrayOutputStream()
            val vendor = "vetrowave".toByteArray(Charsets.UTF_8)
            comment.write(littleEndian(vendor.size))
            comment.write(vendor)
            val entry = "REPLAYGAIN_TRACK_GAIN=-7.20 dB".toByteArray(Charsets.UTF_8)
            comment.write(littleEndian(1))
            comment.write(littleEndian(entry.size))
            comment.write(entry)
            val commentBytes = comment.toByteArray()

            val out = ByteArrayOutputStream()
            out.write("fLaC".toByteArray(Charsets.US_ASCII))
            // METADATA_BLOCK_VORBIS_COMMENT (type 4, last = true -> 0x84)
            out.write(0x84)
            out.write((commentBytes.size ushr 16) and 0xFF)
            out.write((commentBytes.size ushr 8) and 0xFF)
            out.write(commentBytes.size and 0xFF)
            out.write(commentBytes)
            temp.writeBytes(out.toByteArray())

            val gain = ReplayGainParser.readGainDb(temp.absolutePath)
            assertNotNull(gain)
            assertTrue(abs(gain - (-7.20)) < 1e-3)
        } finally {
            temp.delete()
        }
    }

    private fun syncSafe(v: Int) = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte(),
    )

    private fun bigEndian(v: Int) = byteArrayOf(
        ((v ushr 24) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )

    private fun littleEndian(v: Int) = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 24) and 0xFF).toByte(),
    )
}
