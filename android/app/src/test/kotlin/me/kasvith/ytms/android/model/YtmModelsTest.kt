package me.kasvith.ytms.android.model

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.json.Json
import me.kasvith.ytms.android.offline.DownloadStatus
import me.kasvith.ytms.android.player.PlaybackUiState
import me.kasvith.ytms.android.ui.theme.AppCustomSettings
import me.kasvith.ytms.android.ui.theme.GlassMode
import me.kasvith.ytms.android.ui.theme.ResolvedThemeVisuals
import me.kasvith.ytms.android.ui.theme.THEME_PRESETS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtmModelsTest {
  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
  }

  @Test
  fun shelfItem_deserializesRustSerdeTaggedEnum() {
    val raw =
      """
      {
        "title": "Quick picks",
        "items": [
          {
            "kind": "track",
            "value": {
              "videoId": "abc123",
              "title": "Run Away",
              "artists": [{"name": "Marsh", "browseId": "UC123"}],
              "duration": 212.0,
              "thumbnails": [],
              "isExplicit": false,
              "isVideo": false
            }
          },
          {
            "kind": "album",
            "value": {
              "browseId": "MPRE1",
              "title": "Home",
              "subtitle": "Album · Marsh",
              "artists": [],
              "thumbnails": [],
              "isExplicit": false
            }
          },
          {
            "kind": "button",
            "value": {
              "title": "Charts",
              "browseId": "FEmusic_charts"
            }
          }
        ]
      }
      """.trimIndent()

    val shelf = json.decodeFromString(Shelf.serializer(), raw)
    assertEquals("Quick picks", shelf.title)
    assertEquals(3, shelf.items.size)
    assertTrue(shelf.items[0] is ShelfItem.TrackItem)
    assertTrue(shelf.items[1] is ShelfItem.AlbumItem)
    assertTrue(shelf.items[2] is ShelfItem.ButtonItem)

    val track = (shelf.items[0] as ShelfItem.TrackItem).value
    assertEquals("Run Away", track.title)
    assertEquals("Marsh", track.artistLine())
  }

  @Test
  fun formatHelpers_formatMinutesAndHours() {
    assertEquals("3:32", formatSeconds(212.0))
    assertEquals("1:01:05", formatSeconds(3665.0))
    assertEquals("0:00", formatMillis(0L))
    assertEquals("2:05", formatMillis(125_000L))
  }

  @Test
  fun accountAndHistory_deserializeFromRustPayloads() {
    val accountJson =
      """
      {
        "info": {
          "name": "Priya",
          "handle": "@priya",
          "photo": "https://example.com/p.jpg",
          "isPremium": true
        },
        "accounts": {
          "accountId": "1001",
          "channels": [
            { "pageId": "pg1", "name": "Priya", "handle": "@priya" }
          ]
        }
      }
      """.trimIndent()
    val bundle = json.decodeFromString(AccountBundle.serializer(), accountJson)
    assertEquals("Priya", bundle.info.name)
    assertEquals(true, bundle.info.isPremium)
    assertEquals("pg1", bundle.accounts.channels.first().pageId)

    val historyJson =
      """
      [
        {
          "title": "Today",
          "items": [
            {
              "track": {
                "videoId": "vid1",
                "title": "Midnight City",
                "artists": [],
                "thumbnails": [],
                "isExplicit": false,
                "isVideo": false
              },
              "feedbackToken": "fb_tok_1"
            }
          ]
        }
      ]
      """.trimIndent()
    val sections = json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(HistorySection.serializer()), historyJson)
    assertEquals("Today", sections.first().title)
    assertEquals("fb_tok_1", sections.first().items.first().feedbackToken)
  }

  @Test
  fun lyricsAndComments_deserializeFromRustPayloads() {
    val lyricsJson =
      """
      {
        "lines": [
          { "text": "Hello world", "start": 12.5 },
          { "text": "Second line", "start": 18.0 }
        ],
        "source": "LRCLib",
        "isSynced": true
      }
      """.trimIndent()
    val lyrics = json.decodeFromString(Lyrics.serializer(), lyricsJson)
    assertTrue(lyrics.isSynced)
    assertEquals("LRCLib", lyrics.source)
    assertEquals(12.5, lyrics.lines.first().start!!, 0.001)

    val commentsJson =
      """
      {
        "count": "42",
        "comments": [
          {
            "id": "c1",
            "author": "Alex",
            "text": "Drop at 1:42 hits hard",
            "likes": "15",
            "isHearted": true
          }
        ],
        "continuation": "next_tok"
      }
      """.trimIndent()
    val comments = json.decodeFromString(CommentsPage.serializer(), commentsJson)
    assertEquals("42", comments.count)
    assertEquals("Alex", comments.comments.first().author)
    assertTrue(comments.comments.first().isHearted)
  }

  @Test
  fun pcThemePresets_andGlassModes_resolveCleanly() {
    assertEquals(27, THEME_PRESETS.size)
    val customLight = AppCustomSettings(presetId = "custom", customModeIsDark = false, customPrimaryArgb = 0xFF10B981L, customSecondaryArgb = 0xFF34D399L, customDeepArgb = 0xFFD1FAE5L)
    val customLightVisuals = ResolvedThemeVisuals.build(customLight, null)
    assertFalse(customLightVisuals.isDark)
    val lightSettings = AppCustomSettings(presetId = "sakura-rose", glassMode = "clear", glassOpacity = 40)
    val lightVisuals = ResolvedThemeVisuals.build(lightSettings, null)
    assertFalse(lightVisuals.isDark)
    assertEquals(GlassMode.Clear, lightVisuals.glassMode)

    val solidSettings = AppCustomSettings(presetId = "golden-gate", glassMode = "off")
    val solidVisuals = ResolvedThemeVisuals.build(solidSettings, null)
    assertTrue(solidVisuals.isDark)
    assertEquals(GlassMode.Off, solidVisuals.glassMode)

    // Default Liquid Glass is crystal-clear transparent without theme color tinting
    val defaultSettings = AppCustomSettings()
    val defaultVisuals = ResolvedThemeVisuals.build(defaultSettings, null)
    assertEquals(GlassMode.Clear, defaultVisuals.glassMode)
    assertEquals(Color.White, defaultVisuals.surfaceTint)
    assertEquals(defaultVisuals.dockBaseColor.red, defaultVisuals.dockBaseColor.blue, 0.001f)
  }

  @Test
  fun downloadAndVideoControlsState_defaultsCleanly() {
    assertTrue(DownloadStatus.entries.contains(DownloadStatus.Paused))
    val playback = PlaybackUiState()
    assertEquals(1.0f, playback.playbackSpeed, 0.001f)
    assertEquals(null, playback.selectedVideoMaxHeight)
    assertFalse(playback.isSwitchingMode)
  }
}
