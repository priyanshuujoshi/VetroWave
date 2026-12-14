package me.kasvith.ytms.android.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import me.kasvith.ytms.android.model.BrowseLink
import me.kasvith.ytms.android.model.Track
import me.kasvith.ytms.android.player.PlaybackUiState
import me.kasvith.ytms.android.ui.player.FloatingGlassMiniPlayer
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MainScreenTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun setup() {
    val sampleTrack =
      Track(
        videoId = "abc",
        title = "Home",
        artists = listOf(BrowseLink(name = "Marsh")),
        duration = 210.0,
      )
    composeTestRule.setContent {
      FloatingGlassMiniPlayer(
        state = PlaybackUiState(currentTrack = sampleTrack, codecLabel = "Opus", isPlaying = true),
        isSignedIn = true,
        isLiked = false,
        onToggleLike = {},
        onExpand = {},
        onTogglePlayPause = {},
        onSkipNext = {},
      )
    }
  }

  @Test
  fun miniPlayer_displaysTrackAndCodec() {
    composeTestRule.onNodeWithText("Home").assertExists()
    composeTestRule.onNodeWithText("Marsh · Opus").assertExists()
  }
}
