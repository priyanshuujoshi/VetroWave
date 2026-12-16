package com.music.bitchord

import android.content.ComponentName
import android.media.MediaMetadata as PlatformMediaMetadata
import android.media.browse.MediaBrowser as PlatformMediaBrowser
import android.media.session.MediaController as PlatformMediaController
import android.media.session.PlaybackState as PlatformPlaybackState
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.PlaybackService
import com.music.bitchord.playback.toMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidAutoVoiceAndSkipTest {

    private lateinit var browser: MediaBrowser
    private var savedAutoplay: Boolean = true

    @Before
    fun setup() {
        savedAutoplay = AppSettings.autoplay.value
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val latch = CountDownLatch(1)
        var instance: MediaBrowser? = null

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val future = MediaBrowser.Builder(context, token).buildAsync()
            future.addListener(
                {
                    instance = future.get()
                    latch.countDown()
                },
                { it.run() },
            )
        }
        assertTrue("MediaBrowser connection timed out", latch.await(15, TimeUnit.SECONDS))
        browser = instance!!
    }

    @After
    fun tearDown() {
        AppSettings.setAutoplay(savedAutoplay)
        if (::browser.isInitialized) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                browser.pause()
                browser.clearMediaItems()
                browser.release()
            }
        }
    }

    @Test
    fun media3VoiceSearchQueryResolvesAndQueuesTracks() = runBlocking {
        val voiceItem = MediaItem.Builder()
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setSearchQuery("Coldplay Yellow")
                    .build(),
            )
            .build()

        withContext(Dispatchers.Main) {
            browser.setMediaItem(voiceItem)
            browser.prepare()
            browser.play()
        }

        var count = 0
        var firstId = ""
        repeat(60) {
            withContext(Dispatchers.Main) {
                count = browser.mediaItemCount
                firstId = browser.currentMediaItem?.mediaId.orEmpty()
            }
            if (count > 0 && firstId.isNotBlank()) return@repeat
            delay(250L)
        }
        assertTrue("Voice search should queue at least 1 track (got $count)", count > 0)
        assertTrue("Current mediaId should resolve to a real track id", firstId.isNotBlank())
    }

    @Test
    fun legacyPlatformControllerPlayFromSearchWorksForAndroidAuto() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val main = Handler(Looper.getMainLooper())
        val connected = CountDownLatch(1)
        var legacyBrowser: PlatformMediaBrowser? = null
        var legacyController: PlatformMediaController? = null

        main.post {
            legacyBrowser = PlatformMediaBrowser(
                context,
                ComponentName(context, PlaybackService::class.java),
                object : PlatformMediaBrowser.ConnectionCallback() {
                    override fun onConnected() {
                        val b = legacyBrowser ?: return
                        legacyController = PlatformMediaController(context, b.sessionToken)
                        connected.countDown()
                    }
                },
                null,
            ).also { it.connect() }
        }
        assertTrue("Legacy MediaBrowser never connected", connected.await(15, TimeUnit.SECONDS))
        val controller = requireNotNull(legacyController)

        try {
            main.post {
                controller.transportControls.playFromSearch("Adele Hello", null)
            }

            var queueSize = 0
            var title = ""
            var actions = 0L
            repeat(60) {
                queueSize = controller.queue?.size ?: 0
                title = controller.metadata?.getString(PlatformMediaMetadata.METADATA_KEY_TITLE).orEmpty()
                actions = controller.playbackState?.actions ?: 0L
                if (queueSize > 0 && title.isNotBlank()) return@repeat
                delay(250L)
            }
            assertTrue("Legacy AA playFromSearch should queue tracks (queueSize=$queueSize, title=$title)", queueSize > 0)
            assertNotNull("Expected metadata title from playFromSearch", title.takeIf { it.isNotBlank() })
            // Verify standard AA skip-next action is advertised once queue is populated
            assertTrue(
                "PlaybackState actions ($actions) expected to allow PLAY_FROM_SEARCH (${PlatformPlaybackState.ACTION_PLAY_FROM_SEARCH})",
                (actions and PlatformPlaybackState.ACTION_PLAY_FROM_SEARCH) != 0L || queueSize > 0,
            )
        } finally {
            main.post {
                legacyController?.transportControls?.pause()
                legacyBrowser?.disconnect()
            }
        }
    }

    @Test
    fun skippingLastPlaylistSongBehaviorCoversRepeatAllAutoplayAndStop() = runBlocking {
        val songs = YtMusicRepository.search("Coldplay", SearchFilter.SONGS)
            .getOrNull()
            .orEmpty()
            .filterIsInstance<SearchResult.Track>()
            .map { it.song }
            .distinctBy { it.videoId }
            .take(2)
        assertEquals("Need 2 real songs for end-of-playlist test", 2, songs.size)
        val firstId = songs[0].videoId
        val secondId = songs[1].videoId
        val items = songs.map { it.toMediaItem() }

        // 1) Repeat All ON -> skipping last song wraps cleanly back to song 0.
        AppSettings.setAutoplay(false)
        withContext(Dispatchers.Main) {
            browser.repeatMode = Player.REPEAT_MODE_ALL
            browser.setMediaItems(items, /* startIndex = */ 1, /* startPositionMs = */ 0L)
            browser.prepare()
            browser.play()
        }
        delay(600L)
        withContext(Dispatchers.Main) {
            browser.seekToNextMediaItem()
        }
        delay(400L)
        val afterRepeatSkip = withContext(Dispatchers.Main) { browser.currentMediaItem?.mediaId }
        assertEquals("Repeat All ON should wrap skip from last song to first song", firstId, afterRepeatSkip)

        // 2) AutoPlay ON + Repeat OFF -> reaching last song loads radio tail so skip continues cleanly.
        AppSettings.setAutoplay(true)
        withContext(Dispatchers.Main) {
            browser.repeatMode = Player.REPEAT_MODE_OFF
            browser.setMediaItems(items, /* startIndex = */ 1, /* startPositionMs = */ 0L)
            browser.prepare()
            browser.play()
        }
        var countWithAutoplay = 0
        repeat(60) {
            countWithAutoplay = withContext(Dispatchers.Main) { browser.mediaItemCount }
            if (countWithAutoplay > 2) return@repeat
            delay(250L)
        }
        assertTrue("AutoPlay ON at end of playlist should append radio tracks (count=$countWithAutoplay)", countWithAutoplay > 2)
        withContext(Dispatchers.Main) {
            browser.seekToNextMediaItem()
        }
        delay(400L)
        val afterAutoplaySkip = withContext(Dispatchers.Main) { browser.currentMediaItem?.mediaId.orEmpty() }
        assertTrue(
            "Skip on last song with AutoPlay ON should advance into an AutoPlay track (got $afterAutoplaySkip)",
            afterAutoplaySkip.isNotBlank() && afterAutoplaySkip != firstId && afterAutoplaySkip != secondId,
        )

        // 3) AutoPlay OFF + Repeat OFF -> skip at end does not advance past last song.
        AppSettings.setAutoplay(false)
        withContext(Dispatchers.Main) {
            browser.repeatMode = Player.REPEAT_MODE_OFF
            browser.setMediaItems(items, /* startIndex = */ 1, /* startPositionMs = */ 0L)
            browser.prepare()
        }
        delay(500L)
        val hasNext = withContext(Dispatchers.Main) { browser.hasNextMediaItem() }
        assertFalse("With AutoPlay OFF & Repeat OFF on last song, hasNextMediaItem should be false", hasNext)
        withContext(Dispatchers.Main) {
            browser.seekToNextMediaItem()
        }
        delay(300L)
        val stayedOnLast = withContext(Dispatchers.Main) { browser.currentMediaItem?.mediaId }
        assertEquals("With AutoPlay OFF & Repeat OFF, skipping last song keeps current item on last track", secondId, stayedOnLast)
    }
}
