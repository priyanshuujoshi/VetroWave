package me.priyanshu.vetrowave.desktop.state

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsTranslation
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.LibrarySort
import com.music.bitchord.ui.AppUiHost
import com.music.bitchord.ui.player.AudioOutputDevice
import com.music.bitchord.ui.player.AudioOutputKind
import com.music.bitchord.ui.player.CanvasVideoSpec
import com.music.bitchord.ui.player.LyricsRomanizationResult
import com.music.bitchord.ui.player.LyricsTranslationResult
import com.music.bitchord.ui.player.MusicVideoQualityUi
import com.music.bitchord.ui.player.OutputFormatUi
import com.music.bitchord.ui.player.PartyUi
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.SystemVolume
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.priyanshu.vetrowave.desktop.audio.DesktopAudioEngine
import me.priyanshu.vetrowave.desktop.video.DesktopVideoEngine

class DesktopAppUiHost : AppUiHost {
    override val swipeToPlayNext = MutableStateFlow(false)
    override val pinnedPlaylists = MutableStateFlow<List<String>>(emptyList())
    override val librarySort = MutableStateFlow(LibrarySort.DEFAULT)

    @Composable
    override fun downloadedIds(): Set<String> = emptySet()
}

class DesktopPlayerHost(
    private val engine: DesktopAudioEngine,
    private val onToast: (String) -> Unit,
    private val onOpenOutputPicker: () -> Unit,
) : PlayerHost {

    val videoEngine = DesktopVideoEngine(engine)

    override val settings = DesktopSettings.playerSettingsSource

    override val musicVideoSupported: Boolean get() = true

    override fun showsMusicVideoPicture(videoId: String): Boolean =
        !DesktopSettings.preferMusicOnly.value

    override val musicVideoAspect: StateFlow<Float> get() = videoEngine.aspect

    override val musicVideoQuality: StateFlow<MusicVideoQualityUi> get() = videoEngine.quality

    override fun setMusicVideoQuality(height: Int?) = videoEngine.setPreferredHeight(height)

    @Composable
    override fun MusicVideo(videoId: String, fit: Boolean, onRenderedChanged: (Boolean) -> Unit, modifier: Modifier) {
        val frame by videoEngine.currentFrame
        val renderedId by videoEngine.renderedVideoId.collectAsState()

        DisposableEffect(videoId) {
            videoEngine.attachSurface(videoId)
            onDispose {
                videoEngine.detachSurface(videoId)
                onRenderedChanged(false)
            }
        }

        val rendered = renderedId == videoId && frame != null
        LaunchedEffect(rendered, videoId) {
            onRenderedChanged(rendered)
        }

        val bitmap = frame
        if (rendered && bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                modifier = modifier,
            )
        }
    }

    override fun cachedCanvas(song: Song): CanvasArtwork? = null
    override suspend fun canvasFor(song: Song): CanvasArtwork? = null

    @Composable
    override fun CanvasVideo(spec: CanvasVideoSpec, modifier: Modifier) = Unit

    @Composable
    override fun rememberRemoteArtworkUrl(song: Song?): String? = song?.thumbnailUrl

    private val _volumeLevel = MutableStateFlow(DesktopSettings.volume.value)
    override val volume: SystemVolume = object : SystemVolume {
        override val level: StateFlow<Float> = _volumeLevel.asStateFlow()
        override fun set(level: Float) {
            val clamped = level.coerceIn(0f, 1f)
            _volumeLevel.value = clamped
            DesktopSettings.setVolume(clamped)
            engine.setVolume(clamped)
        }
        override fun refresh() {
            _volumeLevel.value = DesktopSettings.volume.value
        }
    }

    @Composable
    override fun rememberAudioOutputs(): List<AudioOutputDevice> {
        val active = DesktopSettings.selectedOutputDevice.value
        val devices = DesktopAudioEngine.availableOutputDevices()
        val list = buildList {
            add(
                AudioOutputDevice(
                    id = -1,
                    name = "System Default",
                    kind = AudioOutputKind.WIRED,
                    isActive = active.isNullOrBlank(),
                ),
            )
            devices.forEachIndexed { idx, name ->
                val kind = when {
                    name.contains("Bluetooth", ignoreCase = true) -> AudioOutputKind.BLUETOOTH
                    name.contains("USB", ignoreCase = true) -> AudioOutputKind.USB
                    name.contains("HDMI", ignoreCase = true) || name.contains("NVIDIA", ignoreCase = true) -> AudioOutputKind.HDMI
                    else -> AudioOutputKind.WIRED
                }
                add(AudioOutputDevice(id = idx, name = name, kind = kind, isActive = active == name))
            }
        }
        return list
    }

    @Composable
    override fun rememberOutputPicker(onOpen: () -> Unit): () -> Unit = {
        onOpen()
        onOpenOutputPicker()
    }

    override fun selectAudioOutput(id: Int?) {
        val devices = DesktopAudioEngine.availableOutputDevices()
        val picked = if (id == null || id < 0) null else devices.getOrNull(id)
        DesktopSettings.setSelectedOutputDevice(picked)
        engine.selectOutputDevice(picked)
        showMessage("Audio output: ${picked ?: "System Default"}")
    }

    override val outputFormat = MutableStateFlow(
        OutputFormatUi(summary = "48 kHz · 16-bit PCM Stereo", bitPerfect = false),
    )

    override val party = MutableStateFlow(PartyUi())

    override suspend fun translateLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsTranslationResult =
        when (val result = LyricsTranslation.translate(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.Result.Translated -> LyricsTranslationResult.Translated(result.lines)
            is LyricsTranslation.Result.SameLanguage -> LyricsTranslationResult.SameLanguage(result.language)
            LyricsTranslation.Result.Unavailable -> LyricsTranslationResult.Unavailable
        }

    override suspend fun romanizeLyrics(
        trackId: String,
        lines: List<LyricLine>,
        targetLanguageTag: String,
    ): LyricsRomanizationResult =
        when (val result = LyricsTranslation.romanize(trackId, lines, targetLanguageTag)) {
            is LyricsTranslation.RomanizationResult.Romanized -> LyricsRomanizationResult.Romanized(result.lines)
            LyricsTranslation.RomanizationResult.AlreadyRomanized -> LyricsRomanizationResult.AlreadyRomanized
            LyricsTranslation.RomanizationResult.Unavailable -> LyricsRomanizationResult.Unavailable
        }

    override fun showMessage(message: String) = onToast(message)

    @Composable
    override fun AudioPipelineDialog(hazeState: HazeState, isPlaying: Boolean, onDismiss: () -> Unit) = Unit
}
