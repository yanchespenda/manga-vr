package app.mangavr.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.mangavr.core.MangaServer
import app.mangavr.core.ServerException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/** A long webtoon page stays sharp, while a huge scan does not fill the memory. */
private const val MAX_PIXELS = 24_000_000L

/** Decoded pages around the visible one. Call it from one thread, the one [scope] runs on. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class PageBitmaps(private val server: MangaServer, private val scope: CoroutineScope) {
    private val loading = mutableMapOf<String, Deferred<Bitmap?>>()

    /** Starts loading [paths], the most urgent first, and forgets every other page. */
    fun keep(paths: List<String>) {
        (loading.keys - paths.toSet()).forEach { loading.remove(it)?.cancel() }
        paths.filterNot { it in loading }.forEach { path ->
            loading[path] = scope.async { load(path) }
        }
    }

    /** Null when the page cannot be shown; the next [keep] tries it again. */
    suspend fun get(path: String): Bitmap? {
        val bitmap = loading[path]?.await()
        if (bitmap == null) loading.remove(path)

        return bitmap
    }

    /** The page if it is ready to be shown now. */
    fun ready(path: String): Bitmap? = loading[path]?.takeIf { it.isCompleted && !it.isCancelled }?.getCompleted()

    private suspend fun load(path: String): Bitmap? =
        try {
            val bytes = server.page(path)
            withContext(Dispatchers.Default) { decode(bytes)?.also(Bitmap::prepareToDraw) }
        } catch (_: ServerException) {
            null
        }
}

private fun decode(bytes: ByteArray): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    var sample = 1
    val pixels = options.outWidth.toLong() * options.outHeight
    while (pixels / (sample.toLong() * sample) > MAX_PIXELS) sample *= 2
    options.inJustDecodeBounds = false
    options.inSampleSize = sample

    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}
