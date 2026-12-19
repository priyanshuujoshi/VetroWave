package com.music.bitchord.playback.karaoke

import android.content.Context
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Bounded persistent chunk cache for separated Karaoke stems keyed by `trackId + modelTier`.
 * Repeat listens load finalized pages directly from disk with 0 seconds of ONNX inference.
 */
object KaraokeStemCache {
    private const val TAG = "VetroKaraoke"
    private const val DIR_NAME = "karaoke_stems"
    private const val MAGIC = 0x56575331 // "VWS1"
    private const val FORMAT_VERSION = 1
    private const val MAX_CACHE_BYTES = 256L * 1024L * 1024L

    @Volatile private var rootDir: File? = null

    data class CachedMetadata(
        val startOffsetSeconds: Double,
        val eofChunkIndex: Int,
        val totalModelSamples: Long,
    )

    fun install(context: Context) {
        if (rootDir == null) {
            rootDir = File(context.applicationContext.cacheDir, DIR_NAME).apply { mkdirs() }
        }
    }

    private fun trackDir(trackId: String, tierKey: String, create: Boolean): File? {
        val root = rootDir ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$trackId|$tierKey".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
        val dir = File(root, digest)
        if (create && !dir.exists()) dir.mkdirs()
        return dir
    }

    fun hydrate(trackId: String, tierKey: String, stems: InstantTrackStems): Int {
        val dir = trackDir(trackId, tierKey, create = false) ?: return 0
        if (!dir.isDirectory) return 0

        val metaFile = File(dir, "meta.vws")
        if (metaFile.exists()) {
            readMetadata(metaFile)?.let { meta ->
                stems.startOffsetSeconds = meta.startOffsetSeconds
                if (meta.eofChunkIndex >= 0 && meta.totalModelSamples > 0L) {
                    stems.markEof(meta.eofChunkIndex, meta.totalModelSamples)
                }
            }
        }

        val pageFiles = dir.listFiles { f -> f.name.startsWith("p_") && f.name.endsWith(".vws") }
            ?: return 0
        var loadedPages = 0
        for (file in pageFiles) {
            val idxStr = file.name.removePrefix("p_").removeSuffix(".vws")
            val pageIdx = idxStr.toIntOrNull() ?: continue
            val page = readPage(file) ?: continue
            // A settled interior/overlap page covers chunk pageIdx / 3 cleanly.
            val chunkIdx = pageIdx / 3
            stems.putCachedPage(pageIdx, page, chunkIdx)
            loadedPages++
            file.setLastModified(System.currentTimeMillis())
        }
        if (loadedPages > 0) {
            Log.i(TAG, "Cache hit for $trackId [$tierKey]: hydrated $loadedPages pages (0s startup)")
        }
        return loadedPages
    }

    fun saveMetadata(trackId: String, tierKey: String, meta: CachedMetadata) {
        val dir = trackDir(trackId, tierKey, create = true) ?: return
        val tmp = File(dir, "meta.tmp")
        val dst = File(dir, "meta.vws")
        runCatching {
            DataOutputStream(BufferedOutputStream(tmp.outputStream(), 4096)).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(FORMAT_VERSION)
                out.writeDouble(meta.startOffsetSeconds)
                out.writeInt(meta.eofChunkIndex)
                out.writeLong(meta.totalModelSamples)
            }
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
        }.onFailure { tmp.delete() }
    }

    fun savePage(trackId: String, tierKey: String, pageIdx: Int, page: InstantTrackStems.StemPage) {
        val dir = trackDir(trackId, tierKey, create = true) ?: return
        val tmp = File(dir, "p_${pageIdx}.tmp")
        val dst = File(dir, "p_${pageIdx}.vws")
        runCatching {
            DataOutputStream(BufferedOutputStream(tmp.outputStream(), 64 * 1024)).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(FORMAT_VERSION)
                out.writeInt(page.length)
                out.writeInt(page.contributors)
                writeShorts(out, page.vocL, page.length)
                writeShorts(out, page.vocR, page.length)
                writeShorts(out, page.instL, page.length)
                writeShorts(out, page.instR, page.length)
            }
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
            trimIfNeeded()
        }.onFailure { tmp.delete() }
    }

    private fun readMetadata(file: File): CachedMetadata? = runCatching {
        DataInputStream(BufferedInputStream(file.inputStream(), 4096)).use { input ->
            if (input.readInt() != MAGIC || input.readInt() != FORMAT_VERSION) return null
            val startSec = input.readDouble()
            val eofChunk = input.readInt()
            val totalSamples = input.readLong()
            CachedMetadata(startSec, eofChunk, totalSamples)
        }
    }.getOrNull()

    private fun readPage(file: File): InstantTrackStems.StemPage? = runCatching {
        DataInputStream(BufferedInputStream(file.inputStream(), 64 * 1024)).use { input ->
            if (input.readInt() != MAGIC || input.readInt() != FORMAT_VERSION) return null
            val len = input.readInt()
            if (len <= 0 || len > InstantTrackStems.PAGE_SAMPLES) return null
            val contributors = input.readInt()
            val vocL = readShorts(input, len)
            val vocR = readShorts(input, len)
            val instL = readShorts(input, len)
            val instR = readShorts(input, len)
            InstantTrackStems.StemPage(vocL, vocR, instL, instR, len, contributors)
        }
    }.getOrNull()

    private fun writeShorts(out: DataOutputStream, arr: ShortArray, len: Int) {
        val bytes = ByteArray(len * 2)
        for (i in 0 until len) {
            val v = arr[i].toInt()
            bytes[i * 2] = (v and 0xFF).toByte()
            bytes[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        out.write(bytes)
    }

    private fun readShorts(input: DataInputStream, len: Int): ShortArray {
        val bytes = ByteArray(len * 2)
        input.readFully(bytes)
        val arr = ShortArray(len)
        for (i in 0 until len) {
            val lo = bytes[i * 2].toInt() and 0xFF
            val hi = bytes[i * 2 + 1].toInt()
            arr[i] = ((hi shl 8) or lo).toShort()
        }
        return arr
    }

    @Synchronized
    private fun trimIfNeeded() {
        val root = rootDir ?: return
        val dirs = root.listFiles { f -> f.isDirectory } ?: return
        var total = 0L
        val entries = dirs.map { dir ->
            val size = dir.listFiles()?.sumOf { it.length() } ?: 0L
            total += size
            Triple(dir, size, dir.lastModified())
        }.sortedBy { it.third }
        var idx = 0
        while (total > MAX_CACHE_BYTES && idx < entries.size - 1) {
            val (dir, size, _) = entries[idx++]
            dir.deleteRecursively()
            total -= size
        }
    }
}
