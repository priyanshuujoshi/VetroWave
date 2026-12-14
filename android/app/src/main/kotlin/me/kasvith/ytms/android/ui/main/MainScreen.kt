package me.kasvith.ytms.android.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import me.kasvith.ytms.android.bridge.CoreInfoResult
import me.kasvith.ytms.android.bridge.NativeCore
import me.kasvith.ytms.android.ui.theme.YtmsTheme

@Composable
fun MainScreen(
  onItemClick: (NavKey) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var coreInfo by remember { mutableStateOf<CoreInfoResult?>(null) }

  LaunchedEffect(Unit) {
    coreInfo = NativeCore.ensureInitialized(context.applicationContext)
  }

  MainScreenContent(
    coreInfo = coreInfo,
    onRecheckCore = { coreInfo = NativeCore.ensureInitialized(context.applicationContext) },
    modifier = modifier,
  )
}

@Composable
internal fun MainScreenContent(
  coreInfo: CoreInfoResult?,
  onRecheckCore: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val backdropBrush =
    Brush.verticalGradient(
      colors =
        listOf(
          Color(0xFF0A2454),
          Color(0xFF071636),
          Color(0xFF060B18),
          Color(0xFF03050C),
        )
    )

  val ambientGlow =
    Brush.radialGradient(
      colors =
        listOf(
          Color(0x4D38BDF8),
          Color(0x223B82F6),
          Color.Transparent,
        ),
      center = Offset(240f, 180f),
      radius = 850f,
    )

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(backdropBrush)
        .background(ambientGlow)
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .safeDrawingPadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 18.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      LiquidGlassCard(shapeRadius = 28) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "ytms",
              color = Color.White,
              fontSize = 30.sp,
              fontWeight = FontWeight.Bold,
              letterSpacing = (-0.5).sp,
            )
            Text(
              text = "YouTube Music for Android",
              color = Color(0xCCDBEAFE),
              fontSize = 14.sp,
            )
          }

          Box(
            modifier =
              Modifier
                .clip(CircleShape)
                .background(Color(0x3338BDF8))
                .border(1.dp, Color(0x667DD3FC), CircleShape)
                .padding(horizontal = 12.dp, vertical = 6.dp)
          ) {
            Text(
              text = "Milestone A1",
              color = Color(0xFFE0F2FE),
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }

      LiquidGlassCard(shapeRadius = 24) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          val ok = coreInfo?.ok == true
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier =
                Modifier
                  .size(10.dp)
                  .clip(CircleShape)
                  .background(if (ok) Color(0xFF4ADE80) else Color(0xFFFB7185))
            )
            Text(
              text =
                when {
                  coreInfo == null -> "Loading Rust JNI core..."
                  ok -> "Rust Core Connected via JNI"
                  else -> "Rust Core Error"
                },
              color = Color.White,
              fontSize = 17.sp,
              fontWeight = FontWeight.SemiBold,
            )
          }

          if (coreInfo != null && coreInfo.ok) {
            InfoRow("Crate", "${coreInfo.crateName} v${coreInfo.version}")
            InfoRow("CPU ABI", coreInfo.arch)
            InfoRow("Target OS", coreInfo.os)
            InfoRow("TLS / JS Solver", "rustls (ring) + boa_engine")
            InfoRow("Vault Path", coreInfo.appDataDir)
          } else if (coreInfo?.error != null) {
            Text(
              text = coreInfo.error,
              color = Color(0xFFFDA4AF),
              fontSize = 13.sp,
            )
          }

          Spacer(modifier = Modifier.height(4.dp))
          Button(
            onClick = onRecheckCore,
            shape = CircleShape,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = Color(0x3DF43F5E),
                contentColor = Color.White,
              ),
          ) {
            Text("Verify Rust JNI Bridge", fontWeight = FontWeight.SemiBold)
          }
        }
      }

      LiquidGlassCard(shapeRadius = 24) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Android Port Roadmap",
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
          )
          MilestoneRow("A1", "Toolchain, Rust JNI (.so) & Liquid Glass shell", done = true)
          MilestoneRow("A2", "Home, Explore, Search & Media3 ExoPlayer", done = false)
          MilestoneRow("A3", "Android Keystore auth, Library, Liked & Playlists", done = false)
          MilestoneRow("A4", "Now Playing, Synced Lyrics, Comments & Themes", done = false)
        }
      }
    }
  }
}

@Composable
private fun LiquidGlassCard(
  shapeRadius: Int,
  content: @Composable () -> Unit,
) {
  val shape = RoundedCornerShape(shapeRadius.dp)
  val fillBrush =
    Brush.linearGradient(
      colors =
        listOf(
          Color(0x2EFFFFFF),
          Color(0x14FFFFFF),
          Color(0x1E93C5FD),
        ),
      start = Offset.Zero,
      end = Offset(600f, 600f),
    )
  val borderBrush =
    Brush.linearGradient(
      colors =
        listOf(
          Color(0x66FFFFFF),
          Color(0x1FFFFFFF),
          Color(0x4D7DD3FC),
        )
    )

  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(fillBrush)
        .border(1.dp, borderBrush, shape)
        .padding(18.dp)
  ) {
    content()
  }
}

@Composable
private fun InfoRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text = label, color = Color(0x99DBEAFE), fontSize = 13.sp)
    Text(
      text = value,
      color = Color.White,
      fontSize = 13.sp,
      fontWeight = FontWeight.Medium,
    )
  }
}

@Composable
private fun MilestoneRow(code: String, description: String, done: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier =
        Modifier
          .clip(CircleShape)
          .background(if (done) Color(0x404ADE80) else Color(0x1FFFFFFF))
          .border(1.dp, if (done) Color(0x804ADE80) else Color(0x33FFFFFF), CircleShape)
          .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
      Text(
        text = code,
        color = if (done) Color(0xFFDCFCE7) else Color(0xCCDBEAFE),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
      )
    }
    Text(
      text = description,
      color = if (done) Color.White else Color(0xB3DBEAFE),
      fontSize = 13.sp,
    )
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun MainScreenPreview() {
  YtmsTheme(darkTheme = true, dynamicColor = false) {
    MainScreenContent(
      coreInfo =
        CoreInfoResult(
          ok = true,
          crateName = "ytm_core",
          version = "0.1.0",
          arch = "aarch64",
          os = "android",
          appDataDir = "/data/user/0/me.kasvith.ytms.android/files",
        )
    )
  }
}
