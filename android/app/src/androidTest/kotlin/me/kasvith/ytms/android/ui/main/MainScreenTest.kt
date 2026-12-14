package me.kasvith.ytms.android.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import me.kasvith.ytms.android.bridge.CoreInfoResult
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** UI tests for [me.kasvith.ytms.android.ui.main.MainScreenContent]. */
class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun setup() {
    composeTestRule.setContent {
      MainScreenContent(
        coreInfo =
          CoreInfoResult(
            ok = true,
            crateName = "ytm_core",
            version = "0.1.0",
            arch = "aarch64",
            os = "android",
            appDataDir = "/data/local/tmp",
          )
      )
    }
  }

  @Test
  fun rustCoreBanner_isDisplayed() {
    composeTestRule.onNodeWithText("Rust Core Connected via JNI").assertExists()
    composeTestRule.onNodeWithText("ytm_core v0.1.0").assertExists()
  }
}
