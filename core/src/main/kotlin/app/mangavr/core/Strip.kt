package app.mangavr.core

/** A place in a webtoon: [offset] page widths below the top of [page]. */
data class StripPosition(val page: Int = 0, val offset: Float = 0f)

private const val ROUNDING = 0.001f

/** The pages of a webtoon, below each other and equally wide. Every length is in page widths. */
class Strip(private val heights: List<Float>, private val viewHeight: Float) {
    private val tops = heights.runningFold(0f, Float::plus)

    /** Moves down by [distance], or up when it is negative, but never past either end. */
    fun move(from: StripPosition, distance: Float): StripPosition {
        if (heights.isEmpty()) return from
        val lowest = (tops.last() - viewHeight).coerceAtLeast(0f)
        val top = (tops[from.page] + from.offset + distance).coerceIn(0f, lowest)
        val page = heights.indices.last { tops[it] <= top }

        return StripPosition(page, top - tops[page])
    }

    /** The pages in view, each with the distance from the top of the view to its own top. */
    fun visible(at: StripPosition): Map<Int, Float> {
        val top = tops[at.page] + at.offset

        return heights.indices
            .filter { tops[it + 1] > top && tops[it] < top + viewHeight }
            .associateWith { tops[it] - top }
    }

    fun isAtEnd(at: StripPosition): Boolean = tops[at.page] + at.offset + viewHeight >= tops.last() - ROUNDING
}
