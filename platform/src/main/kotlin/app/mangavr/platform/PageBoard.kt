package app.mangavr.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Surface
import app.mangavr.core.Zoom
import com.meta.spatial.core.Entity
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private const val MAX_TEXTURE_WIDTH = 4096
private const val MAX_TEXTURE_HEIGHT = 2560
private const val STRIP_WIDTH = 1080

/** How much the shape of a page may differ from its board, and how much sharper than the board it may be. */
private const val SHAPE_TOLERANCE = 0.03f
private const val SIZE_TOLERANCE = 1.08f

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
 * What a [PageBoard] shows: [picture], moved by [offset] board widths while it slides. The [neighbour] fills the space
 * that leaves, on the side the picture moved away from.
 */
internal data class Frame(
    val board: PageBoard,
    val picture: Picture,
    val offset: Float = 0f,
    val neighbour: Picture? = null,
)

/**
 * The panel in the room that shows a [Picture]. Its texture has a fixed size, one texel for each pixel of the page, and
 * zooming draws the page again instead of stretching the texture. Draws on any thread.
 */
internal class PageBoard(val width: Int, val height: Int, val aspect: Float) {
    lateinit var entity: Entity
    private var surface: Surface? = null

    /**
     * A wider or narrower page gets a board of its own shape. Pages of one chapter often differ by a few pixels though,
     * and making another panel for that would interrupt the turning.
     */
    fun fits(picture: Picture): Boolean =
        abs(picture.aspect / aspect - 1) <= SHAPE_TOLERANCE && picture.height <= height * SIZE_TOLERANCE

    @Synchronized
    fun attach(surface: Surface) {
        this.surface = surface
    }

    /** On the GPU, because drawing a large page in software takes longer than one frame. */
    @Synchronized
    fun draw(frame: Frame, zoom: Zoom) {
        val surface = surface?.takeIf { it.isValid } ?: return
        val canvas = surface.lockHardwareCanvas()
        try {
            canvas.drawColor(Color.BLACK)
            canvas.draw(frame.picture, frame.offset, zoom)
            frame.neighbour?.let { canvas.draw(it, frame.offset - sign(frame.offset), Zoom()) }
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
    }

    private fun Canvas.draw(picture: Picture, offset: Float, zoom: Zoom) {
        val fit = minOf(width.toFloat() / picture.width, height.toFloat() / picture.height)
        val left = (width - picture.width * fit) / 2 + offset * width
        val top = (height - picture.height * fit) / 2
        withTranslation(left, top) {
            scale(fit, fit)
            clipRect(0, 0, picture.width, picture.height)
            picture.draw(this, zoom)
        }
    }

    /** Waits for a drawing in progress, because the surface goes away with the entity. */
    @Synchronized
    fun destroy() {
        surface = null
        entity.destroy()
    }
}

private inline fun Canvas.withTranslation(x: Float, y: Float, draw: Canvas.() -> Unit) {
    val before = save()
    translate(x, y)
    draw()
    restoreToCount(before)
}
