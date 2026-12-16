package me.priyanshu.vetrowave.desktop.video

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.music.bitchord.data.innertube.InnerTubeXResolver
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.ui.player.MusicVideoQualityUi
import kotlinx.coroutines.CancellationException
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
import me.priyanshu.vetrowave.desktop.audio.DesktopAudioEngine
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Decodes music video frames on Windows/Desktop using `ffmpeg`, trying InnerTubeX
 * first and falling back cleanly to NewPipe when InnerTubeX refuses or yields no frames.
 */
class DesktopVideoEngine(
    private val audioEngine: DesktopAudioEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _currentFrame = mutableStateOf<ImageBitmap?>(null)
    val currentFrame: State<ImageBitmap?> = _currentFrame

    private val _renderedVideoId = MutableStateFlow<String?>(null)
    val renderedVideoId: StateFlow<String?> = _renderedVideoId.asStateFlow()

    private val _aspect = MutableStateFlow(16f / 9f)
    val aspect: StateFlow<Float> = _aspect.asStateFlow()

    private val _quality = MutableStateFlow(MusicVideoQualityUi())
    val quality: StateFlow<MusicVideoQualityUi> = _quality.asStateFlow()

    private val streamCache = ConcurrentHashMap<String, CachedStream>()
    private val generation = AtomicInteger(0)

    @Volatile private var activeVideoId: String? = null
    @Volatile private var heldHeight: Int? = null
    @Volatile private var pumpJob: Job? = null
    @Volatile private var activeProcess: Process? = null
    @Volatile private var activeMounts: Int = 0

    private data class ResolvedVideo(
        val url: String,
        val width: Int,
        val height: Int,
        val headers: Map<String, String>,
        val heights: List<Int>,
        val profileId: String?,
    ) {
        val aspect: Float get() = if (height > 0) width.toFloat() / height else 16f / 9f
    }

    private data class CachedStream(
        val stream: ResolvedVideo,
        val requestedHeight: Int,
        val resolvedAtMs: Long,
    )

    fun attachSurface(videoId: String) {
        activeMounts++
        if (activeVideoId != videoId || pumpJob == null || pumpJob?.isActive != true) {
            start(videoId)
        }
    }

    fun detachSurface(videoId: String) {
        activeMounts = (activeMounts - 1).coerceAtLeast(0)
        if (activeMounts == 0 && activeVideoId == videoId) {
            stop()
        }
    }

    fun setPreferredHeight(height: Int?) {
        if (heldHeight == height) return
        heldHeight = height
        val vid = activeVideoId
        if (vid != null && activeMounts > 0) {
            streamCache.remove(vid)
            start(vid)
        }
    }

    fun stop() {
        generation.incrementAndGet()
        activeVideoId = null
        pumpJob?.cancel()
        pumpJob = null
        destroyProcess()
        _currentFrame.value = null
        _renderedVideoId.value = null
    }

    private fun destroyProcess() {
        val proc = activeProcess
        activeProcess = null
        if (proc != null) {
            runCatching { proc.destroyForcibly() }
        }
    }

    fun start(videoId: String) {
        val gen = generation.incrementAndGet()
        activeVideoId = videoId
        pumpJob?.cancel()
        destroyProcess()
        _currentFrame.value = null
        _renderedVideoId.value = null

        pumpJob = scope.launch {
            val ffmpeg = DesktopAudioEngine.locateFfmpeg() ?: return@launch
            val askHeight = heldHeight ?: 720
            val skipped = mutableSetOf<String>()
            var useFallback = false
            var attempts = 0

            while (isActive && generation.get() == gen && attempts < 3) {
                attempts++
                val stream = if (!useFallback) {
                    resolveInnerTubeVideo(videoId, askHeight, skipped)?.also {
                        // Also have NewPipe ready if ffmpeg gets 0 frames from this client URL.
                    } ?: run {
                        useFallback = true
                        resolveNewPipeVideo(videoId, askHeight)
                    }
                } else {
                    resolveNewPipeVideo(videoId, askHeight)
                } ?: break

                if (!isActive || generation.get() != gen) break

                if (stream.aspect > 0f) {
                    _aspect.value = stream.aspect
                }
                _quality.value = MusicVideoQualityUi(
                    heights = stream.heights,
                    held = heldHeight,
                    activeHeight = stream.height.takeIf { it > 0 },
                )

                val (outW, outH) = targetDimensions(stream.width, stream.height)
                val fps = 24
                var startPosMs = audioEngine.playbackPosition.positionMs.coerceAtLeast(0L)
                var gotAnyFrame = false

                while (isActive && generation.get() == gen) {
                    val startedAtMs = startPosMs
                    val proc = runCatching {
                        spawnFfmpeg(
                            ffmpeg = ffmpeg,
                            stream = stream,
                            startPosMs = startedAtMs,
                            width = outW,
                            height = outH,
                            fps = fps,
                        )
                    }.getOrNull() ?: break
                    activeProcess = proc

                    var frameIndex = 0L
                    val frameByteCount = outW * outH * 4
                    val buffer = ByteArray(frameByteCount)
                    val info = ImageInfo(outW, outH, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
                    var needRespawn = false

                    try {
                        val input = proc.inputStream
                        while (isActive && generation.get() == gen) {
                            val readOk = readFully(input, buffer)
                            if (!readOk) break
                            gotAnyFrame = true

                            val framePtsMs = startedAtMs + (frameIndex * 1000L) / fps
                            frameIndex++

                            // Hold smoothly when paused or briefly buffering, checking for seeks.
                            if (!audioEngine.isPlaying.value) {
                                publishFrame(videoId, buffer, info)
                                while (isActive && generation.get() == gen && !audioEngine.isPlaying.value) {
                                    delay(40L)
                                    val pausedPos = audioEngine.playbackPosition.positionMs
                                    if (abs(pausedPos - framePtsMs) > 1_800L) {
                                        startPosMs = pausedPos.coerceAtLeast(0L)
                                        needRespawn = true
                                        break
                                    }
                                }
                                if (needRespawn) break
                            }

                            val audioPos = audioEngine.playbackPosition.positionMs
                            val drift = framePtsMs - audioPos
                            if (drift < -2_000L || drift > 2_500L) {
                                startPosMs = audioPos.coerceAtLeast(0L)
                                needRespawn = true
                                break
                            }
                            if (drift < -130L && frameIndex > 1L) {
                                continue
                            }
                            if (drift > 18L) {
                                delay(minOf(drift - 8L, 80L))
                            }

                            publishFrame(videoId, buffer, info)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Retry or switch client cleanly.
                    } finally {
                        destroyProcess()
                    }

                    if (!isActive || generation.get() != gen) break
                    if (!needRespawn) {
                        if (!gotAnyFrame) {
                            // Stream URL returned 403 / EOF before frame 1: exclude profile or switch to NewPipe fallback.
                            streamCache.remove(videoId)
                            if (stream.profileId != null) {
                                skipped += stream.profileId
                            } else {
                                useFallback = true
                            }
                            break
                        }
                        delay(120L)
                        startPosMs = audioEngine.playbackPosition.positionMs.coerceAtLeast(0L)
                    }
                }
                if (gotAnyFrame) break
            }
        }
    }

    private fun publishFrame(videoId: String, pixels: ByteArray, info: ImageInfo) {
        val bmp = Bitmap()
        bmp.allocPixels(info)
        bmp.installPixels(info, pixels.copyOf(), info.minRowBytes)
        _currentFrame.value = bmp.asComposeImageBitmap()
        if (_renderedVideoId.value != videoId) {
            _renderedVideoId.value = videoId
        }
    }

    private suspend fun resolveInnerTubeVideo(
        videoId: String,
        maxHeight: Int,
        skipClients: Set<String>,
    ): ResolvedVideo? {
        val now = System.currentTimeMillis()
        if (skipClients.isEmpty()) {
            streamCache[videoId]?.let { cached ->
                if (now - cached.resolvedAtMs < 45 * 60_000L && cached.requestedHeight == maxHeight) {
                    return cached.stream
                }
            }
        }
        val found = runCatching {
            InnerTubeXResolver.extractVideo(
                videoId = videoId,
                maxHeight = maxHeight,
                skipClients = skipClients,
                ageRestricted = false,
            )
        }.getOrNull() ?: return null
        val resolved = ResolvedVideo(
            url = found.url,
            width = found.width,
            height = found.height,
            headers = found.headers,
            heights = found.heights,
            profileId = found.profileId,
        )
        streamCache[videoId] = CachedStream(resolved, maxHeight, now)
        return resolved
    }

    private suspend fun resolveNewPipeVideo(videoId: String, maxHeight: Int): ResolvedVideo? {
        val fb = StreamResolver.resolveVideoFallback(videoId, maxHeight) ?: return null
        return ResolvedVideo(
            url = fb.url,
            width = fb.width,
            height = fb.height,
            headers = emptyMap(),
            heights = fb.heights,
            profileId = null,
        )
    }

    private fun targetDimensions(srcWidth: Int, srcHeight: Int): Pair<Int, Int> {
        val w = if (srcWidth > 0) srcWidth else 1280
        val h = if (srcHeight > 0) srcHeight else 720
        val maxW = 854f
        val maxH = 480f
        val scale = minOf(maxW / w.toFloat(), maxH / h.toFloat(), 1f)
        val scaledW = ((w * scale).roundToInt() and 0x7FFE).coerceAtLeast(64)
        val scaledH = ((h * scale).roundToInt() and 0x7FFE).coerceAtLeast(64)
        return scaledW to scaledH
    }

    private fun spawnFfmpeg(
        ffmpeg: String,
        stream: ResolvedVideo,
        startPosMs: Long,
        width: Int,
        height: Int,
        fps: Int,
    ): Process {
        val cmd = buildList {
            add(ffmpeg)
            add("-hide_banner")
            add("-loglevel")
            add("error")
            if (startPosMs > 100L) {
                add("-ss")
                add("%.3f".format(java.util.Locale.US, startPosMs / 1000.0))
            }
            add("-reconnect")
            add("1")
            add("-reconnect_streamed")
            add("1")
            add("-reconnect_delay_max")
            add("2")
            val ua = stream.headers["User-Agent"] ?: stream.headers["user-agent"]
            if (!ua.isNullOrBlank()) {
                add("-user_agent")
                add(ua)
            }
            val safeHeaders = stream.headers
                .filterKeys { k ->
                    k.equals("Referer", ignoreCase = true) ||
                        k.equals("Origin", ignoreCase = true) ||
                        k.equals("Cookie", ignoreCase = true)
                }
                .entries
                .joinToString("\r\n") { (k, v) -> "$k: $v" }
            if (safeHeaders.isNotBlank()) {
                add("-headers")
                add("$safeHeaders\r\n")
            }
            add("-i")
            add(stream.url)
            add("-an")
            add("-sn")
            add("-vf")
            add("scale=$width:$height,fps=$fps")
            add("-pix_fmt")
            add("bgra")
            add("-f")
            add("rawvideo")
            add("pipe:1")
        }
        return ProcessBuilder(cmd)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }

    private fun readFully(input: InputStream, dest: ByteArray): Boolean {
        var offset = 0
        while (offset < dest.size) {
            val n = input.read(dest, offset, dest.size - offset)
            if (n < 0) return false
            offset += n
        }
        return true
    }
}
