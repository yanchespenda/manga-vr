package app.mangavr.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.mangavr.core.PageLayout
import app.mangavr.core.ReaderModel
import app.mangavr.core.ReaderState
import app.mangavr.core.ReadingDirection
import app.mangavr.core.ReadingSettings
import app.mangavr.core.Side
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.Media3dHoriz
import com.meta.spatial.uiset.theme.icons.regular.Settings
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

private val BarWidth = 860.dp

/** How long the bar stays when nobody points at it. */
private val HIDE_AFTER = 3.seconds

@Composable
internal fun ReaderScreen(
    model: ReaderModel,
    onImmersive: () -> Unit,
    onBack: () -> Unit,
    onLibrary: () -> Unit,
    onChangeServer: () -> Unit,
) {
    val state by model.state.collectAsState()
    var showsControls by remember { mutableStateOf(true) }
    var isBusy by remember { mutableStateOf(false) }
    val error = state.error
    val onControls = { isVisible: Boolean? -> showsControls = isVisible ?: !showsControls }

    LaunchedEffect(showsControls, isBusy, state.isLoading) {
        if (!showsControls || isBusy || state.isLoading) return@LaunchedEffect
        delay(HIDE_AFTER)
        showsControls = false
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            error != null -> ErrorMessage(error, model::load, onChangeServer)
            state.isLoading -> Loading()
            state.pages.isEmpty() -> Message(stringResource(R.string.reader_no_pages))
            state.isWebtoon -> WebtoonPages(model, state, onControls) { ChapterEnd(model, onBack, onLibrary) }
            else -> TurningPages(model, state, onControls) { ChapterEnd(model, onBack, onLibrary) }
        }
        AnimatedVisibility(
            visible = showsControls || state.pages.isEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(Motion.ARRIVE)) + slideInVertically(tween(Motion.ARRIVE)) { it / 4 },
            exit = fadeOut(tween(Motion.LEAVE)) + slideOutVertically(tween(Motion.LEAVE)) { it / 4 },
        ) { Controls(model, state, onImmersive, onBack, onBusy = { isBusy = it }) }
    }
}

/** A tap on either side of the pages, or in the middle for null. */
@Composable
internal fun Modifier.onPageTap(onTap: (Side?) -> Unit): Modifier {
    val tapped by rememberUpdatedState(onTap)

    return pointerInput(Unit) {
        detectTapGestures { tap ->
            tapped(
                when {
                    tap.x < size.width / 3 -> Side.Left
                    tap.x > size.width * 2 / 3 -> Side.Right
                    else -> null
                },
            )
        }
    }
}

@Composable
private fun Controls(
    model: ReaderModel,
    state: ReaderState,
    onImmersive: () -> Unit,
    onBack: () -> Unit,
    onBusy: (Boolean) -> Unit,
) {
    var showsSettings by remember { mutableStateOf(false) }
    var isPointedAt by remember { mutableStateOf(false) }
    LaunchedEffect(showsSettings, isPointedAt) { onBusy(showsSettings || isPointedAt) }

    Column(
        modifier = Modifier.padding(Space.Large).widthIn(max = BarWidth).onPointing { isPointedAt = it },
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.End,
    ) {
        AnimatedVisibility(showsSettings) {
            Column(Modifier.widthIn(max = 480.dp).blocksPage().glass().padding(Space.Small)) {
                ReadingChoices(model, state.settings)
            }
        }
        Column(Modifier.fillMaxWidth().blocksPage().glass().padding(horizontal = Space.Large, vertical = 12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Space.Medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onBack)
                ChapterTitle(model, state, Modifier.weight(1f))
                IconAction(
                    SpatialIcons.Regular.Settings,
                    stringResource(R.string.reader_settings),
                    onClick = { showsSettings = !showsSettings },
                    isOn = showsSettings,
                )
                MainButton(
                    stringResource(R.string.reader_immersive),
                    onImmersive,
                    icon = SpatialIcons.Regular.Media3dHoriz,
                    enabled = state.visible.isNotEmpty(),
                )
            }
            if (state.visible.isNotEmpty()) PageSeeker(state, model::goTo)
        }
    }
}

/** Reports whether the controller points here, or a finger presses here. */
private fun Modifier.onPointing(onChange: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            onChange(
                when (event.type) {
                    PointerEventType.Exit -> false
                    // A controller still points at what it let go of; a finger is gone.
                    PointerEventType.Release -> event.changes.any { it.type == PointerType.Mouse }
                    else -> true
                },
            )
        }
    }
}

/** Without this, a click between two buttons would turn the page below them. */
private fun Modifier.blocksPage(): Modifier = pointerInput(Unit) {}

@Composable
internal fun ChapterTitle(model: ReaderModel, state: ReaderState, modifier: Modifier = Modifier) {
    val isSaveFailing by model.isSaveFailing.collectAsState()
    Column(modifier) {
        Text(
            model.mangaTitle,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            state.error?.describe() ?: when {
                isSaveFailing -> stringResource(R.string.reader_not_saved)
                state.isLoading -> stringResource(R.string.reader_opening)
                else -> model.chapter.name
            },
            color = Palette.Dim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Where the reader is in the chapter. It runs in the direction of reading. */
@Composable
internal fun PageSeeker(state: ReaderState, onPage: (Int) -> Unit) {
    var picked by remember(state.page) { mutableStateOf<Int?>(null) }
    val last = state.pages.lastIndex
    val numbers = picked?.let { (it + 1).toString() } ?: state.visible.joinToString("–") { (it + 1).toString() }
    val isFromRight = !state.isForward(Side.Right)

    Row(
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.reader_position, numbers, state.pages.size),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.widthIn(min = 88.dp),
        )
        CompositionLocalProvider(
            LocalLayoutDirection provides if (isFromRight) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
            Seeker(
                value = if (last > 0) (picked ?: state.page) / last.toFloat() else 1f,
                onChange = { picked = (it * last).roundToInt() },
                onDone = {
                    picked?.let(onPage)
                    picked = null
                },
                enabled = last > 0,
            )
        }
    }
}

/** What follows the last page: the next chapter, or the ways out when there is none. */
@Composable
private fun ChapterEnd(model: ReaderModel, onManga: () -> Unit, onLibrary: () -> Unit) {
    val next = model.nextChapter
    if (next == null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Space.Large),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.reader_last_chapter), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.Medium)) {
                MainButton(stringResource(R.string.reader_to_manga), onManga)
                SideButton(stringResource(R.string.reader_to_library), onLibrary)
            }
        }
    } else {
        MainButton(
            stringResource(R.string.reader_next_chapter_name, next.name),
            onClick = { model.openNextChapter() },
        )
    }
}

@Composable
internal fun ReadingChoices(model: ReaderModel, settings: ReadingSettings) {
    Choice(
        label = stringResource(R.string.reader_layout),
        options = listOf(
            PageLayout.Single to stringResource(R.string.reader_one_page),
            PageLayout.Double to stringResource(R.string.reader_two_pages),
            PageLayout.Webtoon to stringResource(R.string.reader_webtoon),
        ),
        selected = settings.layout,
        onSelect = { model.changeSettings(settings.copy(layout = it)) },
    )
    if (settings.layout == PageLayout.Webtoon) return

    Choice(
        label = stringResource(R.string.reader_direction),
        options = listOf(
            ReadingDirection.RightToLeft to stringResource(R.string.reader_right_to_left),
            ReadingDirection.LeftToRight to stringResource(R.string.reader_left_to_right),
        ),
        selected = settings.direction,
        onSelect = { model.changeSettings(settings.copy(direction = it)) },
    )
}
