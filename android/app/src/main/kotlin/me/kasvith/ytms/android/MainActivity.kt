package me.kasvith.ytms.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import me.kasvith.ytms.android.ui.YtmsApp
import me.kasvith.ytms.android.ui.theme.YtmsTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )

    setContent {
      var isDarkTheme by remember { mutableStateOf(true) }
      YtmsTheme(darkTheme = isDarkTheme, dynamicColor = false) {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = if (isDarkTheme) Color(0xFF02040A) else Color(0xFFF1F5F9),
        ) {
          YtmsApp(
            onThemeDarkChanged = { dark ->
              if (isDarkTheme != dark) {
                isDarkTheme = dark
                val style =
                  if (dark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                  } else {
                    SystemBarStyle.light(
                      android.graphics.Color.TRANSPARENT,
                      android.graphics.Color.TRANSPARENT,
                    )
                  }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
              }
            }
          )
        }
      }
    }
  }
}
