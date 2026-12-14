package me.kasvith.ytms.android.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import me.kasvith.ytms.android.bridge.NativeCore
import me.kasvith.ytms.android.model.PlaybackTracking
import me.kasvith.ytms.android.model.ResolvedStream
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.offline.DownloadRepository
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private data class CachedResolvedStream(
  val stream: ResolvedStream,
  val cachedAtMs: Long,
)

data class PlaybackUiState(
  val currentTrack: Track? = null,
  val queue: List<Track> = emptyList(),
  val currentIndex: Int = -1,
  val codecLabel: String = "Opus",
  val isLive: Boolean = false,
  val isVideoMode: Boolean = false,
  val isSwitchingMode: Boolean = false,
  val isOfflinePlayback: Boolean = false,
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val isResolvingStream: Boolean = false,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
  val volume: Float = 1f,
  val playbackSpeed: Float = 1.0f,
  val selectedVideoMaxHeight: Int? = null,
  val availableVideoHeights: List<Int> = emptyList(),
  val activeVideoHeight: Int? = null,
  val autoplay: Boolean = true,
  val preferOpus: Boolean = true,
  val lyricsBrowseId: String? = null,
  val relatedBrowseId: String? = null,
  val commentsToken: String? = null,
  val errorMessage: String? = null,
)

