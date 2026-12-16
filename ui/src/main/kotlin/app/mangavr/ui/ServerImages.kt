package app.mangavr.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.mangavr.core.MangaServer
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.maxBitmapSize
import coil3.size.Size
import okio.Buffer
import okio.FileSystem

private const val COVER_RATIO = 2f / 3f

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
        .build()

/** Stays a plain box while loading, and when the server has no usable image. */
@Composable
internal fun CoverImage(server: MangaServer, path: String?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = path?.let { ServerImage(server, it, ImageKind.Cover) },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .aspectRatio(COVER_RATIO)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}
