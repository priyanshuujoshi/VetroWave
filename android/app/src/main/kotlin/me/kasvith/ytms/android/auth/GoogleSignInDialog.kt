package me.kasvith.ytms.android.auth

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.kasvith.ytms.android.ui.components.LiquidGlassBackdrop
import me.kasvith.ytms.android.ui.components.LiquidGlassContainer
import me.kasvith.ytms.android.ui.components.YtmsColors

private const val LOGIN_START_URL =
  "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleSignInDialog(
  onDismiss: () -> Unit,
  onCookiesCaptured: (String) -> Unit,
) {
  var currentUrl by remember { mutableStateOf(LOGIN_START_URL) }
  var progress by remember { mutableIntStateOf(0) }
  var blockedMessage by remember { mutableStateOf<String?>(null) }
  var captured by remember { mutableStateOf(false) }

  fun extractYouTubeCookies(): String? {
    val cm = CookieManager.getInstance()
    val merged = linkedMapOf<String, String>()
    listOf(
      "https://music.youtube.com",
      "https://www.youtube.com",
      "https://youtube.com",
    ).forEach { domain ->
      val raw = cm.getCookie(domain) ?: return@forEach
      raw.split(';').forEach { part ->
        val idx = part.indexOf('=')
        if (idx > 0) {
          val k = part.substring(0, idx).trim()
          val v = part.substring(idx + 1).trim()
          if (k.isNotEmpty()) merged[k] = v
        }
      }
    }
    val hasAuth =
      merged.containsKey("SAPISID") ||
        merged.containsKey("__Secure-3PAPISID") ||
        merged.containsKey("__Secure-1PAPISID")
    if (!hasAuth) return null
    return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    LiquidGlassBackdrop {
      Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
          }
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = Color(0xFF4ADE80),
            modifier = Modifier.size(16.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Sign in with Google",
              color = Color.White,
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = currentUrl,
              color = YtmsColors.GlassTextMuted,
              fontSize = 11.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Box(
            modifier =
              Modifier
                .clip(CircleShape)
                .background(Color(0x3838BDF8))
                .border(1.dp, Color(0x807DD3FC), CircleShape)
                .clickable {
                  val cookies = extractYouTubeCookies()
                  if (cookies != null && !captured) {
                    captured = true
                    onCookiesCaptured(cookies)
                  }
                }
                .padding(horizontal = 12.dp, vertical = 6.dp)
          ) {
            Text(
              text = "Finish",
              color = Color.White,
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }

        if (progress in 1..99) {
          LinearProgressIndicator(
            progress = { progress / 100f },
            color = YtmsColors.AccentSky,
            trackColor = Color(0x22FFFFFF),
            modifier = Modifier.fillMaxWidth().height(2.dp),
          )
        }

        if (blockedMessage != null) {
          LiquidGlassContainer(
            shape = RoundedCornerShape(16.dp),
            highlighted = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(Icons.Rounded.Warning, contentDescription = null, tint = Color(0xFFFBBF24))
              Text(
                text = blockedMessage.orEmpty(),
                color = Color(0xFFFEF3C7),
                fontSize = 13.sp,
              )
            }
          }
        }

        AndroidView(
          modifier = Modifier.fillMaxSize().weight(1f),
          factory = { ctx ->
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            WebView(ctx).apply {
              cm.setAcceptThirdPartyCookies(this, true)
              settings.javaScriptEnabled = true
              settings.domStorageEnabled = true
              webChromeClient =
                object : WebChromeClient() {
                  override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progress = newProgress
                  }
                }
              webViewClient =
                object : WebViewClient() {
                  override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                  ): Boolean {
                    val u = request?.url?.toString() ?: return false
                    currentUrl = u
                    if (u.contains("disallowed_useragent", ignoreCase = true)) {
                      blockedMessage =
                        "Google blocked embedded WebView login (disallowed_useragent). Close this dialog and report this so we can choose an approved sign-in method."
                    }
                    return false
                  }

                  override fun onPageFinished(view: WebView?, url: String?) {
                    val u = url.orEmpty()
                    currentUrl = u
                    if (u.contains("disallowed_useragent", ignoreCase = true)) {
                      blockedMessage =
                        "Google blocked embedded WebView login (disallowed_useragent). Close this dialog and report this."
                      return
                    }
                    view?.evaluateJavascript(
                      "(document.body && document.body.innerText ? document.body.innerText.slice(0, 1200) : '')",
                    ) { text ->
                      val lower = text.orEmpty().lowercase()
                      if (
                        lower.contains("browser or app may not be secure") ||
                        lower.contains("disallowed_useragent")
                      ) {
                        blockedMessage =
                          "Google flagged this embedded WebView as unsecure ('This browser or app may not be secure'). Please close and let me know."
                      }
                    }
                    if (u.startsWith("https://music.youtube.com") && !captured) {
                      val cookies = extractYouTubeCookies()
                      if (cookies != null) {
                        captured = true
                        onCookiesCaptured(cookies)
                      }
                    }
                  }
                }
              loadUrl(LOGIN_START_URL)
            }
          },
        )
      }
    }
  }
}
