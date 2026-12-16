package me.priyanshu.vetrowave.desktop.state

import com.music.bitchord.data.innertube.InnerTubeXResolver
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.settings.ArtworkStyle
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.GlassStyle
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.MixBlend
import com.music.bitchord.data.settings.MixTransitionView
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.settings.SeekbarStyle
import com.music.bitchord.data.settings.SmartAnalysis
import com.music.bitchord.data.settings.TransitionWindow
import com.music.bitchord.data.settings.VetroThemePreset
import com.music.bitchord.ui.player.AutoMixArtworkPreferences
import com.music.bitchord.ui.player.KaraokeMix
import com.music.bitchord.ui.player.KaraokeStatus
import com.music.bitchord.ui.player.KaraokeStem
import com.music.bitchord.ui.player.PlayerSettingsSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Properties

enum class DesktopThemeMode { DARK, LIGHT, SYSTEM }

enum class DesktopAppFont(val label: String, val subtitle: String) {
    SF_PRO("SF Pro Display", "Crisp weight-calibrated Apple Music typography"),
    LEGACY("SF Pro Legacy", "Tight heavy original display cut"),
}

/** Desktop brand logo presets selectable in Settings → Appearance. */
enum class DesktopLogo(
    val title: String,
    val subtitle: String,
    val resourceName: String,
) {
    MINIMAL("Minimal", "Plain obsidian badge with crisp white V", "logo_minimal.png"),
    OG_GRADIENT("OG Gradient", "Original VetroWave aura gradient logo", "logo_og.png"),
    NOTHING_MATRIX("Nothing Matrix", "Dot-matrix V glyph with Nothing red pulse dot", "logo_nothing.png"),
    MONOCHROME("Monochrome", "Crisp light surface with dark V", "logo_monochrome.png"),
    CRIMSON_GLASS("Crimson Glass", "Single-color crimson squircle with frosted V", "logo_crimson.png"),
}

@Serializable
data class PersistedDesktopSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String? = null,
    val durationText: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val albumName: String? = null,
    val isVideo: Boolean = false,
)

