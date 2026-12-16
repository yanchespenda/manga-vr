package app.mangavr.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mangavr.core.ReaderModel
import app.mangavr.core.ReaderState
import app.mangavr.core.RoomSettings
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.Add
import com.meta.spatial.uiset.theme.icons.regular.Media2d
import com.meta.spatial.uiset.theme.icons.regular.Minimize
import com.meta.spatial.uiset.theme.icons.regular.PlayNext
import com.meta.spatial.uiset.theme.icons.regular.Settings

/** The panel below the page in the reading room. The space it does not use stays transparent. */
@Composable
fun RoomControls(
    model: ReaderModel,
    room: RoomSettings,
    onRoom: (RoomSettings) -> Unit,
    onZoom: (steps: Int) -> Unit,
    onLeave: () -> Unit,
    onManga: () -> Unit,
) {
    val state by model.state.collectAsState()
    var showsSettings by remember { mutableStateOf(false) }

    MangaTheme {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            AnimatedContent(
                targetState = showsSettings,
                modifier = Modifier.fillMaxWidth().glass(),
                transitionSpec = {
                    fadeIn(tween(Motion.ARRIVE)) togetherWith fadeOut(tween(Motion.LEAVE)) using
                        SizeTransform { _, _ -> tween(Motion.ARRIVE) }
                },
            ) { isSettings ->
                if (isSettings) {
                    Settings(model, state, room, onRoom, onDone = { showsSettings = false })
                } else {
                    Bar(model, state, onZoom, onSettings = { showsSettings = true }, onLeave, onManga)
                }
            }
        }
    }
}

@Composable
private fun Bar(
    model: ReaderModel,
    state: ReaderState,
    onZoom: (steps: Int) -> Unit,
    onSettings: () -> Unit,
    onLeave: () -> Unit,
    onManga: () -> Unit,
) {
    Column(Modifier.padding(horizontal = Space.Large, vertical = Space.Medium)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Space.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChapterTitle(model, state, Modifier.weight(1f))
            if (state.error != null) {
                MainButton(stringResource(R.string.try_again), model::load)
            } else if (state.isAtLastPage && model.nextChapter != null) {
                MainButton(
                    stringResource(R.string.reader_next_chapter),
                    onClick = { model.openNextChapter() },
                    icon = SpatialIcons.Regular.PlayNext,
                )
            } else if (state.isAtLastPage) {
                MainButton(stringResource(R.string.reader_to_manga), onManga)
            }
            // A webtoon already fills the page with a part of the strip.
            if (!state.isWebtoon) {
                IconAction(SpatialIcons.Regular.Minimize, stringResource(R.string.room_zoom_out), { onZoom(-1) })
                IconAction(SpatialIcons.Regular.Add, stringResource(R.string.room_zoom_in), { onZoom(1) })
            }
            IconAction(SpatialIcons.Regular.Settings, stringResource(R.string.room_settings), onSettings)
            SideButton(stringResource(R.string.room_window), onLeave, icon = SpatialIcons.Regular.Media2d)
        }
        if (state.visible.isNotEmpty()) PageSeeker(state, model::goTo)
    }
}

@Composable
private fun Settings(
    model: ReaderModel,
    state: ReaderState,
    room: RoomSettings,
    onRoom: (RoomSettings) -> Unit,
    onDone: () -> Unit,
) {
    Column(Modifier.padding(Space.Medium)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Space.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onDone)
            Text(stringResource(R.string.room_settings), style = MaterialTheme.typography.titleLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.Small)) {
            Column(Modifier.weight(1f)) {
                RoomSliders(room, onRoom)
                BackgroundChoice(room, onRoom)
            }
            Column(Modifier.weight(1f).padding(top = 4.dp)) { ReadingChoices(model, state.settings) }
        }
    }
}
