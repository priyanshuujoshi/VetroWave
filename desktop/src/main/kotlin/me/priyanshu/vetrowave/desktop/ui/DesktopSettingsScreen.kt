package me.priyanshu.vetrowave.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.music.bitchord.data.Http
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.settings.ArtworkStyle
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.GlassStyle
import com.music.bitchord.data.settings.SeekbarStyle
import com.music.bitchord.data.settings.VetroThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import me.priyanshu.vetrowave.desktop.audio.DesktopAudioEngine
import me.priyanshu.vetrowave.desktop.audio.DesktopPcmDsp
import me.priyanshu.vetrowave.desktop.state.DesktopAppController
import me.priyanshu.vetrowave.desktop.state.DesktopAppFont
import me.priyanshu.vetrowave.desktop.state.DesktopIntegrationsStore
import me.priyanshu.vetrowave.desktop.state.DesktopListenTogether
import me.priyanshu.vetrowave.desktop.state.DesktopLogo
import me.priyanshu.vetrowave.desktop.state.DesktopSettings
import me.priyanshu.vetrowave.desktop.state.DesktopThemeMode
import me.priyanshu.vetrowave.desktop.theme.DESKTOP_VETRO_THEMES
import me.priyanshu.vetrowave.desktop.theme.VetroThemeFamily
import me.priyanshu.vetrowave.desktop.theme.desktopSpec
import me.priyanshu.vetrowave.desktop.theme.generateDesktopLightThemeStops
import okhttp3.Request
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI

private enum class DesktopSettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val keywords: String,
) {
    GENERAL(
        "Account & Integrations",
        "Google YouTube Music, Spotify sync, playlist link import, ListenBrainz & Discord RPC.",
        Icons.Rounded.Person,
        "account integrations profile name login google spotify playlist import discord listenbrainz lastfm",
    ),
    LISTEN_TOGETHER(
        "Listen Together",
        "Host or join synced music parties across VetroWave & BitChord devices.",
        Icons.Rounded.Groups,
        "listen together jam party sync friends code host",
    ),
    SOURCES(
        "Sources & Audio Mix",
        "Lyrics providers, direct stream on Wi-Fi, audio-first playback, smart mix & fades.",
        Icons.Rounded.GraphicEq,
        "sources direct stream wifi lyrics provider apple music lrclib mix fade",
    ),
    DOWNLOADS(
        "Downloads",
        "Desktop offline cache quality, audio-only download format and media folder.",
        Icons.Rounded.Download,
        "download quality audio cache offline",
    ),
    PLAYBACK(
        "Playback",
        "How to fade songs in and out, 10-band EQ, quality, autoplay, shuffle & output DAC.",
        Icons.Rounded.PlayCircleOutline,
        "playback crossfade fade equaliser eq volume quality output device loudness autoplay shuffle repeat",
    ),
    CONTENT_PREFERENCES(
        "Content Preferences",
        "Explicit content restrictions, lyrics translation language and offset calibration.",
        Icons.Rounded.VisibilityOff,
        "content preferences restrictions explicit translation lyrics offset",
    ),
    APPEARANCE(
        "Appearance",
        "Light & dark modes, VetroWave glass, logos, all color themes & Custom Theme studio.",
        Icons.Rounded.Palette,
        "appearance theme color custom glass frosted clear solid logo artwork seekbar vinyl",
    ),
    PERFORMANCE(
        "Performance",
        "Reduce animations, blur level, blend effects, taskbar controls & Mini Player behavior.",
        Icons.Rounded.Speed,
        "performance animation blur blend taskbar mini player always on top",
    ),
    LOCAL_MUSIC(
        "Local Music & Storage",
        "Manage media directories, ~/.vetrowave files and desktop cache cleanup.",
        Icons.Rounded.Folder,
        "local music storage files folder directory cache clear",
    ),
    NETWORK(
        "Network",
        "Direct Wi-Fi streaming preference, metered guard and HTTP proxy settings.",
        Icons.Rounded.Wifi,
        "network proxy wifi metered ipv4",
    ),
    BACKUP_RESTORE(
        "Backup & Restore",
        "Export or import full VetroWave settings JSON, clear search or playback session.",
        Icons.Rounded.Backup,
        "backup restore export import json reset clear history",
    ),
    MISCELLANEOUS(
        "Miscellaneous",
        "Word-synced lyrics, player chrome toggles, stats for nerds and debug flags.",
        Icons.Rounded.Tune,
        "misc miscellaneous nerd stats volume bar handle total duration",
    ),
    UPDATES(
        "Updates",
        "Current VetroWave 2.0.1 build info and latest GitHub release downloads.",
        Icons.Rounded.SystemUpdate,
        "updates version release github download changelog",
    ),
    LANGUAGE(
        "Language",
        "Choose interface language and default synced lyrics translation language.",
        Icons.Rounded.Language,
        "language locale translation",
    ),
}

@Composable
fun DesktopSettingsScreen(controller: DesktopAppController) {
    var activeCategory by remember { mutableStateOf<DesktopSettingsCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    val requestedKey by controller.requestedSettingsCategory.collectAsState()

    LaunchedEffect(requestedKey) {
        val key = requestedKey
        if (!key.isNullOrBlank()) {
            activeCategory = runCatching { DesktopSettingsCategory.valueOf(key) }.getOrNull()
            controller.requestedSettingsCategory.value = null
        }
    }

    val dark = MaterialTheme.colorScheme.background.let { (it.red + it.green + it.blue) / 3f < 0.5f }
    AnimatedContent(
        targetState = activeCategory,
        transitionSpec = {
            if (targetState != null && initialState == null) {
                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it / 10 } + fadeOut(tween(150)))
            } else {
                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 8 } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { it / 6 } + fadeOut(tween(150)))
            }
        },
        label = "settingsCategoryTransition",
        modifier = Modifier.fillMaxSize(),
    ) { cat ->
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopStart,
    ) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (cat == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                SettingsHeaderSearchBox(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                )
            }

            val q = searchQuery.trim().lowercase()
            val filtered = if (q.isBlank()) {
                DesktopSettingsCategory.entries
            } else {
                DesktopSettingsCategory.entries.filter {
                    it.title.lowercase().contains(q) ||
                        it.subtitle.lowercase().contains(q) ||
                        it.keywords.contains(q)
                }
            }

            if (filtered.isEmpty()) {
                Text(
                    text = "No settings categories match \"$searchQuery\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                // Single inset grouped card matching the phone app's clean SettingsCategoryList
                val groupDividerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (dark) 0.045f else 0.055f)
                Surface(
                    color = glassContainerColor(if (dark) 0.36f else 0.62f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = glassSpecularBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        filtered.forEachIndexed { idx, category ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = groupDividerColor,
                                    modifier = Modifier.padding(start = 54.dp, end = 14.dp),
                                )
                            }
                            AppleSettingsCategoryRow(category = category) {
                                activeCategory = category
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Phone-inspired clean centered/subtle About footer
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "VetroWave 2.0.1 · GPL-3.0",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "GitHub",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { openBrowserUrl("https://github.com/priyanshuujoshi/VetroWave") },
                    )
                    Text(
                        text = "Releases",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { openBrowserUrl("https://github.com/priyanshuujoshi/VetroWave/releases") },
                    )
                    Text(
                        text = "Setup",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { DesktopSettings.setOnboardingComplete(false) },
                    )
                }
                Text(
                    text = "Based on BitChord (GPL-3.0) · Not affiliated with Google, YouTube, or Apple.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
        } else {
            val backInteraction = remember { MutableInteractionSource() }
            val backHovered by backInteraction.collectIsHoveredAsState()
            val settingsTint by animateColorAsState(
                targetValue = if (backHovered) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(160),
                label = "settingsBreadcrumbTint",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                        color = settingsTint,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(interactionSource = backInteraction, indication = null) { activeCategory = null },
                    )
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = cat.title,
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SettingsHeaderSearchBox(
                    query = searchQuery,
                    onQueryChange = { q ->
                        searchQuery = q
                        if (q.isNotBlank()) activeCategory = null
                    },
                )
            }

            when (cat) {
                DesktopSettingsCategory.GENERAL -> GeneralSettingsSection(controller) { activeCategory = DesktopSettingsCategory.LISTEN_TOGETHER }
                DesktopSettingsCategory.LISTEN_TOGETHER -> ListenTogetherSettingsSection(controller)
                DesktopSettingsCategory.SOURCES -> SourcesSettingsSection(controller)
                DesktopSettingsCategory.DOWNLOADS -> DownloadsSettingsSection(controller)
                DesktopSettingsCategory.PLAYBACK -> PlaybackSettingsSection(controller)
                DesktopSettingsCategory.CONTENT_PREFERENCES -> ContentPreferencesSection(controller)
                DesktopSettingsCategory.APPEARANCE -> AppearanceSettingsSection(controller)
                DesktopSettingsCategory.PERFORMANCE -> PerformanceSettingsSection(controller)
                DesktopSettingsCategory.LOCAL_MUSIC -> LocalMusicSettingsSection(controller)
                DesktopSettingsCategory.NETWORK -> NetworkSettingsSection(controller)
                DesktopSettingsCategory.BACKUP_RESTORE -> BackupRestoreSection(controller)
                DesktopSettingsCategory.MISCELLANEOUS -> MiscellaneousSettingsSection(controller)
                DesktopSettingsCategory.UPDATES -> UpdatesAboutSection(controller)
                DesktopSettingsCategory.LANGUAGE -> LanguageSettingsSection(controller)
            }
        }
    }
    }
    }
}

