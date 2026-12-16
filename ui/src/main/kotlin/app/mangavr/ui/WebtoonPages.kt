package app.mangavr.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.mangavr.core.ReaderModel
import app.mangavr.core.ReaderState
import app.mangavr.core.StripPosition
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Part of the window that one tap scrolls by, so that the last lines stay in view. */
private const val TAP_STEP = 0.8f

/** Pages kept ready around the view, as parts of the window. */
private const val AHEAD = 2f
private const val BEHIND = 0.5f

private val StripWidth = 720.dp

/** The pages as one strip. Scrolling follows the thumbstick and dragging; the sides scroll one step per tap. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WebtoonPages(model: ReaderModel, state: ReaderState, onControls: (isVisible: Boolean?) -> Unit) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = state.page)
    val ratios = remember { mutableStateMapOf<Int, Float>() }
    val scope = rememberCoroutineScope()
    val controls by rememberUpdatedState(onControls)

    KeepPosition(model, list)

    fun step(direction: Int) {
        scope.launch {
            val distance = direction * TAP_STEP * list.layoutInfo.viewportSize.height
            if (list.animateScrollBy(distance) == 0f && (direction < 0 || !model.next())) controls(true)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures { tap ->
                when {
                    tap.x < size.width / 3 -> step(-1)
                    tap.x > size.width * 2 / 3 -> step(1)
                    else -> controls(null)
                }
            }
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = list,
            horizontalAlignment = Alignment.CenterHorizontally,
            cacheWindow = remember { LazyLayoutCacheWindow(AHEAD, BEHIND) },
        ) {
            items(state.pages.size) { page ->
                val ratio = ratios[page]
                PageImage(
                    server = model.server,
                    path = state.pages[page],
                    number = page + 1,
                    isVisible = true,
                    alignment = Alignment.Center,
                    onSize = { width, height -> ratios[page] = width.toFloat() / height },
                    modifier = Modifier
                        .widthIn(max = StripWidth)
                        .fillMaxWidth()
                        // As high as the window until the size is known, so pages do not rush in all at once.
                        .then(if (ratio == null) Modifier.fillParentMaxHeight() else Modifier.aspectRatio(ratio)),
                )
            }
            item {
                Column(Modifier.padding(48.dp), Arrangement.Center, Alignment.CenterHorizontally) { ChapterEnd(model) }
            }
        }
    }
}

/** Starts where the model is, also within a long page, and tells it about every scroll after that. */
@Composable
private fun KeepPosition(model: ReaderModel, list: LazyListState) {
    val maxWidth = with(LocalDensity.current) { StripWidth.toPx() }
    fun pageWidth() = minOf(maxWidth, list.layoutInfo.viewportSize.width.toFloat())

    LaunchedEffect(list) {
        val (page, pages) = model.state.value.run { page to pages }
        val offset = model.pageOffset
        if (offset > 0) {
            // Until its image has been laid out, the page is too short to scroll into. The user may start first.
            fun isReady() = list.layoutInfo.visibleItemsInfo.any { it.index == page && it.size > offset * pageWidth() }
            snapshotFlow { isReady() || list.isScrollInProgress }.first { it }
            if (isReady()) list.scrollToItem(page, (offset * pageWidth()).toInt())
        }

        snapshotFlow {
            // What follows the last page is in view.
            val isAtEnd = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index == pages.size
            StripPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset / pageWidth()) to isAtEnd
        }.collect { (position, isAtEnd) -> if (pageWidth() > 0) model.scrolledTo(position, isAtEnd) }
    }
}