class PlayerController private constructor(private val appContext: Context) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val _state = MutableStateFlow(PlaybackUiState())
  val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

  private val _mediaPlayerFlow = MutableStateFlow<Player?>(null)
  val mediaPlayerFlow: StateFlow<Player?> = _mediaPlayerFlow.asStateFlow()

  private var mediaController: MediaController? = null
  private var controllerFuture: ListenableFuture<MediaController>? = null
  private var resolveJob: Job? = null
  private var modeSwitchJob: Job? = null
  private var prefetchVideoJob: Job? = null
  private var tickerJob: Job? = null
  private var watchNextJob: Job? = null
  private var trackingJob: Job? = null
  private var stagingPlayer: ExoPlayer? = null
  private val streamCache = ConcurrentHashMap<String, CachedResolvedStream>()

  private val playerListener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        _state.update { it.copy(isPlaying = isPlaying) }
        if (isPlaying) startTicker() else stopTicker()
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val buffering = playbackState == Player.STATE_BUFFERING
        val ended = playbackState == Player.STATE_ENDED
        val mc = mediaController
        val dur =
          mc?.duration?.takeIf { it > 0 && it != C.TIME_UNSET }
            ?: _state.value.durationMs
        _state.update {
          it.copy(
            isBuffering = buffering,
            durationMs = dur,
          )
        }
        if (ended) {
          skipNext()
        }
      }

      override fun onTracksChanged(tracks: Tracks) {
        val heights = linkedSetOf<Int>()
        var activeH: Int? = null
        for (group in tracks.groups) {
          if (group.type == C.TRACK_TYPE_VIDEO) {
            for (i in 0 until group.length) {
              val h = group.getTrackFormat(i).height
              if (h > 0 && group.isTrackSupported(i)) {
                heights += h
                if (group.isTrackSelected(i)) {
                  activeH = h
                }
              }
            }
          }
        }
        _state.update {
          it.copy(
            availableVideoHeights = heights.sortedDescending(),
            activeVideoHeight = activeH,
          )
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        _state.update {
          it.copy(
            isBuffering = false,
            isPlaying = false,
            isResolvingStream = false,
            errorMessage = error.message ?: "Playback error (${error.errorCodeName})",
          )
        }
      }
    }

  private suspend fun ensureController(): MediaController {
    mediaController?.let { return it }
    val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
    val future =
      controllerFuture ?: MediaController.Builder(appContext, token).buildAsync().also {
        controllerFuture = it
      }
    val controller = awaitListenableFuture(appContext, future)
    if (mediaController !== controller) {
      mediaController = controller
      _mediaPlayerFlow.value = controller
      controller.addListener(playerListener)
      controller.volume = _state.value.volume
      controller.setPlaybackSpeed(_state.value.playbackSpeed)
      applyVideoQualityToController(controller, _state.value.selectedVideoMaxHeight)
    }
    return controller
  }

  private fun applyVideoQualityToController(controller: MediaController, maxHeight: Int?) {
    val builder = controller.trackSelectionParameters.buildUpon()
    builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
    if (maxHeight == null) {
      builder.clearVideoSizeConstraints()
      builder.setMaxVideoBitrate(Int.MAX_VALUE)
    } else {
      val matchingGroup =
        controller.currentTracks.groups.firstOrNull { group ->
          group.type == C.TRACK_TYPE_VIDEO &&
            (0 until group.length).any { idx ->
              group.isTrackSupported(idx) && group.getTrackFormat(idx).height == maxHeight
            }
        }
      if (matchingGroup != null) {
        val exactIndices =
          (0 until matchingGroup.length).filter { idx ->
            matchingGroup.isTrackSupported(idx) && matchingGroup.getTrackFormat(idx).height == maxHeight
          }
        if (exactIndices.isNotEmpty()) {
          builder.addOverride(TrackSelectionOverride(matchingGroup.mediaTrackGroup, exactIndices))
        }
      }
      builder.setMaxVideoSize((maxHeight * 16) / 9 + 64, maxHeight)
      builder.setMinVideoSize(0, (maxHeight * 0.65f).toInt())
      builder.setMaxVideoBitrate(Int.MAX_VALUE)
    }
    controller.trackSelectionParameters = builder.build()
  }

  fun hasNext(): Boolean {
    val s = _state.value
    return s.currentIndex + 1 in s.queue.indices
  }

  fun playTrack(
    track: Track,
    queueContext: List<Track> = emptyList(),
    startPositionMs: Long = 0L,
    loadWatchNext: Boolean = queueContext.size <= 1,
    videoMode: Boolean = _state.value.isVideoMode,
  ) {
    val cleanQueue =
      if (queueContext.isEmpty()) {
        listOf(track)
      } else if (queueContext.any { it.videoId == track.videoId }) {
        queueContext
      } else {
        listOf(track) + queueContext
      }
    val index = cleanQueue.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
    playFromQueue(cleanQueue, index, startPositionMs, loadWatchNext, videoMode)
  }

  fun playQueueIndex(index: Int) {
    val q = _state.value.queue
    if (index in q.indices) {
      playFromQueue(q, index, startPositionMs = 0L, loadWatchNext = false, videoMode = _state.value.isVideoMode)
    }
  }

  private fun cacheKey(videoId: String, videoMode: Boolean, preferOpus: Boolean): String =
    "$videoId:${if (videoMode) "video" else if (preferOpus) "opus" else "aac"}"

  private fun getCachedStream(videoId: String, videoMode: Boolean, preferOpus: Boolean): ResolvedStream? {
    val key = cacheKey(videoId, videoMode, preferOpus)
    val entry = streamCache[key] ?: return null
    if (System.currentTimeMillis() - entry.cachedAtMs > 15 * 60_000L) {
      streamCache.remove(key)
      return null
    }
    return entry.stream
  }

  private fun cacheStream(videoId: String, videoMode: Boolean, preferOpus: Boolean, stream: ResolvedStream) {
    if (streamCache.size > 40) {
      streamCache.clear()
    }
    streamCache[cacheKey(videoId, videoMode, preferOpus)] =
      CachedResolvedStream(stream = stream, cachedAtMs = System.currentTimeMillis())
  }

  private suspend fun resolveStreamCached(
    videoId: String,
    videoMode: Boolean,
    preferOpus: Boolean,
  ): Result<ResolvedStream> {
    getCachedStream(videoId, videoMode, preferOpus)?.let { return Result.success(it) }
    val ensured = NativeCore.ensureInitialized(appContext)
    if (!ensured.ok) {
      return Result.failure(IllegalStateException(ensured.error ?: "Native core failed to initialize"))
    }
    val res =
      if (videoMode) {
        NativeCore.getVideoStream(videoId)
      } else {
        NativeCore.getStream(videoId, preferOpus = preferOpus)
      }
    res.onSuccess { cacheStream(videoId, videoMode, preferOpus, it) }
    return res
  }

  private fun releaseStagingPlayer() {
    stagingPlayer?.runCatching {
      playWhenReady = false
      stop()
      release()
    }
    stagingPlayer = null
  }

  @OptIn(UnstableApi::class)
  private suspend fun prebufferInStaging(item: MediaItem, seekPosMs: Long): Boolean {
    releaseStagingPlayer()
    val player =
      ExoPlayer.Builder(appContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(StreamCacheProvider.mediaSourceDataSourceFactory(appContext)))
        .build()
    player.volume = 0f
    player.playWhenReady = false
    stagingPlayer = player
    return try {
      val ready =
        withTimeoutOrNull(5_500L) {
          suspendCancellableCoroutine<Boolean> { cont ->
            val listener =
              object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                  if (playbackState == Player.STATE_READY && cont.isActive) {
                    cont.resume(true)
                  }
                }

                override fun onPlayerError(error: PlaybackException) {
                  if (cont.isActive) cont.resume(false)
                }
              }
            player.addListener(listener)
            player.setMediaItem(item)
            if (seekPosMs > 0L) player.seekTo(seekPosMs)
            player.prepare()
            cont.invokeOnCancellation {
              player.removeListener(listener)
            }
          }
        } ?: false
      ready
    } finally {
      releaseStagingPlayer()
    }
  }

  private fun scheduleVideoPrefetch(track: Track) {
    prefetchVideoJob?.cancel()
    if (getCachedStream(track.videoId, videoMode = true, preferOpus = false) != null) return
    prefetchVideoJob =
      scope.launch {
        delay(550L)
        if (_state.value.currentTrack?.videoId != track.videoId) return@launch
        resolveStreamCached(track.videoId, videoMode = true, preferOpus = false)
      }
  }

  fun setVideoMode(enabled: Boolean) {
    val s = _state.value
    if (s.isVideoMode == enabled && !s.isSwitchingMode) return
    val current = s.currentTrack
    val controller = mediaController
    if (current == null || controller == null || controller.playbackState == Player.STATE_IDLE) {
      if (current == null) {
        _state.update { it.copy(isVideoMode = enabled, isSwitchingMode = false) }
      } else {
        playFromQueue(
          queue = s.queue.ifEmpty { listOf(current) },
          index = s.currentIndex.coerceAtLeast(0),
          startPositionMs = s.positionMs,
          loadWatchNext = false,
          videoMode = enabled,
        )
      }
      return
    }

    // Keep the currently playing song/video running continuously while the target stream
    // resolves and pre-buffers into our shared disk cache — zero multi-second audio drop!
    modeSwitchJob?.cancel()
    _state.update { it.copy(isVideoMode = enabled, isSwitchingMode = true, errorMessage = null) }
    val wasPlaying = controller.isPlaying || controller.playWhenReady

    modeSwitchJob =
      scope.launch {
        val metadata =
          MediaMetadata.Builder()
            .setTitle(current.title)
            .setArtist(current.artistLine())
            .setAlbumTitle(current.album?.name)
            .apply {
              current.bestArtUrl()?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()

        val offlinePair = if (!enabled) DownloadRepository.localFileFor(appContext, current.videoId) else null
        if (offlinePair != null) {
          val (localFile, entry) = offlinePair
          val item =
            MediaItem.Builder()
              .setMediaId(current.videoId)
              .setUri(Uri.fromFile(localFile))
              .setMediaMetadata(metadata)
              .build()
          val livePos = controller.currentPosition.coerceAtLeast(0L)
          controller.setMediaItem(item)
          if (livePos > 0L) controller.seekTo(livePos)
          controller.prepare()
          if (wasPlaying) controller.play()
          _state.update {
            it.copy(
              codecLabel = "${entry.codecLabel} · Offline",
              isLive = false,
              isOfflinePlayback = true,
              isSwitchingMode = false,
              errorMessage = null,
            )
          }
          return@launch
        }

        val stream =
          resolveStreamCached(
            videoId = current.videoId,
            videoMode = enabled,
            preferOpus = _state.value.preferOpus,
          ).getOrElse { err ->
            if (_state.value.currentTrack?.videoId == current.videoId) {
              _state.update {
                it.copy(
                  isVideoMode = !enabled,
                  isSwitchingMode = false,
                  errorMessage = err.message ?: "Unable to switch mode",
                )
              }
            }
            return@launch
          }

        if (_state.value.currentTrack?.videoId != current.videoId || _state.value.isVideoMode != enabled) {
          return@launch
        }

        val streamUri = stream.hlsUrl?.takeIf { stream.isHls && it.isNotBlank() } ?: stream.url
        StreamHeaderRegistry.register(streamUri, stream.userAgent)

        val itemBuilder =
          MediaItem.Builder()
            .setMediaId(current.videoId)
            .setUri(streamUri)
            .setMediaMetadata(metadata)
        if (stream.isHls || streamUri.contains(".m3u8", ignoreCase = true)) {
          itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val targetItem = itemBuilder.build()

        // Warm HLS manifests + initial video/audio chunks in shared SimpleCache while current audio stays uninterrupted
        val warmPos = if (stream.isLive) 0L else controller.currentPosition.coerceAtLeast(0L)
        prebufferInStaging(targetItem, warmPos)

        if (_state.value.currentTrack?.videoId != current.videoId || _state.value.isVideoMode != enabled) {
          return@launch
        }

        // Sample exact live playback position right at handover so video & music stay synced
        val livePos = if (stream.isLive) 0L else controller.currentPosition.coerceAtLeast(0L)
        val streamDurationMs =
          ((stream.duration ?: current.duration ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)

        controller.setMediaItem(targetItem)
        if (livePos > 0L) controller.seekTo(livePos)
        controller.prepare()
        if (wasPlaying) controller.play()

        _state.update {
          it.copy(
            codecLabel = stream.codecLabel,
            isLive = stream.isLive,
            isOfflinePlayback = false,
            isSwitchingMode = false,
            durationMs = streamDurationMs,
            positionMs = livePos,
          )
        }
      }
  }

  private fun playFromQueue(
    queue: List<Track>,
    index: Int,
    startPositionMs: Long,
    loadWatchNext: Boolean,
    videoMode: Boolean,
  ) {
    val track = queue.getOrNull(index) ?: return
    resolveJob?.cancel()
    modeSwitchJob?.cancel()
    prefetchVideoJob?.cancel()
    releaseStagingPlayer()
    trackingJob?.cancel()
    if (loadWatchNext) {
      watchNextJob?.cancel()
    }

    val estimatedDurationMs = ((track.duration ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
    _state.update {
      it.copy(
        currentTrack = track,
        queue = queue,
        currentIndex = index,
        isVideoMode = videoMode,
        isSwitchingMode = false,
        isOfflinePlayback = false,
        isResolvingStream = true,
        isBuffering = true,
        positionMs = startPositionMs,
        durationMs = estimatedDurationMs,
        lyricsBrowseId = if (loadWatchNext || it.currentTrack?.videoId != track.videoId) null else it.lyricsBrowseId,
        relatedBrowseId = if (loadWatchNext || it.currentTrack?.videoId != track.videoId) null else it.relatedBrowseId,
        commentsToken = if (loadWatchNext || it.currentTrack?.videoId != track.videoId) null else it.commentsToken,
        errorMessage = null,
      )
    }

    resolveJob =
      scope.launch {
        val controller = runCatching { ensureController() }.getOrElse { err ->
          _state.update {
            it.copy(
              isResolvingStream = false,
              isBuffering = false,
              errorMessage = err.message ?: "Media player unavailable",
            )
          }
          return@launch
        }

        val metadata =
          MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artistLine())
            .setAlbumTitle(track.album?.name)
            .apply {
              track.bestArtUrl()?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()

        // Use downloaded local file when playing audio offline or saved locally
        val offlinePair = if (!videoMode) DownloadRepository.localFileFor(appContext, track.videoId) else null
        if (offlinePair != null) {
          val (localFile, entry) = offlinePair
          val item =
            MediaItem.Builder()
              .setMediaId(track.videoId)
              .setUri(Uri.fromFile(localFile))
              .setMediaMetadata(metadata)
              .build()
          _state.update {
            it.copy(
              codecLabel = "${entry.codecLabel} · Offline",
              isLive = false,
              isOfflinePlayback = true,
              isResolvingStream = false,
              durationMs = estimatedDurationMs,
            )
          }
          controller.setMediaItem(item)
          if (startPositionMs > 0L) controller.seekTo(startPositionMs)
          controller.prepare()
          controller.play()
          scheduleVideoPrefetch(track)
          return@launch
        }

        val streamRes = resolveStreamCached(track.videoId, videoMode = videoMode, preferOpus = _state.value.preferOpus)
        val stream = streamRes.getOrElse { err ->
          _state.update {
            it.copy(
              isVideoMode = if (videoMode) false else it.isVideoMode,
              isResolvingStream = false,
              isBuffering = false,
              errorMessage = err.message ?: "Unable to resolve stream",
            )
          }
          return@launch
        }

        val streamUri = stream.hlsUrl?.takeIf { stream.isHls && it.isNotBlank() } ?: stream.url
        StreamHeaderRegistry.register(streamUri, stream.userAgent)

        val mediaItemBuilder =
          MediaItem.Builder()
            .setMediaId(track.videoId)
            .setUri(streamUri)
            .setMediaMetadata(metadata)

        if (stream.isHls || streamUri.contains(".m3u8", ignoreCase = true)) {
          mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        val streamDurationMs =
          ((stream.duration ?: track.duration ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)

        _state.update {
          it.copy(
            codecLabel = stream.codecLabel,
            isLive = stream.isLive,
            isOfflinePlayback = false,
            isResolvingStream = false,
            durationMs = streamDurationMs,
          )
        }

        controller.setMediaItem(mediaItemBuilder.build())
        if (startPositionMs > 0L) {
          controller.seekTo(startPositionMs)
        }
        controller.prepare()
        controller.play()

        if (!videoMode && !stream.isLive) {
          scheduleVideoPrefetch(track)
        }

        stream.tracking?.let { tracking ->
          schedulePlaybackTracking(track.videoId, tracking)
        }

        watchNextJob?.cancel()
        watchNextJob = launch {
          NativeCore.getWatchNext(track.videoId).onSuccess { next ->
            val currentId = _state.value.currentTrack?.videoId
            if (currentId == track.videoId) {
              val shouldAppendRadio = loadWatchNext && _state.value.autoplay && next.queue.isNotEmpty()
              _state.update { state ->
                val updatedQueue =
                  if (shouldAppendRadio) {
                    val upNext = next.queue.filterNot { it.videoId == track.videoId }
                    listOf(track) + upNext
                  } else {
                    state.queue
                  }
                val updatedIndex = if (shouldAppendRadio) 0 else state.currentIndex
                state.copy(
                  queue = updatedQueue,
                  currentIndex = updatedIndex,
                  lyricsBrowseId = next.lyricsId,
                  relatedBrowseId = next.relatedId,
                  commentsToken = next.commentsToken,
                )
              }
            }
          }
        }
      }
  }

  private fun schedulePlaybackTracking(videoId: String, tracking: PlaybackTracking) {
    trackingJob =
      scope.launch {
        delay(5_000L)
        if (_state.value.currentTrack?.videoId == videoId && _state.value.isPlaying) {
          val secs = (_state.value.positionMs / 1000.0).coerceAtLeast(5.0)
          NativeCore.reportPlayback(tracking, secs)
          NativeCore.syncRotatedCookies(appContext)
        }
      }
  }

  fun togglePlayPause() {
    val mc = mediaController ?: run {
      _state.value.currentTrack?.let { playTrack(it, _state.value.queue) }
      return
    }
    if (mc.isPlaying) {
      mc.pause()
    } else {
      mc.play()
    }
  }

  fun seekTo(positionMs: Long) {
    val target = positionMs.coerceAtLeast(0L)
    _state.update { it.copy(positionMs = target) }
    mediaController?.seekTo(target)
  }

  fun setVolume(volume: Float) {
    val clamped = volume.coerceIn(0f, 1f)
    _state.update { it.copy(volume = clamped) }
    mediaController?.volume = clamped
  }

  fun setPlaybackSpeed(speed: Float) {
    val clamped = speed.coerceIn(0.5f, 2.0f)
    _state.update { it.copy(playbackSpeed = clamped) }
    mediaController?.setPlaybackSpeed(clamped)
  }

  fun setVideoQuality(maxHeightOrNull: Int?) {
    _state.update { it.copy(selectedVideoMaxHeight = maxHeightOrNull) }
    mediaController?.let { applyVideoQualityToController(it, maxHeightOrNull) }
  }

  fun skipNext() {
    val s = _state.value
    val nextIdx = s.currentIndex + 1
    if (nextIdx in s.queue.indices) {
      playFromQueue(s.queue, nextIdx, startPositionMs = 0L, loadWatchNext = false, videoMode = s.isVideoMode)
    }
  }

  fun skipPrevious() {
    val s = _state.value
    if (s.positionMs > 4_000L) {
      seekTo(0L)
      return
    }
    val prevIdx = s.currentIndex - 1
    if (prevIdx in s.queue.indices) {
      playFromQueue(s.queue, prevIdx, startPositionMs = 0L, loadWatchNext = false, videoMode = s.isVideoMode)
    } else {
      seekTo(0L)
    }
  }

  fun setPreferences(autoplay: Boolean, preferOpus: Boolean) {
    _state.update { it.copy(autoplay = autoplay, preferOpus = preferOpus) }
  }

  fun clearError() {
    _state.update { it.copy(errorMessage = null) }
  }

  fun stopOnAppClosed() {
    resolveJob?.cancel()
    modeSwitchJob?.cancel()
    prefetchVideoJob?.cancel()
    releaseStagingPlayer()
    watchNextJob?.cancel()
    trackingJob?.cancel()
    stopTicker()
    mediaController?.run {
      playWhenReady = false
      stop()
    }
    _state.update {
      it.copy(
        isPlaying = false,
        isBuffering = false,
        isResolvingStream = false,
        isSwitchingMode = false,
      )
    }
  }

  private fun startTicker() {
    tickerJob?.cancel()
    tickerJob =
      scope.launch {
        while (isActive) {
          val mc = mediaController
          if (mc != null) {
            val dur =
              mc.duration.takeIf { it > 0 && it != C.TIME_UNSET }
                ?: _state.value.durationMs
            _state.update {
              it.copy(
                positionMs = mc.currentPosition.coerceAtLeast(0L),
                durationMs = dur,
              )
            }
          }
          delay(450L)
        }
      }
  }

  private fun stopTicker() {
    tickerJob?.cancel()
    tickerJob = null
  }

  companion object {
    @Volatile private var instance: PlayerController? = null

    fun get(context: Context): PlayerController {
      return instance ?: synchronized(this) {
        instance ?: PlayerController(context.applicationContext).also { instance = it }
      }
    }
  }
}

private suspend fun <T> awaitListenableFuture(context: Context, future: ListenableFuture<T>): T =
  suspendCancellableCoroutine { cont ->
    future.addListener(
      {
        try {
          cont.resume(future.get())
        } catch (t: Throwable) {
          cont.resumeWithException(t.cause ?: t)
        }
      },
      ContextCompat.getMainExecutor(context),
    )
  }
