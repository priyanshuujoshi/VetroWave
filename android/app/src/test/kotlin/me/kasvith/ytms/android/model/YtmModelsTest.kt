package me.kasvith.ytms.android.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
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
}
