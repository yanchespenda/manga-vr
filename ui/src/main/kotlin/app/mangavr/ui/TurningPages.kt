package app.mangavr.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mangavr.core.MangaServer
import app.mangavr.core.Push
import app.mangavr.core.ReaderModel
import app.mangavr.core.ReaderState
import app.mangavr.core.Side
import app.mangavr.core.StickPushDetector
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** Spreads kept ready on either side, so that their pages are decoded by the time they slide in. */
private const val NEARBY = 2

/** A drag turns the page after this part of the window, or when it is let go faster than this. */
private const val TURN_DISTANCE = 0.2f
private val TurnSpeed = 400.dp

/** Pages that slide along with the hand, and slide by themselves for a click or the thumbstick. */
@Composable
internal fun TurningPages(
    model: ReaderModel,
    state: ReaderState,
    onControls: (isVisible: Boolean?) -> Unit,
    end: @Composable () -> Unit,
) {
    val spreads = state.spreads
    val isFromRight = !state.isForward(Side.Right)
    // What follows the last page is the way to the next chapter.
    val pager = rememberPagerState(initialPage = state.position) { spreads.size + 1 }
    val scope = rememberCoroutineScope()

    // The position of a page also changes when a page turns out to be wide, or with the layout.
    LaunchedEffect(state.page, state.position) {
        if (pager.targetPage != state.position) pager.animateScrollToPage(state.position)
    }

    fun turn(isForward: Boolean) {
        val isAtEnd = pager.targetPage == spreads.size
        when {
            isForward && isAtEnd -> if (!model.openNextChapter()) onControls(true)
            isForward -> if (!model.next()) scope.launch { pager.animateScrollToPage(spreads.size) }
            isAtEnd -> scope.launch { pager.animateScrollToPage(state.position) }
            !model.previous() -> onControls(true)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onPageTap { side -> if (side == null) onControls(null) else turn(state.isForward(side)) }
            .onStickPush { push ->
                when (push) {
                    Push.Left -> turn(state.isForward(Side.Left))
                    Push.Right -> turn(state.isForward(Side.Right))
                    Push.Down -> turn(isForward = true)
                    Push.Up -> turn(isForward = false)
                }
            }
            .dragsPages(pager, isFromRight) { target -> spreads.getOrNull(target)?.let { model.goTo(it.first()) } },
    ) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = NEARBY,
            reverseLayout = isFromRight,
            // Dragging is done here, because the pager ignores a pointer that counts as a mouse.
            userScrollEnabled = false,
            key = { spreads.getOrNull(it)?.first() ?: -1 },
        ) { position ->
            val spread = spreads.getOrNull(position)
            if (spread == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { end() }
            } else {
                SpreadImages(model, state, if (isFromRight) spread.reversed() else spread)
            }
        }
    }
}

/** [onTurn] gets the position a drag leads to, before the pages slide there. */
@Composable
private fun Modifier.dragsPages(pager: PagerState, isFromRight: Boolean, onTurn: (Int) -> Unit): Modifier {
    val turned by rememberUpdatedState(onTurn)
    var start by remember { mutableIntStateOf(0) }
    val turnSpeed = with(LocalDensity.current) { TurnSpeed.toPx() }
    // Dragging the page to the right brings in what lies on the left.
    val forward = if (isFromRight) 1 else -1
    val drag = rememberDraggableState { pager.dispatchRawDelta(it * forward) }

    return draggable(
        state = drag,
        orientation = Orientation.Horizontal,
        onDragStarted = { start = pager.currentPage },
        onDragStopped = { velocity ->
            val moved = pager.currentPage + pager.currentPageOffsetFraction - start
            val speed = velocity * forward
            val step = when {
                abs(speed) > turnSpeed -> sign(speed).toInt()
                abs(moved) > TURN_DISTANCE -> sign(moved).toInt()
                else -> 0
            }
            val target = (start + step).coerceIn(0, pager.pageCount - 1)
            turned(target)
            pager.animateScrollToPage(target)
        },
    )
}

/** Horizon OS sends the thumbstick to a window as scroll events. */
@Composable
private fun Modifier.onStickPush(onPush: (Push) -> Unit): Modifier {
    val push by rememberUpdatedState(onPush)

    return pointerInput(Unit) {
        val detector = StickPushDetector()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.first()
                change.consume()
                detector.onScroll(change.scrollDelta.x, change.scrollDelta.y, change.uptimeMillis)?.let(push)
            }
        }
    }
}

@Composable
private fun SpreadImages(model: ReaderModel, state: ReaderState, fromLeft: List<Int>) {
    Row(Modifier.fillMaxSize()) {
        fromLeft.forEachIndexed { index, page ->
            val alignment = when {
                fromLeft.size == 1 -> Alignment.Center
                index == 0 -> Alignment.CenterEnd
                else -> Alignment.CenterStart
            }
            key(page) {
                PageImage(
                    server = model.server,
                    path = state.pages[page],
                    number = page + 1,
                    alignment = alignment,
                    onSize = { width, height -> model.measured(page, width, height) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
internal fun PageImage(
    server: MangaServer,
    path: String,
    number: Int,
    alignment: Alignment,
    onSize: (width: Int, height: Int) -> Unit,
    modifier: Modifier,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }

    Box(modifier, contentAlignment = Alignment.Center) {
        key(attempt) {
            AsyncImage(
                model = ServerImage(server, path, ImageKind.Page),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alignment = alignment,
                onState = {
                    loading = it
                    if (it is AsyncImagePainter.State.Success) it.result.image.run { onSize(width, height) }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        when (loading) {
            is AsyncImagePainter.State.Error -> Message(stringResource(R.string.reader_page_failed, number)) {
                MainButton(stringResource(R.string.try_again), onClick = { attempt++ })
            }

            is AsyncImagePainter.State.Success -> Unit
            else -> Spinner(40.dp)
        }
    }
}