@Serializable
data class PersistedLastSession(
    val queue: List<PersistedDesktopSong> = emptyList(),
    val queueIndex: Int = -1,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

@Serializable
data class PersistedDesktopConfig(
    val userName: String = "",
    val onboardingComplete: Boolean = false,
    val signInBannerDismissed: Boolean = false,
    val cookie: String? = null,
    val themeMode: String = DesktopThemeMode.DARK.name,
    val vetroThemePreset: String = VetroThemePreset.EMBER_SPECTRUM.name,
    val glassStyle: String = GlassStyle.CLEAR.name,
    val desktopLogo: String = DesktopLogo.MINIMAL.name,
    val appFont: String = DesktopAppFont.SF_PRO.name,
    val accentColorArgb: Long = 0xFF0A84FFL,
    val liquidGlass: Boolean = true,
    val glassPerformance: Boolean = false,
    val progressiveBlur: Boolean = true,
    val fullBleedDetailArtwork: Boolean = true,
    val animatedCanvas: Boolean = true,
    val disableArtistVideo: Boolean = false,
    val signatureApiEnabled: Boolean = true,
    val followAlbumArt: Boolean = false,
    val customThemeIsDark: Boolean = true,
    val customPrimaryArgb: Long = 0xFFF97316L,
    val customSecondaryArgb: Long = 0xFF4F46E5L,
    val customBackdropArgb: Long = 0xFF0D2244L,
    val playerTheme: String = PlayerTheme.DEFAULT.name,
    val artworkStyle: String = ArtworkStyle.IMMERSIVE.name,
    val seekbarStyle: String = SeekbarStyle.STANDARD.name,
    val preferMusicOnly: Boolean = true,
    val autoplay: Boolean = true,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = 0,
    val normalizeLoudness: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val eqEnabled: Boolean = false,
    val eqBandsDb: List<Float> = List(10) { 0f },
    val volume: Float = 0.85f,
    val selectedOutputDevice: String? = null,
    val syncedLyrics: Boolean = true,
    val lyricsBlur: Boolean = true,
    val lyricsOffsetMs: Int = 0,
    val translationLanguage: String = "",
    val lyricsSources: List<String> = LyricsSource.offered.map { it.name },
    val audioQuality: String = AudioQuality.HIGH.name,
    val showNerdStats: Boolean = false,
    val hideVolumeBar: Boolean = false,
    val albumArtOnlyMode: Boolean = false,
    val hidePlayerHandle: Boolean = false,
    val showTotalDuration: Boolean = false,
    val hideLyricsPreview: Boolean = false,
    val showQueueHistory: Boolean = true,
    val showBestPart: Boolean = true,
    val sleepTimerFadeOut: Boolean = true,
    val taskbarControlsEnabled: Boolean = true,
    val miniPlayerAlwaysOnTop: Boolean = true,
    val disableBlendEffects: Boolean = false,
    val reduceAnimation: Boolean = false,
    val reduceDynamicBlur: Boolean = false,
    val explicitContentFilter: Boolean = false,
    val directStreamWifiOnly: Boolean = true,
    val meteredConnection: Boolean = false,
    val skipSilence: Boolean = false,
    val smartFadeEnabled: Boolean = false,
    val youtubePremiumAudio: Boolean = false,
    val spotifyCanvasEnabled: Boolean = true,
    val stopOnExit: Boolean = true,
    val downloadQuality: String = AudioQuality.HIGH.name,
    val proxyEnabled: Boolean = false,
    val proxyHost: String = "",
    val proxyPort: Int = 8080,
    val appLanguage: String = "System Default",
    val localMusicFolders: List<String> = emptyList(),
)

/**
 * Persistent preferences store under `%USERPROFILE%\.vetrowave\` and bridge into
 * `:sharedUi`'s [PlayerSettingsSource].
 */
object DesktopSettings {
    val homeDir: File = File(System.getProperty("user.home"), ".vetrowave").apply { mkdirs() }
    private val configFile = File(homeDir, "desktop-settings.json")
    private val lastSessionFile = File(homeDir, "desktop-last-session.json")
    private val xPropsFile = File(homeDir, "innertubex.properties")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private var persisted: PersistedDesktopConfig = loadFromDisk()

    val userName = MutableStateFlow(persisted.userName)
    val onboardingComplete = MutableStateFlow(persisted.onboardingComplete)
    val signInBannerDismissed = MutableStateFlow(persisted.signInBannerDismissed)
    val themeMode = MutableStateFlow(parseEnum(persisted.themeMode, DesktopThemeMode.DARK))
    val vetroThemePreset = MutableStateFlow(parseEnum(persisted.vetroThemePreset, VetroThemePreset.EMBER_SPECTRUM))
    val glassStyle = MutableStateFlow(parseEnum(persisted.glassStyle, GlassStyle.CLEAR))
    val desktopLogo = MutableStateFlow(parseEnum(persisted.desktopLogo, DesktopLogo.MINIMAL))
    val appFont = MutableStateFlow(parseEnum(persisted.appFont, DesktopAppFont.SF_PRO))
    val accentColorArgb = MutableStateFlow(persisted.accentColorArgb)
    val liquidGlass = MutableStateFlow(persisted.liquidGlass)
    val glassPerformance = MutableStateFlow(persisted.glassPerformance)
    val progressiveBlur = MutableStateFlow(persisted.progressiveBlur)
    val fullBleedDetailArtwork = MutableStateFlow(persisted.fullBleedDetailArtwork)
    val animatedCanvas = MutableStateFlow(persisted.animatedCanvas)
    val disableArtistVideo = MutableStateFlow(persisted.disableArtistVideo)
    val signatureApiEnabled = MutableStateFlow(persisted.signatureApiEnabled)
    val followAlbumArt = MutableStateFlow(persisted.followAlbumArt)
    val customThemeIsDark = MutableStateFlow(persisted.customThemeIsDark)
    val customPrimaryArgb = MutableStateFlow(persisted.customPrimaryArgb)
    val customSecondaryArgb = MutableStateFlow(persisted.customSecondaryArgb)
    val customBackdropArgb = MutableStateFlow(persisted.customBackdropArgb)

    val playerTheme = MutableStateFlow(parseEnum(persisted.playerTheme, PlayerTheme.DEFAULT))
    val artworkStyle = MutableStateFlow(parseEnum(persisted.artworkStyle, ArtworkStyle.IMMERSIVE))
    val seekbarStyle = MutableStateFlow(parseEnum(persisted.seekbarStyle, SeekbarStyle.STANDARD))
    val fullBleedArtwork = MutableStateFlow(artworkStyle.value == ArtworkStyle.IMMERSIVE)

    val preferMusicOnly = MutableStateFlow(persisted.preferMusicOnly)
    val autoplay = MutableStateFlow(persisted.autoplay)
    val shuffleEnabled = MutableStateFlow(persisted.shuffleEnabled)
    val repeatMode = MutableStateFlow(persisted.repeatMode)
    val normalizeLoudness = MutableStateFlow(persisted.normalizeLoudness)
    val crossfadeSeconds = MutableStateFlow(persisted.crossfadeSeconds.coerceIn(0, 12))
    val eqEnabled = MutableStateFlow(persisted.eqEnabled)
    val eqBandsDb = MutableStateFlow(persisted.eqBandsDb.takeIf { it.size == 10 } ?: List(10) { 0f })
    val volume = MutableStateFlow(persisted.volume.coerceIn(0f, 1f))
    val selectedOutputDevice = MutableStateFlow(persisted.selectedOutputDevice)

    val syncedLyrics = MutableStateFlow(persisted.syncedLyrics)
    val lyricsBlur = MutableStateFlow(persisted.lyricsBlur)
    val lyricsOffsetMs = MutableStateFlow(persisted.lyricsOffsetMs)
    val translationLanguage = MutableStateFlow(persisted.translationLanguage)
    val lyricsSourceOrder = MutableStateFlow(
        persisted.lyricsSources
            .mapNotNull { runCatching { LyricsSource.valueOf(it) }.getOrNull() }
            .ifEmpty { LyricsSource.offered },
    )
    val audioQuality = MutableStateFlow(parseEnum(persisted.audioQuality, AudioQuality.HIGH))
    val showNerdStats = MutableStateFlow(persisted.showNerdStats)
    val hideVolumeBar = MutableStateFlow(persisted.hideVolumeBar)
    val albumArtOnlyMode = MutableStateFlow(persisted.albumArtOnlyMode)
    val hidePlayerHandle = MutableStateFlow(persisted.hidePlayerHandle)
    val showTotalDuration = MutableStateFlow(persisted.showTotalDuration)
    val hideLyricsPreview = MutableStateFlow(persisted.hideLyricsPreview)
    val showQueueHistory = MutableStateFlow(persisted.showQueueHistory)
    val showBestPart = MutableStateFlow(persisted.showBestPart)
    val sleepTimerFadeOut = MutableStateFlow(persisted.sleepTimerFadeOut)
    val taskbarControlsEnabled = MutableStateFlow(persisted.taskbarControlsEnabled)
    val miniPlayerAlwaysOnTop = MutableStateFlow(persisted.miniPlayerAlwaysOnTop)
    val disableBlendEffects = MutableStateFlow(persisted.disableBlendEffects)
    val reduceAnimation = MutableStateFlow(persisted.reduceAnimation)
    val reduceDynamicBlur = MutableStateFlow(persisted.reduceDynamicBlur)
    val explicitContentFilter = MutableStateFlow(persisted.explicitContentFilter)
    val directStreamWifiOnly = MutableStateFlow(persisted.directStreamWifiOnly)
    val meteredConnection = MutableStateFlow(persisted.meteredConnection)
    val skipSilence = MutableStateFlow(persisted.skipSilence)
    val smartFadeEnabled = MutableStateFlow(persisted.smartFadeEnabled)
    val youtubePremiumAudio = MutableStateFlow(persisted.youtubePremiumAudio)
    val spotifyCanvasEnabled = MutableStateFlow(persisted.spotifyCanvasEnabled)
    val stopOnExit = MutableStateFlow(persisted.stopOnExit)
    val downloadQuality = MutableStateFlow(parseEnum(persisted.downloadQuality, AudioQuality.HIGH))
    val proxyEnabled = MutableStateFlow(persisted.proxyEnabled)
    val proxyHost = MutableStateFlow(persisted.proxyHost)
    val proxyPort = MutableStateFlow(persisted.proxyPort)
    val appLanguage = MutableStateFlow(persisted.appLanguage)
    val localMusicFolders = MutableStateFlow(persisted.localMusicFolders)

    fun savedCookie(): String? = persisted.cookie?.takeIf { it.isNotBlank() }

    fun setUserName(value: String) = update {
        userName.value = value.trim()
        it.copy(userName = userName.value)
    }

    fun setOnboardingComplete(done: Boolean) = update {
        onboardingComplete.value = done
        it.copy(onboardingComplete = done)
    }

    fun dismissSignInBanner() = update {
        signInBannerDismissed.value = true
        it.copy(signInBannerDismissed = true)
    }

    fun setCookie(cookie: String?) = update {
        it.copy(cookie = cookie?.takeIf { raw -> raw.isNotBlank() })
    }

    fun setThemeMode(mode: DesktopThemeMode) = update {
        themeMode.value = mode
        it.copy(themeMode = mode.name)
    }

    fun setVetroThemePreset(preset: VetroThemePreset) = update {
        vetroThemePreset.value = preset
        it.copy(vetroThemePreset = preset.name)
    }

    fun setGlassStyle(style: GlassStyle) = update {
        glassStyle.value = style
        it.copy(glassStyle = style.name)
    }

    fun setDesktopLogo(logo: DesktopLogo) = update {
        desktopLogo.value = logo
        it.copy(desktopLogo = logo.name)
    }

    fun setAppFont(font: DesktopAppFont) = update {
        appFont.value = font
        it.copy(appFont = font.name)
    }

    fun setAccentColorArgb(argb: Long) = update {
        accentColorArgb.value = argb
        it.copy(accentColorArgb = argb)
    }

    fun setLiquidGlass(enabled: Boolean) = update {
        liquidGlass.value = enabled
        it.copy(liquidGlass = enabled)
    }

    fun setGlassPerformance(enabled: Boolean) = update {
        glassPerformance.value = enabled
        it.copy(glassPerformance = enabled)
    }

    fun setProgressiveBlur(enabled: Boolean) = update {
        progressiveBlur.value = enabled
        it.copy(progressiveBlur = enabled)
    }

    fun setFullBleedDetailArtwork(enabled: Boolean) = update {
        fullBleedDetailArtwork.value = enabled
        it.copy(fullBleedDetailArtwork = enabled)
    }

    fun setAnimatedCanvas(enabled: Boolean) = update {
        animatedCanvas.value = enabled
        it.copy(animatedCanvas = enabled)
    }

    fun setDisableArtistVideo(disabled: Boolean) = update {
        disableArtistVideo.value = disabled
        it.copy(disableArtistVideo = disabled)
    }

    fun setSignatureApiEnabled(enabled: Boolean) = update {
        signatureApiEnabled.value = enabled
        it.copy(signatureApiEnabled = enabled)
    }

    fun setFollowAlbumArt(follow: Boolean) = update {
        followAlbumArt.value = follow
        it.copy(followAlbumArt = follow)
    }

    fun setCustomTheme(isDark: Boolean, primary: Long, secondary: Long, backdrop: Long) = update {
        customThemeIsDark.value = isDark
        customPrimaryArgb.value = primary
        customSecondaryArgb.value = secondary
        customBackdropArgb.value = backdrop
        vetroThemePreset.value = VetroThemePreset.CUSTOM
        themeMode.value = if (isDark) DesktopThemeMode.DARK else DesktopThemeMode.LIGHT
        it.copy(
            vetroThemePreset = VetroThemePreset.CUSTOM.name,
            themeMode = themeMode.value.name,
            customThemeIsDark = isDark,
            customPrimaryArgb = primary,
            customSecondaryArgb = secondary,
            customBackdropArgb = backdrop,
        )
    }

    fun setPlayerTheme(value: PlayerTheme) = update {
        playerTheme.value = value
        it.copy(playerTheme = value.name)
    }

    fun setArtworkStyle(value: ArtworkStyle) = update {
        artworkStyle.value = value
        fullBleedArtwork.value = value == ArtworkStyle.IMMERSIVE
        it.copy(artworkStyle = value.name)
    }

    fun setSeekbarStyle(value: SeekbarStyle) = update {
        seekbarStyle.value = value
        it.copy(seekbarStyle = value.name)
    }

    fun setPreferMusicOnly(value: Boolean) = update {
        preferMusicOnly.value = value
        it.copy(preferMusicOnly = value)
    }

    fun setAutoplay(value: Boolean) = update {
        autoplay.value = value
        it.copy(autoplay = value)
    }

    fun setShuffleEnabled(value: Boolean) = update {
        shuffleEnabled.value = value
        it.copy(shuffleEnabled = value)
    }

    fun setRepeatMode(value: Int) = update {
        repeatMode.value = value
        it.copy(repeatMode = value)
    }

    fun setNormalizeLoudness(value: Boolean) = update {
        normalizeLoudness.value = value
        it.copy(normalizeLoudness = value)
    }

    fun setCrossfadeSeconds(value: Int) = update {
        val clamped = value.coerceIn(0, 12)
        crossfadeSeconds.value = clamped
        it.copy(crossfadeSeconds = clamped)
    }

    fun setEqEnabled(value: Boolean) = update {
        eqEnabled.value = value
        it.copy(eqEnabled = value)
    }

    fun setEqBands(bands: List<Float>) = update {
        val sanitized = bands.take(10).let { b -> if (b.size == 10) b.map { v -> v.coerceIn(-12f, 12f) } else List(10) { 0f } }
        eqBandsDb.value = sanitized
        it.copy(eqBandsDb = sanitized)
    }

    fun setVolume(value: Float) = update {
        val clamped = value.coerceIn(0f, 1f)
        volume.value = clamped
        it.copy(volume = clamped)
    }

    fun setSelectedOutputDevice(name: String?) = update {
        selectedOutputDevice.value = name
        it.copy(selectedOutputDevice = name)
    }

    fun setLyricsOffsetMs(value: Int) = update {
        val clamped = value.coerceIn(-5000, 5000)
        lyricsOffsetMs.value = clamped
        it.copy(lyricsOffsetMs = clamped)
    }

    fun setLyricsSourceOrder(order: List<LyricsSource>) = update {
        val list = order.distinct().ifEmpty { LyricsSource.offered }
        lyricsSourceOrder.value = list
        it.copy(lyricsSources = list.map { s -> s.name })
    }

    fun setTranslationLanguage(tag: String) = update {
        translationLanguage.value = tag
        it.copy(translationLanguage = tag)
    }

    fun setSyncedLyrics(value: Boolean) = update {
        syncedLyrics.value = value
        it.copy(syncedLyrics = value)
    }

    fun setLyricsBlur(value: Boolean) = update {
        lyricsBlur.value = value
        it.copy(lyricsBlur = value)
    }

    fun setAudioQuality(q: AudioQuality) = update {
        audioQuality.value = q
        it.copy(audioQuality = q.name)
    }

    fun setShowNerdStats(value: Boolean) = update {
        showNerdStats.value = value
        it.copy(showNerdStats = value)
    }

    fun setHideVolumeBar(value: Boolean) = update {
        hideVolumeBar.value = value
        it.copy(hideVolumeBar = value)
    }

    fun setAlbumArtOnlyMode(value: Boolean) = update {
        albumArtOnlyMode.value = value
        it.copy(albumArtOnlyMode = value)
    }

    fun setHidePlayerHandle(value: Boolean) = update {
        hidePlayerHandle.value = value
        it.copy(hidePlayerHandle = value)
    }

    fun setShowTotalDuration(value: Boolean) = update {
        showTotalDuration.value = value
        it.copy(showTotalDuration = value)
    }

    fun setHideLyricsPreview(value: Boolean) = update {
        hideLyricsPreview.value = value
        it.copy(hideLyricsPreview = value)
    }

    fun setShowQueueHistory(value: Boolean) = update {
        showQueueHistory.value = value
        it.copy(showQueueHistory = value)
    }

    fun setShowBestPart(value: Boolean) = update {
        showBestPart.value = value
        it.copy(showBestPart = value)
    }

    fun setSleepTimerFadeOut(value: Boolean) = update {
        sleepTimerFadeOut.value = value
        it.copy(sleepTimerFadeOut = value)
    }

    fun setTaskbarControlsEnabled(value: Boolean) = update {
        taskbarControlsEnabled.value = value
        it.copy(taskbarControlsEnabled = value)
    }

    fun setMiniPlayerAlwaysOnTop(value: Boolean) = update {
        miniPlayerAlwaysOnTop.value = value
        it.copy(miniPlayerAlwaysOnTop = value)
    }

    fun setDisableBlendEffects(value: Boolean) = update {
        disableBlendEffects.value = value
        it.copy(disableBlendEffects = value)
    }

    fun setExplicitContentFilter(value: Boolean) = update {
        explicitContentFilter.value = value
        it.copy(explicitContentFilter = value)
    }

    fun setDirectStreamWifiOnly(value: Boolean) = update {
        directStreamWifiOnly.value = value
        it.copy(directStreamWifiOnly = value)
    }

    fun setMeteredConnection(value: Boolean) = update {
        meteredConnection.value = value
        it.copy(meteredConnection = value)
    }

    fun setSkipSilence(value: Boolean) = update {
        skipSilence.value = value
        it.copy(skipSilence = value)
    }

    fun setSmartFadeEnabled(value: Boolean) = update {
        smartFadeEnabled.value = value
        it.copy(smartFadeEnabled = value)
    }

    fun setYoutubePremiumAudio(value: Boolean) = update {
        youtubePremiumAudio.value = value
        it.copy(youtubePremiumAudio = value)
    }

    fun setSpotifyCanvasEnabled(value: Boolean) = update {
        spotifyCanvasEnabled.value = value
        it.copy(spotifyCanvasEnabled = value)
    }

    fun setStopOnExit(value: Boolean) = update {
        stopOnExit.value = value
        it.copy(stopOnExit = value)
    }

    fun setDownloadQuality(q: AudioQuality) = update {
        downloadQuality.value = q
        it.copy(downloadQuality = q.name)
    }

    fun setProxy(enabled: Boolean, host: String, port: Int) = update {
        proxyEnabled.value = enabled
        proxyHost.value = host.trim()
        proxyPort.value = port.coerceIn(1, 65535)
        it.copy(proxyEnabled = enabled, proxyHost = proxyHost.value, proxyPort = proxyPort.value)
    }

    fun setAppLanguage(lang: String) = update {
        appLanguage.value = lang
        it.copy(appLanguage = lang)
    }

    fun addLocalMusicFolder(path: String) = update {
        val clean = path.trim()
        val updated = if (clean.isBlank()) it.localMusicFolders else (it.localMusicFolders + clean).distinct()
        localMusicFolders.value = updated
        it.copy(localMusicFolders = updated)
    }

    fun removeLocalMusicFolder(path: String) = update {
        val updated = it.localMusicFolders.filterNot { p -> p == path }
        localMusicFolders.value = updated
        it.copy(localMusicFolders = updated)
    }

    fun exportConfigJson(): String = json.encodeToString(persisted)

    fun importConfigJson(raw: String): Boolean {
        val parsed = runCatching { json.decodeFromString<PersistedDesktopConfig>(raw) }.getOrNull() ?: return false
        persisted = parsed
        runCatching { configFile.writeText(json.encodeToString(parsed)) }
        userName.value = parsed.userName
        themeMode.value = parseEnum(parsed.themeMode, DesktopThemeMode.DARK)
        vetroThemePreset.value = parseEnum(parsed.vetroThemePreset, VetroThemePreset.EMBER_SPECTRUM)
        glassStyle.value = parseEnum(parsed.glassStyle, GlassStyle.CLEAR)
        desktopLogo.value = parseEnum(parsed.desktopLogo, DesktopLogo.MINIMAL)
        appFont.value = parseEnum(parsed.appFont, DesktopAppFont.SF_PRO)
        accentColorArgb.value = parsed.accentColorArgb
        liquidGlass.value = parsed.liquidGlass
        glassPerformance.value = parsed.glassPerformance
        progressiveBlur.value = parsed.progressiveBlur
        fullBleedDetailArtwork.value = parsed.fullBleedDetailArtwork
        animatedCanvas.value = parsed.animatedCanvas
        disableArtistVideo.value = parsed.disableArtistVideo
        signatureApiEnabled.value = parsed.signatureApiEnabled
        followAlbumArt.value = parsed.followAlbumArt
        customThemeIsDark.value = parsed.customThemeIsDark
        customPrimaryArgb.value = parsed.customPrimaryArgb
        customSecondaryArgb.value = parsed.customSecondaryArgb
        customBackdropArgb.value = parsed.customBackdropArgb
        artworkStyle.value = parseEnum(parsed.artworkStyle, ArtworkStyle.IMMERSIVE)
        fullBleedArtwork.value = artworkStyle.value == ArtworkStyle.IMMERSIVE
        seekbarStyle.value = parseEnum(parsed.seekbarStyle, SeekbarStyle.STANDARD)
        preferMusicOnly.value = parsed.preferMusicOnly
        autoplay.value = parsed.autoplay
        normalizeLoudness.value = parsed.normalizeLoudness
        crossfadeSeconds.value = parsed.crossfadeSeconds.coerceIn(0, 12)
        eqEnabled.value = parsed.eqEnabled
        eqBandsDb.value = parsed.eqBandsDb.takeIf { it.size == 10 } ?: List(10) { 0f }
        syncedLyrics.value = parsed.syncedLyrics
        lyricsBlur.value = parsed.lyricsBlur
        lyricsOffsetMs.value = parsed.lyricsOffsetMs
        translationLanguage.value = parsed.translationLanguage
        showNerdStats.value = parsed.showNerdStats
        hideVolumeBar.value = parsed.hideVolumeBar
        albumArtOnlyMode.value = parsed.albumArtOnlyMode
        hidePlayerHandle.value = parsed.hidePlayerHandle
        showTotalDuration.value = parsed.showTotalDuration
        hideLyricsPreview.value = parsed.hideLyricsPreview
        showQueueHistory.value = parsed.showQueueHistory
        showBestPart.value = parsed.showBestPart
        taskbarControlsEnabled.value = parsed.taskbarControlsEnabled
        miniPlayerAlwaysOnTop.value = parsed.miniPlayerAlwaysOnTop
        disableBlendEffects.value = parsed.disableBlendEffects
        reduceAnimation.value = parsed.reduceAnimation
        reduceDynamicBlur.value = parsed.reduceDynamicBlur
        return true
    }

    fun clearSavedPlaybackSession() {
        runCatching { if (lastSessionFile.exists()) lastSessionFile.delete() }
    }

    fun setReduceAnimation(value: Boolean) = update {
        reduceAnimation.value = value
        it.copy(reduceAnimation = value)
    }

    fun setReduceDynamicBlur(value: Boolean) = update {
        reduceDynamicBlur.value = value
        it.copy(reduceDynamicBlur = value)
    }

    /** InnerTubeX solver config store backed by `~/.vetrowave/innertubex.properties`. */
    val innerTubeXStore: InnerTubeXResolver.ConfigStore = object : InnerTubeXResolver.ConfigStore {
        private val props = Properties().apply {
            if (xPropsFile.isFile) runCatching { xPropsFile.inputStream().use(::load) }
        }

        @Synchronized
        override fun getString(key: String): String? = props.getProperty(key)

        @Synchronized
        override fun getLong(key: String): Long? = props.getProperty(key)?.toLongOrNull()

        @Synchronized
        override fun putString(key: String, value: String) {
            props.setProperty(key, value)
            saveProps()
        }

        @Synchronized
        override fun putLong(key: String, value: Long) {
            props.setProperty(key, value.toString())
            saveProps()
        }

        private fun saveProps() {
            runCatching { xPropsFile.outputStream().use { props.store(it, "VetroWave InnerTubeX Cache") } }
        }
    }

    val playerSettingsSource: PlayerSettingsSource = object : PlayerSettingsSource {
        override val animatedCanvas = DesktopSettings.animatedCanvas
        override val disableArtistVideo = DesktopSettings.disableArtistVideo
        override val audioQualityCellular = audioQuality
        override val audioQualityWifi = audioQuality
        override val canvasOverCellular = MutableStateFlow(false)
        override val fullBleedArtwork = DesktopSettings.fullBleedArtwork
        override val showTotalDuration = DesktopSettings.showTotalDuration
        override val hideSongStatus = MutableStateFlow(false)
        override val hideLyricsPreview = DesktopSettings.hideLyricsPreview
        override val showQueueHistory = DesktopSettings.showQueueHistory
        override val hideVolumeBar = DesktopSettings.hideVolumeBar
        override val albumArtOnlyMode = DesktopSettings.albumArtOnlyMode
        override val hidePlayerHandle = DesktopSettings.hidePlayerHandle
        override val hideStatusBar = MutableStateFlow(false)
        override val lastPlayerScreen = MutableStateFlow(LastPlayerScreen.MAIN)
        override val playerTheme = DesktopSettings.playerTheme
        override val seekbarStyle: StateFlow<SeekbarStyle> = DesktopSettings.seekbarStyle
        override val artworkStyle: StateFlow<ArtworkStyle> = DesktopSettings.artworkStyle
        override val lyricsBlur = DesktopSettings.lyricsBlur
        override val lyricsOffsetMs = DesktopSettings.lyricsOffsetMs
        override val lyricsSourceOrder = DesktopSettings.lyricsSourceOrder
        override val meteredConnection = MutableStateFlow<Boolean?>(false)
        override val streamCeilingOverride = MutableStateFlow<AudioQuality?>(null)
        override val preferUsbDac = MutableStateFlow(false)
        override val disableSpotifyCanvas = MutableStateFlow(true)
        override val prioritizeSpotifyCanvas = MutableStateFlow(false)
        override val reduceAnimation = DesktopSettings.reduceAnimation
        override val reduceDynamicBlur = DesktopSettings.reduceDynamicBlur
        override val disableBlendEffects = DesktopSettings.disableBlendEffects
        override val showNerdStats = DesktopSettings.showNerdStats
        override val showBestPart = DesktopSettings.showBestPart
        override val showListenTogetherButton = MutableStateFlow(false)
        override val smartAnalysis = MutableStateFlow(SmartAnalysis())
        override val automixDetail = MutableStateFlow<String?>(null)
        override val automixCooling = MutableStateFlow(false)
        override val smartFadeEnabled = MutableStateFlow(false)
        override val autoMixArtwork = MutableStateFlow(AutoMixArtworkPreferences())
        override val smartMixInProgress = MutableStateFlow(false)
        override val smartMixBlend = MutableStateFlow<MixBlend?>(null)
        override val smartMixView = MutableStateFlow<MixTransitionView?>(null)
        override val smartMixProgress = MutableStateFlow(0f)
        override val smartMixPreview = MutableStateFlow<MixTransitionView?>(null)
        override val smartTransitionWindow = MutableStateFlow<TransitionWindow?>(null)
        override val spotifyCanvasAutoHide = MutableStateFlow(false)
        override val syncedLyrics = DesktopSettings.syncedLyrics
        override val translationLanguage = DesktopSettings.translationLanguage
        override val versionAlignmentInProgress = MutableStateFlow(false)
        override val karaokeFeature = MutableStateFlow(false)
        override val karaokeEnabled = MutableStateFlow(false)
        override val karaokeMix = MutableStateFlow(KaraokeMix())
        override val karaokeStatus = MutableStateFlow(KaraokeStatus.Off)
        override val karaokeUnsupported = MutableStateFlow(true)

        override fun setLastPlayerScreen(value: LastPlayerScreen) {}
        override fun setLyricsOffsetMs(value: Int) = DesktopSettings.setLyricsOffsetMs(value)
        override fun setKaraokeEnabled(on: Boolean) {}
        override fun setKaraokeLevel(stem: KaraokeStem, value: Float) {}
        override fun setMixViewOpen(open: Boolean) {}
    }

    @Synchronized
    private fun update(transform: (PersistedDesktopConfig) -> PersistedDesktopConfig) {
        persisted = transform(persisted)
        runCatching { configFile.writeText(json.encodeToString(persisted)) }
    }

    @Synchronized
    fun saveLastSession(session: PersistedLastSession) {
        runCatching { lastSessionFile.writeText(json.encodeToString(session)) }
    }

    @Synchronized
    fun loadLastSession(): PersistedLastSession? =
        runCatching {
            if (!lastSessionFile.isFile) return@runCatching null
            json.decodeFromString<PersistedLastSession>(lastSessionFile.readText())
                .takeIf { it.queue.isNotEmpty() && it.queueIndex in it.queue.indices }
        }.getOrNull()

    private fun loadFromDisk(): PersistedDesktopConfig =
        runCatching {
            if (configFile.isFile) json.decodeFromString<PersistedDesktopConfig>(configFile.readText())
            else PersistedDesktopConfig()
        }.getOrDefault(PersistedDesktopConfig())

    private inline fun <reified T : Enum<T>> parseEnum(raw: String, fallback: T): T =
        runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
}
