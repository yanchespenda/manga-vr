package app.mangavr.core

/** [Webtoon] is one long strip that scrolls down. */
enum class PageLayout { Single, Double, Webtoon }

enum class ReadingDirection { RightToLeft, LeftToRight }

data class ReadingSettings(
    val layout: PageLayout = PageLayout.Single,
    val direction: ReadingDirection = ReadingDirection.RightToLeft,
)

/**
 * Groups page indexes by what is shown at once, in reading order. With two pages, the first page (the cover) and
 * wide pages (already two pages in one image) stand alone.
 */
internal fun spreads(pageCount: Int, layout: PageLayout, widePages: Set<Int>): List<List<Int>> {
    if (layout != PageLayout.Double) return List(pageCount) { listOf(it) }

    return buildList {
        var page = 0
        while (page < pageCount) {
            val next = page + 1
            val isPair = page > 0 && next < pageCount && page !in widePages && next !in widePages
            add(if (isPair) listOf(page, next) else listOf(page))
            page += last().size
        }
    }
}
