package app.mangavr.ui

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.mangavr.core.MangaServer
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.crossfade
import coil3.request.maxBitmapSize
import coil3.size.Size
import okio.Buffer
import okio.FileSystem

private const val COVER_RATIO = 2f / 3f
private val CoverCorner = 12.dp

/** How long the light takes to cross a cover that is loading. */
private const val LIGHT_MILLIS = 1200

/** Coil would shrink anything above 4096 pixels, which leaves nothing to read of a long webtoon page. */
private val MAX_BITMAP = Size(4096, 16384)

internal enum class ImageKind { Cover, Page }

internal data class ServerImage(val server: MangaServer, val path: String, val kind: ImageKind) {
    suspend fun download(): ByteArray = when (kind) {
        ImageKind.Cover -> server.thumbnail(path)
        ImageKind.Page -> server.page(path)
    }
}

/** Images come from [MangaServer], which knows the login and keeps the files on disk. Coil decodes and scales them. */
internal fun serverImageLoader(context: Context): ImageLoader =
    ImageLoader.Builder(context)
        .components {
            add(Keyer<ServerImage> { image, _ -> "${image.server.hashCode()} ${image.path}" })
            add(
                Fetcher.Factory<ServerImage> { image, _, _ ->
                    Fetcher {
                        val bytes = Buffer().write(image.download())
                        SourceFetchResult(ImageSource(bytes, FileSystem.SYSTEM), mimeType = null, DataSource.NETWORK)
                    }
                },
            )
        }
        .maxBitmapSize(MAX_BITMAP)
        .crossfade(Motion.LEAVE)
        .build()

/** A light moves over the box while the cover loads. Without a usable image it stays a plain box. */
@Composable
internal fun CoverImage(server: MangaServer, path: String?, modifier: Modifier = Modifier) {
    var isLoading by remember(path) { mutableStateOf(false) }

    AsyncImage(
        model = path?.let { ServerImage(server, it, ImageKind.Cover) },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onState = { isLoading = it is AsyncImagePainter.State.Loading },
        modifier = modifier
            .aspectRatio(COVER_RATIO)
            .clip(RoundedCornerShape(CoverCorner))
            .background(Palette.Fill)
            .then(if (isLoading) Modifier.movingLight() else Modifier),
    )
}

@Composable
private fun Modifier.movingLight(): Modifier {
    val part by rememberInfiniteTransition().animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(LIGHT_MILLIS, easing = LinearEasing)),
    )

    // Read while drawing, so that the light does not compose the card again for every frame.
    return drawBehind {
        val start = Offset(part * size.width, part * size.height)
        val colors = listOf(Color.Transparent, Palette.Fill, Color.Transparent)
        drawRect(Brush.linearGradient(colors, start, start + Offset(size.width, size.height)))
    }
}
