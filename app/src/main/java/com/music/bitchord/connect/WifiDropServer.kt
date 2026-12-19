package com.music.bitchord.connect

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import com.music.bitchord.download.DownloadStore
import java.io.File
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.URL
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Offline 2-way LAN Wi-Fi transfer server and peer discovery client.
 *
 * Works without internet on the same Wi-Fi or hotspot:
 * - Nearby VetroWave apps discover each other over NSD (`_vetrowave-drop._tcp.`) + UDP LAN beacon.
 * - Any browser without the app scans the QR code or visits the URL to download shared tracks
 *   from this device or drop tracks into `Music/VetroWave`.
 */
object WifiDropServer {
    private const val TAG = "VetroWaveWifiDrop"
    private const val NSD_TYPE = "_vetrowave-drop._tcp."
    private const val DISCOVERY_UDP_PORT = 8786
    private const val UDP_PROBE_MAGIC = "VETROWAVE_DROP_DISCOVER_V1"
    private const val UDP_REPLY_PREFIX = "VETROWAVE_DROP_PEER_V1:"
    private val ALLOWED_EXTENSIONS = setOf("mp3", "flac", "m4a", "mp4", "ogg", "opus", "wav", "aac", "dsf", "dff")
    private val PORT_RANGE = 8787..8799

    data class TransferEntry(
        val fileName: String,
        val sizeBytes: Long,
        val timestampMs: Long,
        val uriString: String? = null,
    )

    data class SharedFile(
        val id: String,
        val name: String,
        val sizeBytes: Long,
        val uri: Uri? = null,
    )

    enum class TransferDirection { RECEIVE, SEND }

