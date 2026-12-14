package me.kasvith.ytms.android.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.io.File
import me.kasvith.ytms.android.MainActivity

@OptIn(UnstableApi::class)
object StreamCacheProvider {
  @Volatile private var cache: SimpleCache? = null

  fun getCache(context: Context): SimpleCache {
    return cache ?: synchronized(this) {
      cache ?: run {
        val dir = File(context.applicationContext.cacheDir, "media_stream_cache").apply { mkdirs() }
        SimpleCache(
          dir,
          LeastRecentlyUsedCacheEvictor(96L * 1024L * 1024L),
          StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it }
      }
    }
  }

  fun mediaSourceDataSourceFactory(context: Context): DataSource.Factory {
    val baseHttpFactory =
      DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(20_000)

    val resolvingFactory =
      ResolvingDataSource.Factory(baseHttpFactory) { dataSpec ->
        val ua = StreamHeaderRegistry.userAgentFor(dataSpec.uri.toString())
        if (ua != null) {
          dataSpec.buildUpon()
            .setHttpRequestHeaders(mapOf("User-Agent" to ua))
            .build()
        } else {
          dataSpec
        }
      }

    val cacheFactory =
      CacheDataSource.Factory()
        .setCache(getCache(context))
        .setUpstreamDataSourceFactory(resolvingFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    return DefaultDataSource.Factory(context.applicationContext, cacheFactory)
  }
}

class PlaybackService : MediaSessionService() {
  private var mediaSession: MediaSession? = null

  @OptIn(UnstableApi::class)
  override fun onCreate() {
    super.onCreate()

    val mediaDataSourceFactory = StreamCacheProvider.mediaSourceDataSourceFactory(this)

    val audioAttributes =
      AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    val exoPlayer =
      ExoPlayer.Builder(this)
        .setMediaSourceFactory(DefaultMediaSourceFactory(mediaDataSourceFactory))
        .setAudioAttributes(audioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .build()

    // Forward lockscreen / notification / Bluetooth Next & Previous commands to our lazy-resolving queue.
    val forwardingPlayer =
      object : ForwardingPlayer(exoPlayer) {
        override fun getAvailableCommands(): Player.Commands {
          return super.getAvailableCommands()
            .buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
          return when (command) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
            else -> super.isCommandAvailable(command)
          }
        }

        override fun hasNextMediaItem(): Boolean =
          PlayerController.get(this@PlaybackService).hasNext()

        override fun hasPreviousMediaItem(): Boolean = true

        override fun seekToNext() {
          PlayerController.get(this@PlaybackService).skipNext()
        }

        override fun seekToNextMediaItem() {
          PlayerController.get(this@PlaybackService).skipNext()
        }

        override fun seekToPrevious() {
          PlayerController.get(this@PlaybackService).skipPrevious()
        }

        override fun seekToPreviousMediaItem() {
          PlayerController.get(this@PlaybackService).skipPrevious()
        }
      }

    val launchIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val sessionActivity =
      PendingIntent.getActivity(
        this,
        0,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    mediaSession =
      MediaSession.Builder(this, forwardingPlayer)
        .setSessionActivity(sessionActivity)
        .build()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  override fun onTaskRemoved(rootIntent: Intent?) {
    PlayerController.get(this).stopOnAppClosed()
    mediaSession?.player?.run {
      playWhenReady = false
      stop()
    }
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    mediaSession?.run {
      player.release()
      release()
    }
    mediaSession = null
    super.onDestroy()
  }
}
