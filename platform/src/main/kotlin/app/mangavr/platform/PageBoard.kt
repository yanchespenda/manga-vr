package app.mangavr.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Surface
import app.mangavr.core.Zoom
import com.meta.spatial.core.Entity
import kotlin.math.roundToInt

private const val MAX_TEXTURE_WIDTH = 4096
private const val MAX_TEXTURE_HEIGHT = 2560
private const val STRIP_WIDTH = 1080

/** In page widths. */
internal const val STRIP_VIEW_HEIGHT = 1.5f

/** Something to show on a [PageBoard]. [aspect] is its width for a height of one; the sizes are in pixels. */
internal interface Picture {
    val width: Int
    val height: Int
    val aspect: Float

    fun draw(canvas: Canvas, zoom: Zoom)
}

private val PAINT = Paint(Paint.FILTER_BITMAP_FLAG)

/** What is in view of a webtoon: pages with the distance from the top of the view to their top, in page widths. */
internal class StripPicture(private val pages: List<Pair<Bitmap, Float>>) : Picture {
    override val width = STRIP_WIDTH
    override val height = (STRIP_WIDTH * STRIP_VIEW_HEIGHT).roundToInt()
    override val aspect = 1 / STRIP_VIEW_HEIGHT

    override fun draw(canvas: Canvas, zoom: Zoom) {
        canvas.drawColor(Color.BLACK)
        pages.forEach { (page, top) ->
            val bottom = top + page.height.toFloat() / page.width
            canvas.drawBitmap(page, null, RectF(0f, top * width, width.toFloat(), bottom * width), PAINT)
        }
    }
}

/** One or two pages, from left to right, scaled to the same height. */
internal class Spread(private val pages: List<Bitmap>) : Picture {
    private val fullHeight = pages.maxOf { it.height }.toFloat()
    private val fullWidth = pages.sumOf { (it.width * fullHeight / it.height).toDouble() }.toFloat()
    private val fit = minOf(1f, MAX_TEXTURE_WIDTH / fullWidth, MAX_TEXTURE_HEIGHT / fullHeight)

    override val width = (fullWidth * fit).roundToInt().coerceAtLeast(1)
    override val height = (fullHeight * fit).roundToInt().coerceAtLeast(1)
    override val aspect = fullWidth / fullHeight

    override fun draw(canvas: Canvas, zoom: Zoom) {
        canvas.drawColor(Color.BLACK)
        canvas.scale(zoom.scale, zoom.scale)
        canvas.translate(-zoom.left * width, -zoom.top * height)

        var left = 0f
        pages.forEach { page ->
            val right = left + page.width.toFloat() * height / page.height
            canvas.drawBitmap(page, null, RectF(left, 0f, right, height.toFloat()), PAINT)
            left = right
        }
    }
}

/**
 * The panel in the room that shows a [Picture]. Its texture has a fixed size, one texel for each pixel of the page, and
 * zooming draws the page again instead of stretching the texture. Draws on any thread.
 */
internal class PageBoard(val width: Int, val height: Int, val aspect: Float) {
    lateinit var entity: Entity
    private var surface: Surface? = null

    @Synchronized
    fun attach(surface: Surface) {
        this.surface = surface
    }

    @Synchronized
    fun draw(picture: Picture, zoom: Zoom) {
        val surface = surface?.takeIf { it.isValid } ?: return
        val canvas = surface.lockCanvas(null)
        try {
            picture.draw(canvas, zoom)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
    }

    /** Waits for a drawing in progress, because the surface goes away with the entity. */
    @Synchronized
    fun destroy() {
        surface = null
        entity.destroy()
    }
}
