package app.mangavr.platform

import android.graphics.Bitmap
import app.mangavr.core.Strip
import app.mangavr.core.StripPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val PAGES_AHEAD = 3
private const val PAGES_BEHIND = 1
private const val SMALL_STEP = 0.01f

/**
 * A webtoon in the reading room: keeps only the pages around the view in memory. A page counts as one view high until
 * its image has arrived. Call it from one thread, the one [scope] runs on.
 */
internal class StripScroller(
    private val pages: List<String>,
    start: StripPosition,
    private val bitmaps: PageBitmaps,
    private val scope: CoroutineScope,
    private val failedPage: (Int) -> Bitmap,
    private val onShow: (Picture) -> Unit,
    private val onScroll: (StripPosition, isAtEnd: Boolean) -> Unit,
    private val onEnd: () -> Unit,
) {
    private val heights = MutableList(pages.size) { page ->
        // The view starts inside this page, so it is at least that high.
        if (page == start.page) start.offset + STRIP_VIEW_HEIGHT else STRIP_VIEW_HEIGHT
    }
    private val loaded = mutableMapOf<Int, Bitmap>()
    private val wanted = mutableSetOf<Int>()
    private var strip = Strip(heights.toList(), STRIP_VIEW_HEIGHT)
    private var position = start
    private var wasAtEnd = false

    init {
        load()
    }

    /** Moves by [distance] page widths, down when positive. Returns false when it is already at that end. */
    fun scroll(distance: Float): Boolean {
        val target = strip.move(position, distance)
        if (target == position) return false
        position = target
        load()
        show()
        report()

        return true
    }

    fun canScroll(isDown: Boolean): Boolean = strip.move(position, if (isDown) SMALL_STEP else -SMALL_STEP) != position

    private fun report() {
        val isAtEnd = pages.lastIndex in loaded && strip.isAtEnd(position)
        onScroll(position, isAtEnd)
        if (isAtEnd && !wasAtEnd) onEnd()
        wasAtEnd = isAtEnd
    }

    private fun load() {
        val visible = strip.visible(position).keys
        val first = visible.firstOrNull() ?: return
        val ahead = (visible.last() + 1..visible.last() + PAGES_AHEAD)
        val behind = (first - PAGES_BEHIND until first)
        val nearby = (visible + ahead + behind).filter { it in pages.indices }

        bitmaps.keep(nearby.map { pages[it] })
        loaded.keys.retainAll(nearby.toSet())
        wanted.retainAll(nearby.toSet())
        nearby.filter { wanted.add(it) }.forEach { page -> scope.launch { arrive(page) } }
    }

    private suspend fun arrive(page: Int) {
        val bitmap = bitmaps.get(pages[page]) ?: failedPage(page)
        if (page !in wanted) return
        loaded[page] = bitmap
        heights[page] = bitmap.height.toFloat() / bitmap.width
        strip = Strip(heights.toList(), STRIP_VIEW_HEIGHT)
        // The strip may have become shorter than where the view was.
        position = strip.move(position, 0f)
        load()
        show()
        report()
    }

    private fun show() {
        val visible = strip.visible(position).mapNotNull { (page, top) -> loaded[page]?.let { it to top } }
        if (visible.isNotEmpty()) onShow(StripPicture(visible))
    }
}
