package app.mangavr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mangavr.core.MangaServer
import app.mangavr.core.PageLayout
import app.mangavr.core.Push
import app.mangavr.core.ReaderModel
import app.mangavr.core.ReaderState
import app.mangavr.core.ReadingDirection
import app.mangavr.core.ReadingSettings
import app.mangavr.core.Side
import app.mangavr.core.StickPushDetector
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import kotlin.math.abs

private val SwipeDistance = 48.dp

/** Spreads kept loaded around the visible one, the most urgent first. */
private val NEARBY = listOf(0, 1, 2, -1, 3)

@Composable
internal fun ReaderScreen(
    model: ReaderModel,
    onImmersive: () -> Unit,
    onBack: () -> Unit,
    onChangeServer: () -> Unit,
) {
    val state by model.state.collectAsState()
    var showsControls by remember { mutableStateOf(true) }
    val error = state.error

    // Turning past either end shows the controls, so it does not look as if the input was lost.
    val turn = { side: Side -> showsControls = !model.turnTowards(side) }
    val push = { push: Push ->
        when (push) {
            Push.Left -> turn(Side.Left)
            Push.Right -> turn(Side.Right)
            Push.Down -> showsControls = !model.next()
            Push.Up -> showsControls = !model.previous()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            error != null -> ErrorMessage(error, model::load, onChangeServer)
            state.isLoading -> Loading()
            state.pages.isEmpty() -> Message(stringResource(R.string.reader_no_pages))
            state.isWebtoon -> WebtoonPages(model, state, onControls = { showsControls = it ?: !showsControls })
            else -> Box(Modifier.fillMaxSize().onSwipe(turn).onStickPush(push)) {
                TapZones(turn, onMiddle = { showsControls = !showsControls })
                NearbySpreads(model, state)
            }
        }
        if (showsControls || state.pages.isEmpty()) Controls(model, state, onImmersive, onBack)
    }
}

@Composable
private fun Modifier.onSwipe(onTurn: (Side) -> Unit): Modifier {
    val turn by rememberUpdatedState(onTurn)
    var distance by remember { mutableFloatStateOf(0f) }

    return pointerInput(Unit) {
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            // Dragging the page to the right brings in what lies on the left.
            onDragEnd = { if (abs(distance) > SwipeDistance.toPx()) turn(if (distance > 0) Side.Left else Side.Right) },
        ) { change, amount ->
            change.consume()
            distance += amount
        }
    }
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
private fun TapZones(onTurn: (Side) -> Unit, onMiddle: () -> Unit) {
    Row(Modifier.fillMaxSize()) {
        TapZone(stringResource(R.string.reader_left_side), onClick = { onTurn(Side.Left) })
        TapZone(stringResource(R.string.reader_controls), onMiddle)
        TapZone(stringResource(R.string.reader_right_side), onClick = { onTurn(Side.Right) })
    }
}

@Composable
private fun RowScope.TapZone(label: String, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(interactions, indication = null, onClickLabel = label, onClick = onClick),
    )
}

/** The next pages are already laid out behind the visible ones, so they are decoded by the time they are needed. */
@Composable
private fun NearbySpreads(model: ReaderModel, state: ReaderState) {
    NEARBY.forEach { offset ->
        val spread = state.spreads.getOrNull(state.position + offset) ?: return@forEach
        val isVisible = offset == 0
        key(spread) {
            Row(Modifier.fillMaxSize().alpha(if (isVisible) 1f else 0f)) {
                val fromLeft = when (state.settings.direction) {
                    ReadingDirection.RightToLeft -> spread.reversed()
                    ReadingDirection.LeftToRight -> spread
                }
                fromLeft.forEachIndexed { index, page ->
                    val alignment = when {
                        spread.size == 1 -> Alignment.Center
                        index == 0 -> Alignment.CenterEnd
                        else -> Alignment.CenterStart
                    }
                    key(page) {
                        PageImage(
                            server = model.server,
                            path = state.pages[page],
                            number = page + 1,
                            isVisible = isVisible,
                            alignment = alignment,
                            onSize = { width, height -> model.measured(page, width, height) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PageImage(
    server: MangaServer,
    path: String,
    number: Int,
    isVisible: Boolean,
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
        if (isVisible) {
            when (loading) {
                is AsyncImagePainter.State.Error -> Message(stringResource(R.string.reader_page_failed, number)) {
                    MainButton(stringResource(R.string.try_again), onClick = { attempt++ })
                }

                is AsyncImagePainter.State.Success -> Unit
                else -> CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun BoxScope.Controls(
    model: ReaderModel,
    state: ReaderState,
    onImmersive: () -> Unit,
    onBack: () -> Unit,
) {
    val isSaveFailing by model.isSaveFailing.collectAsState()

    Bar(Modifier.align(Alignment.TopCenter)) {
        SideButton(stringResource(R.string.back), onBack)
        Column(Modifier.weight(1f)) {
            Text(
                model.mangaTitle,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                model.chapter.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ReadingButtons(model, state.settings)
        MainButton(stringResource(R.string.reader_immersive), onImmersive, enabled = state.visible.isNotEmpty())
    }
    if (state.visible.isNotEmpty()) {
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.positionText(), style = MaterialTheme.typography.titleLarge)
                if (isSaveFailing) {
                    Text(stringResource(R.string.reader_not_saved), style = MaterialTheme.typography.bodyLarge)
                }
                if (state.isAtLastPage) ChapterEnd(model)
            }
        }
    }
}

@Composable
private fun Bar(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
internal fun ReaderState.positionText(): String {
    val numbers = visible.joinToString("–") { (it + 1).toString() }

    return stringResource(R.string.reader_position, numbers, pages.size)
}

@Composable
internal fun ChapterEnd(model: ReaderModel) {
    val next = model.nextChapter
    if (next == null) {
        Text(stringResource(R.string.reader_last_chapter), style = MaterialTheme.typography.bodyLarge)
    } else {
        MainButton(
            stringResource(R.string.reader_next_chapter_name, next.name),
            onClick = { model.openNextChapter() },
        )
    }
}

/** Each button shows the current choice and switches to the next one. */
@Composable
internal fun ReadingButtons(model: ReaderModel, settings: ReadingSettings) {
    val (label, next) = when (settings.layout) {
        PageLayout.Single -> R.string.reader_one_page to PageLayout.Double
        PageLayout.Double -> R.string.reader_two_pages to PageLayout.Webtoon
        PageLayout.Webtoon -> R.string.reader_webtoon to PageLayout.Single
    }
    SideButton(stringResource(label), onClick = { model.changeSettings(settings.copy(layout = next)) })
    if (settings.layout == PageLayout.Webtoon) return

    val isFromRight = settings.direction == ReadingDirection.RightToLeft
    SideButton(
        stringResource(if (isFromRight) R.string.reader_right_to_left else R.string.reader_left_to_right),
        onClick = {
            val direction = if (isFromRight) ReadingDirection.LeftToRight else ReadingDirection.RightToLeft
            model.changeSettings(settings.copy(direction = direction))
        },
    )
}
