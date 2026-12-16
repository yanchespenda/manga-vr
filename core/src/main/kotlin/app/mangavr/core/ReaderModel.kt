package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Side { Left, Right }

data class ReaderState(
    /** Paths for [MangaServer.page]. */
    val pages: List<String> = emptyList(),
    /** The page the reader is at, counted from 0. With two pages, its neighbour is visible too. */
    val page: Int = 0,
    val settings: ReadingSettings,
    val widePages: Set<Int> = emptySet(),
    val isLoading: Boolean = true,
    val error: ServerException? = null,
    /** Grows each time the user jumps to a page, so that a webtoon knows it has to scroll there. */
    val jumps: Int = 0,
) {
    val spreads: List<List<Int>> = spreads(pages.size, settings.layout, widePages)
    val position: Int = spreads.indexOfFirst { page in it }

    /** The pages on screen, in reading order. Empty until the chapter is open. */
    val visible: List<Int> = spreads.getOrElse(position) { emptyList() }

    val isWebtoon: Boolean = settings.layout == PageLayout.Webtoon
    val isAtLastPage: Boolean = pages.isNotEmpty() && pages.lastIndex in visible

    /** Whether what lies on [side] of the screen comes next. A webtoon has no sides, so right simply means on. */
    fun isForward(side: Side): Boolean =
        (side == Side.Left) == (!isWebtoon && settings.direction == ReadingDirection.RightToLeft)
}

/**
 * One open chapter. Turning past its last page goes on to [nextChapter].
 * Call it from one thread, the one [scope] runs on.
 */
class ReaderModel internal constructor(
    val mangaTitle: String,
    val chapter: Chapter,
    val server: MangaServer,
    val isSaveFailing: StateFlow<Boolean>,
    private var reading: Reading,
    val nextChapter: Chapter?,
    private val scope: CoroutineScope,
    private val onReading: (Reading) -> Unit = {},
    private val onNextChapter: () -> Unit = {},
    private val onProgress: (Progress) -> Unit,
) {
    private val _state = MutableStateFlow(ReaderState(settings = reading.settings))
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    /** How far a webtoon is scrolled into the current page, in page widths. Moves along between window and room. */
    var pageOffset = 0f
        private set

    /** The last page of a webtoon can be very long, so reaching its top is not the end. */
    private var isAtStripEnd = false

    private var job: Job? = null
    private var reported: Progress? = null

    init {
        load()
    }

    fun load() {
        job?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        job = scope.launch {
            try {
                open(server.chapterPages(chapter.id))
            } catch (e: ServerException) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    private fun open(pages: List<String>) {
        val start = if (chapter.isRead) 0 else chapter.lastPageRead.coerceIn(0, maxOf(pages.lastIndex, 0))
        _state.update { it.copy(pages = pages, page = start, isLoading = false) }

        // Only opening a chapter is not progress, unless all of what is left is already on screen.
        val progress = progress()
        if (progress?.isFinished == true && !chapter.isRead) report() else reported = progress
    }

    /** Turns to what lies on [side] of the screen. Returns false at either end of the chapter. */
    fun turnTowards(side: Side): Boolean = if (state.value.isForward(side)) next() else previous()

    fun next(): Boolean = turn(1) || (state.value.isAtLastPage && openNextChapter())

    /** Returns false when this is the last chapter. */
    fun openNextChapter(): Boolean {
        if (nextChapter == null) return false
        onNextChapter()

        return true
    }

    fun previous(): Boolean = turn(-1)

    /** Goes straight to [page], for example because the page was swiped in or picked on the slider. */
    fun goTo(page: Int) {
        val current = state.value
        if (page !in current.pages.indices || (page in current.visible && !current.isWebtoon)) return
        pageOffset = 0f
        _state.update { it.copy(page = page, jumps = it.jumps + 1) }
        report()
    }

    private fun turn(step: Int): Boolean {
        val target = state.value.run { spreads.getOrNull(position + step) } ?: return false
        pageOffset = 0f
        _state.update { it.copy(page = target.first()) }
        report()

        return true
    }

    /** Follows the scrolling of a webtoon. At the end the last page counts, even when it is too short to reach the top. */
    fun scrolledTo(position: StripPosition, isAtEnd: Boolean) {
        val current = state.value
        if (!current.isWebtoon || position.page !in current.pages.indices) return
        isAtStripEnd = isAtEnd
        val page = if (isAtEnd) current.pages.lastIndex else position.page
        pageOffset = if (page == position.page) position.offset else 0f
        if (page != current.page) _state.update { it.copy(page = page) }
        report()
    }

    fun changeSettings(changed: ReadingSettings) = apply(Reading(changed, isChosen = true))

    private fun apply(changed: Reading) {
        reading = changed
        pageOffset = 0f
        onReading(changed)
        _state.update { it.copy(settings = changed.settings) }
        report()
    }

    /** The size of a page is only known once its image has arrived. It can show that this is a webtoon. */
    fun measured(page: Int, width: Int, height: Int) {
        val current = state.value
        if (width > height && page !in current.widePages) {
            _state.update { it.copy(widePages = it.widePages + page) }
            report()
        }
        if (isStripPage(width, height) && !reading.isChosen && !current.isWebtoon) {
            apply(Reading(current.settings.copy(layout = PageLayout.Webtoon)))
        }
    }

    private fun progress(): Progress? {
        val current = state.value
        val lastVisible = current.visible.lastOrNull() ?: return null

        return Progress(chapter.id, lastVisible, isFinished = current.isAtLastPage && (!current.isWebtoon || isAtStripEnd))
    }

    private fun report() {
        val progress = progress()
        if (progress == null || progress == reported) return
        reported = progress
        onProgress(progress)
    }
}
