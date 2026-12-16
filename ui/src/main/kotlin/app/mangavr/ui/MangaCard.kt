package app.mangavr.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mangavr.core.MangaServer
import app.mangavr.core.MangaSummary
import coil3.compose.AsyncImage

private const val LIFT = 0.05f

/** A cover with its title. It comes a little closer while it is pointed at. */
@Composable
internal fun MangaCard(
    server: MangaServer,
    manga: MangaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = manga.unreadCount.takeIf { it > 0 }?.toString(),
) {
    val interactions = remember { MutableInteractionSource() }
    val isHovered by interactions.collectIsHoveredAsState()
    val lift by animateFloatAsState(if (isHovered) 1 + LIFT else 1f, tween(Motion.LEAVE))

    Column(
        modifier = modifier.clickable(interactions, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(Space.Small),
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = lift
                    scaleY = lift
                }
                .clip(Corners.Card)
                .indication(interactions, LocalIndication.current),
        ) {
            CoverImage(server, manga.thumbnailPath, Modifier.fillMaxWidth())
            if (badge != null) {
                Text(
                    badge,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Space.Small)
                        .glass(Corners.Pill)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        Text(manga.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A cover, wide and out of focus, that fades into the window at its bottom. Behind a title and buttons. */
@Composable
internal fun Backdrop(server: MangaServer, path: String?, modifier: Modifier) {
    Box(
        modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.5f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
    ) {
        AsyncImage(
            model = path?.let { ServerImage(server, it, ImageKind.Cover) },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(24.dp),
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Palette.Shade, Color.Black.copy(alpha = 0.3f)))))
    }
}
