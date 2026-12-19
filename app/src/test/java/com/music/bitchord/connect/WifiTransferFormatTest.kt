package com.music.bitchord.connect

import org.junit.Assert.assertEquals
import org.junit.Test

class WifiTransferFormatTest {

    @Test
    fun `formatTransferBytes formats B KB MB and GB accurately`() {
        assertEquals("0 B", WifiDropServer.formatTransferBytes(-10L))
        assertEquals("0 B", WifiDropServer.formatTransferBytes(0L))
        assertEquals("512 B", WifiDropServer.formatTransferBytes(512L))
        assertEquals("1.5 KB", WifiDropServer.formatTransferBytes(1536L))
        assertEquals("1.0 MB", WifiDropServer.formatTransferBytes(1024L * 1024L))
        assertEquals("42.5 MB", WifiDropServer.formatTransferBytes((42.5 * 1024 * 1024).toLong()))
        assertEquals("1.50 GB", WifiDropServer.formatTransferBytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun `transferProgress computes bounded percentages and batch fractions`() {
        val progress = WifiDropServer.TransferProgress(
            fileId = "f1",
            fileName = "lossless.flac",
            direction = WifiDropServer.TransferDirection.RECEIVE,
            bytesTransferred = 25_000_000L,
            totalBytes = 100_000_000L,
            fileIndex = 2,
            fileCount = 4,
            batchTransferredBytes = 75_000_000L,
            batchTotalBytes = 300_000_000L,
        )
        assertEquals(0.25f, progress.fraction, 0.001f)
        assertEquals(25, progress.percent)
        assertEquals(0.25f, progress.batchFraction, 0.001f)

        val clamped = progress.copy(bytesTransferred = 200_000_000L)
        assertEquals(1.0f, clamped.fraction, 0.001f)
        assertEquals(100, clamped.percent)
    }
}
