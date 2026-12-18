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
import io.ktor.utils.io.jvm.javaio.copyTo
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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

    data class NearbySender(
        val deviceId: String,
        val deviceName: String,
        val baseUrl: String,
        val files: List<SharedFile>,
    )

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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EmbeddedServer<*, *>? = null
    private var activePort: Int = 0
    private var udpResponderJob: Job? = null
    private var discoveryJob: Job? = null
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

    fun stop() {
        val current = server
        server = null
        activePort = 0
        _running.value = false
        _url.value = null
        udpResponderJob?.cancel()
        udpResponderJob = null
        unregisterNsd()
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
        scope.launch {
            _transferringId.value = file.id
            val (ok, msg) = saveRemoteFile(app, "${sender.baseUrl}/api/file/${file.id}", file.name)
            _transferringId.value = null
            withContext(Dispatchers.Main) { onComplete(ok, msg) }
        }
    }

    fun pullAllFromSender(
        context: Context,
        sender: NearbySender,
        onComplete: (Int, Int) -> Unit,
    ) {
        val app = context.applicationContext
        scope.launch {
            var saved = 0
            for (file in sender.files) {
                _transferringId.value = file.id
                val (ok, _) = saveRemoteFile(app, "${sender.baseUrl}/api/file/${file.id}", file.name)
                if (ok) saved++
            }
            _transferringId.value = null
            withContext(Dispatchers.Main) { onComplete(saved, sender.files.size) }
        }
    }

    private suspend fun saveRemoteFile(app: Context, fileUrl: String, fileName: String): Pair<Boolean, String> {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = mimeFor(ext, "application/octet-stream")
        val pending = runCatching {
            DownloadStore.reserveAndBegin(app, fileName, mime, exportPublic = true)
        }.getOrElse {
            return false to (it.message ?: "Storage error")
        }
        return runCatching {
            val conn = (URL(fileUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 30000
            }
            var copied = 0L
            conn.inputStream.use { input ->
                pending.openStream().use { out ->
                    copied = input.copyTo(out)
                }
            }
            val committedUri = pending.commit()
            _receivedCount.value += 1
            val size = copied.takeIf { it > 0L } ?: conn.contentLengthLong.coerceAtLeast(1L)
            val entry = TransferEntry(
                fileName = pending.name,
                sizeBytes = size,
                timestampMs = System.currentTimeMillis(),
                uriString = committedUri.toString(),
            )
            _recentDrops.value = (listOf(entry) + _recentDrops.value.filterNot { it.fileName == pending.name })
                .sortedWith(compareByDescending<TransferEntry> { it.timestampMs }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.fileName })
            true to pending.name
        }.getOrElse { err ->
            pending.abort()
            Log.w(TAG, "Pull failed for $fileName", err)
            false to (err.message ?: "Transfer failed")
        }
    }

    private suspend fun fetchAndRegisterSender(baseUrl: String) {
        val normalized = baseUrl.trimEnd('/')
        if (normalized == _url.value?.trimEnd('/')) return
        runCatching {
            val conn = (URL("$normalized/api/info").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 3000
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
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
        call.respondOutputStream(ContentType.parse(mime)) {
            app.contentResolver.openInputStream(uri)?.use { input ->
                input.copyTo(this)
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

        val mime = mimeFor(ext, call.request.contentType().toString())
        val pending = runCatching {
            DownloadStore.reserveAndBegin(app, rawName, mime, exportPublic = true)
        }.getOrElse { err ->
            call.respondText("Storage unavailable: ${err.message}", status = HttpStatusCode.InsufficientStorage)
            return
        }

        val (copiedBytes, committedUri) = runCatching {
            val bytes = pending.openStream().use { out -> call.receiveChannel().copyTo(out) }
            bytes to pending.commit()
        }.getOrElse { err ->
            pending.abort()
            call.respondText("Transfer failed: ${err.message}", status = HttpStatusCode.InternalServerError)
            return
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
        call.respondText("Saved ${pending.name} ($copiedBytes bytes)", status = HttpStatusCode.OK)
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
            .row { display:flex; align-items:center; justify-content:space-between; gap:12px; font-size:13px; background:rgba(255,255,255,0.05); padding:10px 14px; border-radius:12px; }
            .dl { padding:6px 12px; border-radius:999px; background:#38bdf8; color:#041019; font-weight:600; font-size:12px; text-decoration:none; white-space:nowrap; }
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
                  const kb = Math.max(1, Math.round((f.sizeBytes || 0) / 1024));
                  const nameEl = document.createElement('span');
                  nameEl.textContent = f.name + ' (' + kb + ' KB)';
                  const a = document.createElement('a');
                  a.className = 'dl';
                  a.href = '/api/file/' + encodeURIComponent(f.id);
                  a.download = f.name;
                  a.textContent = 'Download';
                  row.appendChild(nameEl);
                  row.appendChild(a);
                  slist.appendChild(row);
                }
              } catch (e) {}
            }
            loadShared();
            const zone = document.getElementById('zone');
            const picker = document.getElementById('picker');
            const list = document.getElementById('list');
            async function uploadFiles(files) {
              for (const file of files) {
                const row = document.createElement('div');
                row.className = 'row';
                const left = document.createElement('span');
                left.textContent = file.name;
                const right = document.createElement('span');
                right.textContent = 'Sending...';
                row.appendChild(left);
                row.appendChild(right);
                list.prepend(row);
                try {
                  const res = await fetch('/upload', {
                    method: 'POST',
                    headers: { 'X-File-Name': encodeURIComponent(file.name), 'Content-Type': file.type || 'application/octet-stream' },
                    body: file
                  });
                  right.textContent = res.ok ? 'Saved' : 'Error ' + res.status;
                } catch (e) {
                  right.textContent = 'Failed';
                }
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
