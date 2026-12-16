package me.priyanshu.vetrowave.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.priyanshu.vetrowave.desktop.state.DesktopLogo
import org.jetbrains.skia.Image as SkiaImage
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

object DesktopLogoAssets {
    private val cache = HashMap<String, ImageBitmap>()

    fun bitmapFor(logo: DesktopLogo): ImageBitmap = synchronized(cache) {
        cache.getOrPut(logo.resourceName) {
            val bytes = Thread.currentThread().contextClassLoader
                .getResourceAsStream(logo.resourceName)?.readBytes()
                ?: error("Missing desktop logo resource: ${logo.resourceName}")
            SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
        }
    }

    fun awtImageFor(logo: DesktopLogo): BufferedImage? = runCatching {
        Thread.currentThread().contextClassLoader
            .getResourceAsStream(logo.resourceName)?.use { ImageIO.read(it) }
    }.getOrNull()
}

@Composable
fun VetroDesktopLogoBadge(
    logo: DesktopLogo,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
) {
    val bmp = remember(logo) { DesktopLogoAssets.bitmapFor(logo) }
    Image(
        painter = BitmapPainter(bmp),
        contentDescription = "VetroWave (${logo.title})",
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(cornerRadius)),
    )
}

/** Crisp background-free VetroWave V symbol with floating center dot (matching logo_minimal without card backdrop). */
@Composable
fun VetroWaveSymbolV(
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = (w * 0.22f).coerceAtLeast(2f)
        val topY = h * 0.24f
        val botY = h * 0.84f
        val leftX = w * 0.20f
        val rightX = w * 0.80f
        val apexX = w * 0.50f

        // Right arm (slightly softer depth)
        drawLine(
            color = tint.copy(alpha = 0.72f),
            start = Offset(rightX, topY),
            end = Offset(apexX, botY),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        // Left arm (vivid foreground)
        drawLine(
            color = tint.copy(alpha = 0.96f),
            start = Offset(leftX, topY),
            end = Offset(apexX, botY),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        // Centered pulse dot inside the V
        drawCircle(
            color = tint.copy(alpha = 0.96f),
            radius = stroke * 0.52f,
            center = Offset(apexX, h * 0.25f),
        )
    }
}