@Composable
private fun AppleSettingsCategoryRow(
    category: DesktopSettingsCategory,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val hoverFill by animateColorAsState(
        targetValue = if (hovered) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.055f) else Color.Transparent,
        animationSpec = tween(120),
        label = "settingsCategoryRowHover",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(hoverFill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            category.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
            modifier = Modifier.size(21.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = category.subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun SettingsHeaderSearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    Surface(
        color = glassContainerColor(),
        shape = RoundedCornerShape(10.dp),
        border = glassSpecularBorder(),
        modifier = Modifier.width(260.dp).height(36.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text("Search settings...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Clear",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp).clickable { onQueryChange("") },
                )
            }
        }
    }
}

@Composable
private fun GeneralSettingsSection(
    controller: DesktopAppController,
    onOpenListenTogether: () -> Unit,
) {
    val userName by DesktopSettings.userName.collectAsState()
    val signedIn by controller.signedIn.collectAsState()
    val account by controller.account.collectAsState()
    val ytPremiumAudio by DesktopSettings.youtubePremiumAudio.collectAsState()
    val spotifyConnected by DesktopIntegrationsStore.spotifyConnected.collectAsState()
    val spotifyConnecting by controller.spotifyConnectInProgress.collectAsState()
    val spotifyStatus by controller.spotifyConnectStatus.collectAsState()
    val spotifyPlaylistsState by controller.spotifyPlaylistsState.collectAsState()
    val importedPlaylists by DesktopIntegrationsStore.importedPlaylists.collectAsState()
    val lbEnabled by DesktopIntegrationsStore.listenBrainzEnabled.collectAsState()
    val lbToken by DesktopIntegrationsStore.listenBrainzToken.collectAsState()
    val discordEnabled by DesktopIntegrationsStore.discordRpcEnabled.collectAsState()
    val discordToken by DesktopIntegrationsStore.discordToken.collectAsState()
    val partyState by DesktopListenTogether.state.collectAsState()

    var nameField by remember(userName) { mutableStateOf(userName) }
    var showSpotifyCookieBox by remember { mutableStateOf(false) }
    var spdcField by remember { mutableStateOf("") }
    var lbTokenField by remember(lbToken) { mutableStateOf(lbToken) }
    var discordField by remember(discordToken) { mutableStateOf(discordToken) }

    DesktopSettingsGroupCard("Profile & Google YouTube Music") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = nameField,
                onValueChange = { nameField = it },
                singleLine = true,
                label = { Text("Display Name") },
                modifier = Modifier.weight(1f),
            )
            Button(onClick = {
                DesktopSettings.setUserName(nameField)
                controller.showToast("Updated display name.")
            }) {
                Text("Save")
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (signedIn) "Connected as ${account?.name ?: "YouTube Music user"}" else "Guest Mode",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (signedIn) account?.email.orEmpty().ifBlank { "Google cookie synced" } else "Sign in with Google to sync Likes, Recents, and Playlists.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (signedIn) {
                OutlinedButton(onClick = { controller.signOut() }) { Text("Sign Out") }
            } else {
                Button(onClick = { controller.signInDialogOpen.value = true }) { Text("Sign In with Google") }
            }
        }
        if (signedIn) {
            DesktopSettingsToggleRow("YouTube Music Premium Audio", "Request higher Opus stream rung when signed into a Premium session.", ytPremiumAudio) {
                DesktopSettings.setYoutubePremiumAudio(it)
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { DesktopSettings.setOnboardingComplete(false) }) {
                Text("Re-run Welcome & Sign-In Flow")
            }
            OutlinedButton(onClick = { controller.clearPlayHistory(); controller.showToast("Cleared playback journal.") }) {
                Text("Clear Playback Journal")
            }
        }
    }

    DesktopSettingsGroupCard("Spotify Account & Playlist Import") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (spotifyConnected) "Spotify Account Connected" else "Connect Spotify Account",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = spotifyStatus ?: if (spotifyConnected) {
                        val count = (spotifyPlaylistsState as? UiState.Success)?.data?.size ?: 0
                        if (count > 0) "$count Spotify playlists & Liked Songs ready to browse" else "Fetch your personal Spotify playlists & Liked Songs"
                    } else {
                        "Connect your Spotify session to browse & stream your Spotify playlists directly."
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (spotifyConnected) {
                    OutlinedButton(onClick = { controller.loadSpotifyPlaylists() }) { Text("Sync Playlists") }
                    OutlinedButton(onClick = { controller.disconnectSpotify() }) { Text("Disconnect") }
                } else {
                    Button(enabled = !spotifyConnecting, onClick = { controller.connectSpotify() }) {
                        Text(if (spotifyConnecting) "Connecting..." else "Connect Spotify")
                    }
                    OutlinedButton(onClick = { showSpotifyCookieBox = !showSpotifyCookieBox }) { Text("Paste Cookie") }
                }
            }
        }
        if (showSpotifyCookieBox && !spotifyConnected) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = spdcField,
                    onValueChange = { spdcField = it },
                    singleLine = true,
                    label = { Text("Paste Spotify sp_dc cookie value") },
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    controller.connectSpotifyManualCookie(spdcField)
                    showSpotifyCookieBox = false
                }) { Text("Save") }
            }
        }
        if (spotifyConnected) {
            when (val sp = spotifyPlaylistsState) {
                is UiState.Loading -> Text("Loading your Spotify playlists...", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                is UiState.Error -> Text(sp.message, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                is UiState.Success -> if (sp.data.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sp.data.take(12).forEach { pl ->
                            DesktopSelectablePill(pl.name, selected = false) {
                                controller.openSpotifyPlaylist(pl)
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Import Playlist from Link", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text("Paste a Spotify, Apple Music, or YouTube Music playlist URL to match & import all tracks.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { controller.importPlaylistDialogOpen.value = true }) {
                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Paste Playlist Link")
            }
        }
        if (importedPlaylists.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                importedPlaylists.take(8).forEach { pl ->
                    DesktopSelectablePill("${pl.title} (${pl.songs.size})", selected = false) {
                        controller.openImportedPlaylist(pl)
                    }
                }
            }
        }
    }

    DesktopSettingsGroupCard("Listen Together, Scrobbling & Rich Presence") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Listen Together Party", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = if (partyState.inParty) "Active party ${partyState.code} · ${partyState.members.size} listening" else "Listen in real-time sync with mobile & desktop friends.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onOpenListenTogether) {
                Text(if (partyState.inParty) "Manage Party (${partyState.code})" else "Open Listen Together")
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = lbTokenField,
                onValueChange = { lbTokenField = it },
                singleLine = true,
                label = { Text("ListenBrainz User Token") },
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = lbEnabled,
                onCheckedChange = { DesktopIntegrationsStore.setListenBrainz(it, lbTokenField) },
            )
            OutlinedButton(onClick = {
                DesktopIntegrationsStore.setListenBrainz(lbTokenField.isNotBlank(), lbTokenField)
                controller.showToast("Saved ListenBrainz scrobbling configuration.")
            }) { Text("Save") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = discordField,
                onValueChange = { discordField = it },
                singleLine = true,
                label = { Text("Discord Rich Presence Token") },
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = discordEnabled,
                onCheckedChange = { DesktopIntegrationsStore.setDiscord(it, discordField) },
            )
            OutlinedButton(onClick = {
                DesktopIntegrationsStore.setDiscord(discordField.isNotBlank(), discordField)
                controller.showToast("Saved Discord Rich Presence token.")
            }) { Text("Save") }
        }
    }
}

