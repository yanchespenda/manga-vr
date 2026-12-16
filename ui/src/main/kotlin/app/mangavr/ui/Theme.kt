package app.mangavr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meta.spatial.uiset.theme.SpatialTheme
import com.meta.spatial.uiset.theme.darkSpatialColorScheme
import com.meta.spatial.uiset.theme.interFontFamily

/** White on warm grey glass, which lets a little of the real room through. */
internal object Palette {
    val Text = Color.White
    val Dim = Color.White.copy(alpha = 0.7f)
    val Fill = Color.White.copy(alpha = 0.1f)
    val Selected = Color.White.copy(alpha = 0.24f)
    val Well = Color.Black.copy(alpha = 0.26f)
    val Line = Color.White.copy(alpha = 0.12f)
    val Shade = Color.Black.copy(alpha = 0.6f)
    val Accent = Color(0xFFFFB978)
    val Danger = Color(0xFFFF5A50)
}

internal object Space {
    val Small = 8.dp
    val Medium = 16.dp
    val Large = 24.dp
    val Edge = 32.dp
}

internal object Corners {
    val Card = RoundedCornerShape(16.dp)
    val Group = RoundedCornerShape(20.dp)
    val Pane = RoundedCornerShape(28.dp)
    val Window = RoundedCornerShape(36.dp)
    val Pill = CircleShape
}

/** In milliseconds. Things leave faster than they arrive. */
internal object Motion {
    const val LEAVE = 180
    const val ARRIVE = 320
}

private fun text(size: Int, lineHeight: Int, weight: FontWeight) =
    TextStyle(fontFamily = interFontFamily, fontSize = size.sp, lineHeight = lineHeight.sp, fontWeight = weight)

private val TYPOGRAPHY = Typography(
    displaySmall = text(38, 44, FontWeight.Bold),
    headlineMedium = text(26, 32, FontWeight.Bold),
    titleLarge = text(17, 22, FontWeight.Bold),
    titleMedium = text(14, 20, FontWeight.Bold),
    bodyLarge = text(14, 20, FontWeight.Medium),
    bodyMedium = text(12, 16, FontWeight.Medium),
    labelLarge = text(14, 20, FontWeight.Medium),
)

private val SPATIAL_COLORS = darkSpatialColorScheme().copy(
    primaryButton = Palette.Text,
    secondaryButton = Palette.Fill,
    negativeButton = Palette.Danger,
    hover = Color.White.copy(alpha = 0.08f),
    pressed = Color.White.copy(alpha = 0.16f),
)

/** The spatial theme goes inside: its highlight for what the controller points at has to replace Material's ripple. */
@Composable
internal fun MangaTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Palette.Text,
        onSurface = Palette.Text,
        onSurfaceVariant = Palette.Dim,
        error = Palette.Danger,
    )
    MaterialTheme(colors, typography = TYPOGRAPHY) {
        SpatialTheme(SPATIAL_COLORS) {
            CompositionLocalProvider(
                LocalContentColor provides Palette.Text,
                LocalTextStyle provides TYPOGRAPHY.bodyLarge,
                content = content,
            )
        }
    }
}

private val GLASS = Brush.verticalGradient(listOf(Color(0xDB57534F), Color(0xDB403C38)))
private val GLASS_EDGE = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.38f),
    0.4f to Color.White.copy(alpha = 0.07f),
    1f to Color.White.copy(alpha = 0.16f),
)

/** Horizon OS cannot blur what is behind a window, so this is only tinted, with light along its edge. */
internal fun Modifier.glass(shape: Shape = Corners.Pane): Modifier =
    background(GLASS, shape).border(1.dp, GLASS_EDGE, shape)

private val SHEET = Color(0xFF3A3633)

/** For what lies over other content that should not shine through. */
internal fun Modifier.sheet(shape: Shape = Corners.Pane): Modifier =
    background(SHEET, shape).border(1.dp, GLASS_EDGE, shape)

/** Lets scrolling content fade away under a header instead of cutting it off. */
internal fun Modifier.fadingTop(height: Dp = Space.Medium): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = height.toPx()),
            size = Size(size.width, height.toPx()),
            blendMode = BlendMode.DstIn,
        )
    }
