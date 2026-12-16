package app.mangavr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mangavr.core.Background
import app.mangavr.core.ReaderModel
import app.mangavr.core.RoomSettings
import app.mangavr.core.Zoom
import kotlin.math.roundToInt

/** The panel below the page in the reading room. */
@Composable
fun RoomControls(
    model: ReaderModel,
    room: RoomSettings,
    zoom: Zoom,
    onRoom: (RoomSettings) -> Unit,
    onZoom: (steps: Int) -> Unit,
    onLeave: () -> Unit,
) {
    val state by model.state.collectAsState()
    val isSaveFailing by model.isSaveFailing.collectAsState()
    val isDark = room.background == Background.Dark

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                ControlRow {
                    Column(Modifier.weight(1f)) {
                        Text(
                            model.chapter.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            state.error?.describe() ?: when {
                                isSaveFailing -> stringResource(R.string.reader_not_saved)
                                state.isLoading -> stringResource(R.string.reader_opening)
                                else -> state.positionText()
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.error != null) {
                        MainButton(stringResource(R.string.try_again), model::load)
                    } else if (state.isAtLastPage && model.nextChapter != null) {
                        MainButton(stringResource(R.string.reader_next_chapter), onClick = { model.openNextChapter() })
                    }
                    ReadingButtons(model, state.settings)
                    SideButton(stringResource(R.string.room_window), onLeave)
                }
                ControlRow {
                    Stepper(stringResource(R.string.room_height, room.heightCm)) { onRoom(room.resize(it)) }
                    Stepper(stringResource(R.string.room_distance, room.distanceCm)) { onRoom(room.move(it)) }
                }
                ControlRow {
                    Stepper(stringResource(R.string.room_tilt, room.tiltDegrees)) { onRoom(room.tilt(it)) }
                    // A webtoon already fills the page with a part of the strip.
                    if (!state.isWebtoon) {
                        Stepper(stringResource(R.string.room_zoom, (zoom.scale * 100).roundToInt()), onZoom)
                    }
                    SideButton(
                        stringResource(if (isDark) R.string.room_dark else R.string.room_passthrough),
                        onClick = {
                            onRoom(room.copy(background = if (isDark) Background.Passthrough else Background.Dark))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlRow(content: @Composable RowScope.() -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun Stepper(label: String, onStep: (Int) -> Unit) {
    SideButton(stringResource(R.string.less), onClick = { onStep(-1) })
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(min = 130.dp),
    )
    SideButton(stringResource(R.string.more), onClick = { onStep(1) })
}