@Composable
private fun ListenTogetherSettingsSection(controller: DesktopAppController) {
    val scope = rememberCoroutineScope()
    val partyState by DesktopListenTogether.state.collectAsState()
    val health by DesktopListenTogether.serverHealth.collectAsState()
    val activity by DesktopListenTogether.activity.collectAsState()
    val savedNick by DesktopIntegrationsStore.listenTogetherNickname.collectAsState()
    val savedServer by DesktopIntegrationsStore.listenTogetherServerUrl.collectAsState()
    val account by controller.account.collectAsState()
    val userName by DesktopSettings.userName.collectAsState()

    var nickname by remember(savedNick, account, userName) {
        mutableStateOf(savedNick.ifBlank { account?.name ?: userName }.ifBlank { "VetroWave User" })
    }
    var joinCode by remember { mutableStateOf("") }
    var serverUrl by remember(savedServer) { mutableStateOf(savedServer) }
    var maxMembers by remember { mutableStateOf(5) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        DesktopListenTogether.probeHealth()
    }

    DesktopSettingsGroupCard("Party Server & Profile") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when (health) {
                    DesktopListenTogether.ServerHealth.ONLINE -> "Server Online · Ready to Jam"
                    DesktopListenTogether.ServerHealth.CHECKING -> "Checking party server..."
                    DesktopListenTogether.ServerHealth.OFFLINE -> "Server Offline or Unreachable"
                    DesktopListenTogether.ServerHealth.UNKNOWN -> "Tap Probe to verify party server"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = when (health) {
                    DesktopListenTogether.ServerHealth.ONLINE -> Color(0xFF4ADE80)
                    DesktopListenTogether.ServerHealth.OFFLINE -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            OutlinedButton(onClick = { DesktopListenTogether.probeHealth() }) { Text("Probe Server") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it },
                singleLine = true,
                label = { Text("Display Nickname in Party") },
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                singleLine = true,
                label = { Text("Server URL (blank = default VetroWave relay)") },
                modifier = Modifier.weight(1.3f),
            )
            Button(onClick = {
                DesktopIntegrationsStore.setListenTogetherConfig(serverUrl, nickname)
                DesktopListenTogether.probeHealth()
                controller.showToast("Saved Listen Together preferences.")
            }) { Text("Save") }
        }
    }

    if (!partyState.inParty) {
        DesktopSettingsGroupCard("Start or Join a Synced Listening Party") {
            Text("Max Listeners", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 3, 4, 5).forEach { count ->
                    DesktopSelectablePill("$count devices", selected = maxMembers == count) { maxMembers = count }
                }
            }
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    DesktopIntegrationsStore.setListenTogetherConfig(serverUrl, nickname)
                    scope.launch {
                        DesktopListenTogether.createParty(nickname, account?.thumbnailUrl, maxMembers)
                            .onSuccess { code ->
                                controller.showToast("Started Listen Together party: $code")
                                controller.currentSong.value?.let {
                                    DesktopListenTogether.setTrack(it, controller.audioEngine.playbackPosition.positionMs, controller.audioEngine.isPlaying.value)
                                }
                            }
                            .onFailure { controller.showToast(it.message ?: "Failed to create party") }
                        busy = false
                    }
                },
            ) {
                Text(if (busy) "Connecting..." else "Create Party")
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = joinCode,
                    onValueChange = { joinCode = it.uppercase().take(6) },
                    singleLine = true,
                    label = { Text("6-Letter Party Code") },
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = !busy && joinCode.length == 6,
                    onClick = {
                        busy = true
                        DesktopIntegrationsStore.setListenTogetherConfig(serverUrl, nickname)
                        scope.launch {
                            DesktopListenTogether.joinParty(joinCode, nickname, account?.thumbnailUrl)
                                .onSuccess { code -> controller.showToast("Joined party $code!") }
                                .onFailure { controller.showToast(it.message ?: "Could not join party") }
                            busy = false
                        }
                    },
                ) { Text("Join Party") }
            }
            partyState.error?.let { err ->
                Text(err, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    } else {
        DesktopSettingsGroupCard("Active Party · Code ${partyState.code}") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${partyState.code} · ${partyState.connection.name} (${partyState.roundTripMs} ms)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = partyState.playback.track?.let { "Playing: ${it.title} · ${it.artist}" } ?: "Play any song to broadcast cleanly to everyone",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val c = partyState.code.orEmpty()
                        runCatching {
                            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(c), null)
                        }
                        controller.showToast("Copied party code $c")
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Code")
                    }
                    OutlinedButton(onClick = { scope.launch { DesktopListenTogether.leaveParty() } }) {
                        Text("Leave Party")
                    }
                }
            }
            if (partyState.you?.isHost == true) {
                DesktopSettingsToggleRow("Host-Only Playback Control", "Lock play, pause, seek, and skips so only you control the queue.", partyState.hostOnlyControl) {
                    DesktopListenTogether.setHostOnlyControl(it)
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            Text("Listeners (${partyState.members.size}/${partyState.maxMembers})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            partyState.members.forEach { member ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = buildString {
                            append(member.displayName.ifBlank { "Listener" })
                            if (member.isHost) append(" (Host)")
                            if (member.memberId == partyState.you?.memberId) append(" · You")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (member.connected) "Live" else "Reconnecting",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (member.connected) Color(0xFF4ADE80) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (activity.isNotEmpty()) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Text("Recent Activity", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                activity.take(5).forEach { act ->
                    Text("${act.by}: ${act.action} ${act.detail}".trim(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SourcesSettingsSection(controller: DesktopAppController) {
    val preferMusicOnly by DesktopSettings.preferMusicOnly.collectAsState()
    val directWifi by DesktopSettings.directStreamWifiOnly.collectAsState()
    val sourceOrder by DesktopSettings.lyricsSourceOrder.collectAsState()

    DesktopSettingsGroupCard("Stream & Media Sources") {
        DesktopSettingsToggleRow(
            "Prefer Catalogue Audio Over Video",
            "Play clean studio tracks by default; switch to official music video per song.",
            preferMusicOnly,
        ) { DesktopSettings.setPreferMusicOnly(it) }
        DesktopSettingsToggleRow(
            "Direct Stream on Wi-Fi / Broadband",
            "Resolve direct high-bitrate streams over desktop broadband and Wi-Fi links.",
            directWifi,
        ) { DesktopSettings.setDirectStreamWifiOnly(it) }
    }

    DesktopSettingsGroupCard("Lyrics Provider Priority (Over 10 Sources)") {
        Text(
            text = "Top providers are tried first when resolving Apple Music syllable-synced and timed lyrics.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        sourceOrder.forEachIndexed { idx, src ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(glassContainerColor(0.24f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${idx + 1}.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(src.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                Row {
                    IconButton(
                        onClick = {
                            if (idx > 0) {
                                val mut = sourceOrder.toMutableList()
                                val item = mut.removeAt(idx)
                                mut.add(idx - 1, item)
                                DesktopSettings.setLyricsSourceOrder(mut)
                            }
                        },
                        enabled = idx > 0,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = {
                            if (idx < sourceOrder.lastIndex) {
                                val mut = sourceOrder.toMutableList()
                                val item = mut.removeAt(idx)
                                mut.add(idx + 1, item)
                                DesktopSettings.setLyricsSourceOrder(mut)
                            }
                        },
                        enabled = idx < sourceOrder.lastIndex,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadsSettingsSection(controller: DesktopAppController) {
    val dlQuality by DesktopSettings.downloadQuality.collectAsState()
    DesktopSettingsGroupCard("Offline Cache & Download Quality") {
        Text("Preferred Offline Quality", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                AudioQuality.LOW to "Low (~64 kbps)",
                AudioQuality.MEDIUM to "Medium (~171 kbps)",
                AudioQuality.HIGH to "High (Best)",
            ).forEach { (q, label) ->
                DesktopSelectablePill(label, selected = dlQuality == q) {
                    DesktopSettings.setDownloadQuality(q)
                }
            }
        }
        Text(
            text = "Storage path: ${DesktopSettings.homeDir.absolutePath}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { openLocalFolder(DesktopSettings.homeDir.absolutePath, controller) }) {
            Text("Open VetroWave Media Folder")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSettingsSection(controller: DesktopAppController) {
    val eqEnabled by DesktopSettings.eqEnabled.collectAsState()
    val eqBands by DesktopSettings.eqBandsDb.collectAsState()
    val normalizeLoudness by DesktopSettings.normalizeLoudness.collectAsState()
    val crossfadeSec by DesktopSettings.crossfadeSeconds.collectAsState()
    val skipSilence by DesktopSettings.skipSilence.collectAsState()
    val smartFade by DesktopSettings.smartFadeEnabled.collectAsState()
    val stopOnExit by DesktopSettings.stopOnExit.collectAsState()
    val quality by DesktopSettings.audioQuality.collectAsState()
    val autoplay by controller.autoplayEnabled.collectAsState()
    val shuffle by controller.shuffleEnabled.collectAsState()
    val repeat by controller.repeatMode.collectAsState()
    val selectedDevice by DesktopSettings.selectedOutputDevice.collectAsState()

    DesktopSettingsGroupCard("Mix, Crossfade & Fade Envelope") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Crossfade Envelope (${crossfadeSec}s)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Text("Smoothly fade out the ending track and blend into the next song.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(
                value = crossfadeSec.toFloat(),
                onValueChange = {
                    val sec = it.toInt()
                    DesktopSettings.setCrossfadeSeconds(sec)
                    controller.audioEngine.setCrossfadeSeconds(sec)
                },
                valueRange = 0f..12f,
                steps = 11,
                modifier = Modifier.width(220.dp),
            )
        }
        DesktopSettingsToggleRow("Loudness Normalization", "Apply per-track YouTube loudnessDb balancing across transitions.", normalizeLoudness) {
            DesktopSettings.setNormalizeLoudness(it)
            controller.audioEngine.setNormalizeLoudness(it)
        }
        DesktopSettingsToggleRow("Smart AutoMix Transitions", "Automatically blend track tempos and energy curves between songs.", smartFade) {
            DesktopSettings.setSmartFadeEnabled(it)
        }
        DesktopSettingsToggleRow("Skip Silence", "Trim extended quiet intros/outros smoothly.", skipSilence) {
            DesktopSettings.setSkipSilence(it)
        }
        DesktopSettingsToggleRow("Stop Playback on Window Close", "Ensure audio stops cleanly when closing VetroWave.", stopOnExit) {
            DesktopSettings.setStopOnExit(it)
        }
        DesktopSettingsToggleRow("Autoplay Similar Music", "Keep radio music playing automatically after your queue ends.", autoplay) {
            controller.toggleAutoplay()
        }
        DesktopSettingsToggleRow("True Shuffle Deck", "Plays every track once without repeats before reshuffling.", shuffle) {
            controller.toggleShuffle()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Repeat: Off", 1 to "Repeat: All", 2 to "Repeat: One").forEach { (mode, label) ->
                DesktopSelectablePill(label, selected = repeat == mode) { DesktopSettings.setRepeatMode(mode) }
            }
        }
    }

    DesktopSettingsGroupCard("Audio Quality & Windows Output Device") {
        Text("Stream Bitrate Preference (48 kHz 16-bit stereo PCM)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                AudioQuality.LOW to "Low (~64 kbps)",
                AudioQuality.MEDIUM to "Medium (~171 kbps)",
                AudioQuality.HIGH to "High (Best available)",
            ).forEach { (q, label) ->
                DesktopSelectablePill(label, selected = quality == q) { DesktopSettings.setAudioQuality(q) }
            }
        }
        OutlinedButton(onClick = { controller.showOutputPicker.value = true }) {
            Text("Windows Audio Output: ${selectedDevice ?: "System Default"}")
        }
    }

    DesktopSettingsGroupCard("10-Band Equalizer (48 kHz Biquad DSP)") {
        DesktopSettingsToggleRow("Enable 10-Band Equalizer", "Real-time frequency shaping in stereo PCM.", eqEnabled) {
            DesktopSettings.setEqEnabled(it)
            controller.audioEngine.setEq(it, eqBands)
        }
        if (eqEnabled) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DesktopPcmDsp.EQ_PRESETS.forEach { (presetName, gains) ->
                    DesktopSelectablePill(presetName, selected = eqBands == gains) {
                        DesktopSettings.setEqBands(gains)
                        controller.audioEngine.setEq(true, gains)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesktopPcmDsp.BAND_LABELS.forEachIndexed { idx, bandLabel ->
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${eqBands.getOrElse(idx) { 0f }.toInt()}dB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Slider(
                            value = eqBands.getOrElse(idx) { 0f },
                            onValueChange = { v ->
                                val updated = eqBands.toMutableList()
                                updated[idx] = v
                                DesktopSettings.setEqBands(updated)
                                controller.audioEngine.setEq(true, updated)
                            },
                            valueRange = -12f..12f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(bandLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ContentPreferencesSection(controller: DesktopAppController) {
    val explicitFilter by DesktopSettings.explicitContentFilter.collectAsState()
    val showBestPart by DesktopSettings.showBestPart.collectAsState()
    val showHistory by DesktopSettings.showQueueHistory.collectAsState()
    val spotifyCanvas by DesktopSettings.spotifyCanvasEnabled.collectAsState()
    val lyricsOffset by DesktopSettings.lyricsOffsetMs.collectAsState()

    DesktopSettingsGroupCard("Content & Lyrics Preferences") {
        DesktopSettingsToggleRow("Filter Explicit Tracks Where Available", "Hide tracks marked explicit in browse/radio mixes.", explicitFilter) {
            DesktopSettings.setExplicitContentFilter(it)
        }
        DesktopSettingsToggleRow("Highlight Track Best Part Badges", "Mark chorus and replay highlights inside playlists.", showBestPart) {
            DesktopSettings.setShowBestPart(it)
        }
        DesktopSettingsToggleRow("Keep Queue & Playback History", "Display History tab alongside Playing Next in Queue & Mini Player.", showHistory) {
            DesktopSettings.setShowQueueHistory(it)
        }
        DesktopSettingsToggleRow("Animated Canvas Artwork Loops", "Load looping Spotify Canvas motion visuals when connected.", spotifyCanvas) {
            DesktopSettings.setSpotifyCanvasEnabled(it)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Lyrics Sync Timing Offset (${lyricsOffset} ms)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Slider(
                value = lyricsOffset.toFloat(),
                onValueChange = { DesktopSettings.setLyricsOffsetMs(it.toInt()) },
                valueRange = -3000f..3000f,
                modifier = Modifier.width(220.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceSettingsSection(controller: DesktopAppController) {
    val themeMode by DesktopSettings.themeMode.collectAsState()
    val preset by DesktopSettings.vetroThemePreset.collectAsState()
    val glassStyle by DesktopSettings.glassStyle.collectAsState()
    val logo by DesktopSettings.desktopLogo.collectAsState()
    val appFont by DesktopSettings.appFont.collectAsState()
    val accentArgb by DesktopSettings.accentColorArgb.collectAsState()
    val followArt by DesktopSettings.followAlbumArt.collectAsState()
    val liquidGlass by DesktopSettings.liquidGlass.collectAsState()
    val glassPerformance by DesktopSettings.glassPerformance.collectAsState()
    val progressiveBlur by DesktopSettings.progressiveBlur.collectAsState()
    val fullBleedCover by DesktopSettings.fullBleedDetailArtwork.collectAsState()
    val animatedCanvas by DesktopSettings.animatedCanvas.collectAsState()
    val disableArtistVideo by DesktopSettings.disableArtistVideo.collectAsState()
    val signatureApiEnabled by DesktopSettings.signatureApiEnabled.collectAsState()
    val reduceAnimation by DesktopSettings.reduceAnimation.collectAsState()
    val reduceDynamicBlur by DesktopSettings.reduceDynamicBlur.collectAsState()
    val disableBlendEffects by DesktopSettings.disableBlendEffects.collectAsState()
    val hideLyricsPreview by DesktopSettings.hideLyricsPreview.collectAsState()
    val hidePlayerHandle by DesktopSettings.hidePlayerHandle.collectAsState()
    val hideVolumeBar by DesktopSettings.hideVolumeBar.collectAsState()
    val customDark by DesktopSettings.customThemeIsDark.collectAsState()
    val customPrimary by DesktopSettings.customPrimaryArgb.collectAsState()
    val customSecondary by DesktopSettings.customSecondaryArgb.collectAsState()
    val customBackdrop by DesktopSettings.customBackdropArgb.collectAsState()
    val artworkStyle by DesktopSettings.artworkStyle.collectAsState()
    val seekbarStyle by DesktopSettings.seekbarStyle.collectAsState()

    DesktopSettingsGroupCard("Mode, Accent Color, Glass & App Icon") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple(DesktopThemeMode.DARK, "Basic Dark", Icons.Rounded.DarkMode),
                Triple(DesktopThemeMode.LIGHT, "Basic Light", Icons.Rounded.LightMode),
                Triple(DesktopThemeMode.SYSTEM, "Match System", Icons.Rounded.BrightnessAuto),
            ).forEach { (mode, label, modeIcon) ->
                val selected = themeMode == mode
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else glassContainerColor(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(if (selected) 1.5.dp else 0.85.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { DesktopSettings.setThemeMode(mode) },
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(modeIcon, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Text("Accent Color (Default Blue)", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                0xFF0A84FFL to "Default Blue",
                0L to "Match Theme",
                0xFFFA2D48L to "Crimson",
                0xFF10B981L to "Emerald",
                0xFFA855F7L to "Violet",
                0xFFF97316L to "Ember",
                0xFFEC4899L to "Rose",
                0xFF06B6D4L to "Cyan",
                0xFFE5E7EBL to "Silver",
            ).forEach { (argb, label) ->
                val selected = accentArgb == argb
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else glassContainerColor(),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { DesktopSettings.setAccentColorArgb(argb) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    if (argb == 0L) Brush.linearGradient(listOf(preset.desktopSpec().accentDark, preset.desktopSpec().secondaryGlow))
                                    else SolidColor(Color(argb.toInt())),
                                ),
                        )
                        Text(label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassStyle.entries.forEach { g ->
                DesktopSelectablePill("Glass: ${g.name.lowercase().replaceFirstChar { it.uppercase() }}", selected = glassStyle == g) {
                    DesktopSettings.setGlassStyle(g)
                }
            }
        }
        DesktopSettingsToggleRow("Follow Playing Artwork Palette", "Dynamically tint backdrop glow & colors from the active cover art.", followArt) {
            DesktopSettings.setFollowAlbumArt(it)
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Text("Desktop App Icon", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DesktopLogo.entries.forEach { candidate ->
                val selected = candidate == logo
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else glassContainerColor(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(if (selected) 1.5.dp else 0.85.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                    modifier = Modifier.width(184.dp).clip(RoundedCornerShape(12.dp)).clickable { DesktopSettings.setDesktopLogo(candidate) },
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VetroDesktopLogoBadge(logo = candidate, modifier = Modifier.size(32.dp), cornerRadius = 8.dp)
                        Column(Modifier.weight(1f)) {
                            Text(candidate.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(candidate.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    DesktopSettingsGroupCard("Color Themes & Custom Theme Studio") {
        val activeFamily = remember(preset) { if (preset == VetroThemePreset.CUSTOM) null else preset.desktopSpec().family }
        var selectedFamilyTab by remember { mutableStateOf(activeFamily ?: VetroThemeFamily.BASICS) }
        var showCustomTab by remember { mutableStateOf(preset == VetroThemePreset.CUSTOM) }

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VetroThemeFamily.entries.forEach { family ->
                DesktopSelectablePill(family.label, selected = !showCustomTab && selectedFamilyTab == family) {
                    showCustomTab = false
                    selectedFamilyTab = family
                }
            }
            DesktopSelectablePill("Custom Theme Studio", selected = showCustomTab) {
                showCustomTab = true
            }
        }

        if (!showCustomTab) {
            val filtered = DESKTOP_VETRO_THEMES.filter { it.family == selectedFamilyTab }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                filtered.forEach { spec ->
                    val selected = !followArt && preset == spec.preset
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else glassContainerColor(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (selected) 1.5.dp else 0.85.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                        modifier = Modifier.width(190.dp).clip(RoundedCornerShape(12.dp)).clickable {
                            DesktopSettings.setFollowAlbumArt(false)
                            DesktopSettings.setVetroThemePreset(spec.preset)
                            DesktopSettings.setThemeMode(if (spec.preferDark) DesktopThemeMode.DARK else DesktopThemeMode.LIGHT)
                        },
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(modifier = Modifier.size(22.dp).clip(CircleShape).background(Brush.linearGradient(listOf(spec.accentDark, spec.secondaryGlow))))
                            Column {
                                Text(spec.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                                Text(if (spec.preferDark) "Dark base" else "Light base", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        } else {
            DesktopSettingsToggleRow("Dark Base Canvas", "Turn off for crisp airy light custom surfaces.", customDark) { isDark ->
                DesktopSettings.setFollowAlbumArt(false)
                DesktopSettings.setCustomTheme(isDark, customPrimary, customSecondary, customBackdrop)
            }
            Text("Quick Primary Swatches", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0xFFF97316L, 0xFF38BDF8L, 0xFFA855F7L, 0xFF10B981L, 0xFFE11D48L, 0xFFFACC15L, 0xFFEC4899L).forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(if (customPrimary == argb) 2.dp else 1.dp, Color.White, CircleShape)
                            .clickable {
                                DesktopSettings.setFollowAlbumArt(false)
                                val (p, s, b) = generateDesktopLightThemeStops(argb)
                                DesktopSettings.setCustomTheme(customDark, if (customDark) argb else p, s, b)
                            },
                    )
                }
            }
            CustomRgbSlidersRow("Primary Accent", customPrimary) { updated ->
                DesktopSettings.setFollowAlbumArt(false)
                DesktopSettings.setCustomTheme(customDark, updated, customSecondary, customBackdrop)
            }
            CustomRgbSlidersRow("Secondary Aura Glow", customSecondary) { updated ->
                DesktopSettings.setFollowAlbumArt(false)
                DesktopSettings.setCustomTheme(customDark, customPrimary, updated, customBackdrop)
            }
            CustomRgbSlidersRow("Backdrop Base Tint", customBackdrop) { updated ->
                DesktopSettings.setFollowAlbumArt(false)
                DesktopSettings.setCustomTheme(customDark, customPrimary, customSecondary, updated)
            }
        }
    }

    DesktopSettingsGroupCard("Font, Effects & Visual Options (Phone Parity)") {
        Text("Font", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DesktopAppFont.entries.forEach { f ->
                DesktopSelectablePill(f.label, selected = appFont == f) { DesktopSettings.setAppFont(f) }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        DesktopSettingsToggleRow("Liquid Glass", "Apple Music frosted/clear glass material across bars, popups & panels.", liquidGlass) {
            DesktopSettings.setLiquidGlass(it)
        }
        if (liquidGlass) {
            DesktopSettingsToggleRow("Glass Performance", "Lighter translucent blur passes for smoother frame pacing.", glassPerformance) {
                DesktopSettings.setGlassPerformance(it)
            }
            DesktopSettingsToggleRow("Progressive Blur", "Smoothly fade and blur chrome beneath headers and album banners.", progressiveBlur) {
                DesktopSettings.setProgressiveBlur(it)
            }
        }
        DesktopSettingsToggleRow("Full-Screen Album & Playlist Cover", "Stretch artwork backdrops smoothly across detail headers.", fullBleedCover) {
            DesktopSettings.setFullBleedDetailArtwork(it)
        }
        DesktopSettingsToggleRow("Animated Cover Art", "Show motion cover loops when available.", animatedCanvas) {
            DesktopSettings.setAnimatedCanvas(it)
        }
        DesktopSettingsToggleRow("Disable Artist Video", "Keep static high-res portraits instead of looping artist headers.", disableArtistVideo) {
            DesktopSettings.setDisableArtistVideo(it)
        }
        DesktopSettingsToggleRow("Artist Signatures", "Show artist visual signatures in detail sheets when available.", signatureApiEnabled) {
            DesktopSettings.setSignatureApiEnabled(it)
        }
        DesktopSettingsToggleRow("Reduce Animations", "Simplify motion transitions and aura movement.", reduceAnimation) {
            DesktopSettings.setReduceAnimation(it)
        }
        DesktopSettingsToggleRow("Reduce Dynamic Blur", "Disable soft blur on inactive synced lyrics for sharp flat text.", reduceDynamicBlur) {
            DesktopSettings.setReduceDynamicBlur(it)
        }
        DesktopSettingsToggleRow("Disable Blend Effects", "Turn off ambient aura blending over dark/light canvases.", disableBlendEffects) {
            DesktopSettings.setDisableBlendEffects(it)
        }
        DesktopSettingsToggleRow("Hide Lyrics Preview", "Hide compact inline lyrics preview under player controls.", hideLyricsPreview) {
            DesktopSettings.setHideLyricsPreview(it)
        }
        DesktopSettingsToggleRow("Hide Player Handle", "Hide subtle top grab pill inside the full-screen preview.", hidePlayerHandle) {
            DesktopSettings.setHidePlayerHandle(it)
        }
        DesktopSettingsToggleRow("Hide Volume Bar in Preview", "Minimal player layout hiding bottom sound bar (also in 3-dot menu).", hideVolumeBar) {
            DesktopSettings.setHideVolumeBar(it)
        }
    }

    DesktopSettingsGroupCard("Now Playing Artwork & Seekbar") {
        Text("Artwork Layout", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArtworkStyle.entries.forEach { style ->
                DesktopSelectablePill(style.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }, artworkStyle == style) {
                    DesktopSettings.setArtworkStyle(style)
                }
            }
        }
        Text("Seekbar Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SeekbarStyle.entries.forEach { s ->
                DesktopSelectablePill(s.name.lowercase().replaceFirstChar { it.uppercase() }, seekbarStyle == s) {
                    DesktopSettings.setSeekbarStyle(s)
                }
            }
        }
    }
}

@Composable
private fun PerformanceSettingsSection(controller: DesktopAppController) {
    val reduceAnim by DesktopSettings.reduceAnimation.collectAsState()
    val reduceBlur by DesktopSettings.reduceDynamicBlur.collectAsState()
    val disableBlend by DesktopSettings.disableBlendEffects.collectAsState()
    val miniOnTop by DesktopSettings.miniPlayerAlwaysOnTop.collectAsState()
    val taskbarControls by DesktopSettings.taskbarControlsEnabled.collectAsState()

    DesktopSettingsGroupCard("Motion, Effects & Desktop Windowing") {
        DesktopSettingsToggleRow("Reduce Animations", "Simplify ambient aura movement and transitions.", reduceAnim) {
            DesktopSettings.setReduceAnimation(it)
        }
        DesktopSettingsToggleRow("Reduce Dynamic Blur", "Disable soft blur on inactive synced lyrics for crisp flat text.", reduceBlur) {
            DesktopSettings.setReduceDynamicBlur(it)
        }
        DesktopSettingsToggleRow("Disable Blend Effects", "Turn off expensive backdrop color blending.", disableBlend) {
            DesktopSettings.setDisableBlendEffects(it)
        }
        DesktopSettingsToggleRow("Floating Mini Player Always on Top", "Keep Mini Player above browser and work windows.", miniOnTop) {
            DesktopSettings.setMiniPlayerAlwaysOnTop(it)
        }
        DesktopSettingsToggleRow("Windows Taskbar Thumbnail Mini Controls", "Show Like ♥, Previous, Play/Pause, Next when hovering taskbar preview.", taskbarControls) {
            DesktopSettings.setTaskbarControlsEnabled(it)
            controller.showToast("Taskbar toolbar setting updated.")
        }
    }
}

@Composable
private fun LocalMusicSettingsSection(controller: DesktopAppController) {
    val folders by DesktopSettings.localMusicFolders.collectAsState()
    var newFolder by remember { mutableStateOf("") }

    DesktopSettingsGroupCard("Local Music & Media Directories") {
        Text(
            text = "Add desktop music folders or open ~/.vetrowave where your session & configuration reside.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newFolder,
                onValueChange = { newFolder = it },
                singleLine = true,
                label = { Text("Music Folder Path (e.g. C:\\Users\\...\\Music)") },
                modifier = Modifier.weight(1f),
            )
            Button(onClick = {
                if (newFolder.isNotBlank()) {
                    DesktopSettings.addLocalMusicFolder(newFolder)
                    newFolder = ""
                }
            }) { Text("Add") }
        }
        folders.forEach { folder ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(glassContainerColor(0.24f)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(folder, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { DesktopSettings.removeLocalMusicFolder(folder) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                }
            }
        }
        OutlinedButton(onClick = { openLocalFolder(DesktopSettings.homeDir.absolutePath, controller) }) {
            Text("Open App Data Folder (${DesktopSettings.homeDir.absolutePath})")
        }
    }
}

@Composable
private fun NetworkSettingsSection(controller: DesktopAppController) {
    val directWifi by DesktopSettings.directStreamWifiOnly.collectAsState()
    val metered by DesktopSettings.meteredConnection.collectAsState()
    val proxyEnabled by DesktopSettings.proxyEnabled.collectAsState()
    val proxyHost by DesktopSettings.proxyHost.collectAsState()
    val proxyPort by DesktopSettings.proxyPort.collectAsState()

    var hostField by remember(proxyHost) { mutableStateOf(proxyHost) }
    var portField by remember(proxyPort) { mutableStateOf(proxyPort.toString()) }

    DesktopSettingsGroupCard("Streaming Network & Proxy") {
        DesktopSettingsToggleRow("Direct Stream on Wi-Fi", "Use full-rate connections without bandwidth throttling.", directWifi) {
            DesktopSettings.setDirectStreamWifiOnly(it)
        }
        DesktopSettingsToggleRow("Metered Connection Guard", "Step down artwork and stream size when on hotspot/metered networks.", metered) {
            DesktopSettings.setMeteredConnection(it)
        }
        DesktopSettingsToggleRow("Use Custom HTTP Proxy", "Route desktop API requests through an explicit HTTP host & port.", proxyEnabled) {
            DesktopSettings.setProxy(it, hostField, portField.toIntOrNull() ?: 8080)
        }
        if (proxyEnabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = hostField, onValueChange = { hostField = it }, label = { Text("Proxy Host") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = portField, onValueChange = { portField = it }, label = { Text("Port") }, singleLine = true, modifier = Modifier.width(120.dp))
            }
            Button(onClick = {
                DesktopSettings.setProxy(true, hostField, portField.toIntOrNull() ?: 8080)
                controller.showToast("Saved proxy configuration.")
            }) { Text("Save Proxy") }
        }
    }
}

@Composable
private fun BackupRestoreSection(controller: DesktopAppController) {
    DesktopSettingsGroupCard("Settings Backup, Restore & Cleanup") {
        Text(
            text = "Copy your complete VetroWave Desktop profile & custom theme JSON to clipboard or restore from clipboard.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = {
                val exported = DesktopSettings.exportConfigJson()
                runCatching {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(exported), null)
                }
                controller.showToast("Copied full settings JSON to clipboard.")
            }) { Text("Export Settings JSON") }

            OutlinedButton(onClick = {
                val raw = runCatching {
                    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
                }.getOrNull().orEmpty()
                if (raw.isNotBlank() && DesktopSettings.importConfigJson(raw)) {
                    controller.showToast("Imported settings JSON cleanly.")
                } else {
                    controller.showToast("Clipboard does not contain valid VetroWave settings JSON.")
                }
            }) { Text("Restore From Clipboard JSON") }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = {
                controller.clearSearchHistory()
                controller.showToast("Cleared search history.")
            }) { Text("Clear Search History") }
            OutlinedButton(onClick = {
                DesktopSettings.clearSavedPlaybackSession()
                controller.showToast("Cleared saved last session.")
            }) { Text("Clear Saved Last Track") }
        }
    }
}

@Composable
private fun MiscellaneousSettingsSection(controller: DesktopAppController) {
    val syncedLyrics by DesktopSettings.syncedLyrics.collectAsState()
    val lyricsBlur by DesktopSettings.lyricsBlur.collectAsState()
    val hideLyricsPreview by DesktopSettings.hideLyricsPreview.collectAsState()
    val hideVolumeBar by DesktopSettings.hideVolumeBar.collectAsState()
    val hideHandle by DesktopSettings.hidePlayerHandle.collectAsState()
    val showTotal by DesktopSettings.showTotalDuration.collectAsState()
    val nerdStats by DesktopSettings.showNerdStats.collectAsState()

    DesktopSettingsGroupCard("Player Polish & Miscellaneous") {
        DesktopSettingsToggleRow("Word-by-Word Synced Lyrics", "Enable syllable highlight timing and smooth auto-scroll.", syncedLyrics) {
            DesktopSettings.setSyncedLyrics(it)
        }
        DesktopSettingsToggleRow("Blur Inactive Lyric Lines", "Apple Music depth focus blur on surrounding verses.", lyricsBlur) {
            DesktopSettings.setLyricsBlur(it)
        }
        DesktopSettingsToggleRow("Hide Mini Lyrics Preview Bar", "Hide compact 1-line lyrics preview on standard Now Playing view.", hideLyricsPreview) {
            DesktopSettings.setHideLyricsPreview(it)
        }
        DesktopSettingsToggleRow("Show Total Duration Instead of Remaining", "Switch timeline right label from -remaining to total length.", showTotal) {
            DesktopSettings.setShowTotalDuration(it)
        }
        DesktopSettingsToggleRow("Hide Volume Bar in Full Player", "Minimal look inside fullscreen Now Playing.", hideVolumeBar) {
            DesktopSettings.setHideVolumeBar(it)
        }
        DesktopSettingsToggleRow("Hide Top Player Handle", "Hide subtle grab pill inside full-screen player.", hideHandle) {
            DesktopSettings.setHidePlayerHandle(it)
        }
        DesktopSettingsToggleRow("Show Stats for Nerds", "Show codec, sample rate, videoId, and stream diagnostics in player.", nerdStats) {
            DesktopSettings.setShowNerdStats(it)
        }
    }
}

private data class GitHubReleaseInfo(
    val version: String,
    val releaseUrl: String,
    val assetName: String?,
    val assetUrl: String?,
    val assetSize: Long?,
    val notes: String,
)

private fun compareSemver(a: String, b: String): Int {
    val pa = a.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
    val pb = b.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
    val len = maxOf(pa.size, pb.size)
    for (i in 0 until len) {
        val diff = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}

@Composable
private fun UpdatesAboutSection(controller: DesktopAppController) {
    val currentVersion = "2.0.1"
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var checkedOnce by remember { mutableStateOf(false) }
    var checkError by remember { mutableStateOf<String?>(null) }
    var latestRelease by remember { mutableStateOf<GitHubReleaseInfo?>(null) }
    var updatePopupOpen by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadedFile by remember { mutableStateOf<File?>(null) }

    fun checkGitHubUpdates() {
        if (checking) return
        checking = true
        checkError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url("https://api.github.com/repos/priyanshuujoshi/VetroWave-Desktop/releases?per_page=15")
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    val body = Http.client.newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "GitHub returned HTTP ${resp.code}" }
                        resp.body?.string() ?: error("Empty response")
                    }
                    val parser = Json { ignoreUnknownKeys = true }
                    val releases = parser.parseToJsonElement(body).jsonArray.map { it.jsonObject }
                    // Match strictly Windows desktop installer/archive releases (never Android .apk builds)
                    val desktopRelease = releases.firstOrNull { relObj ->
                        relObj["assets"]?.jsonArray.orEmpty().any { assetEl ->
                            val n = assetEl.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                            !n.endsWith(".apk") && (n.endsWith(".msi") || n.endsWith(".exe") || (n.endsWith(".zip") && (n.contains("win") || n.contains("desktop") || n.contains("vetrowave"))))
                        }
                    } ?: return@runCatching null

                    val tag = desktopRelease["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val htmlUrl = desktopRelease["html_url"]?.jsonPrimitive?.contentOrNull
                        ?: "https://github.com/priyanshuujoshi/VetroWave-Desktop/releases"
                    val notes = desktopRelease["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val assets = desktopRelease["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
                    val picked = assets.firstOrNull { a ->
                        val n = a["name"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                        !n.endsWith(".apk") && (n.endsWith(".msi") || n.endsWith(".exe") || n.endsWith(".zip"))
                    } ?: return@runCatching null

                    GitHubReleaseInfo(
                        version = tag.ifBlank { currentVersion },
                        releaseUrl = htmlUrl,
                        assetName = picked["name"]?.jsonPrimitive?.contentOrNull,
                        assetUrl = picked["browser_download_url"]?.jsonPrimitive?.contentOrNull,
                        assetSize = picked["size"]?.jsonPrimitive?.longOrNull,
                        notes = notes.ifBlank { "Latest VetroWave Desktop release on GitHub." },
                    )
                }
            }
            checking = false
            checkedOnce = true
            result.onSuccess { rel ->
                latestRelease = rel
                if (rel != null && compareSemver(rel.version, currentVersion) > 0) {
                    updatePopupOpen = true
                } else {
                    controller.showToast("VetroWave Desktop ($currentVersion) is up to date.")
                }
            }.onFailure { err ->
                checkError = err.message ?: "Unable to check GitHub updates"
            }
        }
    }

    DesktopSettingsGroupCard("VetroWave Updates & GitHub Releases") {
        Text("VetroWave Desktop $currentVersion", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = "Audio runs through ffmpeg to Java Sound 48 kHz / 16-bit stereo PCM. Licensed under GNU GPL-3.0.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val rel = latestRelease
        if (rel != null) {
            val isNewer = compareSemver(rel.version, currentVersion) > 0
            Text(
                text = if (isNewer) "Update available: ${rel.version}" else "Up to date (${rel.version} is latest Windows Desktop build on GitHub).",
                style = MaterialTheme.typography.labelLarge,
                color = if (isNewer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (checkedOnce && checkError == null) {
            Text(
                text = "Up to date on VetroWave Desktop $currentVersion (no newer Windows Desktop release found on GitHub).",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (checkError != null) {
            Text(
                text = "Check failed: $checkError",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { checkGitHubUpdates() }, enabled = !checking) {
                if (checking) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(if (checking) "Checking GitHub..." else "Check for Updates")
            }
            OutlinedButton(onClick = { openBrowserUrl("https://github.com/priyanshuujoshi/VetroWave-Desktop/releases") }) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open GitHub Releases")
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Text(
            text = "Credits: Built on GNU GPL-3.0 foundations including BitChord architecture and open-source Apple Music syllable lyrics parsing.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Disclaimer: VetroWave has no association with Google, YouTube, Apple, or any streaming service trademarks referenced for user interoperability.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (updatePopupOpen && latestRelease != null) {
        val rel = latestRelease!!
        val isNewer = compareSemver(rel.version, currentVersion) > 0
        Dialog(onDismissRequest = { if (!downloading) updatePopupOpen = false }) {
            Surface(
                color = glassContainerColor(0.92f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(18.dp),
                border = glassSpecularBorder(),
                modifier = Modifier.width(460.dp),
            ) {
                Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isNewer) "Update Available · ${rel.version}" else "Latest Release · ${rel.version}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        IconButton(onClick = { if (!downloading) updatePopupOpen = false }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(
                        text = "Installed: $currentVersion · Latest on GitHub: ${rel.version}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = rel.notes.take(800),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                        )
                    }
                    if (downloading) {
                        LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Downloading ${rel.assetName ?: "release"}... ${(downloadProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val readyFile = downloadedFile
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (readyFile != null && readyFile.exists()) {
                            Button(
                                onClick = { runCatching { Desktop.getDesktop().open(readyFile) } },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Install ${readyFile.name}")
                            }
                        } else if (rel.assetUrl != null) {
                            Button(
                                onClick = {
                                    downloading = true
                                    downloadProgress = 0f
                                    scope.launch {
                                        val dlResult = withContext(Dispatchers.IO) {
                                            runCatching {
                                                val dir = File(DesktopSettings.homeDir, "updates").apply { mkdirs() }
                                                val outFile = File(dir, rel.assetName ?: "VetroWave-${rel.version}.bin")
                                                val dlReq = Request.Builder().url(rel.assetUrl).build()
                                                Http.client.newCall(dlReq).execute().use { resp ->
                                                    check(resp.isSuccessful) { "Download HTTP ${resp.code}" }
                                                    val body = resp.body ?: error("Empty download body")
                                                    val total = (body.contentLength().takeIf { it > 0 } ?: rel.assetSize ?: 0L)
                                                    body.byteStream().use { input ->
                                                        outFile.outputStream().use { output ->
                                                            val buf = ByteArray(16 * 1024)
                                                            var readTotal = 0L
                                                            while (true) {
                                                                val n = input.read(buf)
                                                                if (n <= 0) break
                                                                output.write(buf, 0, n)
                                                                readTotal += n
                                                                if (total > 0L) {
                                                                    downloadProgress = (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                outFile
                                            }
                                        }
                                        downloading = false
                                        dlResult.onSuccess { f ->
                                            downloadedFile = f
                                            controller.showToast("Downloaded ${f.name} to updates folder.")
                                        }.onFailure { err ->
                                            controller.showToast("Download failed: ${err.message}")
                                        }
                                    }
                                },
                                enabled = !downloading,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download ${rel.assetName ?: "Update"}")
                            }
                        }
                        OutlinedButton(onClick = { openBrowserUrl(rel.releaseUrl) }) {
                            Text("View on GitHub")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageSettingsSection(controller: DesktopAppController) {
    val appLanguage by DesktopSettings.appLanguage.collectAsState()
    val translationLang by DesktopSettings.translationLanguage.collectAsState()

    DesktopSettingsGroupCard("App & Lyrics Translation Language") {
        Text("Interface Language", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("System Default", "English", "Hindi", "Spanish", "Japanese", "Korean").forEach { lang ->
                DesktopSelectablePill(lang, selected = appLanguage == lang) {
                    DesktopSettings.setAppLanguage(lang)
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Text("Default Synced Lyrics Translation Language", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "" to "Original Only",
                "en" to "English",
                "hi" to "Hindi",
                "es" to "Spanish",
                "fr" to "French",
                "ja" to "Japanese",
                "ko" to "Korean",
            ).forEach { (code, label) ->
                DesktopSelectablePill(label, selected = translationLang == code) {
                    DesktopSettings.setTranslationLanguage(code)
                }
            }
        }
    }
}

@Composable
private fun CustomRgbSlidersRow(
    title: String,
    argb: Long,
    onColorChange: (Long) -> Unit,
) {
    val c = Color(argb.toInt())
    var r by remember(argb) { mutableFloatStateOf(c.red) }
    var g by remember(argb) { mutableFloatStateOf(c.green) }
    var b by remember(argb) { mutableFloatStateOf(c.blue) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(Color(r, g, b, 1f)).border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape))
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Slider(value = r, onValueChange = { r = it }, onValueChangeFinished = { onColorChange(Color(r, g, b, 1f).toArgb().toLong() and 0xFFFFFFFFL) }, modifier = Modifier.weight(1f))
            Slider(value = g, onValueChange = { g = it }, onValueChangeFinished = { onColorChange(Color(r, g, b, 1f).toArgb().toLong() and 0xFFFFFFFFL) }, modifier = Modifier.weight(1f))
            Slider(value = b, onValueChange = { b = it }, onValueChangeFinished = { onColorChange(Color(r, g, b, 1f).toArgb().toLong() and 0xFFFFFFFFL) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun DesktopSettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val dark = MaterialTheme.colorScheme.background.let { (it.red + it.green + it.blue) / 3f < 0.5f }
    Surface(
        color = glassContainerColor(if (dark) 0.36f else 0.62f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(16.dp),
        border = glassSpecularBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun DesktopSelectablePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else glassContainerColor(),
        contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.85.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun DesktopSettingsToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun openBrowserUrl(url: String) {
    runCatching {
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(url))
    }
}

private fun openLocalFolder(path: String, controller: DesktopAppController) {
    runCatching {
        val dir = java.io.File(path).apply { mkdirs() }
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(dir)
    }.onFailure {
        controller.showToast("Folder path: $path")
    }
}