    data class TransferProgress(
        val fileId: String,
        val fileName: String,
        val direction: TransferDirection,
        val bytesTransferred: Long,
        val totalBytes: Long,
        val fileIndex: Int = 1,
        val fileCount: Int = 1,
        val batchTransferredBytes: Long = bytesTransferred,
        val batchTotalBytes: Long = totalBytes,
        val bytesPerSec: Long = 0L,
    ) {
        val fraction: Float
            get() = if (totalBytes > 0L) (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

        val percent: Int
            get() = (fraction * 100f).toInt().coerceIn(0, 100)

        val batchFraction: Float
            get() = if (batchTotalBytes > 0L) (batchTransferredBytes.toFloat() / batchTotalBytes.toFloat()).coerceIn(0f, 1f) else fraction
    }

    data class NearbySender(
        val deviceId: String,
        val deviceName: String,
        val baseUrl: String,
        val files: List<SharedFile>,
    )

    fun formatTransferBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            else -> "$safe B"
        }
    }

    private val localDeviceId = UUID.randomUUID().toString().take(12)
    private val idCounter = AtomicInteger(0)

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _url = MutableStateFlow<String?>(null)
    val url: StateFlow<String?> = _url.asStateFlow()

    private val _receivedCount = MutableStateFlow(0)
    val receivedCount: StateFlow<Int> = _receivedCount.asStateFlow()

    private val _recentDrops = MutableStateFlow<List<TransferEntry>>(emptyList())
    val recentDrops: StateFlow<List<TransferEntry>> = _recentDrops.asStateFlow()

    private val _stagedFiles = MutableStateFlow<List<SharedFile>>(emptyList())
    val stagedFiles: StateFlow<List<SharedFile>> = _stagedFiles.asStateFlow()

    private val _nearbySenders = MutableStateFlow<List<NearbySender>>(emptyList())
    val nearbySenders: StateFlow<List<NearbySender>> = _nearbySenders.asStateFlow()

    private val _discovering = MutableStateFlow(false)
    val discovering: StateFlow<Boolean> = _discovering.asStateFlow()

    private val _transferringId = MutableStateFlow<String?>(null)
    val transferringId: StateFlow<String?> = _transferringId.asStateFlow()

    private val _transferProgress = MutableStateFlow<TransferProgress?>(null)
    val transferProgress: StateFlow<TransferProgress?> = _transferProgress.asStateFlow()

    private val scopeExceptionHandler = CoroutineExceptionHandler { _, err ->
        Log.w(TAG, "Background Wi-Fi transfer error", err)
        _transferringId.value = null
        _transferProgress.value = null
        _discovering.value = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)
    private var server: EmbeddedServer<*, *>? = null
    private var activePort: Int = 0
    private var udpResponderJob: Job? = null
    private var discoveryJob: Job? = null
    private var transferJob: Job? = null
    private var nsdManager: NsdManager? = null
    private var regListener: NsdManager.RegistrationListener? = null
    private var discListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun start(context: Context) {
        if (_running.value) return
        val app = context.applicationContext
        acquireMulticastLock(app)
        scope.launch {
            val ip = localIpv4Address()
            for (port in PORT_RANGE) {
                val started = runCatching {
                    embeddedServer(CIO, port = port, host = "0.0.0.0") {
                        routing {
                            get("/") {
                                call.respondText(DROP_HTML, ContentType.Text.Html)
                            }
                            get("/api/info") {
                                call.respondText(buildInfoJson(), ContentType.Application.Json)
                            }
                            get("/api/file/{id}") {
                                handleDownloadStaged(app, call)
                            }
                            post("/upload") {
                                handleUpload(app, call)
                            }
                        }
                    }.start(wait = false)
                }.getOrNull()
                if (started != null) {
                    server = started
                    activePort = port
                    val baseUrl = "http://${ip ?: "127.0.0.1"}:$port"
                    _url.value = baseUrl
                    _running.value = true
                    registerNsd(app, port)
                    startUdpResponder(baseUrl)
                    Log.i(TAG, "Offline Wi-Fi transfer listening on $baseUrl")
                    return@launch
                }
            }
        }
    }

    fun cancelTransfer() {
        transferJob?.cancel()
        transferJob = null
        _transferringId.value = null
        _transferProgress.value = null
    }

    fun stop() {
        val current = server
        server = null
        activePort = 0
        _running.value = false
        _url.value = null
        transferJob?.cancel()
        transferJob = null
        _transferringId.value = null
        _transferProgress.value = null
        discoveryJob?.cancel()
        discoveryJob = null
        _discovering.value = false
        udpResponderJob?.cancel()
        udpResponderJob = null
        unregisterNsd()
        stopNsdDiscovery()
        releaseMulticastLock()
        scope.launch { runCatching { current?.stop(250, 500) } }
    }

    fun stageOutgoingUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val app = context.applicationContext
        scope.launch {
            val existingUris = _stagedFiles.value.mapNotNull { it.uri }.toSet()
            val added = uris.filter { it !in existingUris }.mapNotNull { uri ->
                queryFileMetadata(app, uri)
            }
            if (added.isNotEmpty()) {
                _stagedFiles.value = _stagedFiles.value + added
                if (!_running.value) start(app)
            }
        }
    }

    fun removeStagedFile(id: String) {
        _stagedFiles.value = _stagedFiles.value.filterNot { it.id == id }
    }

    fun clearStagedFiles() {
        _stagedFiles.value = emptyList()
    }

    fun refreshReceivedFiles(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val found = linkedMapOf<String, TransferEntry>()
            val existingSession = _recentDrops.value
            existingSession.forEach { entry ->
                found[entry.fileName.lowercase(Locale.ROOT)] = entry
            }

            runCatching {
                val projection = buildList {
                    add(MediaStore.MediaColumns._ID)
                    add(MediaStore.MediaColumns.DISPLAY_NAME)
                    add(MediaStore.MediaColumns.SIZE)
                    add(MediaStore.MediaColumns.DATE_MODIFIED)
                    add(MediaStore.MediaColumns.DATE_ADDED)
                }.toTypedArray()
                val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
                } else {
                    @Suppress("DEPRECATION")
                    "${MediaStore.MediaColumns.DATA} LIKE ?"
                }
                val selectionArgs = arrayOf("%Music/${DownloadStore.FOLDER}%")
                app.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC, ${MediaStore.MediaColumns.DATE_ADDED} DESC",
                )?.use { c ->
                    val idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val modIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    val addIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    while (c.moveToNext()) {
                        val id = c.getLong(idIdx)
                        val name = c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: continue
                        val size = c.getLong(sizeIdx).coerceAtLeast(0L)
                        val modSec = c.getLong(modIdx).coerceAtLeast(c.getLong(addIdx)).coerceAtLeast(0L)
                        val itemUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.buildUpon()
                            .appendPath(id.toString())
                            .build()
                        val key = name.lowercase(Locale.ROOT)
                        val prev = found[key]
                        val tsMs = maxOf(prev?.timestampMs ?: 0L, modSec * 1000L)
                        found[key] = TransferEntry(
                            fileName = name,
                            sizeBytes = if (size > 0L) size else (prev?.sizeBytes ?: 0L),
                            timestampMs = tsMs,
                            uriString = itemUri.toString(),
                        )
                    }
                }
            }

            runCatching {
                DownloadStore.publicMusicVetroWaveDir().listFiles()
                    ?.asSequence()
                    ?.filter { it.isFile && !it.name.endsWith(".part") && it.length() > 0L }
                    ?.forEach { file ->
                        val key = file.name.lowercase(Locale.ROOT)
                        val prev = found[key]
                        if (prev == null) {
                            found[key] = TransferEntry(
                                fileName = file.name,
                                sizeBytes = file.length(),
                                timestampMs = file.lastModified(),
                                uriString = Uri.fromFile(file).toString(),
                            )
                        }
                    }
            }

            val ordered = found.values
                .sortedWith(
                    compareByDescending<TransferEntry> { it.timestampMs }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.fileName },
                )
            _recentDrops.value = ordered
            if (_receivedCount.value < ordered.size) {
                _receivedCount.value = ordered.size
            }
        }
    }

    fun searchNearby(context: Context) {
        val app = context.applicationContext
        acquireMulticastLock(app)
        discoveryJob?.cancel()
        stopNsdDiscovery()
        _discovering.value = true
        _nearbySenders.value = emptyList()
        startNsdDiscovery(app)
        discoveryJob = scope.launch {
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = 600
                    val probe = UDP_PROBE_MAGIC.toByteArray(Charsets.UTF_8)
                    val targets = broadcastAddresses()
                    repeat(3) {
                        for (addr in targets) {
                            runCatching {
                                socket.send(DatagramPacket(probe, probe.size, addr, DISCOVERY_UDP_PORT))
                            }
                        }
                        val deadline = System.currentTimeMillis() + 750L
                        val buf = ByteArray(1024)
                        while (System.currentTimeMillis() < deadline && isActive) {
                            val packet = DatagramPacket(buf, buf.size)
                            val ok = runCatching { socket.receive(packet) }.isSuccess
                            if (!ok) break
                            val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
                            if (msg.startsWith(UDP_REPLY_PREFIX)) {
                                val peerUrl = msg.removePrefix(UDP_REPLY_PREFIX).trim()
                                fetchAndRegisterSender(peerUrl)
                            }
                        }
                        delay(250)
                    }
                }
            }
            delay(1500)
            _discovering.value = false
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _discovering.value = false
        stopNsdDiscovery()
    }

    fun pullFile(
        context: Context,
        sender: NearbySender,
        file: SharedFile,
        onComplete: (Boolean, String) -> Unit,
    ) {
        val app = context.applicationContext
        transferJob?.cancel()
        transferJob = scope.launch {
            _transferringId.value = file.id
            val (ok, msg) = try {
                saveRemoteFile(
                    app = app,
                    fileId = file.id,
                    fileUrl = "${sender.baseUrl}/api/file/${file.id}",
                    fileName = file.name,
                    knownTotalBytes = file.sizeBytes,
                    fileIndex = 1,
                    fileCount = 1,
                    batchBaseBytes = 0L,
                    batchTotalBytes = file.sizeBytes.coerceAtLeast(0L),
                )
            } finally {
                _transferringId.value = null
                _transferProgress.value = null
            }
            withContext(Dispatchers.Main) { onComplete(ok, msg) }
        }
    }

    fun pullAllFromSender(
        context: Context,
        sender: NearbySender,
        onComplete: (Int, Int) -> Unit,
    ) {
        val app = context.applicationContext
        val totalBatchBytes = sender.files.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        transferJob?.cancel()
        transferJob = scope.launch {
            var saved = 0
            var completedBatchBytes = 0L
            try {
                sender.files.forEachIndexed { idx, file ->
                    currentCoroutineContext().ensureActive()
                    _transferringId.value = file.id
                    val (ok, msg, transferred) = saveRemoteFileDetailed(
                        app = app,
                        fileId = file.id,
                        fileUrl = "${sender.baseUrl}/api/file/${file.id}",
                        fileName = file.name,
                        knownTotalBytes = file.sizeBytes,
                        fileIndex = idx + 1,
                        fileCount = sender.files.size,
                        batchBaseBytes = completedBatchBytes,
                        batchTotalBytes = totalBatchBytes,
                    )
                    if (ok) saved++ else Log.w(TAG, "Batch pull skipped ${file.name}: $msg")
                    completedBatchBytes += maxOf(file.sizeBytes.coerceAtLeast(0L), transferred)
                }
            } finally {
                _transferringId.value = null
                _transferProgress.value = null
            }
            withContext(Dispatchers.Main) { onComplete(saved, sender.files.size) }
        }
    }

    private suspend fun saveRemoteFile(
        app: Context,
        fileId: String,
        fileUrl: String,
        fileName: String,
        knownTotalBytes: Long,
        fileIndex: Int,
        fileCount: Int,
        batchBaseBytes: Long,
        batchTotalBytes: Long,
    ): Pair<Boolean, String> {
        val (ok, msg, _) = saveRemoteFileDetailed(
            app = app,
            fileId = fileId,
            fileUrl = fileUrl,
            fileName = fileName,
            knownTotalBytes = knownTotalBytes,
            fileIndex = fileIndex,
            fileCount = fileCount,
            batchBaseBytes = batchBaseBytes,
            batchTotalBytes = batchTotalBytes,
        )
        return ok to msg
    }

    private suspend fun saveRemoteFileDetailed(
        app: Context,
        fileId: String,
        fileUrl: String,
        fileName: String,
        knownTotalBytes: Long,
        fileIndex: Int,
        fileCount: Int,
        batchBaseBytes: Long,
        batchTotalBytes: Long,
    ): Triple<Boolean, String, Long> {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = mimeFor(ext, "application/octet-stream")
        val pending = runCatching {
            DownloadStore.reserveAndBegin(app, fileName, mime, exportPublic = true)
        }.getOrElse {
            return Triple(false, it.message ?: "Storage error", 0L)
        }
        var conn: HttpURLConnection? = null
        return runCatching {
            val connection = (URL(fileUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 30000
            }
            conn = connection
            val code = connection.responseCode
            check(code in 200..299) { "HTTP $code from peer" }
            val expectedTotal = connection.contentLengthLong.takeIf { it > 0L } ?: knownTotalBytes.coerceAtLeast(0L)
            val resolvedBatchTotal = if (batchTotalBytes > 0L) batchTotalBytes else expectedTotal
            var copied = 0L
            connection.inputStream.use { input ->
                pending.openStream().use { out ->
                    copied = copyStreamWithProgress(
                        input = input,
                        output = out,
                        fileId = fileId,
                        fileName = fileName,
                        direction = TransferDirection.RECEIVE,
                        totalBytes = expectedTotal,
                        fileIndex = fileIndex,
                        fileCount = fileCount,
                        batchBaseBytes = batchBaseBytes,
                        batchTotalBytes = resolvedBatchTotal,
                    )
                }
            }
            val committedUri = pending.commit()
            _receivedCount.value += 1
            val size = copied.takeIf { it > 0L } ?: expectedTotal.coerceAtLeast(1L)
            val entry = TransferEntry(
                fileName = pending.name,
                sizeBytes = size,
                timestampMs = System.currentTimeMillis(),
                uriString = committedUri.toString(),
            )
            _recentDrops.value = (listOf(entry) + _recentDrops.value.filterNot { it.fileName == pending.name })
                .sortedWith(compareByDescending<TransferEntry> { it.timestampMs }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.fileName })
            Triple(true, pending.name, size)
        }.getOrElse { err ->
            pending.abort()
            Log.w(TAG, "Pull failed for $fileName", err)
            Triple(false, err.message ?: "Transfer failed", 0L)
        }.also {
            runCatching { conn?.disconnect() }
        }
    }

    private suspend fun copyStreamWithProgress(
        input: InputStream,
        output: OutputStream,
        fileId: String,
        fileName: String,
        direction: TransferDirection,
        totalBytes: Long,
        fileIndex: Int = 1,
        fileCount: Int = 1,
        batchBaseBytes: Long = 0L,
        batchTotalBytes: Long = totalBytes,
    ): Long {
        val buf = ByteArray(64 * 1024)
        var copied = 0L
        val startNs = System.nanoTime()
        var lastEmitNs = 0L
        fun emitProgress(nowNs: Long) {
            val elapsedSec = ((nowNs - startNs).coerceAtLeast(1L)) / 1_000_000_000.0
            val speed = if (elapsedSec > 0.05) (copied / elapsedSec).toLong() else 0L
            val effTotal = if (totalBytes > 0L) maxOf(totalBytes, copied) else copied
            val effBatchTotal = if (batchTotalBytes > 0L) maxOf(batchTotalBytes, batchBaseBytes + copied) else effTotal
            _transferProgress.value = TransferProgress(
                fileId = fileId,
                fileName = fileName,
                direction = direction,
                bytesTransferred = copied,
                totalBytes = effTotal,
                fileIndex = fileIndex,
                fileCount = fileCount,
                batchTransferredBytes = batchBaseBytes + copied,
                batchTotalBytes = effBatchTotal,
                bytesPerSec = speed,
            )
        }
        emitProgress(startNs)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buf)
            if (read <= 0) break
            output.write(buf, 0, read)
            copied += read
            val nowNs = System.nanoTime()
            if (nowNs - lastEmitNs >= 55_000_000L) {
                emitProgress(nowNs)
                lastEmitNs = nowNs
            }
        }
        output.flush()
        emitProgress(System.nanoTime())
        return copied
    }

    private suspend fun fetchAndRegisterSender(baseUrl: String) {
        val normalized = baseUrl.trimEnd('/')
        if (normalized == _url.value?.trimEnd('/')) return
        var conn: HttpURLConnection? = null
        runCatching {
            val connection = (URL("$normalized/api/info").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 3000
            }
            conn = connection
            if (connection.responseCode !in 200..299) return
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val deviceId = json.optString("deviceId")
            if (deviceId == localDeviceId) return
            val deviceName = json.optString("deviceName").ifBlank { "VetroWave Device" }
            val arr = json.optJSONArray("files") ?: JSONArray()
            val files = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    add(
                        SharedFile(
                            id = item.optString("id"),
                            name = item.optString("name"),
                            sizeBytes = item.optLong("sizeBytes"),
                        ),
                    )
                }
            }
            if (files.isEmpty()) return
            val sender = NearbySender(deviceId, deviceName, normalized, files)
            _nearbySenders.value = (_nearbySenders.value.filterNot { it.deviceId == deviceId || it.baseUrl == normalized } + sender)
        }.also {
            runCatching { conn?.disconnect() }
        }
    }

    private fun queryFileMetadata(app: Context, uri: Uri): SharedFile? {
        var name: String? = null
        var size = 0L
        runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = c.getString(nameIdx)
                    if (sizeIdx >= 0) size = c.getLong(sizeIdx)
                }
            }
        }
        val cleanName = (name ?: uri.lastPathSegment ?: "track.mp3").substringAfterLast('/')
        return SharedFile(
            id = "f${idCounter.incrementAndGet()}",
            name = cleanName,
            sizeBytes = size,
            uri = uri,
        )
    }

    private fun buildInfoJson(): String {
        val root = JSONObject()
        root.put("deviceId", localDeviceId)
        root.put("deviceName", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")
        val filesArr = JSONArray()
        for (f in _stagedFiles.value) {
            filesArr.put(
                JSONObject().apply {
                    put("id", f.id)
                    put("name", f.name)
                    put("sizeBytes", f.sizeBytes)
                },
            )
        }
        root.put("files", filesArr)
        return root.toString()
    }

    private suspend fun handleDownloadStaged(app: Context, call: io.ktor.server.application.ApplicationCall) {
        val id = call.parameters["id"]
        val entry = _stagedFiles.value.firstOrNull { it.id == id }
        val uri = entry?.uri
        if (entry == null || uri == null) {
            call.respondText("File not found", status = HttpStatusCode.NotFound)
            return
        }
        val ext = entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = mimeFor(ext, "application/octet-stream")
        call.response.header(
            HttpHeaders.ContentDisposition,
            ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, entry.name).toString(),
        )
        if (entry.sizeBytes > 0L) {
            call.response.header(HttpHeaders.ContentLength, entry.sizeBytes.toString())
        }
        call.respondOutputStream(ContentType.parse(mime)) {
            val input = app.contentResolver.openInputStream(uri) ?: return@respondOutputStream
            try {
                input.use { stream ->
                    copyStreamWithProgress(
                        input = stream,
                        output = this,
                        fileId = entry.id,
                        fileName = entry.name,
                        direction = TransferDirection.SEND,
                        totalBytes = entry.sizeBytes,
                    )
                }
            } finally {
                if (_transferProgress.value?.fileId == entry.id && _transferProgress.value?.direction == TransferDirection.SEND) {
                    _transferProgress.value = null
                }
            }
        }
    }

    private suspend fun handleUpload(app: Context, call: io.ktor.server.application.ApplicationCall) {
        val rawName = call.request.headers["X-File-Name"]
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: run {
                call.respondText("Missing X-File-Name header", status = HttpStatusCode.BadRequest)
                return
            }

        val ext = rawName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext !in ALLOWED_EXTENSIONS) {
            call.respondText("Unsupported audio extension: .$ext", status = HttpStatusCode.UnsupportedMediaType)
            return
        }

        val expectedSize = call.request.headers["X-File-Size"]?.toLongOrNull()?.takeIf { it > 0L }
            ?: call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()?.takeIf { it > 0L }
            ?: 0L

        val mime = mimeFor(ext, call.request.contentType().toString())
        val pending = runCatching {
            DownloadStore.reserveAndBegin(app, rawName, mime, exportPublic = true)
        }.getOrElse { err ->
            call.respondText("Storage unavailable: ${err.message}", status = HttpStatusCode.InsufficientStorage)
            return
        }

        val uploadId = "up_${idCounter.incrementAndGet()}"
        val (copiedBytes, committedUri) = try {
            runCatching {
                val bytes = pending.openStream().use { out ->
                    call.receiveChannel().toInputStream().use { input ->
                        copyStreamWithProgress(
                            input = input,
                            output = out,
                            fileId = uploadId,
                            fileName = pending.name,
                            direction = TransferDirection.RECEIVE,
                            totalBytes = expectedSize,
                        )
                    }
                }
                bytes to pending.commit()
            }.getOrElse { err ->
                pending.abort()
                call.respondText("Transfer failed: ${err.message}", status = HttpStatusCode.InternalServerError)
                return
            }
        } finally {
            if (_transferProgress.value?.fileId == uploadId) {
                _transferProgress.value = null
            }
        }

        _receivedCount.value += 1
        val entry = TransferEntry(
            fileName = pending.name,
            sizeBytes = copiedBytes,
            timestampMs = System.currentTimeMillis(),
            uriString = committedUri.toString(),
        )
        _recentDrops.value = (listOf(entry) + _recentDrops.value.filterNot { it.fileName == pending.name })
            .sortedWith(compareByDescending<TransferEntry> { it.timestampMs }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.fileName })
        call.respondText("Saved ${pending.name} (${formatTransferBytes(copiedBytes)})", status = HttpStatusCode.OK)
    }

    private fun startUdpResponder(baseUrl: String) {
        udpResponderJob?.cancel()
        udpResponderJob = scope.launch {
            runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(DISCOVERY_UDP_PORT))
                }.use { socket ->
                    val buf = ByteArray(512)
                    while (isActive && _running.value) {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        if (msg == UDP_PROBE_MAGIC && _stagedFiles.value.isNotEmpty()) {
                            val reply = "$UDP_REPLY_PREFIX$baseUrl".toByteArray(Charsets.UTF_8)
                            socket.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
                        }
                    }
                }
            }
        }
    }

    private fun registerNsd(app: Context, port: Int) {
        runCatching {
            val mgr = (app.getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
            nsdManager = mgr
            val info = NsdServiceInfo().apply {
                serviceName = "VetroWave-$localDeviceId"
                serviceType = NSD_TYPE
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            regListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun unregisterNsd() {
        val mgr = nsdManager
        val listener = regListener
        regListener = null
        if (mgr != null && listener != null) {
            runCatching { mgr.unregisterService(listener) }
        }
    }

    private fun startNsdDiscovery(app: Context) {
        runCatching {
            val mgr = (app.getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
            nsdManager = mgr
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (!service.serviceType.contains("_vetrowave-drop")) return
                    if (service.serviceName.endsWith(localDeviceId)) return
                    @Suppress("DEPRECATION")
                    mgr.resolveService(
                        service,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val host = resolved.host?.hostAddress ?: return
                                scope.launch { fetchAndRegisterSender("http://$host:${resolved.port}") }
                            }
                        },
                    )
                }
                override fun onServiceLost(service: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            discListener = listener
            mgr.discoverServices(NSD_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun stopNsdDiscovery() {
        val mgr = nsdManager
        val listener = discListener
        discListener = null
        if (mgr != null && listener != null) {
            runCatching { mgr.stopServiceDiscovery(listener) }
        }
    }

    private fun acquireMulticastLock(app: Context) {
        if (multicastLock?.isHeld == true) return
        runCatching {
            val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            multicastLock = wifi.createMulticastLock("VetroWaveWifiDrop").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    private fun broadcastAddresses(): List<InetAddress> = buildList {
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()?.filter { it.isUp && !it.isLoopback }?.forEach { iface ->
                iface.interfaceAddresses.forEach { ifa ->
                    ifa.broadcast?.let(::add)
                }
            }
        }
        runCatching { add(InetAddress.getByName("255.255.255.255")) }
    }.distinct()

    private fun mimeFor(ext: String, fallbackHeader: String): String = when (ext) {
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a", "mp4" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "wav" -> "audio/wav"
        "aac" -> "audio/aac"
        "dsf" -> "audio/x-dsf"
        "dff" -> "audio/x-dff"
        else -> fallbackHeader.ifBlank { "application/octet-stream" }
    }

    internal fun localIpv4Address(): String? = runCatching {
        val candidates = NetworkInterface.getNetworkInterfaces()
            ?.toList()
            ?.filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .orEmpty()
        val sorted = candidates.sortedBy { iface ->
            val n = iface.name.lowercase(Locale.ROOT)
            when {
                n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("eth") -> 0
                else -> 1
            }
        }
        sorted.firstNotNullOfOrNull { iface ->
            iface.inetAddresses.toList()
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }
    }.getOrNull()

    private val DROP_HTML = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <title>VetroWave Offline Wi-Fi Share</title>
          <style>
            :root { color-scheme: dark; }
            body { margin:0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; background:#09090d; color:#f4f4f6; display:flex; align-items:center; justify-content:center; min-height:100vh; padding:24px; box-sizing:border-box; }
            .card { width:100%; max-width:560px; background:rgba(255,255,255,0.06); border:1px solid rgba(255,255,255,0.14); border-radius:24px; padding:28px; box-sizing:border-box; backdrop-filter:blur(24px); display:flex; flex-direction:column; gap:18px; }
            h1 { margin:0; font-size:22px; font-weight:700; }
            h2 { margin:0 0 8px; font-size:15px; font-weight:600; color:rgba(255,255,255,0.9); }
            p { margin:4px 0 0; color:rgba(255,255,255,0.68); font-size:13px; line-height:1.45; }
            .zone { border:2px dashed rgba(255,255,255,0.24); border-radius:18px; padding:28px 18px; text-align:center; cursor:pointer; transition:border-color .15s, background .15s; }
            .zone.over { border-color:#38bdf8; background:rgba(56,189,248,0.10); }
            input { display:none; }
            .btn { display:inline-block; margin-top:12px; padding:9px 18px; border-radius:999px; background:#f4f4f6; color:#09090d; font-weight:600; font-size:13px; text-decoration:none; }
            .list { display:flex; flex-direction:column; gap:8px; max-height:220px; overflow:auto; }
            .row { display:flex; flex-direction:column; gap:8px; font-size:13px; background:rgba(255,255,255,0.05); padding:10px 14px; border-radius:12px; }
            .rowTop { display:flex; align-items:center; justify-content:space-between; gap:12px; width:100%; }
            .dl { padding:6px 12px; border-radius:999px; background:#38bdf8; color:#041019; font-weight:600; font-size:12px; text-decoration:none; white-space:nowrap; }
            .pwrap { width:100%; height:5px; background:rgba(255,255,255,0.12); border-radius:999px; overflow:hidden; }
            .pbar { height:100%; width:0%; background:#38bdf8; transition:width .1s linear; }
          </style>
        </head>
        <body>
          <div class="card">
            <div>
              <h1>VetroWave Offline Wi-Fi Transfer</h1>
              <p>Connected directly over local Wi-Fi / hotspot — zero internet required.</p>
            </div>
            <div id="sharedWrap" style="display:none">
              <h2 id="sharedHeader">Shared from device</h2>
              <div class="list" id="sharedList"></div>
            </div>
            <div>
              <h2>Send audio to this device (Music/VetroWave)</h2>
              <label class="zone" id="zone">
                <div>Drop MP3, FLAC, M4A, OGG, OPUS, WAV, or DSD tracks here</div>
                <span class="btn">Choose Files</span>
                <input id="picker" type="file" multiple accept="audio/*,.flac,.opus,.dsf,.dff" />
              </label>
              <div class="list" id="list" style="margin-top:12px"></div>
            </div>
          </div>
          <script>
            function fmtBytes(b) {
              const n = Math.max(0, Number(b) || 0);
              if (n >= 1073741824) return (n / 1073741824).toFixed(2) + ' GB';
              if (n >= 1048576) return (n / 1048576).toFixed(1) + ' MB';
              if (n >= 1024) return (n / 1024).toFixed(1) + ' KB';
              return n + ' B';
            }
            async function loadShared() {
              try {
                const res = await fetch('/api/info');
                if (!res.ok) return;
                const info = await res.json();
                const files = info.files || [];
                const wrap = document.getElementById('sharedWrap');
                const slist = document.getElementById('sharedList');
                document.getElementById('sharedHeader').textContent = 'Files shared by ' + (info.deviceName || 'Phone');
                if (files.length === 0) { wrap.style.display = 'none'; return; }
                wrap.style.display = 'block';
                slist.innerHTML = '';
                for (const f of files) {
                  const row = document.createElement('div');
                  row.className = 'row';
                  const top = document.createElement('div');
                  top.className = 'rowTop';
                  const nameEl = document.createElement('span');
                  nameEl.textContent = f.name + ' (' + fmtBytes(f.sizeBytes) + ')';
                  const a = document.createElement('a');
                  a.className = 'dl';
                  a.href = '/api/file/' + encodeURIComponent(f.id);
                  a.download = f.name;
                  a.textContent = 'Download';
                  top.appendChild(nameEl);
                  top.appendChild(a);
                  row.appendChild(top);
                  slist.appendChild(row);
                }
              } catch (e) {}
            }
            loadShared();
            const zone = document.getElementById('zone');
            const picker = document.getElementById('picker');
            const list = document.getElementById('list');
            function sendOneFile(file, right, fill) {
              return new Promise((resolve) => {
                const xhr = new XMLHttpRequest();
                xhr.open('POST', '/upload', true);
                xhr.setRequestHeader('X-File-Name', encodeURIComponent(file.name));
                xhr.setRequestHeader('X-File-Size', String(file.size || 0));
                xhr.setRequestHeader('Content-Type', file.type || 'application/octet-stream');
                xhr.upload.onprogress = (e) => {
                  const tot = e.lengthComputable && e.total > 0 ? e.total : (file.size || 0);
                  const pct = tot > 0 ? Math.min(100, Math.round((e.loaded / tot) * 100)) : 0;
                  right.textContent = fmtBytes(e.loaded) + ' / ' + fmtBytes(tot) + ' (' + pct + '%)';
                  fill.style.width = pct + '%';
                };
                xhr.onload = () => {
                  if (xhr.status >= 200 && xhr.status < 300) {
                    fill.style.width = '100%';
                    right.textContent = 'Saved (' + fmtBytes(file.size) + ')';
                  } else {
                    right.textContent = 'Error ' + xhr.status;
                  }
                  resolve();
                };
                xhr.onerror = () => { right.textContent = 'Failed'; resolve(); };
                xhr.onabort = () => { right.textContent = 'Cancelled'; resolve(); };
                xhr.send(file);
              });
            }
            async function uploadFiles(files) {
              for (const file of files) {
                const row = document.createElement('div');
                row.className = 'row';
                const top = document.createElement('div');
                top.className = 'rowTop';
                const left = document.createElement('span');
                left.textContent = file.name + ' (' + fmtBytes(file.size) + ')';
                const right = document.createElement('span');
                right.textContent = '0 B / ' + fmtBytes(file.size);
                top.appendChild(left);
                top.appendChild(right);
                const pwrap = document.createElement('div');
                pwrap.className = 'pwrap';
                const fill = document.createElement('div');
                fill.className = 'pbar';
                pwrap.appendChild(fill);
                row.appendChild(top);
                row.appendChild(pwrap);
                list.prepend(row);
                await sendOneFile(file, right, fill);
              }
            }
            picker.addEventListener('change', () => uploadFiles(picker.files));
            zone.addEventListener('dragover', e => { e.preventDefault(); zone.classList.add('over'); });
            zone.addEventListener('dragleave', () => zone.classList.remove('over'));
            zone.addEventListener('drop', e => { e.preventDefault(); zone.classList.remove('over'); uploadFiles(e.dataTransfer.files); });
          </script>
        </body>
        </html>
    """.trimIndent()
}
